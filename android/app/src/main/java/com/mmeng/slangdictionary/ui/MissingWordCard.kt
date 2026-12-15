package com.mmeng.slangdictionary.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.ui.components.GlassButton
import com.mmeng.slangdictionary.ui.components.Pill
import com.mmeng.slangdictionary.ui.components.glassCard
import com.mmeng.slangdictionary.ui.theme.BurmeseTitleStyle

/** Shown above the related results when the dictionary has no entry for the searched word. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MissingWordCard(
    word: String,
    isSaved: Boolean,
    similar: List<DictionaryEntry>,
    hasRelated: Boolean,
    onSavedChange: (Boolean) -> Unit,
    onWordClick: (DictionaryEntry) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().glassCard().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column {
            Pill("Missing word", Modifier.padding(bottom = 2.dp))
            Text(word, style = BurmeseTitleStyle, color = colors.onSurface)
            Text(
                text = when {
                    isSaved -> "Saved. Find your list under Saved in the menu."
                    similar.isNotEmpty() || hasRelated -> "Not in the dictionary yet. These are the closest words."
                    else -> "Not in the dictionary yet, and nothing similar was found."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SaveMissingButton(isSaved, onSavedChange)
            CopyButton(label = "Copy query", text = word)
        }
        if (similar.isNotEmpty()) {
            Text("Did you mean", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            similar.forEach { entry -> WordRow(entry, onClick = { onWordClick(entry) }) }
        }
    }
}

@Composable
private fun SaveMissingButton(isSaved: Boolean, onSavedChange: (Boolean) -> Unit) {
    if (isSaved) {
        GlassButton(text = "Saved · Undo", onClick = { onSavedChange(false) }, icon = Icons.Default.Check)
    } else {
        GlassButton(text = "Save missing word", onClick = { onSavedChange(true) }, accented = true, icon = Icons.Default.Add)
    }
}

@Composable
internal fun CopyButton(label: String, text: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(text) { mutableStateOf(false) }
    GlassButton(
        text = if (copied) "Copied" else label,
        onClick = {
            clipboard.setText(AnnotatedString(text))
            copied = true
        },
        icon = if (copied) Icons.Default.Check else null
    )
}
