package com.mmeng.slangdictionary.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mmeng.slangdictionary.audio.AudioClipKind
import com.mmeng.slangdictionary.audio.AudioPlaybackState
import com.mmeng.slangdictionary.audio.AudioPronunciationManager
import com.mmeng.slangdictionary.audio.ConnectivityObserver
import com.mmeng.slangdictionary.data.repository.DictionaryRepositoryImpl
import com.mmeng.slangdictionary.domain.SearchSimilarity
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DictionaryUiState(
    val query: String = "",
    val selectedPartOfSpeech: String = "All",
    val allEntries: List<DictionaryEntry> = emptyList(),
    val entries: List<DictionaryEntry> = emptyList(),
    val liveSuggestions: List<DictionaryEntry> = emptyList(),
    val similarSuggestions: List<DictionaryEntry> = emptyList(),
    val isFuzzySuggestion: Boolean = false,
    val matchesInAllCount: Int = 0,
    val bookmarkedEntries: List<DictionaryEntry> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val selectedEntry: DictionaryEntry? = null,
    val savedEntryIds: Set<Int> = emptySet(),
    val isSlowSpeech: Boolean = false,
    val isOffline: Boolean = false,
    val audioState: AudioPlaybackState = AudioPlaybackState.Idle
)

@OptIn(ExperimentalCoroutinesApi::class)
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

    private val allEntriesFlow = repository.observeAllEntries()
    private val bookmarkedEntriesFlow = repository.observeBookmarkedEntries()
    private val searchResultsFlow = queryFlow.flatMapLatest { q -> repository.searchEntries(q) }

    val uiState: StateFlow<DictionaryUiState> = combine(
        queryFlow,
        partOfSpeechFlow,
        allEntriesFlow,
        searchResultsFlow,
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
        val allEntries = values[2] as List<DictionaryEntry>
        @Suppress("UNCHECKED_CAST")
        val searchMatches = values[3] as List<DictionaryEntry>
        @Suppress("UNCHECKED_CAST")
        val bookmarked = values[4] as List<DictionaryEntry>
        val selectedId = values[5] as Int?
        @Suppress("UNCHECKED_CAST")
        val recentSearches = values[6] as List<String>
        val isSlow = values[7] as Boolean
        val isOnline = values[8] as Boolean
        val audioState = values[9] as AudioPlaybackState

        val filtered = if (pos == "All") {
            searchMatches
        } else {
            searchMatches.filter { it.partOfSpeech.equals(pos, ignoreCase = true) }
        }

        val matchesInAllCount = if (pos != "All" && query.isNotBlank()) {
            searchMatches.size
        } else {
            0
        }

        val similarResult = if (filtered.isEmpty() && query.isNotBlank()) {
            SearchSimilarity.findSimilarEntries(allEntries, query, limit = 4)
        } else {
            null
        }

        val suggestions = if (query.isBlank()) emptyList() else searchMatches.take(5)
        val savedIds = bookmarked.map { it.id }.toSet()
        val selected = allEntries.find { it.id == selectedId } ?: filtered.firstOrNull()

        DictionaryUiState(
            query = query,
            selectedPartOfSpeech = pos,
            allEntries = allEntries,
            entries = filtered,
            liveSuggestions = suggestions,
            similarSuggestions = similarResult?.entries.orEmpty(),
            isFuzzySuggestion = similarResult?.isFuzzyMatch ?: false,
            matchesInAllCount = matchesInAllCount,
            bookmarkedEntries = bookmarked,
            recentSearches = recentSearches,
            selectedEntry = selected,
            savedEntryIds = savedIds,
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
        val trimmed = queryFlow.value.trim()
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

    override fun onCleared() {
        super.onCleared()
        audioManager.release()
        connectivityObserver.release()
    }

    class Factory(
        private val repository: DictionaryRepositoryImpl,
        private val audioManager: AudioPronunciationManager,
        private val connectivityObserver: ConnectivityObserver
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DictionaryViewModel(repository, audioManager, connectivityObserver) as T
        }
    }
}
