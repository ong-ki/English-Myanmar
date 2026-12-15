package com.mmeng.slangdictionary.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mmeng.slangdictionary.audio.AudioClipKind
import com.mmeng.slangdictionary.audio.AudioPlaybackState
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.search.ExtendedWords
import com.mmeng.slangdictionary.domain.search.RelatedGroup
import com.mmeng.slangdictionary.ui.components.AudioButton
import com.mmeng.slangdictionary.ui.components.AudioGlyph
import com.mmeng.slangdictionary.ui.components.GlassBackdrop
import com.mmeng.slangdictionary.ui.components.GlassChip
import com.mmeng.slangdictionary.ui.components.GlassButton
import com.mmeng.slangdictionary.ui.components.GlassIconButton
import com.mmeng.slangdictionary.ui.components.Pill
import com.mmeng.slangdictionary.ui.components.ambientBackground
import com.mmeng.slangdictionary.ui.components.fadingEdges
import com.mmeng.slangdictionary.ui.components.glassBackdrop
import com.mmeng.slangdictionary.ui.components.glassCard
import com.mmeng.slangdictionary.ui.components.isPlaying
import com.mmeng.slangdictionary.ui.components.liquidGlass
import com.mmeng.slangdictionary.ui.components.rememberGlassBackdrop
import com.mmeng.slangdictionary.ui.components.sinkOnPress
import com.mmeng.slangdictionary.ui.theme.BurmeseBodyStyle
import com.mmeng.slangdictionary.ui.theme.BurmeseDisplayStyle
import com.mmeng.slangdictionary.ui.theme.accentText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WordDetailScreen(
    entry: DictionaryEntry,
    isSaved: Boolean,
    isSlowSpeech: Boolean,
    isOffline: Boolean,
    audioState: AudioPlaybackState,
    related: List<RelatedGroup> = emptyList(),
    onRelatedClick: (DictionaryEntry) -> Unit = {},
    onToggleBookmark: () -> Unit,
    onToggleSpeechRate: () -> Unit,
    onPlayAudio: (key: String, text: String, kind: AudioClipKind, audioAsset: String?, audioUrl: String?) -> Unit
) {
    val headwordKey = "headword-${entry.id}"
    val isExtended = entry.id >= ExtendedWords.FIRST_ID
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var copiedKey by remember { mutableStateOf<String?>(null) }

    fun copyToClipboard(key: String, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        copiedKey = key
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar("Copied $label")
        }
        coroutineScope.launch {
            delay(1_800)
            if (copiedKey == key) copiedKey = null
        }
    }

    val colors = MaterialTheme.colorScheme
    val backdrop = rememberGlassBackdrop()
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .glassBackdrop(backdrop)
                .ambientBackground { 0.12f }
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .fadingEdges(top = statusBar + 20.dp, bottom = navigationBar + 24.dp),
                contentPadding = PaddingValues(
                    start = 14.dp, end = 14.dp, top = statusBar + 20.dp, bottom = navigationBar + 36.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Header(
                        entry = entry,
                        audioKey = headwordKey,
                        audioState = audioState,
                        isSlowSpeech = isSlowSpeech,
                        isSaved = isSaved,
                        isOffline = isOffline,
                        onPlay = {
                            onPlayAudio(headwordKey, entry.englishWord, AudioClipKind.WORD, entry.audioAsset, entry.audioUrl)
                        },
                        onToggleSpeechRate = onToggleSpeechRate,
                        onToggleBookmark = onToggleBookmark
                    )
                }

                item { SectionLabel("Meaning & usage") }
                // "run" has meanings as a verb and others as a noun, each on a card of its own.
                if (isExtended) items(meaningsByType(entry)) { (type, meanings) ->
                    GlassSection {
                        Pill(type)
                        meanings.forEach { Text(it, style = BurmeseBodyStyle, color = colors.onSurface) }
                    }
                } else item {
                    GlassSection {
                        Text(entry.meaning, style = BurmeseBodyStyle, color = colors.onSurface)
                        if (entry.usageNote.isNotBlank()) {
                            Text(entry.usageNote, style = BurmeseBodyStyle, color = colors.onSurfaceVariant)
                        }
                    }
                }

                if (entry.localSlang.isNotEmpty()) {
                    item { SectionLabel("Local slang & conversational") }
                    if (!isExtended) item { FormalAndCasual(entry) }
                }
                items(entry.localSlang) { slang ->
                    val slangKey = "slang-${entry.id}-${slang.term}"
                    val copyKey = "copy-$slangKey"
                    GlassSection {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { Pill(slang.term) }
                            CopyIconButton(
                                label = "Copy ${slang.term}",
                                isCopied = copiedKey == copyKey,
                                onClick = { copyToClipboard(copyKey, "slang phrase", slang.term) }
                            )
                            AudioButton(
                                audioKey = slangKey,
                                label = if (slang.exampleEnglish.isEmpty()) "Play ${slang.term}" else "Play example of ${slang.term}",
                                state = audioState,
                                onPlay = { onPlayAudio(slangKey, slang.exampleEnglish.ifEmpty { slang.term }, AudioClipKind.SLANG, slang.audioAsset, null) }
                            )
                        }
                        Text(
                            text = listOf(slang.register, slang.context).filter { it.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                        Text(slang.burmeseNote, style = BurmeseBodyStyle, color = colors.onSurfaceVariant)
                        if (slang.exampleEnglish.isNotEmpty()) Text(
                            text = slang.exampleEnglish,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (slang.exampleBurmese.isNotEmpty()) Text(slang.exampleBurmese, style = BurmeseBodyStyle, color = colors.onSurface)
                        AudioStatus(slangKey, audioState)
                    }
                }

                if (entry.exampleSentences.isNotEmpty()) item { SectionLabel("Practical sentences") }
                itemsIndexed(entry.exampleSentences) { index, sentence ->
                    val sentenceKey = "sentence-${entry.id}-$index"
                    val copyKey = "copy-$sentenceKey"
                    GlassSection {
                        Text(
                            text = sentence.english,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = sentence.burmese,
                                style = BurmeseBodyStyle,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            CopyIconButton(
                                label = "Copy sentence",
                                isCopied = copiedKey == copyKey,
                                onClick = {
                                    copyToClipboard(copyKey, "example sentence", "${sentence.english}\n${sentence.burmese}".trim())
                                }
                            )
                            AudioButton(
                                audioKey = sentenceKey,
                                label = "Play sentence",
                                state = audioState,
                                onPlay = {
                                    onPlayAudio(sentenceKey, sentence.english, AudioClipKind.SENTENCE, sentence.audioAsset, null)
                                }
                            )
                        }
                        AudioStatus(sentenceKey, audioState)
                    }
                }

                if (related.isNotEmpty()) item { SectionLabel("Related") }
                items(related, key = { "related-${it.time}" }) { group ->
                    GlassSection {
                        Pill(group.time.title)
                        group.entries.forEach { relatedEntry ->
                            RelatedRow(relatedEntry, onClick = { onRelatedClick(relatedEntry) })
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = statusBar + 10.dp),
            horizontalArrangement = Arrangement.End
        ) {
            FloatingGlassButton(
                backdrop = backdrop,
                label = if (isSaved) "Remove bookmark" else "Save bookmark",
                icon = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                tint = colors.onSurface,
                onClick = onToggleBookmark
            )
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = navigationBar))
    }
}

/** A round glass button that stays in place while the content scrolls under it. */
@Composable
private fun FloatingGlassButton(
    backdrop: GlassBackdrop,
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(44.dp)
            .sinkOnPress(interactions, 0.9f)
            .liquidGlass(backdrop, CircleShape, tintAlpha = 0.36f, elevation = 10.dp)
            .clickable(interactions, ripple(), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(
    entry: DictionaryEntry,
    audioKey: String,
    audioState: AudioPlaybackState,
    isSlowSpeech: Boolean,
    isSaved: Boolean,
    isOffline: Boolean,
    onPlay: () -> Unit,
    onToggleSpeechRate: () -> Unit,
    onToggleBookmark: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 4.dp)) {
        Pill(entry.partOfSpeech)
        Text(
            text = entry.englishWord,
            style = BurmeseDisplayStyle.copy(fontSize = 32.sp, lineHeight = 42.sp),
            color = colors.onBackground,
            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
        )
        if (entry.pronunciation.isNotBlank()) {
            // Only for the eye: a screen reader spelling out IPA symbols helps no one.
            Text(
                text = "/${entry.pronunciation}/",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                modifier = Modifier.padding(bottom = 4.dp).clearAndSetSemantics {}
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = entry.burmeseWord,
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.alignByBaseline()
            )
            if (entry.romanization.isNotBlank()) {
                Text(
                    text = "/${entry.romanization}/",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline()
                )
            }
        }

        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.Center
        ) {
            GlassButton(
                text = if (audioState.isPlaying(audioKey)) "Playing" else "Play",
                onClick = onPlay,
                modifier = Modifier.align(Alignment.CenterVertically),
                accented = true,
                leading = { AudioGlyph(audioKey, audioState) }
            )
            GlassChip(
                text = if (isSlowSpeech) "0.75x" else "1.0x",
                onClick = onToggleSpeechRate,
                selected = isSlowSpeech,
                icon = Icons.Default.Speed
            )
            GlassChip(
                text = if (isSaved) "Saved" else "Save",
                onClick = onToggleBookmark,
                selected = isSaved,
                icon = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder
            )
        }
        AudioStatus(audioKey, audioState, showSource = true)
        if (isOffline) {
            Text(
                text = "Offline · Natural audio is built in and still works",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

/** Splits the lines of an extended word into word types ("Verb") and the meanings ("• ...") below each. */
private fun meaningsByType(entry: DictionaryEntry): List<Pair<String, List<String>>> {
    val groups = mutableListOf<Pair<String, MutableList<String>>>()
    for (line in entry.meaning.split('\n')) {
        when {
            !line.startsWith("• ") -> groups += line to mutableListOf()
            groups.isEmpty() -> groups += entry.partOfSpeech to mutableListOf(line)
            else -> groups.last().second += line
        }
    }
    return groups.map { (type, lines) -> type to if (lines.size == 1) lines.map { it.removePrefix("• ") } else lines }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.4.sp),
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 10.dp)
    )
}

@Composable
private fun GlassSection(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().glassCard().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content
    )
}

@Composable
private fun FormalAndCasual(entry: DictionaryEntry) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().glassCard().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text("Formal", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Text(entry.englishWord, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
        }
        Column(Modifier.weight(1f)) {
            Text("Casual", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Text(
                text = entry.localSlang.joinToString(", ") { it.term },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.accentText
            )
        }
    }
}

/** One related word: the English form, its Burmese meaning, and an arrow that opens it. */
@Composable
private fun RelatedRow(entry: DictionaryEntry, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "Open ${entry.englishWord}", onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = entry.englishWord,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
        Text(
            text = entry.burmeseWord,
            style = BurmeseBodyStyle,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun CopyIconButton(label: String, isCopied: Boolean, onClick: () -> Unit) {
    GlassIconButton(label = label, onClick = onClick) {
        Icon(
            imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
    }
}

/** Says when playback failed or fell back to the robotic voice; with [showSource], always names the voice. */
@Composable
private fun AudioStatus(audioKey: String, state: AudioPlaybackState, showSource: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val (text, color) = when {
        state is AudioPlaybackState.Playing && state.key == audioKey && (showSource || state.isRobotVoice) ->
            state.sourceLabel to if (state.isRobotVoice) colors.secondary else colors.accentText
        state is AudioPlaybackState.Error && state.key == audioKey -> state.message to colors.error
        else -> return
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = color, modifier = Modifier.padding(top = 4.dp))
}
