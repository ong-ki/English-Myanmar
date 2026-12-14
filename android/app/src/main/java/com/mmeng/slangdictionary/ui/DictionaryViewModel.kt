package com.mmeng.slangdictionary.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mmeng.slangdictionary.audio.AudioClipKind
import com.mmeng.slangdictionary.audio.AudioPlaybackState
import com.mmeng.slangdictionary.audio.AudioPronunciationManager
import com.mmeng.slangdictionary.audio.ConnectivityObserver
import com.mmeng.slangdictionary.data.repository.DictionaryRepositoryImpl
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.search.DictionarySearch
import com.mmeng.slangdictionary.domain.search.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DictionaryUiState(
    val query: String = "",
    /** Unicode form of [query] when it was typed in Zawgyi. */
    val convertedQuery: String? = null,
    val selectedPartOfSpeech: String = "All",
    val allEntries: List<DictionaryEntry> = emptyList(),
    val entries: List<DictionaryEntry> = emptyList(),
    val liveSuggestions: List<DictionaryEntry> = emptyList(),
    val similarSuggestions: List<DictionaryEntry> = emptyList(),
    val matchesInAllCount: Int = 0,
    val bookmarkedEntries: List<DictionaryEntry> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val selectedEntry: DictionaryEntry? = null,
    val savedEntryIds: Set<Int> = emptySet(),
    val isSlowSpeech: Boolean = false,
    val isOffline: Boolean = false,
    val audioState: AudioPlaybackState = AudioPlaybackState.Idle
)

class DictionaryViewModel(
    private val repository: DictionaryRepositoryImpl,
    private val audioManager: AudioPronunciationManager,
    private val connectivityObserver: ConnectivityObserver
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val partOfSpeechFlow = MutableStateFlow("All")
    private val selectedIdFlow = MutableStateFlow<Int?>(null)
    private val recentSearchesFlow = MutableStateFlow<List<String>>(emptyList())
    private val slowSpeechFlow = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            repository.initializeSeedIfNeeded()
        }
    }

    private val bookmarkedEntriesFlow = repository.observeBookmarkedEntries()

    /** Searching runs off the main thread so typing stays smooth as the dictionary grows. */
    private val searchFlow = combine(
        queryFlow,
        repository.observeAllEntries().map { DictionarySearch(it) }
    ) { query, dictionary -> dictionary.entries to dictionary.search(query) }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<DictionaryUiState> = combine(
        queryFlow,
        partOfSpeechFlow,
        searchFlow,
        bookmarkedEntriesFlow,
        selectedIdFlow,
        recentSearchesFlow,
        slowSpeechFlow,
        connectivityObserver.isOnline,
        audioManager.playbackState
    ) { values ->
        val query = values[0] as String
        val pos = values[1] as String
        @Suppress("UNCHECKED_CAST")
        val search = values[2] as Pair<List<DictionaryEntry>, SearchResult>
        val (allEntries, result) = search
        @Suppress("UNCHECKED_CAST")
        val bookmarked = values[3] as List<DictionaryEntry>
        val selectedId = values[4] as Int?
        @Suppress("UNCHECKED_CAST")
        val recentSearches = values[5] as List<String>
        val isSlow = values[6] as Boolean
        val isOnline = values[7] as Boolean
        val audioState = values[8] as AudioPlaybackState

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
            liveSuggestions = if (query.isBlank()) emptyList() else result.matches.take(5),
            similarSuggestions = result.similar,
            matchesInAllCount = if (pos != "All" && query.isNotBlank()) result.matches.size else 0,
            bookmarkedEntries = bookmarked,
            recentSearches = recentSearches,
            selectedEntry = allEntries.find { it.id == selectedId } ?: filtered.firstOrNull(),
            savedEntryIds = bookmarked.map { it.id }.toSet(),
            isSlowSpeech = isSlow,
            isOffline = !isOnline,
            audioState = audioState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DictionaryUiState()
    )

    fun onQueryChange(newQuery: String) {
        queryFlow.value = newQuery
    }

    fun submitCurrentQuery() {
        val trimmed = (uiState.value.convertedQuery ?: queryFlow.value).trim()
        if (trimmed.isNotEmpty()) {
            recordRecentSearch(trimmed)
        }
    }

    fun recordRecentSearch(term: String) {
        val cleaned = term.trim()
        if (cleaned.isEmpty()) return
        recentSearchesFlow.update { existing ->
            (listOf(cleaned) + existing.filterNot { it.equals(cleaned, ignoreCase = true) }).take(6)
        }
    }

    fun clearRecentSearches() {
        recentSearchesFlow.value = emptyList()
    }

    fun onPartOfSpeechSelected(partOfSpeech: String) {
        partOfSpeechFlow.value = partOfSpeech
    }

    fun clearFilters() {
        queryFlow.value = ""
        partOfSpeechFlow.value = "All"
    }

    fun onEntrySelected(entryId: Int) {
        selectedIdFlow.value = entryId
    }

    /**
     * Persists the bookmark/favorite toggle directly in Room DB.
     */
    fun toggleBookmark(entryId: Int) {
        val currentlySaved = entryId in uiState.value.savedEntryIds
        viewModelScope.launch {
            repository.setBookmarked(entryId = entryId, bookmarked = !currentlySaved)
        }
    }

    fun toggleSpeechRate() {
        slowSpeechFlow.update { !it }
    }

    fun playPronunciation(
        key: String,
        text: String,
        kind: AudioClipKind,
        audioUrl: String? = null
    ) {
        val rate = if (slowSpeechFlow.value) 0.75f else 1.0f
        audioManager.play(
            key = key,
            text = text,
            kind = kind,
            audioUrl = audioUrl,
            speechRate = rate
        )
    }

    fun stopPronunciation() {
        audioManager.stop()
    }

    override fun onCleared() {
        super.onCleared()
        audioManager.release()
        connectivityObserver.release()
    }
}
