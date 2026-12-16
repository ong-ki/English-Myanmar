package com.mmeng.slangdictionary.ui.components

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mmeng.slangdictionary.ui.theme.BurmeseBodyStyle

val SearchBarHeight = 46.dp
private val SearchBarShape = CircleShape

/** The hints an empty search bar shows in turn. The first says what the bar does, so it stays while typing. */
val SearchHints = listOf(
    "Search English, Burmese, or slang",
    "Try \"lowkey\" or \"touch grass\"",
    "Try \"pull request\" or \"context window\"",
    "မြန်မာလို သို့မဟုတ် အင်္ဂလိပ်လို ရှာပါ"
)

@Composable
fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
    /** Strength of the wide glow around the bar, from 0 to 1. */
    bloom: () -> Float = { 1f },
    /** Shown in turn while the bar is empty; the first one also while it has focus. */
    hints: List<String> = SearchHints
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val glow by animateFloatAsState(if (isFocused) 1f else 0f, tween(320), label = "focusGlow")
    val iconColor by animateColorAsState(if (isFocused) colors.primary else colors.onSurfaceVariant, tween(320), label = "searchIcon")
    RotatingGlow(
        shape = SearchBarShape,
        vividness = { glow },
        modifier = modifier.fillMaxWidth().height(SearchBarHeight),
        bloom = bloom
    ) {
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxSize()
                // The glow lifts the bar off the page; a shadow on top of it would only muddy the colors.
                .liquidGlass(backdrop, SearchBarShape, tintAlpha = 0.34f, elevation = 0.dp, sheenAlpha = 0f),
            textStyle = BurmeseBodyStyle.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            singleLine = true,
            interactionSource = interactions,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            decorationBox = { textField ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.padding(start = 16.dp, end = 10.dp).size(19.dp)
                    )
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            TypewriterHint(hints, animate = !isFocused)
                        }
                        textField()
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Box(Modifier.size(14.dp))
                    }
                }
            }
        )
    }
}

/**
 * The empty bar's hint. While [animate], each hint is typed out a character at a time behind a thin caret,
 * held for a moment while the caret blinks, deleted, and followed by the next. Otherwise, as while typing,
 * the first hint stands still with no caret. It never moves while the app is in the background, nor when
 * the phone has animations turned off.
 */
@Composable
private fun TypewriterHint(hints: List<String>, animate: Boolean) {
    val activeHints = hints.ifEmpty { SearchHints }
    var index by rememberSaveable(activeHints) { mutableIntStateOf(0) }
    var shown by rememberSaveable(activeHints) { mutableIntStateOf(0) }
    var holding by remember { mutableStateOf(false) }
    val moving = animate && activeHints.size > 1 && animationsEnabled()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(moving, activeHints) {
        holding = false
        if (!moving) {
            index = 0
            shown = 0
            return@LaunchedEffect
        }
        index = 0
        shown = 0
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val count = Typewriter.characterEnds(activeHints[index % activeHints.size]).size
                shown = shown.coerceAtMost(count)
                while (shown < count) {
                    delay(Typewriter.TYPE_MILLIS)
                    shown++
                }
                holding = true
                delay(Typewriter.HOLD_MILLIS)
                holding = false
                while (shown > 0) {
                    delay(Typewriter.DELETE_MILLIS)
                    shown--
                }
                delay(Typewriter.GAP_MILLIS)
                index = (index + 1) % activeHints.size
            }
        }
    }
    val hint = activeHints[(if (moving) index else 0).coerceIn(activeHints.indices)]
    val ends = remember(hint) { Typewriter.characterEnds(hint) }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // Read out as the first hint, never as the half-typed text that changes many times a second.
        modifier = Modifier.clearAndSetSemantics { contentDescription = activeHints.first() }
    ) {
        Text(
            text = if (moving) Typewriter.typed(hint, ends, shown) else hint,
            style = BurmeseBodyStyle.copy(letterSpacing = 0.1.sp),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // The line keeps its fixed height even when empty, so the bar never moves while typing.
            modifier = Modifier.weight(1f, fill = false)
        )
        if (moving) HintCaret(color, blinking = holding)
    }
}

/** A thin caret after the typed hint: steady while typing or deleting, softly blinking while it waits. */
@Composable
private fun HintCaret(color: Color, blinking: Boolean) {
    val alpha = if (blinking) {
        val blink = rememberInfiniteTransition(label = "hintCaret")
        blink.animateFloat(
            initialValue = 0.9f,
            targetValue = 0.1f,
            animationSpec = infiniteRepeatable(tween(530, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "hintCaretAlpha"
        )
    } else {
        null
    }
    Box(
        Modifier
            .padding(start = 1.dp)
            .width(1.5.dp)
            .height(17.dp)
            .graphicsLayer { this.alpha = alpha?.value ?: 0.9f }
            .background(color, RoundedCornerShape(1.dp))
    )
}

/** False when the phone's animator duration scale is 0: animations off, as set for reduced motion. */
@Composable
private fun animationsEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
}
