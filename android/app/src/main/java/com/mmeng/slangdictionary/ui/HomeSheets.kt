package com.mmeng.slangdictionary.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.ui.components.GlassChip
import com.mmeng.slangdictionary.ui.components.ambientSheetBackground
import com.mmeng.slangdictionary.ui.components.innerHighlight
import com.mmeng.slangdictionary.ui.theme.ThemeMode
import com.mmeng.slangdictionary.ui.theme.isDark
import kotlinx.coroutines.launch

/** The secondary controls that open from the radial menu. */
enum class HomeSheet(val title: String) {
    SAVED("Saved words"),
    FILTER("Filter by word type"),
    RECENT("Search history"),
    SETTINGS("Settings")
}

private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

private val PARTS_OF_SPEECH = listOf("All", "Noun", "Verb", "Adjective", "Adverb", "Expression")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeSheetContent(
    sheet: HomeSheet,
    state: DictionaryUiState,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onToggleSpeechRate: () -> Unit,
    onEntryClick: (DictionaryEntry) -> Unit,
    onRecentSearchClick: (String) -> Unit,
    recentSearchEraser: ListEraser<String>,
    bookmarkEraser: ListEraser<Int>,
    missingWordEraser: ListEraser<String>,
    onMissingWordRemoved: (String) -> Unit,
    onPartOfSpeechSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    /** Slides the sheet away first, then acts. */
    fun closeThen(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            action()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        // The content draws its own handle and reaches under the navigation bar, so that the glass
        // covers the whole sheet.
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = null
    ) {
        MatchNavigationIconsToTheme()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .ambientSheetBackground()
                .sheetRim()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SheetHandle(onDismiss = { closeThen { } })
            Text(sheet.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 8.dp))
            when (sheet) {
                HomeSheet.SAVED -> SavedWords(
                    bookmarks = state.bookmarkedEntries,
                    missingWords = state.missingWords,
                    bookmarkEraser = bookmarkEraser,
                    missingWordEraser = missingWordEraser,
                    onBookmarkClick = { closeThen { onEntryClick(it) } },
                    onMissingWordClick = { closeThen { onRecentSearchClick(it) } },
                    onMissingWordRemoved = onMissingWordRemoved
                )

                HomeSheet.FILTER -> ChipRow {
                    PARTS_OF_SPEECH.forEach { part ->
                        GlassChip(
                            selected = state.selectedPartOfSpeech == part,
                            onClick = { closeThen { onPartOfSpeechSelected(part) } },
                            text = part
                        )
                    }
                }

                HomeSheet.RECENT -> RecentSearches(
                    terms = state.recentSearches,
                    eraser = recentSearchEraser,
                    onTermClick = { closeThen { onRecentSearchClick(it) } }
                )

                HomeSheet.SETTINGS -> {
                    SettingLabel("Theme")
                    ChipRow {
                        ThemeMode.entries.forEach { mode ->
                            GlassChip(
                                selected = themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                text = mode.label
                            )
                        }
                    }
                    SettingLabel("Audio speed")
                    ChipRow {
                        GlassChip(
                            selected = !state.isSlowSpeech,
                            onClick = { if (state.isSlowSpeech) onToggleSpeechRate() },
                            text = "Normal"
                        )
                        GlassChip(
                            selected = state.isSlowSpeech,
                            onClick = { if (!state.isSlowSpeech) onToggleSpeechRate() },
                            text = "Slow (0.75x)"
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipRow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** A sheet has its own window, which follows the phone's dark mode rather than the app's theme. */
@Composable
private fun MatchNavigationIconsToTheme() {
    val view = LocalView.current
    val isDark = MaterialTheme.colorScheme.isDark
    LaunchedEffect(view, isDark) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDark
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Otherwise the system paints a solid strip over the glass behind the navigation buttons.
            window.isNavigationBarContrastEnforced = false
        }
    }
}

/** The same lit rim as the other glass, following the sheet's rounded top corners. */
@Composable
private fun Modifier.sheetRim(): Modifier {
    val isDark = MaterialTheme.colorScheme.isDark
    return drawWithCache {
        val line = 1.dp.toPx()
        // Taller than the sheet, so the sides and bottom of the outline stay out of sight.
        val outline = SheetShape.createOutline(Size(size.width - line, size.height + line), layoutDirection, this)
        val light = Brush.verticalGradient(
            0f to if (isDark) Color(0xFF4A4A4A) else Color(0xFFD9D9D9),
            1f to Color.Transparent,
            endY = 72.dp.toPx()
        )
        val sheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (isDark) 0.05f else 0.5f),
            1f to Color.Transparent,
            endY = 96.dp.toPx()
        )
        onDrawBehind {
            drawRect(sheen)
            translate(line / 2, line / 2) { drawOutline(outline, light, style = Stroke(line)) }
        }
    }.innerHighlight(SheetShape, isDark)
}

/** Screen readers use the handle to close the sheet; everyone else can drag anywhere. */
@Composable
private fun SheetHandle(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .semantics {
                contentDescription = "Drag handle"
                dismiss { onDismiss(); true }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(width = 36.dp, height = 4.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), CircleShape)
        )
    }
}

@Composable
private fun SettingLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun EmptyNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
