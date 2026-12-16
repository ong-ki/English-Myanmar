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
import com.mmeng.slangdictionary.audio.AudioClipKind
import com.mmeng.slangdictionary.data.ai.GeminiUiState
import com.mmeng.slangdictionary.data.local.applyOverride
import com.mmeng.slangdictionary.domain.FeaturedWord
import com.mmeng.slangdictionary.domain.search.MatchLevel
import com.mmeng.slangdictionary.domain.search.RelatedGroup
import com.mmeng.slangdictionary.ui.theme.ThemeSettings
import kotlin.random.Random

@Composable
fun DictionaryApp(viewModel: DictionaryViewModel, themeSettings: ThemeSettings) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val geminiApiKey by viewModel.geminiApiKey.collectAsStateWithLifecycle()
    val geminiModelId by viewModel.geminiModelId.collectAsStateWithLifecycle()
    val geminiSearchState by viewModel.geminiSearchState.collectAsStateWithLifecycle()
    val wordExplanationStates by viewModel.wordExplanationStates.collectAsStateWithLifecycle()
    val wordOverrides by viewModel.wordOverrides.collectAsStateWithLifecycle()
    val wordFixStates by viewModel.wordFixStates.collectAsStateWithLifecycle()
    val aiEntries by viewModel.aiEntries.collectAsStateWithLifecycle()
    val isPickingRandomWord by viewModel.isPickingRandomWord.collectAsStateWithLifecycle()
    val searchHints by viewModel.searchHints.collectAsStateWithLifecycle()
    val geminiFeaturedWords by viewModel.geminiFeaturedWords.collectAsStateWithLifecycle()
    var activeDetailEntryId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showGeminiKeyDialog by rememberSaveable { mutableStateOf(false) }
    var pendingAfterKeySave by remember { mutableStateOf<(() -> Unit)?>(null) }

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
    val localFeaturedWords = remember(state.allEntries, featuredSeed) {
        val shuffled = FeaturedWord.shuffled(state.allEntries, featuredSeed)
        val seen = viewModel.seenShowcaseWords()
        if (seen.isEmpty()) {
            shuffled
        } else {
            val (unseen, previouslySeen) = shuffled.partition { it.entry.englishWord.trim().lowercase() !in seen }
            unseen + previouslySeen
        }
    }
    val featuredWords = remember(geminiFeaturedWords, localFeaturedWords) {
        FeaturedWord.mergeShowcase(primary = geminiFeaturedWords, fallback = localFeaturedWords)
    }
    LaunchedEffect(featuredWords, featuredIndex) {
        if (featuredWords.isNotEmpty()) {
            viewModel.recordDisplayedFeaturedWord(featuredWords[featuredIndex.mod(featuredWords.size)])
        }
    }

    val detail = remember(activeDetailEntryId, state.allEntries, state.extendedWords, state.bookmarkedEntries, aiEntries, wordOverrides) {
        activeDetailEntryId?.let { id ->
            (state.findEntry(id) ?: aiEntries[id])?.applyOverride(wordOverrides[id])
        }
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

        LaunchedEffect(detail.id, geminiModelId) {
            viewModel.syncCachedWordExplanation(detail)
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
                },
                explanationState = wordExplanationStates[detail.id] ?: GeminiUiState.Idle,
                onExplainEverything = { forceRefresh ->
                    if (geminiApiKey.isBlank() && wordExplanationStates[detail.id] !is GeminiUiState.Success) {
                        pendingAfterKeySave = { viewModel.explainWord(detail, forceRefresh = forceRefresh) }
                        showGeminiKeyDialog = true
                    } else {
                        viewModel.explainWord(detail, forceRefresh = forceRefresh)
                    }
                },
                onOpenGeminiKeyDialog = {
                    pendingAfterKeySave = { viewModel.explainWord(detail, forceRefresh = false) }
                    showGeminiKeyDialog = true
                },
                isPickingRandomWord = isPickingRandomWord,
                onRandomWordClick = {
                    viewModel.stopPronunciation()
                    viewModel.openRandomWord(currentWord = detail.englishWord) { picked ->
                        activeDetailEntryId = picked.id
                    }
                },
                hasOverride = detail.id in wordOverrides,
                fixState = wordFixStates[detail.id] ?: GeminiUiState.Idle,
                onFixWithAi = { forceRefresh ->
                    if (geminiApiKey.isBlank()) {
                        pendingAfterKeySave = { viewModel.requestBilingualFix(detail, forceRefresh = forceRefresh) }
                        showGeminiKeyDialog = true
                    } else {
                        viewModel.requestBilingualFix(detail, forceRefresh = forceRefresh)
                    }
                },
                onApplyBilingualFix = { fix ->
                    viewModel.applyAndSaveBilingualFix(detail, fix)
                },
                onDismissBilingualFix = { viewModel.dismissBilingualFix(detail.id) },
                onRevertOverride = { viewModel.revertWordOverride(detail.id) }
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
                val trimmed = viewModel.searchText.trim()
                if (trimmed.isNotEmpty() && geminiApiKey.isNotBlank() && !state.isOffline) {
                    viewModel.submitCurrentQuery()
                    viewModel.askGeminiInSearch(
                        query = viewModel.searchText,
                        convertedQuery = state.convertedQuery,
                        forceRefresh = false
                    )
                } else {
                    // Offline or no Gemini key: open exact local match if found, else stay on search screen.
                    val isFound = state.matchLevel >= MatchLevel.FOUND && state.resultsQuery == viewModel.searchText
                    val match = state.liveSuggestions.firstOrNull()?.takeIf { isFound }
                    if (match != null) {
                        viewModel.onResultOpened(match)
                        activeDetailEntryId = match.id
                    } else {
                        viewModel.submitCurrentQuery()
                    }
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
            onBookmarkRemoved = viewModel::toggleBookmark,
            onMissingWordSaved = viewModel::setMissingWordSaved,
            onPartOfSpeechSelected = viewModel::onPartOfSpeechSelected,
            onEntryClick = { entry -> activeDetailEntryId = entry.id },
            geminiApiKey = geminiApiKey,
            geminiModelId = geminiModelId,
            geminiSearchState = geminiSearchState,
            onAskGemini = { q, converted, forceRefresh ->
                if (geminiApiKey.isBlank()) {
                    pendingAfterKeySave = { viewModel.askGeminiInSearch(q, converted, forceRefresh) }
                    showGeminiKeyDialog = true
                } else {
                    viewModel.askGeminiInSearch(q, converted, forceRefresh)
                }
            },
            onDismissGeminiSearch = {
                viewModel.stopPronunciation()
                viewModel.dismissGeminiSearch()
            },
            onOpenGeminiKeyDialog = {
                pendingAfterKeySave = null
                showGeminiKeyDialog = true
            },
            onClearGeminiApiKey = viewModel::clearGeminiApiKey,
            onSelectGeminiModel = viewModel::selectGeminiModel,
            onPlayGeminiSentence = { key, text ->
                viewModel.playPronunciation(key, text, AudioClipKind.SENTENCE, null, null)
            },
            onSaveGeminiSearchOffline = { answer, fallbackQuery ->
                viewModel.saveGeminiSearchToOffline(answer, fallbackQuery)
            },
            searchHints = searchHints
        )
    }

    if (showGeminiKeyDialog) {
        GeminiApiKeyDialog(
            currentKey = geminiApiKey,
            onSave = { newKey ->
                viewModel.saveGeminiApiKey(newKey)
                showGeminiKeyDialog = false
                val pending = pendingAfterKeySave
                pendingAfterKeySave = null
                pending?.invoke()
            },
            onClear = {
                viewModel.clearGeminiApiKey()
                pendingAfterKeySave = null
                showGeminiKeyDialog = false
            },
            onDismiss = {
                pendingAfterKeySave = null
                showGeminiKeyDialog = false
            }
        )
    }
}
