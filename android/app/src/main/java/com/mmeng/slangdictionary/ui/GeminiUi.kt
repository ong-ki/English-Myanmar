package com.mmeng.slangdictionary.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import com.mmeng.slangdictionary.audio.AudioPlaybackState
import com.mmeng.slangdictionary.data.ai.BilingualEntryFix
import com.mmeng.slangdictionary.data.ai.GeminiError
import com.mmeng.slangdictionary.data.ai.GeminiModel
import com.mmeng.slangdictionary.data.ai.GeminiUiState
import com.mmeng.slangdictionary.data.ai.SearchAssistantAnswer
import com.mmeng.slangdictionary.data.ai.SharedPrefsGeminiSettingsStore
import com.mmeng.slangdictionary.data.ai.WordExplanation
import com.mmeng.slangdictionary.ui.components.AudioButton
import com.mmeng.slangdictionary.ui.components.GlassButton
import com.mmeng.slangdictionary.ui.components.GlassChip
import com.mmeng.slangdictionary.ui.components.GlassIconButton
import com.mmeng.slangdictionary.ui.components.HairlineWidth
import com.mmeng.slangdictionary.ui.components.Pill
import com.mmeng.slangdictionary.ui.components.glassCard
import com.mmeng.slangdictionary.ui.components.hairline
import com.mmeng.slangdictionary.ui.theme.BurmeseBodyStyle
import com.mmeng.slangdictionary.ui.theme.BurmeseTitleStyle
import com.mmeng.slangdictionary.ui.theme.accentText
import com.mmeng.slangdictionary.ui.theme.isDark

/** Quick dialog for entering, updating, or removing the user's local Google AI Studio API key. */
@Composable
fun GeminiApiKeyDialog(
    currentKey: String,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by rememberSaveable(currentKey) { mutableStateOf(currentKey) }
    var visible by rememberSaveable { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Key, contentDescription = null) },
        title = { Text("Gemini API key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste your own free API key from Google AI Studio (aistudio.google.com/apikey). " +
                        "Stored only on this device. The offline dictionary and audio always work without a key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        validationError = null
                    },
                    label = { Text("API key") },
                    placeholder = { Text("AIza...") },
                    singleLine = true,
                    isError = validationError != null,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (visible) "Hide API key" else "Show API key"
                            )
                        }
                    },
                    supportingText = validationError?.let { err -> { Text(err) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val error = SharedPrefsGeminiSettingsStore.validateKeyFormat(draft)
                    if (error != null) {
                        validationError = error
                    } else {
                        onSave(SharedPrefsGeminiSettingsStore.sanitizeKey(draft))
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (currentKey.isNotBlank()) {
                    TextButton(onClick = onClear) {
                        Text("Remove", color = colors.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

/** Search-screen card showing optional Gemini assistance for natural phrases, idioms, or missing words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeminiSearchResultCard(
    query: String,
    state: GeminiUiState<SearchAssistantAnswer>,
    audioState: AudioPlaybackState,
    isSavedOffline: Boolean = false,
    onSaveToOffline: (SearchAssistantAnswer) -> Unit = {},
    onRetry: (forceRefresh: Boolean) -> Unit,
    onSetupKey: () -> Unit,
    onTermClick: (String) -> Unit,
    onPlayExample: (key: String, text: String) -> Unit,
    onDismiss: () -> Unit,
    onCollapsed: () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    var isExpanded by rememberSaveable(query) { mutableStateOf(true) }
    val collapseCard = {
        isExpanded = false
        onCollapsed()
    }
    val toggleExpanded = {
        if (isExpanded) collapseCard() else isExpanded = true
    }
    LaunchedEffect(query, state) {
        if (state is GeminiUiState.Loading || state is GeminiUiState.Success) {
            isExpanded = true
        }
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "geminiSearchChevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassCard()
            .animatedGeminiSweepBorder(isLoading = state is GeminiUiState.Loading)
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (isExpanded) 8.dp else 0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (isExpanded) "Collapse Gemini answer" else "Expand Gemini answer"
                    ) { toggleExpanded() }
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = colors.accentText,
                        modifier = Modifier.size(16.dp)
                    )
                    Pill("Gemini AI")
                }
                if (state is GeminiUiState.Success) {
                    val modelLabel = GeminiModel.fromId(state.modelId).label
                    Text(
                        text = if (state.fromCache) "$modelLabel · Cached" else modelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state is GeminiUiState.Success) {
                    GlassIconButton(label = "Refresh Gemini answer", onClick = { onRetry(true) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
                GlassIconButton(
                    label = if (isExpanded) "Collapse Gemini answer" else "Expand Gemini answer",
                    onClick = toggleExpanded
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }
                GlassIconButton(label = "Close Gemini answer", onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (isExpanded) when (state) {
            GeminiUiState.Idle -> Unit

            GeminiUiState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary
                    )
                    Text(
                        text = "Asking Gemini about \"$query\"…",
                        style = BurmeseBodyStyle,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            is GeminiUiState.Error -> {
                GeminiErrorBlock(
                    error = state.error,
                    onRetry = { onRetry(false) },
                    onSetupKey = onSetupKey
                )
            }

            is GeminiUiState.Success -> {
                val answer = state.data
                if (answer.correctedSentence.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SubSectionTitle("Correct sentence")
                            if (answer.grammarStatus.isNotBlank()) {
                                Pill(answer.grammarStatus)
                            }
                        }
                        GeminiSentenceAudioRow(
                            audioKey = "gemini-search-corrected-$query",
                            english = answer.correctedSentence,
                            burmese = answer.correctedBurmese,
                            note = "",
                            audioState = audioState,
                            onPlayExample = onPlayExample
                        )
                    }
                }
                if (answer.grammarIssues.isNotEmpty()) {
                    HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SubSectionTitle("Grammar & punctuation check")
                        answer.grammarIssues.forEach { item ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (item.issue.isNotBlank()) {
                                    Text(
                                        text = "• ${item.issue}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.error
                                    )
                                }
                                if (item.correction.isNotBlank()) {
                                    Text(
                                        text = item.correction,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurface
                                    )
                                }
                                if (item.burmeseNote.isNotBlank()) {
                                    Text(
                                        text = item.burmeseNote,
                                        style = BurmeseBodyStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else if (answer.correctedSentence.isNotBlank() &&
                    answer.grammarStatus.equals("Looks good", ignoreCase = true)
                ) {
                    Text(
                        text = "No grammar or punctuation errors found.",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                    )
                }
                if (answer.partOfSpeech.isNotBlank() || answer.pronunciation.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = answer.query.ifBlank { query },
                            style = BurmeseTitleStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (answer.partOfSpeech.isNotBlank()) {
                            Pill(answer.partOfSpeech)
                        }
                        if (answer.pronunciation.isNotBlank()) {
                            Text(
                                text = "/${answer.pronunciation}/",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (answer.correctedSentence.isBlank()) {
                    if (answer.summaryEnglish.isNotBlank()) {
                        Text(
                            text = answer.summaryEnglish,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                    }
                    if (answer.summaryBurmese.isNotBlank()) {
                        Text(
                            text = answer.summaryBurmese,
                            style = BurmeseBodyStyle,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                if (answer.tenseBreakdown.isNotEmpty()) {
                    HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    SubSectionTitle("Present · Past · Future")
                    val orderedTenses = answer.tenseBreakdown.take(3)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        orderedTenses.forEach { tense ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .glassCard()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = tense.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.accentText,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (tense.form.isNotBlank()) {
                                    Text(
                                        text = tense.form,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (tense.burmeseNote.isNotBlank()) {
                                    Text(
                                        text = tense.burmeseNote,
                                        style = BurmeseBodyStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                        color = colors.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    orderedTenses.forEachIndexed { index, tense ->
                        if (tense.exampleEnglish.isNotBlank()) {
                            GeminiSentenceAudioRow(
                                audioKey = "gemini-search-tense-$query-$index",
                                english = tense.exampleEnglish,
                                burmese = tense.exampleBurmese,
                                note = tense.label,
                                audioState = audioState,
                                onPlayExample = onPlayExample
                            )
                        }
                    }
                }
                if (answer.registerAndNuance.isNotBlank()) {
                    HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    Text(
                        text = "Nuance & register",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant
                    )
                    Text(
                        text = answer.registerAndNuance,
                        style = BurmeseBodyStyle,
                        color = colors.onSurface
                    )
                }
                if (answer.naturalExpressions.isNotEmpty()) {
                    HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    SubSectionTitle(
                        if (answer.correctedSentence.isNotBlank()) {
                            "Everyday conversational examples"
                        } else {
                            "Natural phrasing & examples"
                        }
                    )
                    answer.naturalExpressions.forEachIndexed { index, item ->
                        GeminiSentenceAudioRow(
                            audioKey = "gemini-search-$query-$index",
                            english = item.english,
                            burmese = item.burmese,
                            note = item.note,
                            audioState = audioState,
                            onPlayExample = onPlayExample
                        )
                    }
                }
                if (answer.relatedTerms.isNotEmpty()) {
                    HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    Text(
                        text = "Try searching locally",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        answer.relatedTerms.forEach { term ->
                            GlassChip(text = term, onClick = { onTermClick(term) })
                        }
                    }
                }
                HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlassButton(
                        text = if (isSavedOffline) "Saved Offline" else "Save to Offline",
                        onClick = { if (!isSavedOffline) onSaveToOffline(answer) },
                        accented = !isSavedOffline,
                        icon = if (isSavedOffline) Icons.Default.Check else Icons.Default.Add
                    )
                    GlassButton(
                        text = "Collapse",
                        onClick = collapseCard,
                        icon = Icons.Default.KeyboardArrowUp
                    )
                }
            }
        }
    }
}

/**
 * Subtle animated sweep gradient border tailored to the dark/light liquid glass cards.
 * Reads the rotation angle only during the draw phase so the card body never recomposes.
 */
@Composable
private fun Modifier.animatedGeminiSweepBorder(
    isLoading: Boolean,
    cornerRadius: Dp = 16.dp,
    borderWidth: Dp = 1.25.dp
): Modifier {
    val isDark = MaterialTheme.colorScheme.isDark
    val transition = rememberInfiniteTransition(label = "geminiSweepBorder")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7_500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "geminiSweepAngle"
    )
    val baseAlpha = when {
        isLoading && isDark -> 0.85f
        isLoading -> 0.72f
        isDark -> 0.60f
        else -> 0.48f
    }
    val edgeRestAlpha = if (isDark) 0.14f else 0.10f
    val sweepColors = remember(isDark, baseAlpha, edgeRestAlpha) {
        val rest = if (isDark) Color.White.copy(alpha = edgeRestAlpha) else Color.Black.copy(alpha = edgeRestAlpha)
        listOf(
            Color(0xFF3D8BFF).copy(alpha = baseAlpha),
            Color(0xFF7B61FF).copy(alpha = baseAlpha),
            Color(0xFFE65C9C).copy(alpha = baseAlpha * 0.85f),
            rest,
            Color(0xFF22C7C7).copy(alpha = baseAlpha * 0.9f),
            Color(0xFF3D8BFF).copy(alpha = baseAlpha)
        )
    }

    return this.drawWithCache {
        val strokePx = borderWidth.toPx()
        val radiusPx = cornerRadius.toPx()
        val outerPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(0f, 0f, size.width, size.height),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            )
        }
        val innerRadius = (radiusPx - strokePx).coerceAtLeast(0f)
        val innerPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(strokePx, strokePx, size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(innerRadius, innerRadius)
                )
            )
        }
        val ringPath = Path().apply { op(outerPath, innerPath, PathOperation.Difference) }
        val cardCenter = Offset(size.width / 2f, size.height / 2f)
        val brush = Brush.sweepGradient(colors = sweepColors, center = cardCenter)
        val coverRadius = hypot(size.width, size.height) / 2f

        onDrawWithContent {
            drawContent()
            clipPath(ringPath) {
                rotate(degrees = angle, pivot = cardCenter) {
                    drawCircle(brush = brush, radius = coverRadius, center = cardCenter)
                }
            }
        }
    }
}

/** Word-detail structured explanation card triggered by the "Explain Everything" button. */
@Composable
fun GeminiWordExplanationCard(
    word: String,
    state: GeminiUiState<WordExplanation>,
    audioState: AudioPlaybackState,
    onRetry: (forceRefresh: Boolean) -> Unit,
    onSetupKey: () -> Unit,
    onPlayExample: (key: String, text: String) -> Unit,
    onCollapsed: () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    var isExpanded by rememberSaveable(word) { mutableStateOf(true) }
    val collapseCard = {
        isExpanded = false
        onCollapsed()
    }
    val toggleExpanded = {
        if (isExpanded) collapseCard() else isExpanded = true
    }
    LaunchedEffect(word, state) {
        if (state is GeminiUiState.Loading || state is GeminiUiState.Success) {
            isExpanded = true
        }
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "geminiChevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassCard()
            .animatedGeminiSweepBorder(isLoading = state is GeminiUiState.Loading)
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (isExpanded) 10.dp else 0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (isExpanded) "Collapse explanation" else "Expand explanation"
                    ) { toggleExpanded() }
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = colors.accentText,
                        modifier = Modifier.size(16.dp)
                    )
                    Pill("Explain Everything")
                }
                if (state is GeminiUiState.Success) {
                    val modelLabel = GeminiModel.fromId(state.modelId).label
                    Text(
                        text = if (state.fromCache) "$modelLabel · Cached" else modelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
            }
            if (state is GeminiUiState.Success) {
                GlassIconButton(label = "Refresh explanation", onClick = { onRetry(true) }) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            GlassIconButton(
                label = if (isExpanded) "Collapse explanation" else "Expand explanation",
                onClick = toggleExpanded
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }

        if (isExpanded) when (state) {
            GeminiUiState.Idle -> Unit

            GeminiUiState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary
                    )
                    Text(
                        text = "Building full English & Burmese guide for \"$word\"…",
                        style = BurmeseBodyStyle,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            is GeminiUiState.Error -> {
                GeminiErrorBlock(
                    error = state.error,
                    onRetry = { onRetry(false) },
                    onSetupKey = onSetupKey
                )
            }

            is GeminiUiState.Success -> {
                val explanation = state.data
                var hasRenderedSection = false

                // 1. Parts of speech first
                if (explanation.partOfSpeechDifferences.isNotEmpty()) {
                    hasRenderedSection = true
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubSectionTitle("Parts of speech")
                        explanation.partOfSpeechDifferences.forEach { pos ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Pill(pos.partOfSpeech)
                                Text(
                                    text = pos.explanation,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface
                                )
                                if (pos.burmeseSummary.isNotBlank()) {
                                    Text(
                                        text = pos.burmeseSummary,
                                        style = BurmeseBodyStyle,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Tenses & key forms (with Play button on every English sentence)
                if (explanation.tenseForms.isNotEmpty()) {
                    if (hasRenderedSection) {
                        HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    }
                    hasRenderedSection = true
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SubSectionTitle("Tenses & key forms")
                        explanation.tenseForms.forEachIndexed { index, tense ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Pill(tense.label)
                                    Text(
                                        text = tense.form,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface
                                    )
                                }
                                if (tense.burmeseNote.isNotBlank()) {
                                    Text(
                                        text = tense.burmeseNote,
                                        style = BurmeseBodyStyle,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                if (tense.exampleEnglish.isNotBlank()) {
                                    GeminiSentenceAudioRow(
                                        audioKey = "gemini-tense-$word-$index",
                                        english = tense.exampleEnglish,
                                        burmese = tense.exampleBurmese,
                                        note = "",
                                        audioState = audioState,
                                        onPlayExample = onPlayExample
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Three key usage patterns with English + Burmese sentences and Play buttons
                if (explanation.usagePatterns.isNotEmpty()) {
                    if (hasRenderedSection) {
                        HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    }
                    hasRenderedSection = true
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SubSectionTitle("Key patterns & usage")
                        explanation.usagePatterns.forEachIndexed { patternIndex, pattern ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Pill("${patternIndex + 1}")
                                    Text(
                                        text = pattern.title,
                                        style = BurmeseTitleStyle.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface
                                    )
                                }
                                if (pattern.explanationEnglish.isNotBlank()) {
                                    Text(
                                        text = pattern.explanationEnglish,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onSurface
                                    )
                                }
                                if (pattern.explanationBurmese.isNotBlank()) {
                                    Text(
                                        text = pattern.explanationBurmese,
                                        style = BurmeseBodyStyle,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                pattern.examples.forEachIndexed { exampleIndex, example ->
                                    GeminiSentenceAudioRow(
                                        audioKey = "gemini-pattern-$word-$patternIndex-$exampleIndex",
                                        english = example.english,
                                        burmese = example.burmese,
                                        note = example.note,
                                        audioState = audioState,
                                        onPlayExample = onPlayExample
                                    )
                                }
                            }
                        }
                    }
                }

                // Optional overview / nuance if returned
                if (explanation.overviewEnglish.isNotBlank() ||
                    explanation.overviewBurmese.isNotBlank() ||
                    explanation.contextualNuance.isNotEmpty()
                ) {
                    if (hasRenderedSection) {
                        HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    }
                    hasRenderedSection = true
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubSectionTitle("Contextual senses & nuance")
                        if (explanation.overviewEnglish.isNotBlank()) {
                            Text(
                                text = explanation.overviewEnglish,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface
                            )
                        }
                        if (explanation.overviewBurmese.isNotBlank()) {
                            Text(
                                text = explanation.overviewBurmese,
                                style = BurmeseBodyStyle,
                                color = colors.onSurfaceVariant
                            )
                        }
                        explanation.contextualNuance.forEach { bullet ->
                            Text(
                                text = "• $bullet",
                                style = BurmeseBodyStyle,
                                color = colors.onSurface
                            )
                        }
                    }
                }

                // Optional extra natural examples
                if (explanation.naturalExamples.isNotEmpty()) {
                    if (hasRenderedSection) {
                        HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    }
                    hasRenderedSection = true
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubSectionTitle("Natural examples")
                        explanation.naturalExamples.forEachIndexed { index, example ->
                            GeminiSentenceAudioRow(
                                audioKey = "gemini-example-$word-$index",
                                english = example.english,
                                burmese = example.burmese,
                                note = example.note,
                                audioState = audioState,
                                onPlayExample = onPlayExample
                            )
                        }
                    }
                }

                // Synonyms & easily confused words
                if (explanation.synonymsAndConfused.isNotEmpty()) {
                    if (hasRenderedSection) {
                        HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubSectionTitle("Synonyms & easily confused words")
                        explanation.synonymsAndConfused.forEach { item ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = item.word,
                                    style = BurmeseTitleStyle.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = item.difference,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface
                                )
                                if (item.burmeseNote.isNotBlank()) {
                                    Text(
                                        text = item.burmeseNote,
                                        style = BurmeseBodyStyle,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                GeminiBottomCollapseFooter(onCollapse = collapseCard)
            }
        }
    }
}

/** Preview card for one-tap bilingual English + Burmese fix & local override save. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeminiBilingualFixCard(
    word: String,
    state: GeminiUiState<BilingualEntryFix>,
    audioState: AudioPlaybackState,
    onApplyAndSave: (BilingualEntryFix) -> Unit,
    onRetry: (forceRefresh: Boolean) -> Unit,
    onSetupKey: () -> Unit,
    onPlayExample: (key: String, text: String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassCard()
            .animatedGeminiSweepBorder(isLoading = state is GeminiUiState.Loading)
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoFixHigh,
                        contentDescription = null,
                        tint = colors.accentText,
                        modifier = Modifier.size(16.dp)
                    )
                    Pill("AI Fix Preview")
                }
                if (state is GeminiUiState.Success) {
                    val modelLabel = GeminiModel.fromId(state.modelId).label
                    Text(
                        text = if (state.fromCache) "$modelLabel · Cached" else modelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
            }
            if (state is GeminiUiState.Success) {
                GlassIconButton(label = "Regenerate fix", onClick = { onRetry(true) }) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            GlassIconButton(label = "Close fix preview", onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }

        when (state) {
            GeminiUiState.Idle -> Unit

            GeminiUiState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary
                    )
                    Text(
                        text = "Polishing casual English & Burmese for \"$word\"…",
                        style = BurmeseBodyStyle,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            is GeminiUiState.Error -> {
                GeminiErrorBlock(
                    error = state.error,
                    onRetry = { onRetry(false) },
                    onSetupKey = onSetupKey
                )
            }

            is GeminiUiState.Success -> {
                val fix = state.data
                if (fix.changeSummary.isNotBlank()) {
                    Text(
                        text = fix.changeSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accentText
                    )
                }
                if (fix.pronunciation.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SubSectionTitle("Pronunciation (IPA)")
                        Text(
                            text = "/${fix.pronunciation}/",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (fix.burmeseWord.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SubSectionTitle("Burmese headword")
                        Text(
                            text = fix.burmeseWord,
                            style = BurmeseBodyStyle,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (fix.meaning.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SubSectionTitle("Meaning")
                        Text(
                            text = fix.meaning,
                            style = BurmeseBodyStyle,
                            color = colors.onSurface
                        )
                    }
                }
                if (fix.usageNote.isNotBlank()) {
                    Text(
                        text = fix.usageNote,
                        style = BurmeseBodyStyle,
                        color = colors.onSurfaceVariant
                    )
                }
                if (fix.exampleSentences.isNotEmpty()) {
                    HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubSectionTitle("Casual English & Burmese examples")
                        fix.exampleSentences.forEachIndexed { index, example ->
                            GeminiSentenceAudioRow(
                                audioKey = "gemini-fix-ex-$word-$index",
                                english = example.english,
                                burmese = example.burmese,
                                note = example.note,
                                audioState = audioState,
                                onPlayExample = onPlayExample
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlassButton(
                        text = "Replace & Save",
                        onClick = { onApplyAndSave(fix) },
                        accented = true,
                        icon = Icons.Default.Check
                    )
                    GlassButton(
                        text = "Cancel",
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun GeminiBottomCollapseFooter(onCollapse: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalDivider(thickness = HairlineWidth, color = hairline(colors.isDark))
        GlassButton(
            text = "Collapse",
            onClick = onCollapse,
            icon = Icons.Default.KeyboardArrowUp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeminiErrorBlock(
    error: GeminiError,
    onRetry: () -> Unit,
    onSetupKey: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = error.userMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error is GeminiError.MissingApiKey) colors.onSurfaceVariant else colors.error
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (error is GeminiError.MissingApiKey || error is GeminiError.InvalidApiKey) {
                GlassButton(
                    text = if (error is GeminiError.MissingApiKey) "Set API key" else "Update API key",
                    onClick = onSetupKey,
                    accented = true,
                    icon = Icons.Default.Key
                )
            }
            if (error !is GeminiError.MissingApiKey) {
                GlassButton(
                    text = "Retry",
                    onClick = onRetry,
                    icon = Icons.Default.Refresh
                )
            }
        }
    }
}

@Composable
private fun GeminiSentenceAudioRow(
    audioKey: String,
    english: String,
    burmese: String,
    note: String,
    audioState: AudioPlaybackState,
    onPlayExample: (key: String, text: String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = english,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface
                )
                if (burmese.isNotBlank()) {
                    Text(
                        text = burmese,
                        style = BurmeseBodyStyle,
                        color = colors.onSurfaceVariant
                    )
                }
                if (note.isNotBlank()) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            AudioButton(
                audioKey = audioKey,
                label = "Play English sentence",
                state = audioState,
                onPlay = { onPlayExample(audioKey, english) }
            )
        }
        GeminiAudioStatus(audioKey, audioState)
    }
}

@Composable
private fun GeminiAudioStatus(audioKey: String, state: AudioPlaybackState) {
    val colors = MaterialTheme.colorScheme
    val (text, color) = when {
        state is AudioPlaybackState.Playing && state.key == audioKey ->
            state.sourceLabel to if (state.isRobotVoice) colors.secondary else colors.accentText
        state is AudioPlaybackState.Error && state.key == audioKey ->
            state.message to colors.error
        else -> return
    }
    Text(text, style = MaterialTheme.typography.labelSmall, color = color)
}

@Composable
private fun SubSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
