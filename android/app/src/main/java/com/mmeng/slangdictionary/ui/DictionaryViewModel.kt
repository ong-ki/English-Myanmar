package com.mmeng.slangdictionary.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mmeng.slangdictionary.audio.AudioClipKind
import com.mmeng.slangdictionary.audio.AudioPlaybackState
import com.mmeng.slangdictionary.audio.AudioPronunciationManager
import com.mmeng.slangdictionary.audio.ConnectivityObserver
import com.mmeng.slangdictionary.data.ai.BilingualEntryFix
import com.mmeng.slangdictionary.data.ai.GeminiRepository
import com.mmeng.slangdictionary.data.ai.GeminiResult
import com.mmeng.slangdictionary.data.ai.GeminiSettingsStore
import com.mmeng.slangdictionary.data.ai.GeminiUiState
import com.mmeng.slangdictionary.data.ai.RandomWordSuggestion
import com.mmeng.slangdictionary.data.ai.SearchAssistantAnswer
import com.mmeng.slangdictionary.data.ai.WordExplanation
import com.mmeng.slangdictionary.data.local.InMemoryWordOverrideStore
import com.mmeng.slangdictionary.data.local.MissingWordsStore
import com.mmeng.slangdictionary.data.local.RecentSearchDao
import com.mmeng.slangdictionary.data.local.SavedOfflineEntries
import com.mmeng.slangdictionary.data.local.WordOverride
import com.mmeng.slangdictionary.data.local.WordOverrideStore
import com.mmeng.slangdictionary.data.local.applyOverride
import com.mmeng.slangdictionary.data.repository.DictionaryRepositoryImpl
import com.mmeng.slangdictionary.domain.FeaturedWord
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.model.ExampleSentence
import com.mmeng.slangdictionary.domain.model.SlangItem
import com.mmeng.slangdictionary.domain.search.DictionarySearch
import com.mmeng.slangdictionary.domain.search.ExtendedWords
import com.mmeng.slangdictionary.domain.search.MatchLevel
import com.mmeng.slangdictionary.domain.search.MatchSource
import com.mmeng.slangdictionary.domain.search.RecentSearchRecorder
import com.mmeng.slangdictionary.domain.search.RelatedGroup
import com.mmeng.slangdictionary.domain.search.RelatedWords
import com.mmeng.slangdictionary.domain.search.SearchResult
import com.mmeng.slangdictionary.ui.components.SearchHints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DictionaryUiState(
    val query: String = "",
    /** Unicode form of [query] when it was typed in Zawgyi. */
    val convertedQuery: String? = null,
    val selectedPartOfSpeech: String = "All",
    val allEntries: List<DictionaryEntry> = emptyList(),
    val entries: List<DictionaryEntry> = emptyList(),
    /** The query that [entries] answers; briefly behind [query] while a search is running. */
    val resultsQuery: String = "",
    /** How well the whole dictionary answered [resultsQuery], whatever word type is selected. */
    val matchLevel: MatchLevel = MatchLevel.NONE,
    val matchSources: Map<Int, MatchSource> = emptyMap(),
    val liveSuggestions: List<DictionaryEntry> = emptyList(),
    val similarSuggestions: List<DictionaryEntry> = emptyList(),
    val matchesInAllCount: Int = 0,
    val bookmarkedEntries: List<DictionaryEntry> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val missingWords: List<String> = emptyList(),
    val savedEntryIds: Set<Int> = emptySet(),
    val isSlowSpeech: Boolean = false,
    val isOffline: Boolean = false,
    val audioState: AudioPlaybackState = AudioPlaybackState.Idle,
    val extendedWords: ExtendedWords = ExtendedWords.Empty
) {
    /** A word of either list. A saved one is known even before its list is loaded. */
    fun findEntry(id: Int): DictionaryEntry? =
        allEntries.firstOrNull { it.id == id }?.let { it.copy(pronunciation = extendedWords.pronunciationOf(it.englishWord)) }
            ?: extendedWords.find(id) ?: bookmarkedEntries.firstOrNull { it.id == id }

    /** The searched text as it should be saved: in Unicode, without stray spaces. */
    val searchedWord: String get() = (convertedQuery ?: resultsQuery).trim()

    val isSearchedWordSaved: Boolean get() = missingWords.any { it.equals(searchedWord, ignoreCase = true) }
}

/** Letters typed faster than this are searched for together. */
private const val SEARCH_DEBOUNCE_MS = 60L

/** How long typing must stop before the text counts as a search. */
private const val SEARCH_PAUSE_MS = 1_000L

private class SearchOutput(
    val query: String,
    val entries: List<DictionaryEntry>,
    val extendedWords: ExtendedWords,
    val result: SearchResult
)

data class GeminiSearchState(
    val query: String = "",
    val state: GeminiUiState<SearchAssistantAnswer> = GeminiUiState.Idle
)

class DictionaryViewModel(
    private val repository: DictionaryRepositoryImpl,
    private val audioManager: AudioPronunciationManager,
    private val connectivityObserver: ConnectivityObserver,
    private val missingWordsStore: MissingWordsStore,
    private val recentSearchDao: RecentSearchDao,
    private val geminiSettingsStore: GeminiSettingsStore,
    private val geminiRepository: GeminiRepository,
    private val wordOverrideStore: WordOverrideStore = InMemoryWordOverrideStore()
) : ViewModel() {

    /** Read directly by the text field: a round trip through [uiState] could drop fast keystrokes. */
    var searchText by mutableStateOf("")
        private set

    val geminiApiKey: StateFlow<String> = geminiSettingsStore.apiKey
    val geminiModelId: StateFlow<String> = geminiSettingsStore.modelId

    private val _geminiSearchState = MutableStateFlow(GeminiSearchState())
    val geminiSearchState: StateFlow<GeminiSearchState> = _geminiSearchState.asStateFlow()

    private val _wordExplanationStates = MutableStateFlow<Map<Int, GeminiUiState<WordExplanation>>>(emptyMap())
    val wordExplanationStates: StateFlow<Map<Int, GeminiUiState<WordExplanation>>> = _wordExplanationStates.asStateFlow()

    val wordOverrides: StateFlow<Map<Int, WordOverride>> = wordOverrideStore.overrides

    private val _wordFixStates = MutableStateFlow<Map<Int, GeminiUiState<BilingualEntryFix>>>(emptyMap())
    val wordFixStates: StateFlow<Map<Int, GeminiUiState<BilingualEntryFix>>> = _wordFixStates.asStateFlow()

    private val _aiEntries = MutableStateFlow<Map<Int, DictionaryEntry>>(emptyMap())
    val aiEntries: StateFlow<Map<Int, DictionaryEntry>> = _aiEntries.asStateFlow()

    private val _isPickingRandomWord = MutableStateFlow(false)
    val isPickingRandomWord: StateFlow<Boolean> = _isPickingRandomWord.asStateFlow()

    private val _searchHints = MutableStateFlow(SearchHints)
    val searchHints: StateFlow<List<String>> = _searchHints.asStateFlow()

    private val _geminiFeaturedWords = MutableStateFlow<List<FeaturedWord>>(emptyList())
    val geminiFeaturedWords: StateFlow<List<FeaturedWord>> = _geminiFeaturedWords.asStateFlow()

    private var geminiSearchJob: Job? = null
    private var randomWordJob: Job? = null
    private var randomPrefetchJob: Job? = null
    private val wordExplainJobs = mutableMapOf<Int, Job>()
    private val wordFixJobs = mutableMapOf<Int, Job>()
    private var nextAiEntryId = -1_000

    private val queryFlow = MutableStateFlow("")
    private val partOfSpeechFlow = MutableStateFlow("All")
    private val recentSearchRecorder = RecentSearchRecorder()
    private val slowSpeechFlow = MutableStateFlow(false)

    private val bookmarkedEntriesFlow = repository.observeBookmarkedEntries()

    // Both lists take long to prepare, so they are kept while the screen is stopped and uiState is not collected.

    private val dictionaryFlow = repository.observeAllEntries()
        // Bookmarks are tracked separately, so saving a word does not rebuild the search index.
        .map { entries -> entries.map { it.copy(isBookmarked = false) } }
        .distinctUntilChanged()
        .map { DictionarySearch(it) }
        .flowOn(Dispatchers.Default)
        .shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

    private val extendedWordsFlow = repository.extendedWords()
        .shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

    /** Searching runs off the main thread, and only for the newest text, so typing stays smooth. */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private val searchFlow = combine(
        queryFlow.debounce { if (it.isBlank()) 0L else SEARCH_DEBOUNCE_MS },
        dictionaryFlow,
        extendedWordsFlow,
        ::Triple
    )
        .mapLatest { (query, dictionary, extended) ->
            SearchOutput(query, dictionary.entries, extended, dictionary.search(query, extended))
        }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<DictionaryUiState> = combine(
        queryFlow,
        partOfSpeechFlow,
        searchFlow,
        bookmarkedEntriesFlow,
        recentSearchDao.observeTerms(),
        slowSpeechFlow,
        connectivityObserver.isOnline,
        audioManager.playbackState,
        missingWordsStore.words
    ) { values ->
        val query = values[0] as String
        val pos = values[1] as String
        val search = values[2] as SearchOutput
        val allEntries = search.entries
        val result = search.result
        @Suppress("UNCHECKED_CAST")
        val bookmarked = values[3] as List<DictionaryEntry>
        @Suppress("UNCHECKED_CAST")
        val recentSearches = values[4] as List<String>
        val isSlow = values[5] as Boolean
        val isOnline = values[6] as Boolean
        val audioState = values[7] as AudioPlaybackState

        @Suppress("UNCHECKED_CAST")
        val missingWords = values[8] as List<String>

        val filtered = if (pos == "All") {
            result.matches
        } else {
            result.matches.filter { it.partOfSpeech.equals(pos, ignoreCase = true) }
        }

        DictionaryUiState(
            query = query,
            convertedQuery = result.convertedQuery.takeIf { query.isNotBlank() },
            selectedPartOfSpeech = pos,
            allEntries = allEntries,
            entries = filtered,
            resultsQuery = search.query,
            matchLevel = result.level,
            matchSources = result.sources,
            liveSuggestions = if (query.isBlank()) emptyList() else result.matches.take(5),
            similarSuggestions = result.similar,
            matchesInAllCount = if (pos != "All" && query.isNotBlank()) result.matches.size else 0,
            bookmarkedEntries = bookmarked,
            recentSearches = recentSearches,
            missingWords = missingWords,
            savedEntryIds = bookmarked.map { it.id }.toSet(),
            isSlowSpeech = isSlow,
            isOffline = !isOnline,
            audioState = audioState,
            extendedWords = search.extendedWords
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DictionaryUiState()
    )

    init {
        viewModelScope.launch {
            repository.initializeSeedIfNeeded()
        }
        viewModelScope.launch {
            @OptIn(FlowPreview::class)
            queryFlow.debounce(SEARCH_PAUSE_MS).collect {
                record(recentSearchRecorder.onPause(searchedText(), uiState.value.recentSearches))
            }
        }
        viewModelScope.launch {
            combine(
                geminiSettingsStore.apiKey,
                geminiSettingsStore.modelId,
                connectivityObserver.isOnline
            ) { key, modelId, online -> Triple(key, modelId, online) }
                .distinctUntilChanged()
                .collect { (key, _, online) ->
                    if (key.isBlank() || !online) {
                        _searchHints.value = SearchHints
                        _geminiFeaturedWords.value = emptyList()
                    } else {
                        launch {
                            when (val result = geminiRepository.getSearchHints()) {
                                is GeminiResult.Success -> {
                                    _searchHints.value = listOf(GeminiRepository.DEFAULT_SEARCH_HINT) + result.data
                                }
                                is GeminiResult.Failure -> {
                                    _searchHints.value = SearchHints
                                }
                            }
                        }
                        launch {
                            when (val result = geminiRepository.getFeaturedWords()) {
                                is GeminiResult.Success -> {
                                    _geminiFeaturedWords.value = result.data.map(::toFeaturedWord)
                                }
                                is GeminiResult.Failure -> {
                                    _geminiFeaturedWords.value = emptyList()
                                }
                            }
                        }
                    }
                }
        }
    }

    fun onQueryChange(newQuery: String) {
        searchText = newQuery
        queryFlow.value = newQuery
        if (newQuery.isBlank()) recentSearchRecorder.reset()
        val activeAiQuery = _geminiSearchState.value.query
        if (activeAiQuery.isNotEmpty() && !activeAiQuery.equals(newQuery.trim(), ignoreCase = true)) {
            dismissGeminiSearch()
        }
    }

    /** The search key was pressed. */
    fun submitCurrentQuery() = record(recentSearchRecorder.onSubmit(searchedText()))

    /** A word was opened from the results or suggestions of the current search. */
    fun onResultOpened(entry: DictionaryEntry) = record(recentSearchRecorder.onOpen(searchedText(), entry))

    /** Runs a search from the history or the missing words again. */
    fun repeatSearch(term: String) {
        recentSearchRecorder.reset()
        onPartOfSpeechSelected("All")
        onQueryChange(term)
        record(recentSearchRecorder.onSubmit(term))
    }

    // Three separate stores, so clearing one list cannot touch another.

    val recentSearchEraser = ListEraser<String>(
        clear = { viewModelScope.launch { recentSearchDao.clear() } },
        restore = { viewModelScope.launch { recentSearchDao.restore(it) } }
    )

    val bookmarkEraser = ListEraser<Int>(
        clear = { viewModelScope.launch { repository.clearBookmarks() } },
        restore = { viewModelScope.launch { repository.addBookmarks(it) } }
    )

    val missingWordEraser = ListEraser<String>(clear = missingWordsStore::clear, restore = missingWordsStore::restore)

    /** What is being searched, in Unicode even when it was typed in Zawgyi. */
    private fun searchedText(): String {
        val state = uiState.value
        return if (state.resultsQuery == queryFlow.value) state.searchedWord else queryFlow.value
    }

    private fun record(search: RecentSearchRecorder.Record?) {
        if (search == null) return
        viewModelScope.launch { recentSearchDao.record(search.term, search.replaced) }
    }

    fun setMissingWordSaved(word: String, saved: Boolean) {
        if (saved) missingWordsStore.add(word) else missingWordsStore.remove(word)
    }

    fun onPartOfSpeechSelected(partOfSpeech: String) {
        partOfSpeechFlow.value = partOfSpeech
    }

    fun resolveEntry(entryId: Int): DictionaryEntry? =
        (uiState.value.findEntry(entryId) ?: _aiEntries.value[entryId])
            ?.applyOverride(wordOverrides.value[entryId])

    /**
     * Persists the bookmark/favorite toggle directly in Room DB.
     */
    fun toggleBookmark(entryId: Int) {
        val entry = resolveEntry(entryId) ?: return
        val currentlySaved = entryId in uiState.value.savedEntryIds
        viewModelScope.launch {
            repository.setBookmarked(entry, bookmarked = !currentlySaved)
        }
    }

    fun toggleSpeechRate() {
        slowSpeechFlow.update { !it }
    }

    fun playPronunciation(
        key: String,
        text: String,
        kind: AudioClipKind,
        audioAsset: String?,
        audioUrl: String? = null
    ) {
        val rate = if (slowSpeechFlow.value) 0.75f else 1.0f
        audioManager.play(
            key = key,
            text = text,
            kind = kind,
            audioAsset = audioAsset,
            audioUrl = audioUrl,
            speechRate = rate
        )
    }

    /** Other forms of [entry] in the dictionary, by time. Runs several searches, so it is kept off the main thread. */
    suspend fun relatedWords(entry: DictionaryEntry): List<RelatedGroup> = withContext(Dispatchers.Default) {
        RelatedWords.groups(entry, dictionaryFlow.first(), extendedWordsFlow.first())
    }

    fun seenShowcaseWords(): Set<String> = geminiRepository.seenShowcaseWordsSnapshot()

    fun recordDisplayedFeaturedWord(word: FeaturedWord) {
        geminiRepository.recordDisplayedShowcase(
            word = word.entry.englishWord,
            exampleEnglish = word.example.english
        )
    }

    fun saveGeminiApiKey(rawKey: String) {
        geminiRepository.resetCooldowns()
        geminiSettingsStore.setApiKey(rawKey)
    }

    fun clearGeminiApiKey() {
        geminiRepository.resetCooldowns()
        geminiSettingsStore.clearApiKey()
    }

    fun selectGeminiModel(modelId: String) {
        geminiSettingsStore.setModelId(modelId)
    }

    fun askGeminiInSearch(
        query: String,
        convertedQuery: String? = null,
        forceRefresh: Boolean = false
    ) {
        val effectiveQuery = (convertedQuery ?: query).trim()
        if (effectiveQuery.isEmpty()) return

        val current = _geminiSearchState.value
        if (!forceRefresh &&
            current.query.equals(effectiveQuery, ignoreCase = true) &&
            current.state is GeminiUiState.Loading
        ) {
            return
        }

        if (!forceRefresh) {
            geminiRepository.getCachedSearchAnswer(effectiveQuery)?.let { cached ->
                geminiSearchJob?.cancel()
                _geminiSearchState.value = GeminiSearchState(
                    query = effectiveQuery,
                    state = GeminiUiState.Success(
                        data = cached.data,
                        fromCache = true,
                        modelId = cached.modelId
                    )
                )
                return
            }
        }

        geminiSearchJob?.cancel()
        _geminiSearchState.value = GeminiSearchState(
            query = effectiveQuery,
            state = GeminiUiState.Loading
        )
        geminiSearchJob = viewModelScope.launch {
            val result = geminiRepository.askSearch(
                query = query,
                convertedUnicodeQuery = convertedQuery,
                forceRefresh = forceRefresh
            )
            _geminiSearchState.value = GeminiSearchState(
                query = effectiveQuery,
                state = when (result) {
                    is GeminiResult.Success -> GeminiUiState.Success(
                        data = result.data,
                        fromCache = result.fromCache,
                        modelId = result.modelId
                    )
                    is GeminiResult.Failure -> GeminiUiState.Error(result.error)
                }
            )
        }
    }

    fun dismissGeminiSearch() {
        geminiSearchJob?.cancel()
        geminiSearchJob = null
        _geminiSearchState.value = GeminiSearchState()
    }

    /** Persists a Gemini AI search result to local Room storage for offline search & TTS playback. */
    fun saveGeminiSearchToOffline(answer: SearchAssistantAnswer, fallbackQuery: String) {
        val term = SavedOfflineEntries.canonicalTerm(answer, fallbackQuery)
        if (term.isEmpty()) return
        if (SavedOfflineEntries.isAlreadySaved(term, uiState.value.allEntries)) return
        val entry = SavedOfflineEntries.toDictionaryEntry(answer, fallbackQuery) ?: return
        viewModelScope.launch {
            repository.saveOfflineEntry(entry)
        }
    }

    fun syncCachedWordExplanation(entry: DictionaryEntry) {
        val cached = geminiRepository.getCachedWordExplanation(entry) ?: return
        _wordExplanationStates.update { current ->
            if (current[entry.id] is GeminiUiState.Loading) current
            else current + (
                entry.id to GeminiUiState.Success(
                    data = cached.data,
                    fromCache = true,
                    modelId = cached.modelId
                )
            )
        }
    }

    /**
     * Picks a fresh random word/slang/phrase: uses Gemini immediately when an API key is configured
     * and the device is online (backed by an in-memory session queue), and falls back cleanly to
     * local `extended_words.tsv` / seed dictionary selection when offline, unconfigured, or on error.
     */
    fun openRandomWord(currentWord: String? = null, onPicked: (DictionaryEntry) -> Unit) {
        randomWordJob?.cancel()
        currentWord?.takeIf { it.isNotBlank() }?.let(geminiRepository::recordSeenRandomWord)

        val exclude = currentWord?.trim()?.takeIf { it.isNotEmpty() }?.let(::setOf) ?: emptySet()
        val canUseGemini = geminiSettingsStore.apiKey.value.isNotBlank() && !uiState.value.isOffline

        randomWordJob = viewModelScope.launch {
            _isPickingRandomWord.value = true
            try {
                val entry = if (canUseGemini) {
                    when (val result = geminiRepository.nextRandomWord(extraExclude = exclude)) {
                        is GeminiResult.Success -> {
                            triggerRandomPrefetch()
                            resolveOrCreateAiEntry(result.data)
                        }
                        is GeminiResult.Failure -> pickLocalRandomEntry(exclude)
                    }
                } else {
                    pickLocalRandomEntry(exclude)
                }

                if (entry != null) {
                    geminiRepository.recordSeenRandomWord(entry.englishWord)
                    onPicked(entry)
                }
            } finally {
                _isPickingRandomWord.value = false
            }
        }
    }

    private fun triggerRandomPrefetch() {
        if (geminiRepository.remainingRandomQueueSize() > 1) return
        if (randomPrefetchJob?.isActive == true) return
        randomPrefetchJob = viewModelScope.launch {
            geminiRepository.prefetchRandomWordsIfLow(minQueueSize = 1)
        }
    }

    private fun toFeaturedWord(suggestion: RandomWordSuggestion): FeaturedWord {
        val entry = resolveOrCreateAiEntry(suggestion)
        val slang = entry.localSlang.firstOrNull() ?: SlangItem(
            term = suggestion.slangTerm.ifBlank { suggestion.partOfSpeech },
            register = "",
            context = suggestion.slangContext.ifBlank { "Gemini · Daily pick" },
            burmeseNote = suggestion.burmeseWord
        )
        val example = entry.exampleSentences.firstOrNull() ?: ExampleSentence(
            english = suggestion.exampleEnglish,
            burmese = suggestion.exampleBurmese
        )
        return FeaturedWord(entry = entry, slang = slang, example = example)
    }

    private fun resolveOrCreateAiEntry(suggestion: RandomWordSuggestion): DictionaryEntry {
        val state = uiState.value
        val existingMain = state.allEntries.firstOrNull {
            it.englishWord.equals(suggestion.englishWord, ignoreCase = true)
        }?.let {
            it.copy(
                pronunciation = it.pronunciation.ifBlank {
                    state.extendedWords.pronunciationOf(it.englishWord).ifBlank { suggestion.pronunciation }
                }
            )
        }
        if (existingMain != null) return existingMain

        val existingExtended = state.extendedWords.findByEnglishWord(suggestion.englishWord)
        if (existingExtended != null) return existingExtended

        val existingAi = _aiEntries.value.values.firstOrNull {
            it.englishWord.equals(suggestion.englishWord, ignoreCase = true)
        }
        if (existingAi != null) return existingAi

        val id = nextAiEntryId--
        val sentences = if (suggestion.exampleEnglish.isNotBlank()) {
            listOf(ExampleSentence(english = suggestion.exampleEnglish, burmese = suggestion.exampleBurmese))
        } else {
            emptyList()
        }
        val slangList = if (suggestion.slangTerm.isNotBlank()) {
            listOf(
                SlangItem(
                    term = suggestion.slangTerm,
                    register = "",
                    context = suggestion.slangContext.ifBlank { "Everyday" },
                    burmeseNote = suggestion.burmeseWord,
                    exampleEnglish = suggestion.exampleEnglish,
                    exampleBurmese = suggestion.exampleBurmese
                )
            )
        } else {
            emptyList()
        }
        val created = DictionaryEntry(
            id = id,
            burmeseWord = suggestion.burmeseWord.ifBlank { suggestion.meaning.take(60) },
            romanization = suggestion.romanization,
            englishWord = suggestion.englishWord,
            partOfSpeech = suggestion.partOfSpeech.ifBlank { "Expression" },
            meaning = suggestion.meaning.ifBlank { suggestion.burmeseWord },
            usageNote = suggestion.usageNote,
            localSlang = slangList,
            exampleSentences = sentences,
            pronunciation = suggestion.pronunciation
        )
        _aiEntries.update { it + (id to created) }
        return created
    }

    private suspend fun pickLocalRandomEntry(extraExclude: Set<String>): DictionaryEntry? =
        withContext(Dispatchers.Default) {
            val excludedLower = geminiRepository.seenRandomWordsSnapshot() +
                extraExclude.map { it.trim().lowercase() }
            val extended = extendedWordsFlow.first()
            extended.randomEntry(excludeWordsLower = excludedLower)
                ?: uiState.value.allEntries
                    .filter { it.englishWord.lowercase() !in excludedLower }
                    .randomOrNull()
                ?: uiState.value.allEntries.randomOrNull()
        }

    fun requestBilingualFix(entry: DictionaryEntry, forceRefresh: Boolean = false) {
        wordFixJobs[entry.id]?.cancel()
        _wordFixStates.update { it + (entry.id to GeminiUiState.Loading) }
        wordFixJobs[entry.id] = viewModelScope.launch {
            val result = geminiRepository.fixEntryBilingual(entry = entry, forceRefresh = forceRefresh)
            _wordFixStates.update { current ->
                current + (
                    entry.id to when (result) {
                        is GeminiResult.Success -> GeminiUiState.Success(
                            data = result.data,
                            fromCache = result.fromCache,
                            modelId = result.modelId
                        )
                        is GeminiResult.Failure -> GeminiUiState.Error(result.error)
                    }
                )
            }
        }
    }

    fun applyAndSaveBilingualFix(entry: DictionaryEntry, fix: BilingualEntryFix) {
        val override = WordOverride(
            entryId = entry.id,
            englishWord = entry.englishWord,
            pronunciation = fix.pronunciation.trim().trim('/').ifBlank { entry.pronunciation },
            burmeseWord = fix.burmeseWord.ifBlank { entry.burmeseWord },
            meaning = fix.meaning.ifBlank { entry.meaning },
            usageNote = fix.usageNote,
            exampleSentences = fix.exampleSentences.map { ExampleSentence(english = it.english, burmese = it.burmese) }
        )
        wordOverrideStore.save(override)
        dismissBilingualFix(entry.id)
    }

    fun revertWordOverride(entryId: Int) {
        wordOverrideStore.remove(entryId)
    }

    fun dismissBilingualFix(entryId: Int) {
        wordFixJobs.remove(entryId)?.cancel()
        _wordFixStates.update { it - entryId }
    }

    fun explainWord(entry: DictionaryEntry, forceRefresh: Boolean = false) {
        wordExplainJobs[entry.id]?.cancel()
        _wordExplanationStates.update { it + (entry.id to GeminiUiState.Loading) }
        wordExplainJobs[entry.id] = viewModelScope.launch {
            val result = geminiRepository.explainWord(entry = entry, forceRefresh = forceRefresh)
            _wordExplanationStates.update { current ->
                current + (
                    entry.id to when (result) {
                        is GeminiResult.Success -> GeminiUiState.Success(
                            data = result.data,
                            fromCache = result.fromCache,
                            modelId = result.modelId
                        )
                        is GeminiResult.Failure -> GeminiUiState.Error(result.error)
                    }
                )
            }
        }
    }

    fun stopPronunciation() {
        audioManager.stop()
    }

    /** The app is no longer visible: gives the player and speech engine back to the phone. */
    fun onAppHidden() = audioManager.release()

    override fun onCleared() {
        super.onCleared()
        audioManager.close()
        connectivityObserver.release()
    }
}
