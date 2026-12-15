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
import com.mmeng.slangdictionary.data.local.MissingWordsStore
import com.mmeng.slangdictionary.data.local.RecentSearchDao
import com.mmeng.slangdictionary.data.repository.DictionaryRepositoryImpl
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.search.DictionarySearch
import com.mmeng.slangdictionary.domain.search.ExtendedWords
import com.mmeng.slangdictionary.domain.search.MatchLevel
import com.mmeng.slangdictionary.domain.search.MatchSource
import com.mmeng.slangdictionary.domain.search.RecentSearchRecorder
import com.mmeng.slangdictionary.domain.search.RelatedGroup
import com.mmeng.slangdictionary.domain.search.RelatedWords
import com.mmeng.slangdictionary.domain.search.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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

class DictionaryViewModel(
    private val repository: DictionaryRepositoryImpl,
    private val audioManager: AudioPronunciationManager,
    private val connectivityObserver: ConnectivityObserver,
    private val missingWordsStore: MissingWordsStore,
    private val recentSearchDao: RecentSearchDao
) : ViewModel() {

    /** Read directly by the text field: a round trip through [uiState] could drop fast keystrokes. */
    var searchText by mutableStateOf("")
        private set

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
    }

    fun onQueryChange(newQuery: String) {
        searchText = newQuery
        queryFlow.value = newQuery
        if (newQuery.isBlank()) recentSearchRecorder.reset()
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

    /**
     * Persists the bookmark/favorite toggle directly in Room DB.
     */
    fun toggleBookmark(entryId: Int) {
        val entry = uiState.value.findEntry(entryId) ?: return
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
