package com.mmeng.slangdictionary.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.mmeng.slangdictionary.data.ai.GeminiModel
import com.mmeng.slangdictionary.data.ai.SharedPrefsGeminiSettingsStore
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.ui.components.BloomingCard
import com.mmeng.slangdictionary.ui.components.GlassButton
import com.mmeng.slangdictionary.ui.components.GlassChip
import com.mmeng.slangdictionary.ui.components.rememberBloomState
import com.mmeng.slangdictionary.ui.theme.ThemeMode
import kotlinx.coroutines.launch

/** The secondary controls that open from the radial menu. */
enum class HomeSheet(val title: String) {
    SAVED("Saved words"),
    FILTER("Filter by word type"),
    RECENT("Search history"),
    SETTINGS("Settings")
}

private val PARTS_OF_SPEECH = listOf("All", "Noun", "Verb", "Adjective", "Adverb", "Expression")

/**
 * The control a radial menu item opens, on a card that blooms out of that item's button at [origin]
 * (root coordinates) and shrinks back into it when closed.
 */
@Composable
fun HomeSheetContent(
    sheet: HomeSheet,
    origin: Offset,
    state: DictionaryUiState,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onToggleSpeechRate: () -> Unit,
    onEntryClick: (DictionaryEntry) -> Unit,
    onRecentSearchClick: (String) -> Unit,
    recentSearchEraser: ListEraser<String>,
    bookmarkEraser: ListEraser<Int>,
    missingWordEraser: ListEraser<String>,
    onBookmarkRemoved: (Int) -> Unit,
    onMissingWordRemoved: (String) -> Unit,
    onPartOfSpeechSelected: (String) -> Unit,
    geminiApiKey: String,
    geminiModelId: String,
    onOpenGeminiKeyDialog: () -> Unit,
    onClearGeminiApiKey: () -> Unit,
    onSelectGeminiModel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val bloom = rememberBloomState()
    val scope = rememberCoroutineScope()

    /** Shrinks the card back into its button first, then acts. Only the first call acts. */
    fun closeThen(action: () -> Unit) {
        scope.launch {
            if (bloom.close()) {
                onDismiss()
                action()
            }
        }
    }

    BloomingCard(
        state = bloom,
        origin = origin,
        title = sheet.title,
        onDismissRequest = { closeThen { } }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(sheet.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 2.dp))
            when (sheet) {
                HomeSheet.SAVED -> SavedWords(
                    bookmarks = state.bookmarkedEntries,
                    missingWords = state.missingWords,
                    bookmarkEraser = bookmarkEraser,
                    missingWordEraser = missingWordEraser,
                    onBookmarkClick = { closeThen { onEntryClick(it) } },
                    onBookmarkRemoved = onBookmarkRemoved,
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

                HomeSheet.SETTINGS -> Column(
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                    SettingLabel("Gemini AI (Optional)")
                    val maskedKey = SharedPrefsGeminiSettingsStore.maskKey(geminiApiKey)
                    Text(
                        text = if (maskedKey.isNotEmpty()) {
                            "API key saved locally ($maskedKey)"
                        } else {
                            "Not configured · Offline dictionary & audio always work"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ChipRow {
                        GlassButton(
                            text = if (maskedKey.isNotEmpty()) "Update API key" else "Set API key",
                            onClick = onOpenGeminiKeyDialog,
                            accented = maskedKey.isEmpty(),
                            icon = Icons.Default.Key
                        )
                        if (maskedKey.isNotEmpty()) {
                            GlassButton(
                                text = "Remove key",
                                onClick = onClearGeminiApiKey
                            )
                        }
                    }
                    SettingLabel("Gemini model (Free tier)")
                    val activeModel = GeminiModel.fromId(geminiModelId)
                    Text(
                        text = activeModel.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ChipRow {
                        GeminiModel.entries.forEach { model ->
                            GlassChip(
                                selected = activeModel == model,
                                onClick = { onSelectGeminiModel(model.id) },
                                text = model.label
                            )
                        }
                    }
                    SettingLabel("Licences")
                    Licences()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipRow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

/** The notices of the data the app ships, each opened from its chip. */
@Composable
private fun Licences() {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    ChipRow {
        LICENCES.forEach { licence ->
            GlassChip(
                selected = open == licence.work,
                onClick = { open = if (open == licence.work) null else licence.work },
                text = licence.work
            )
        }
    }
    LICENCES.firstOrNull { it.work == open }?.let { licence ->
        // The card itself does not scroll, so the long text does inside it.
        Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
            Text(licence.use, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
            Text(licence.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
