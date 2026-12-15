package com.mmeng.slangdictionary.ui.components

import android.graphics.BlurMaskFilter
import android.os.Build
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mmeng.slangdictionary.audio.AudioPlaybackState
import com.mmeng.slangdictionary.ui.theme.BurmeseBodyStyle
import com.mmeng.slangdictionary.ui.theme.accentText
import com.mmeng.slangdictionary.ui.theme.isDark

val CardShape = RoundedCornerShape(16.dp)

/** The width of every glass edge: a hairline, so that the glass reads as thin. */
val HairlineWidth = 0.6.dp

/**
 * The edge of all glass: a hint of light in the dark theme, a hint of shade in the light one. Faint,
 * because many cards are on screen at once; the fill around it is fainter still.
 */
fun hairline(isDark: Boolean): Color = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)

/**
 * The glass used inside scrolling content: a nearly clear fill that lets the background show through,
 * a hairline edge and a lit top edge. It sits on the smooth background, where a live blur would look
 * the same but cost a redraw for every card.
 */
@Composable
fun Modifier.glassCard(shape: Shape = CardShape): Modifier {
    val isDark = MaterialTheme.colorScheme.isDark
    val fill = remember(isDark) {
        // Over the charcoal this ends near #1F1F1F, a step lighter than the page; over the light gray page,
        // near #F8F8F9, a frosted step lighter. Either way the text keeps its contrast.
        if (isDark) {
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.055f), Color.White.copy(alpha = 0.035f)))
        } else {
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.46f)))
        }
    }
    return this
        .softShadow(shape, isDark)
        .clip(shape)
        .background(fill)
        .border(HairlineWidth, hairline(isDark), shape)
        .innerHighlight(shape, isDark, strength = 0.6f)
}

/**
 * A shadow only around the shape. The usual elevation shadow would also show through these cards,
 * which have no opaque backdrop of their own. Blurred shapes need Android 9 or later.
 */
private fun Modifier.softShadow(shape: Shape, isDark: Boolean): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return this
    return drawWithCache {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val paint = Paint().apply {
            // Light and close, so that thin cards float just above the page rather than sit on a slab.
            color = if (isDark) Color.Black.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.05f)
            asFrameworkPaint().maskFilter = BlurMaskFilter(6.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        }
        onDrawBehind {
            clipPath(path, ClipOp.Difference) {
                translate(top = 2.dp.toPx()) { drawContext.canvas.drawPath(path, paint) }
            }
        }
    }
}

/** A press that sinks slightly, like a physical key. Apply it before the card's own background. */
@Composable
fun Modifier.sinkOnPress(interactions: MutableInteractionSource, pressedScale: Float = 0.975f): Modifier {
    val isPressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow),
        label = "press"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** A tappable [glassCard]. */
@Composable
fun Modifier.glassCardButton(shape: Shape = CardShape, onClick: () -> Unit): Modifier {
    val interactions = remember { MutableInteractionSource() }
    return this.sinkOnPress(interactions).glassCard(shape)
        .clickable(interactions, ripple(), role = Role.Button, onClick = onClick)
}

/** Tinted glass for controls that stand out. Light mode adds white below, to keep the text readable on color. */
@Composable
private fun Modifier.accentGlass(color: Color, fillAlpha: Float, edgeAlpha: Float): Modifier {
    val isDark = MaterialTheme.colorScheme.isDark
    val fill = if (isDark) color.copy(alpha = fillAlpha) else color.copy(alpha = 0.06f).compositeOver(Color.White.copy(alpha = 0.45f))
    return this.clip(CircleShape).background(fill).border(HairlineWidth, color.copy(alpha = edgeAlpha), CircleShape)
}

/** A small tag for slang terms and word types. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = colors.accentText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(colors.onSurface.copy(alpha = if (colors.isDark) 0.07f else 0.05f), CircleShape)
            .border(HairlineWidth, hairline(colors.isDark), CircleShape)
            .padding(horizontal = 9.dp, vertical = 1.dp)
    )
}

/** One choice in a group, such as a word type or the theme; or a plain action when never selected. */
@Composable
fun GlassChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: ImageVector? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val content = if (selected) colors.onPrimary else colors.onSurface
    val surface = if (selected) {
        Modifier.softShadow(CircleShape, colors.isDark).clip(CircleShape).background(colors.primary)
    } else {
        Modifier.glassCard(CircleShape)
    }
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .sinkOnPress(interactions, 0.95f)
            .then(surface)
            .selectable(selected, interactions, ripple(), role = Role.Button, onClick = onClick)
            // Sleek to look at; the touch target stays 48 dp all round.
            .heightIn(min = 32.dp)
            .padding(start = 12.dp, end = if (trailing == null) 12.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = content, modifier = Modifier.size(16.dp)) }
        Text(
            text = text,
            style = BurmeseBodyStyle.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        trailing?.invoke(this)
    }
}

/**
 * A slim pill-shaped button with a text label. [accented] is for the main action of a card: tinted glass
 * instead of the solid block of a Material button. [leading] replaces [icon] when the icon is animated.
 */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accented: Boolean = false,
    icon: ImageVector? = null,
    leading: @Composable (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val content = if (accented) colors.accentText else colors.onSurface
    val surface = if (accented) {
        Modifier.accentGlass(colors.primary, fillAlpha = 0.14f, edgeAlpha = 0.3f)
    } else {
        Modifier.glassCard(CircleShape)
    }
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .sinkOnPress(interactions, 0.95f)
            .then(surface)
            .clickable(interactions, ripple(), role = Role.Button, onClick = onClick)
            // Sleek to look at; the touch target stays 48 dp all round.
            .heightIn(min = 34.dp)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            leading?.invoke() ?: icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(16.dp)) }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (accented) FontWeight.SemiBold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** How big a round button inside a card looks; it still takes taps over 48 dp. */
private val IconButtonSize = 34.dp

/** A round glass button for use inside cards. */
@Composable
fun GlassIconButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accented: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val surface = if (accented) {
        Modifier.accentGlass(colors.primary, fillAlpha = 0.10f, edgeAlpha = 0.24f)
    } else {
        Modifier.glassCard(CircleShape)
    }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(IconButtonSize)
            .sinkOnPress(interactions, 0.9f)
            .then(surface)
            .clickable(interactions, ripple(), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides if (accented) colors.primary else colors.onSurfaceVariant, content = content)
    }
}

/** Plays one recording: a speaker, then a spinner while loading, then moving bars inside a pulse. */
@Composable
fun AudioButton(audioKey: String, label: String, state: AudioPlaybackState, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val isPlaying = state.isPlaying(audioKey)
    Box(modifier, contentAlignment = Alignment.Center) {
        if (isPlaying) PlayingPulse(Modifier.size(IconButtonSize))
        GlassIconButton(label = label, onClick = onPlay, accented = true) { AudioGlyph(audioKey, state) }
    }
}

@Composable
fun AudioGlyph(audioKey: String, state: AudioPlaybackState) {
    when {
        state.isPlaying(audioKey) -> Waveform()
        state is AudioPlaybackState.Loading && state.key == audioKey ->
            CircularProgressIndicator(Modifier.size(16.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
        else -> Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

fun AudioPlaybackState.isPlaying(key: String): Boolean = this is AudioPlaybackState.Playing && this.key == key

/** A ring that spreads out of the button and fades. Only composed while something plays. */
@Composable
private fun PlayingPulse(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val progress by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_100, easing = LinearOutSlowInEasing), RepeatMode.Restart),
        label = "pulse"
    )
    Spacer(
        modifier.drawBehind {
            val radius = size.minDimension / 2 * (1f + 0.36f * progress)
            drawCircle(color.copy(alpha = 0.16f * (1f - progress)), radius)
            drawCircle(color.copy(alpha = 0.5f * (1f - progress)), radius, style = Stroke(1.dp.toPx()))
        }
    )
}

@Composable
private fun Waveform() {
    val color = LocalContentColor.current
    val transition = rememberInfiniteTransition(label = "waveform")
    val bars = WAVE.map { (from, to, duration) ->
        transition.animateFloat(from, to, infiniteRepeatable(tween(duration), RepeatMode.Reverse), label = "bar")
    }
    Spacer(
        Modifier.size(width = 16.dp, height = 16.dp).drawBehind {
            val barWidth = 2.5.dp.toPx()
            val gap = (size.width - barWidth * bars.size) / (bars.size - 1)
            bars.forEachIndexed { index, bar ->
                val barHeight = size.height * bar.value
                drawRoundRect(
                    color = color,
                    topLeft = Offset(index * (barWidth + gap), (size.height - barHeight) / 2),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2)
                )
            }
        }
    )
}

private val WAVE = listOf(
    Triple(0.35f, 1f, 420), Triple(0.9f, 0.3f, 340), Triple(0.45f, 1f, 480), Triple(0.8f, 0.35f, 380)
)
