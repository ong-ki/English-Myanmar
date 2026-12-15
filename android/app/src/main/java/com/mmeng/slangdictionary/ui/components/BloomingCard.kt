package com.mmeng.slangdictionary.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.mmeng.slangdictionary.ui.theme.isDark

private val BloomCorner = 24.dp
private val BloomShape = RoundedCornerShape(BloomCorner)

/** How big the card starts, about the size of a menu button. */
private const val START_SCALE = 0.15f

/** Frames to let pass before the card starts to open; see [BloomState.open]. */
private const val FRAMES_BEFORE_OPENING = 2

/** How dark the screen behind an open card gets. Lighter in the light theme, where black looks muddy. */
private fun backdropAlpha(isDark: Boolean) = if (isDark) 0.5f else 0.28f

/** Opens and closes a [BloomingCard]. Kept by the caller, so that it can close the card before acting. */
@Stable
class BloomState internal constructor() {
    /** 0 is folded into the button, 1 is open in the middle of the screen. Springs slightly past 1. */
    internal val progress = Animatable(0f)

    private var isClosing = false

    internal suspend fun open() {
        // The frames that first compose and draw the card are slow (about 55 ms each on a phone). A spring
        // started during them jumps past its start, so the card would appear half open instead of out of the
        // button. It is invisible at 0, so waiting for them costs nothing that can be seen.
        repeat(FRAMES_BEFORE_OPENING) { withFrameNanos { } }
        // Soft enough to see it bloom: 90% open after about 0.24 s, with a slight overshoot.
        progress.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 140f))
    }

    /** Shrinks the card back into its button. Returns false when it was already closing. */
    suspend fun close(): Boolean {
        if (isClosing) return false
        isClosing = true
        progress.animateTo(0f, spring(Spring.DampingRatioNoBouncy, stiffness = 260f, visibilityThreshold = 0.002f))
        return true
    }
}

@Composable
fun rememberBloomState(): BloomState = remember { BloomState() }

/**
 * A card that blooms out of the button at [origin] into the middle of the screen, over a dimmed
 * backdrop, and shrinks back into it when closed. A tap on the backdrop and the back button call
 * [onDismissRequest]; the caller then runs [BloomState.close].
 *
 * [origin] is the center of the button in root coordinates. When it is not known (after the screen
 * was recreated), the card grows from its own center.
 */
@Composable
fun BloomingCard(
    state: BloomState,
    origin: Offset,
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    LaunchedEffect(state) { state.open() }
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    // Composed after the screen's own back handling, so back closes the card first.
    BackHandler { currentOnDismissRequest() }

    val progress = state.progress
    val backdrop = backdropAlpha(MaterialTheme.colorScheme.isDark)
    // Where the card sits when open: measured before its own movement, so it stays put while animating.
    var cardCenter by remember { mutableStateOf(Offset.Unspecified) }
    val colors = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = backdrop * progress.value.coerceIn(0f, 1f)) }
            .pointerInput(Unit) { detectTapGestures { currentOnDismissRequest() } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 18.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .onGloballyPositioned { cardCenter = it.boundsInRoot().center }
                .graphicsLayer {
                    val amount = progress.value
                    val shown = amount.coerceIn(0f, 1f)
                    val scale = lerp(START_SCALE, 1f, amount)
                    scaleX = scale
                    scaleY = scale
                    if (origin.isSpecified && cardCenter.isSpecified) {
                        translationX = (origin.x - cardCenter.x) * (1f - amount)
                        translationY = (origin.y - cardCenter.y) * (1f - amount)
                    }
                    // Folded, the card is as round as the button it came from.
                    shape = RoundedCornerShape(lerp(size.minDimension / 2f, BloomCorner.toPx(), shown))
                    clip = true
                    alpha = (shown * 1.6f).coerceAtMost(1f)
                    shadowElevation = 24.dp.toPx() * shown
                }
                // Taps on the card itself must not reach the backdrop and close it.
                .pointerInput(Unit) { detectTapGestures { } }
                .semantics {
                    paneTitle = title
                    dismiss { currentOnDismissRequest(); true }
                }
                .ambientSheetBackground()
                .cardRim(colors.isDark)
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // The text appears once the card has room for it, rather than squeezed.
                        .graphicsLayer { alpha = ((progress.value - 0.35f) / 0.65f).coerceIn(0f, 1f) }
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    content = content
                )
            }
        }
    }
}

/** The same lit rim as the other glass: bright along the top edge, fading out down the sides. */
private fun Modifier.cardRim(isDark: Boolean): Modifier = drawWithCache {
    val line = HairlineWidth.toPx()
    val outline = BloomShape.createOutline(Size(size.width - line, size.height - line), layoutDirection, this)
    val light = Brush.verticalGradient(
        0f to specularEdge(isDark),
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
}.innerHighlight(BloomShape, isDark)
