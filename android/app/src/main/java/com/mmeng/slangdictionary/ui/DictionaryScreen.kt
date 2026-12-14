package com.mmeng.slangdictionary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

@Composable
fun DictionaryApp(viewModel: DictionaryViewModel) {
    val state by viewModel.uiState.collectAsState()
    var activeDetailEntryId by rememberSaveable { mutableStateOf<Int?>(null) }

    val detail = activeDetailEntryId?.let { id ->
        state.allEntries.firstOrNull { it.id == id }
    }

    if (detail != null) {
        val closeDetail = {
            viewModel.stopPronunciation()
            activeDetailEntryId = null
        }
        BackHandler(onBack = closeDetail)

        WordDetailScreen(
            entry = detail,
            isSaved = detail.id in state.savedEntryIds,
            isSlowSpeech = state.isSlowSpeech,
            isOffline = state.isOffline,
            audioState = state.audioState,
            onBack = closeDetail,
            onToggleBookmark = { viewModel.toggleBookmark(detail.id) },
            onToggleSpeechRate = viewModel::toggleSpeechRate,
            onPlayAudio = { key, text, kind, url ->
                viewModel.playPronunciation(key, text, kind, url)
            }
        )
    } else {
        HomeSearchScreen(
            state = state,
            onQueryChange = viewModel::onQueryChange,
            onSearchSubmit = {
                viewModel.submitCurrentQuery()
                state.liveSuggestions.firstOrNull()?.let { match ->
                    viewModel.onEntrySelected(match.id)
                    activeDetailEntryId = match.id
                }
            },
            onSuggestionClick = { suggestion ->
                viewModel.recordRecentSearch(suggestion.burmeseWord)
                viewModel.onQueryChange("")
                viewModel.onPartOfSpeechSelected("All")
                viewModel.onEntrySelected(suggestion.id)
                activeDetailEntryId = suggestion.id
            },
            onRecentSearchClick = { term ->
                viewModel.onQueryChange(term)
            },
            onClearRecentSearches = viewModel::clearRecentSearches,
            onPartOfSpeechSelected = viewModel::onPartOfSpeechSelected,
            onClearFilters = viewModel::clearFilters,
            onEntryClick = { entry ->
                viewModel.onEntrySelected(entry.id)
                activeDetailEntryId = entry.id
            }
        )
    }
}
