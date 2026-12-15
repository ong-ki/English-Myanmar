package com.mmeng.slangdictionary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmeng.slangdictionary.domain.FeaturedWord
import com.mmeng.slangdictionary.domain.search.MatchLevel
import com.mmeng.slangdictionary.domain.search.RelatedGroup
import com.mmeng.slangdictionary.ui.theme.ThemeSettings
import kotlin.random.Random

@Composable
fun DictionaryApp(viewModel: DictionaryViewModel, themeSettings: ThemeSettings) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeDetailEntryId by rememberSaveable { mutableStateOf<Int?>(null) }

    // Kept here so that coming back from a word returns to the same place in the list.
    val listState = rememberLazyListState()
    val shownResults = "${state.selectedPartOfSpeech}|${state.resultsQuery}"
    var scrolledFor by rememberSaveable { mutableStateOf(shownResults) }
    LaunchedEffect(shownResults) {
        if (scrolledFor != shownResults) {
            scrolledFor = shownResults
            listState.scrollToItem(0)
        }
    }

    // Also kept here, so that the words go on from the one that was opened.
    val featuredSeed = rememberSaveable { Random.nextInt() }
    var featuredIndex by rememberSaveable { mutableIntStateOf(0) }
    val featuredWords = remember(state.allEntries, featuredSeed) { FeaturedWord.shuffled(state.allEntries, featuredSeed) }

    val detail = remember(activeDetailEntryId, state.allEntries, state.extendedWords, state.bookmarkedEntries) {
        activeDetailEntryId?.let(state::findEntry)
    }

    if (detail != null) {
        val closeDetail = {
            viewModel.stopPronunciation()
            activeDetailEntryId = null
            // Back always leads to the plain Home screen, also from a search result.
            viewModel.onQueryChange("")
            viewModel.onPartOfSpeechSelected("All")
        }
        BackHandler(onBack = closeDetail)

        val related by produceState(emptyList<RelatedGroup>(), detail.id) {
            value = emptyList()
            value = viewModel.relatedWords(detail)
        }

        // Keyed by the word, so opening a related word starts at its top instead of the old scroll position.
        key(detail.id) {
            WordDetailScreen(
                entry = detail,
                isSaved = detail.id in state.savedEntryIds,
                isSlowSpeech = state.isSlowSpeech,
                isOffline = state.isOffline,
                audioState = state.audioState,
                related = related,
                onRelatedClick = { entry ->
                    viewModel.stopPronunciation()
                    activeDetailEntryId = entry.id
                },
                onToggleBookmark = { viewModel.toggleBookmark(detail.id) },
                onToggleSpeechRate = viewModel::toggleSpeechRate,
                onPlayAudio = { key, text, kind, asset, url ->
                    viewModel.playPronunciation(key, text, kind, asset, url)
                }
            )
        }
    } else {
        HomeSearchScreen(
            state = state,
            query = viewModel.searchText,
            listState = listState,
            featuredWords = featuredWords,
            featuredIndex = featuredIndex,
            onFeaturedIndexChange = { featuredIndex = it },
            themeMode = themeSettings.mode,
            onThemeModeChange = themeSettings::select,
            onToggleSpeechRate = viewModel::toggleSpeechRate,
            onQueryChange = viewModel::onQueryChange,
            onSearchSubmit = {
                // A word that was not found stays on the search screen, where it can be saved.
                val isFound = state.matchLevel >= MatchLevel.FOUND && state.resultsQuery == viewModel.searchText
                val match = state.liveSuggestions.firstOrNull()?.takeIf { isFound }
                if (match != null) {
                    viewModel.onResultOpened(match)
                    activeDetailEntryId = match.id
                } else {
                    viewModel.submitCurrentQuery()
                }
            },
            onSuggestionClick = { suggestion ->
                viewModel.onResultOpened(suggestion)
                viewModel.onQueryChange("")
                viewModel.onPartOfSpeechSelected("All")
                activeDetailEntryId = suggestion.id
            },
            onResultClick = { entry ->
                viewModel.onResultOpened(entry)
                activeDetailEntryId = entry.id
            },
            onRecentSearchClick = viewModel::repeatSearch,
            recentSearchEraser = viewModel.recentSearchEraser,
            bookmarkEraser = viewModel.bookmarkEraser,
            missingWordEraser = viewModel.missingWordEraser,
            onMissingWordSaved = viewModel::setMissingWordSaved,
            onPartOfSpeechSelected = viewModel::onPartOfSpeechSelected,
            onEntryClick = { entry -> activeDetailEntryId = entry.id }
        )
    }
}
