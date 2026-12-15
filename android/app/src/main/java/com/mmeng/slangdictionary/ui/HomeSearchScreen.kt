package com.mmeng.slangdictionary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.mmeng.slangdictionary.domain.FeaturedWord
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.search.MatchLevel
import com.mmeng.slangdictionary.domain.search.MatchSource
import com.mmeng.slangdictionary.ui.components.GlassButton
import com.mmeng.slangdictionary.ui.components.GlassChip
import com.mmeng.slangdictionary.ui.components.GlassSearchBar
import com.mmeng.slangdictionary.ui.components.HairlineWidth
import com.mmeng.slangdictionary.ui.components.Pill
import com.mmeng.slangdictionary.ui.components.RadialMenu
import com.mmeng.slangdictionary.ui.components.RadialMenuItem
import com.mmeng.slangdictionary.ui.components.SearchBarHeight
import com.mmeng.slangdictionary.ui.components.ambientBackground
import com.mmeng.slangdictionary.ui.components.fadingEdges
import com.mmeng.slangdictionary.ui.components.glassBackdrop
import com.mmeng.slangdictionary.ui.components.glassCard
import com.mmeng.slangdictionary.ui.components.glassCardButton
import com.mmeng.slangdictionary.ui.components.hairline
import com.mmeng.slangdictionary.ui.components.rememberGlassBackdrop
import com.mmeng.slangdictionary.ui.theme.BurmeseBodyStyle
import com.mmeng.slangdictionary.ui.theme.BurmeseTitleStyle
import com.mmeng.slangdictionary.ui.theme.ThemeMode
import com.mmeng.slangdictionary.ui.theme.accentText
import com.mmeng.slangdictionary.ui.theme.isDark
import kotlinx.coroutines.delay

private val TopGap = 10.dp
private const val TYPING_PAUSE_MS = 500L

private const val GLOW_IDLE = 0.27f
private const val GLOW_RESULTS = 0.06f

/** How far down the idle search bar sits: in the upper middle, with room for the featured words. */
private const val IDLE_BAR_POSITION = 0.26f

/** Keeps the featured words clear of the glow around the search bar. */
private val FeaturedGap = 24.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeSearchScreen(
    state: DictionaryUiState,
    query: String,
    listState: LazyListState,
    featuredWords: List<FeaturedWord>,
    featuredIndex: Int,
    onFeaturedIndexChange: (Int) -> Unit,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onToggleSpeechRate: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSuggestionClick: (DictionaryEntry) -> Unit,
    onResultClick: (DictionaryEntry) -> Unit,
    onRecentSearchClick: (String) -> Unit,
    recentSearchEraser: ListEraser<String>,
    bookmarkEraser: ListEraser<Int>,
    missingWordEraser: ListEraser<String>,
    onPartOfSpeechSelected: (String) -> Unit,
    onMissingWordSaved: (word: String, saved: Boolean) -> Unit,
    onEntryClick: (DictionaryEntry) -> Unit
) {
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var openSheet by rememberSaveable { mutableStateOf<HomeSheet?>(null) }
    // Where the open card grows from: the tapped menu button. Not saved, so after the screen is recreated
    // an open card simply grows from its own center.
    var sheetOrigin by remember { mutableStateOf(Offset.Unspecified) }
    val backdrop = rememberGlassBackdrop()
    val focusManager = LocalFocusManager.current
    val isTyping = WindowInsets.isImeVisible
    // While typing, matches for the unfinished word come first; the missing word card waits until the
    // keyboard closes, or for a pause when there is nothing else to show.
    var hasPaused by remember(query) { mutableStateOf(false) }
    LaunchedEffect(query) {
        delay(TYPING_PAUSE_MS)
        hasPaused = true
    }
    val showMissing = query.isNotBlank() && state.resultsQuery == query && state.allEntries.isNotEmpty() &&
        state.matchLevel < MatchLevel.FOUND && (!isTyping || (hasPaused && state.entries.isEmpty()))
    val colors = MaterialTheme.colorScheme
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // With nothing searched or filtered, Home is only the search bar and the featured words.
    val isIdle = query.isBlank() && state.selectedPartOfSpeech == "All"
    // 0 = idle, with the bar near the middle; 1 = results, with the bar at the top.
    val resultsProgress by animateFloatAsState(
        targetValue = if (isIdle) 0f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = 0.001f),
        label = "results"
    )
    BackHandler(enabled = !isIdle) {
        focusManager.clearFocus()
        onQueryChange("")
        onPartOfSpeechSelected("All")
    }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(
            // An open card keeps screen readers to itself, as the sheet's own window used to.
            Modifier.fillMaxSize().then(if (openSheet != null) Modifier.clearAndSetSemantics { } else Modifier)
        ) {
            val barTop = statusBar + TopGap
            val idleBarTop = maxOf(barTop, maxHeight * IDLE_BAR_POSITION)

            // Everything the glass floats above.
            Box(
                Modifier
                    .fillMaxSize()
                    .glassBackdrop(backdrop)
                    .ambientBackground {
                        // The glow stays behind the search bar as it moves.
                        GLOW_IDLE + (GLOW_RESULTS - GLOW_IDLE) * resultsProgress
                    }
            ) {
                if (!isIdle) LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .graphicsLayer { alpha = resultsProgress }
                        .fadingEdges(top = barTop + SearchBarHeight, bottom = navigationBar + 24.dp),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = barTop + SearchBarHeight + 14.dp,
                        bottom = navigationBar + 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.selectedPartOfSpeech != "All") {
                        item(key = "filter") {
                            ActiveFilterChip(state, onClear = { onPartOfSpeechSelected("All") })
                        }
                    }
                    state.convertedQuery?.let { converted ->
                        item(key = "zawgyi") {
                            Text(
                                text = "Zawgyi detected · Searching for $converted",
                                style = BurmeseBodyStyle,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                    if (showMissing) {
                        item(key = "missing") {
                            MissingWordCard(
                                word = state.searchedWord,
                                isSaved = state.isSearchedWordSaved,
                                // Words already at the top of the results are not listed twice.
                                similar = state.similarSuggestions - state.entries.take(5).toSet(),
                                hasRelated = state.entries.isNotEmpty(),
                                onSavedChange = { onMissingWordSaved(state.searchedWord, it) },
                                onWordClick = onSuggestionClick
                            )
                        }
                        if (state.entries.isNotEmpty()) {
                            item(key = "related") {
                                Text(
                                    text = "Related words",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                                )
                            }
                        }
                    } else if (isTyping && query.isNotBlank() && state.liveSuggestions.isNotEmpty()) {
                        item(key = "suggestions") { LiveSuggestions(state, onSuggestionClick) }
                    }
                    if (state.entries.isEmpty() && state.matchesInAllCount > 0) {
                        item(key = "filtered-out") {
                            FilteredOutCard(state, onShowAll = { onPartOfSpeechSelected("All") })
                        }
                    }
                    // Until the first search answers, the entries are still the whole dictionary.
                    val results = if (query.isNotBlank() && state.resultsQuery.isBlank()) emptyList() else state.entries
                    items(results, key = { it.id }, contentType = { "result" }) { entry ->
                        ResultCard(
                            entry = entry,
                            source = state.matchSources[entry.id],
                            isSaved = entry.id in state.savedEntryIds,
                            onClick = { onResultClick(entry) }
                        )
                    }
                    // "pass" finds "Pass away", which may not be the word that was wanted.
                    if (query.isNotBlank() && state.matchLevel == MatchLevel.FOUND) {
                        item(key = "save-anyway") {
                            TextButton(
                                onClick = { onMissingWordSaved(state.searchedWord, !state.isSearchedWordSaved) },
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.accentText)
                            ) {
                                Text(
                                    if (state.isSearchedWordSaved) "Saved as missing · Undo"
                                    else "Not what you wanted? Save \"${state.searchedWord}\" as missing"
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isIdle && featuredWords.isNotEmpty(),
                enter = fadeIn(tween(260)),
                exit = fadeOut(tween(90))
            ) {
                if (featuredWords.isNotEmpty()) {
                    FeaturedWords(
                        words = featuredWords,
                        index = featuredIndex,
                        onIndexChange = onFeaturedIndexChange,
                        isCycling = isIdle && !menuExpanded && openSheet == null,
                        onClick = { onEntryClick(it.entry) },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = idleBarTop + SearchBarHeight + FeaturedGap)
                    )
                }
            }

            GlassSearchBar(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = {
                    focusManager.clearFocus()
                    onSearchSubmit()
                },
                backdrop = backdrop,
                modifier = Modifier
                    .offset { IntOffset(0, lerp(idleBarTop, barTop, resultsProgress).roundToPx()) }
                    .padding(horizontal = 14.dp),
                // Results scroll right up to the bar, so there the glow stays close to it.
                bloom = { (1f - resultsProgress).coerceIn(0f, 1f) }
            )

            if (!isTyping) {
                fun open(sheet: HomeSheet): (Offset) -> Unit = { origin ->
                    menuExpanded = false
                    focusManager.clearFocus()
                    sheetOrigin = origin
                    openSheet = sheet
                }
                RadialMenu(
                    items = listOf(
                        RadialMenuItem("Saved", Icons.Default.Bookmark, onClick = open(HomeSheet.SAVED)),
                        RadialMenuItem(
                            label = "Filter",
                            icon = Icons.Default.FilterList,
                            isActive = state.selectedPartOfSpeech != "All",
                            onClick = open(HomeSheet.FILTER)
                        ),
                        RadialMenuItem("Recent", Icons.Default.History, onClick = open(HomeSheet.RECENT)),
                        RadialMenuItem("Settings", Icons.Default.Settings, onClick = open(HomeSheet.SETTINGS))
                    ),
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it },
                    backdrop = backdrop
                )
            }
        }

        openSheet?.let { sheet ->
            HomeSheetContent(
                sheet = sheet,
                origin = sheetOrigin,
                state = state,
                themeMode = themeMode,
                onThemeModeChange = onThemeModeChange,
                onToggleSpeechRate = onToggleSpeechRate,
                onEntryClick = onEntryClick,
                onRecentSearchClick = onRecentSearchClick,
                recentSearchEraser = recentSearchEraser,
                bookmarkEraser = bookmarkEraser,
                missingWordEraser = missingWordEraser,
                onMissingWordRemoved = { onMissingWordSaved(it, false) },
                onPartOfSpeechSelected = onPartOfSpeechSelected,
                onDismiss = { openSheet = null }
            )
        }
    }
}

@Composable
private fun ActiveFilterChip(state: DictionaryUiState, onClear: () -> Unit) {
    GlassChip(
        text = "${state.selectedPartOfSpeech} · ${state.entries.size}",
        selected = true,
        onClick = onClear
    ) {
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Remove filter",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(end = 8.dp).size(16.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveSuggestions(state: DictionaryUiState, onSuggestionClick: (DictionaryEntry) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().glassCard()) {
        state.liveSuggestions.forEachIndexed { index, suggestion ->
            if (index > 0) {
                HorizontalDivider(Modifier.padding(horizontal = 14.dp), HairlineWidth, hairline(colors.isDark))
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { onSuggestionClick(suggestion) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                // The Burmese moves to a second line when the English is long.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = suggestion.englishWord,
                        style = BurmeseBodyStyle,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        modifier = Modifier.alignByBaseline()
                    )
                    Text(
                        text = suggestion.burmeseWord,
                        style = BurmeseBodyStyle,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.alignByBaseline()
                    )
                }
                state.matchSources[suggestion.id]?.let { MatchReason(it) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCard(entry: DictionaryEntry, source: MatchSource?, isSaved: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassCardButton(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = entry.englishWord, style = BurmeseTitleStyle, color = colors.onSurface)
            Text(
                text = "${entry.burmeseWord} · ${entry.partOfSpeech}",
                style = BurmeseBodyStyle,
                color = colors.onSurfaceVariant
            )
            if (entry.localSlang.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    entry.localSlang.forEach { Pill(it.term) }
                }
            }
            source?.let { MatchReason(it, Modifier.padding(top = 4.dp)) }
        }
        if (isSaved) {
            Icon(
                imageVector = Icons.Default.Bookmark,
                contentDescription = "Bookmarked",
                tint = colors.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** For example: Matches in usage: "…a **flexible** plan…" */
@Composable
private fun MatchReason(source: MatchSource, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val snippet = remember(source) { source.snippet() }
    val text = buildAnnotatedString {
        append("Matches in ${source.field}: \"")
        val start = length
        append(snippet.text)
        append("\"")
        snippet.highlight?.let { range ->
            addStyle(
                SpanStyle(
                    color = colors.onSecondaryContainer,
                    background = colors.secondaryContainer,
                    fontWeight = FontWeight.Bold
                ),
                start + range.first,
                start + range.last + 1
            )
        }
    }
    Text(
        text = text,
        style = BurmeseBodyStyle.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize),
        color = colors.onSurfaceVariant,
        modifier = modifier
    )
}

/** The word type filter is hiding every result. */
@Composable
private fun FilteredOutCard(state: DictionaryUiState, onShowAll: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().glassCard().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "The ${state.selectedPartOfSpeech} filter is hiding ${state.matchesInAllCount} result(s).",
            style = MaterialTheme.typography.bodyMedium
        )
        GlassButton(text = "Show all word types", onClick = onShowAll, accented = true)
    }
}

/** A compact tappable word, used in lists outside the main results. */
@Composable
internal fun WordRow(entry: DictionaryEntry, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .glassCardButton(RoundedCornerShape(12.dp), onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = entry.englishWord,
            style = BurmeseBodyStyle,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = entry.burmeseWord,
            style = BurmeseBodyStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
