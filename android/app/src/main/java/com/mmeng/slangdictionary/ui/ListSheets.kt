package com.mmeng.slangdictionary.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.ui.components.GlassChip
import com.mmeng.slangdictionary.ui.components.glassCard
import com.mmeng.slangdictionary.ui.components.glassCardButton
import com.mmeng.slangdictionary.ui.theme.BurmeseBodyStyle
import com.mmeng.slangdictionary.ui.theme.accentText
import kotlinx.coroutines.delay

/** Empties one stored list, and puts its items back when that is undone. */
class ListEraser<T>(val clear: () -> Unit, val restore: (List<T>) -> Unit)

/** Says that a list was cleared; [undo] brings it back. */
private class ClearedMessage(val text: String, val undo: () -> Unit)

private const val UNDO_MS = 6_000L

/** Past searches and nothing else. */
@Composable
internal fun ColumnScope.RecentSearches(terms: List<String>, eraser: ListEraser<String>, onTermClick: (String) -> Unit) {
    var cleared by remember { mutableStateOf<ClearedMessage?>(null) }
    if (terms.isEmpty()) {
        EmptyNote("Your recent searches will appear here.")
    } else {
        ListHeader(
            count = terms.size,
            onClear = {
                cleared = ClearedMessage("Recent searches cleared") { eraser.restore(terms) }
                eraser.clear()
            }
        )
        ScrollingChips {
            terms.forEach { GlassChip(text = it, onClick = { onTermClick(it) }) }
        }
    }
    UndoMessage(cleared, onGone = { cleared = null })
}

/** Single unified list of everything the user saved (bookmarked dictionary entries and missing words). */
@Composable
internal fun ColumnScope.SavedWords(
    bookmarks: List<DictionaryEntry>,
    missingWords: List<String>,
    bookmarkEraser: ListEraser<Int>,
    missingWordEraser: ListEraser<String>,
    onBookmarkClick: (DictionaryEntry) -> Unit,
    onBookmarkRemoved: (Int) -> Unit,
    onMissingWordClick: (String) -> Unit,
    onMissingWordRemoved: (String) -> Unit
) {
    var cleared by remember { mutableStateOf<ClearedMessage?>(null) }
    val totalCount = bookmarks.size + missingWords.size

    if (totalCount == 0) {
        EmptyNote("Words you save will appear here.")
    } else {
        val copyAllText = remember(bookmarks, missingWords) {
            (bookmarks.map { it.englishWord } + missingWords)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .joinToString("\n")
        }
        ListHeader(
            count = totalCount,
            onClear = {
                val savedBookmarkIds = bookmarks.map { it.id }
                val savedMissingWords = missingWords.toList()
                cleared = ClearedMessage("Saved words cleared") {
                    if (savedBookmarkIds.isNotEmpty()) bookmarkEraser.restore(savedBookmarkIds)
                    if (savedMissingWords.isNotEmpty()) missingWordEraser.restore(savedMissingWords)
                }
                if (savedBookmarkIds.isNotEmpty()) bookmarkEraser.clear()
                if (savedMissingWords.isNotEmpty()) missingWordEraser.clear()
            }
        ) {
            CopyButton(label = "Copy all", text = copyAllText)
        }
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(bookmarks, key = { "bookmark-${it.id}" }) { entry ->
                SavedEntryRow(
                    title = entry.englishWord,
                    subtitle = entry.burmeseWord,
                    onClick = { onBookmarkClick(entry) },
                    onRemove = { onBookmarkRemoved(entry.id) }
                )
            }
            items(missingWords, key = { "missing-$it" }) { word ->
                SavedEntryRow(
                    title = word,
                    subtitle = null,
                    onClick = { onMissingWordClick(word) },
                    onRemove = { onMissingWordRemoved(word) }
                )
            }
        }
    }
    UndoMessage(cleared, onGone = { cleared = null })
}

@Composable
private fun SavedEntryRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassCardButton(RoundedCornerShape(12.dp), onClick)
            .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = BurmeseBodyStyle,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = BurmeseBodyStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        RemoveIcon(word = title, onRemove = onRemove)
    }
}

/** How many items there are, with "Clear" at the end. Only shown above a list that has items. */
@Composable
private fun ListHeader(count: Int, onClear: () -> Unit, otherAction: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (count == 1) "1 item" else "$count items",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        otherAction()
        GlassChip(text = "Clear", onClick = onClear)
    }
}

@Composable
private fun ColumnScope.ScrollingChips(chips: @Composable () -> Unit) {
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { ChipRow(chips) }
}

/** Offers to undo [message] for a few seconds, then folds away. [onGone] must set it to null. */
@Composable
private fun ColumnScope.UndoMessage(message: ClearedMessage?, onGone: () -> Unit) {
    LaunchedEffect(message) {
        if (message != null) {
            delay(UNDO_MS)
            onGone()
        }
    }
    // Keeps the last message on screen while it folds away.
    var shown by remember { mutableStateOf<ClearedMessage?>(null) }
    message?.let { shown = it }
    AnimatedVisibility(visible = message != null) {
        shown?.let { last ->
            UndoBar(
                text = last.text,
                onUndo = {
                    // Ignores a second tap while the bar is folding away.
                    if (message != null) {
                        last.undo()
                        onGone()
                    }
                }
            )
        }
    }
}

@Composable
private fun RemoveIcon(word: String, onRemove: () -> Unit) {
    Icon(
        imageVector = Icons.Default.Close,
        contentDescription = "Remove $word",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onRemove)
            .padding(8.dp)
            .size(16.dp)
    )
}

@Composable
private fun UndoBar(text: String, onUndo: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(vertical = 6.dp) // room for the shadow
            .fillMaxWidth()
            .glassCard()
            .padding(start = 14.dp, end = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onUndo,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.accentText)
        ) { Text("Undo") }
    }
}
