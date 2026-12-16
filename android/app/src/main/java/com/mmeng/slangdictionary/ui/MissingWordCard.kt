package com.mmeng.slangdictionary.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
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
    onAskGemini: () -> Unit,
    onWordClick: (DictionaryEntry) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().glassCard().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(word, style = BurmeseTitleStyle, color = colors.onSurface)
            Text(
                text = if (isSaved) "Saved to missing list" else "Not in offline dictionary",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlassButton(
                text = "Ask Gemini",
                onClick = onAskGemini,
                accented = true,
                icon = Icons.Default.AutoAwesome
            )
            SaveMissingButton(isSaved, onSavedChange)
            CopyButton(label = "Copy", text = word)
        }
        if (similar.isNotEmpty()) {
            Text("Did you mean", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            similar.take(4).forEach { entry -> WordRow(entry, onClick = { onWordClick(entry) }) }
        }
    }
}

@Composable
private fun SaveMissingButton(isSaved: Boolean, onSavedChange: (Boolean) -> Unit) {
    if (isSaved) {
        GlassButton(text = "Saved", onClick = { onSavedChange(false) }, icon = Icons.Default.Check)
    } else {
        GlassButton(text = "Save", onClick = { onSavedChange(true) }, icon = Icons.Default.Add)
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
