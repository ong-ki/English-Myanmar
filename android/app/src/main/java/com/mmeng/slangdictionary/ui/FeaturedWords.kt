package com.mmeng.slangdictionary.ui

import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.mmeng.slangdictionary.domain.FeaturedWord
import com.mmeng.slangdictionary.ui.components.CardShape
import com.mmeng.slangdictionary.ui.theme.BurmeseBodyStyle
import com.mmeng.slangdictionary.ui.theme.accentText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

/** From the start of one change to the start of the next. */
private const val CYCLE_MS = 4_000L

private const val SETTLE_MS = 180

/** How long one piece of text takes to sink into the whirlpool, and how much later the outermost starts. */
private const val SINK_MS = 700
private const val SINK_STAGGER_MS = 90
private const val EXIT_MS = SINK_MS + SINK_STAGGER_MS

/** How far around the center a piece travels on its way in. */
private const val SWIRL_DEGREES = 400f

/** Height of the whirlpool relative to its width: seen at an angle, it fits the wide, low text. */
private const val WHIRLPOOL_FLATNESS = 0.42f

private const val PIECE_MS = 780
private const val SPREAD_MS = 80

/** When each line starts to unfurl: the word first, then the slang, then the English & Burmese example. */
private val LINE_DELAYS_MS = listOf(0, 110, 220, 330)
private val ENTER_MS = LINE_DELAYS_MS.last() + SPREAD_MS + PIECE_MS

/** Size of the text, relative to its full size, where it unfurls from. */
private const val COMPACT = 0.35f

/** Sets off gently enough to follow, then lands softly. */
private val Unfurl = CubicBezierEasing(0.3f, 0.5f, 0.2f, 1f)

/** Drifts off, then is drawn in faster and faster. */
private val Sink = CubicBezierEasing(0.4f, 0.05f, 0.75f, 0.85f)

private fun unfurled(elapsedMs: Float) = Unfurl.transform((elapsedMs / PIECE_MS).coerceIn(0f, 1f))

/** Keeps the full 1.6x line height, which single-line text would otherwise trim away. */
private val HeadStyle = BurmeseBodyStyle.copy(fontSize = 19.sp, lineHeight = 31.sp)
private val DetailStyle = BurmeseBodyStyle.copy(fontSize = 14.sp, lineHeight = 23.sp)

/**
 * Three lines of plain text that move on to the next word every few seconds while [isCycling]:
 * the old text swirls down into its center like a whirlpool, and the new one unfurls from there.
 *
 * The text is measured once per word and only drawn during an animation, so nothing is laid out
 * again and nothing around it can move.
 */
@Composable
internal fun FeaturedWords(
    words: List<FeaturedWord>,
    index: Int,
    onIndexChange: (Int) -> Unit,
    isCycling: Boolean,
    onClick: (FeaturedWord) -> Unit,
    modifier: Modifier = Modifier
) {
    val word = words[index.mod(words.size)]
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val text = remember(word, colors, measurer, density) {
        FeaturedText(word, colors, measurer, lineGap = with(density) { 6.dp.toPx() })
    }

    val exit = remember { Animatable(0f) } // milliseconds since the text began to disappear
    val enter = remember { Animatable(0f) } // milliseconds since the text began to appear
    val currentIndex by rememberUpdatedState(index)
    val context = LocalContext.current
    LaunchedEffect(isCycling, words) {
        withRealDurations {
            if (!isCycling) {
                // Interrupted: the word that is showing goes straight back to its place.
                launch { exit.animateTo(0f, tween(SETTLE_MS)) }
                enter.animateTo(ENTER_MS.toFloat(), tween(SETTLE_MS))
                return@withRealDurations
            }
            var changedAt = SystemClock.uptimeMillis()
            exit.snapTo(0f)
            enter.snapTo(0f)
            enter.unfurl()
            if (words.size < 2 || context.isScreenReaderOn()) return@withRealDurations
            while (true) {
                delay(CYCLE_MS - (SystemClock.uptimeMillis() - changedAt))
                changedAt = SystemClock.uptimeMillis()
                exit.animateTo(EXIT_MS.toFloat(), tween(EXIT_MS, easing = LinearEasing))
                enter.snapTo(0f)
                exit.snapTo(0f)
                onIndexChange((currentIndex + 1).mod(words.size))
                enter.unfurl()
            }
        }
    }

    Box(modifier.fillMaxWidth()) {
        // Only the touch area has a shape. The text above it may swirl past the edges without being cut off.
        Spacer(
            Modifier
                .matchParentSize()
                .clip(CardShape)
                .clickable(onClickLabel = "Open this word", role = Role.Button) { onClick(word) }
                .semantics { contentDescription = text.spoken }
        )
        Spacer(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .height(with(density) { text.height.toDp() })
                .graphicsLayer() // redraws the text alone
                .drawBehind { drawFeaturedText(text, enterMs = enter.value, exitMs = exit.value) }
        )
    }
}

private fun DrawScope.drawFeaturedText(text: FeaturedText, enterMs: Float, exitMs: Float) {
    val center = Offset(size.width / 2, text.height / 2)
    for (line in text.lines) {
        // Only very large system fonts make a line wider than the screen.
        val fit = minOf(1f, size.width / line.width)
        // The whole line spreads together, so that words never run into each other; they only appear
        // one after another, from the middle outward.
        val spread = lerp(COMPACT, 1f, unfurled(enterMs - line.startMs))
        for (piece in line.pieces) {
            val shown = unfurled(enterMs - piece.startMs)
            val sunk = Sink.transform(((exitMs - SINK_STAGGER_MS * piece.reach) / SINK_MS).coerceIn(0f, 1f))
            val alpha = (shown * 1.3f).coerceAtMost(1f) * (1f - sunk * sunk)
            if (alpha <= 0f) continue

            // Each line starts a little nearer to the center of the text.
            val lift = (center.y - line.middleY) * 0.35f * (1f - shown)
            val fromCenter = Offset(piece.fromMiddle * fit * spread, piece.middleY + lift - center.y)
            val swirl = SWIRL_DEGREES * sunk
            val place = center + fromCenter.spiralIn(swirl, sunk)
            val scale = fit * lerp(COMPACT, 1f, shown) * lerp(1f, 0.2f, sunk)
            withTransform({
                translate(place.x, place.y)
                // Text turns less than it travels, which keeps it readable for longer.
                rotate(piece.tilt * (1f - shown) + swirl * 0.5f, Offset.Zero)
                scale(scale, scale, Offset.Zero)
            }) {
                val layout = piece.layout
                drawText(layout, topLeft = Offset(-layout.size.width / 2f, -layout.size.height / 2f), alpha = alpha)
            }
        }
    }
}

/** Moves a point around the center by [degrees] on a flattened circle that shrinks as [sunk] goes to 1. */
private fun Offset.spiralIn(degrees: Float, sunk: Float): Offset {
    val angle = degrees * PI.toFloat() / 180f
    val round = y / WHIRLPOOL_FLATNESS
    return Offset(
        x = x * cos(angle) - round * sin(angle),
        y = (x * sin(angle) + round * cos(angle)) * WHIRLPOOL_FLATNESS
    ) * (1f - sunk)
}

/**
 * Ignores a phone setting that speeds animations up or slows them down, since this one is timed to
 * be read. When animations are turned off altogether, they stay off.
 */
private suspend fun withRealDurations(block: suspend CoroutineScope.() -> Unit) {
    val isOff = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f
    withContext(if (isOff) EmptyCoroutineContext else RealDurations, block)
}

private object RealDurations : MotionDurationScale {
    override val scaleFactor = 1f
}

/** Runs at a steady pace; every piece then follows its own eased part of the timeline. */
private suspend fun Animatable<Float, *>.unfurl() {
    val left = ENTER_MS - value
    if (left > 0f) animateTo(ENTER_MS.toFloat(), tween(left.toInt(), easing = LinearEasing))
}

/** Text that changes by itself would keep interrupting a screen reader. */
private fun Context.isScreenReaderOn() =
    (getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true

/** Text that moves as one. Lines are only split at spaces, so stacked Burmese letters stay together. */
private class Piece(
    val layout: TextLayoutResult,
    /** Distance of its middle from the middle of the line. */
    val fromMiddle: Float,
    val middleY: Float,
    /** Degrees it leans at first, like a blade of a closed fan. */
    val tilt: Float,
    /** 0 in the middle of the line, 1 at its ends. */
    val reach: Float,
    val startMs: Float
)

private class FeaturedLine(val pieces: List<Piece>, val width: Float, val middleY: Float, val startMs: Float)

private class FeaturedText(word: FeaturedWord, colors: ColorScheme, measurer: TextMeasurer, lineGap: Float) {
    val lines: List<FeaturedLine>
    val height: Float
    val spoken = buildString {
        append("${word.entry.englishWord}, ${word.entry.burmeseWord}. ")
        append("${word.slang.term}: ${word.slang.context} ${word.example.english}")
        if (word.example.burmese.isNotBlank()) append(" ${word.example.burmese}")
    }

    init {
        fun words(text: String, color: Color) = text.split(' ').filter { it.isNotEmpty() }.map { Part(it, color) }
        val parts = buildList {
            add(
                listOf(
                    Part(word.entry.englishWord, colors.onBackground, FontWeight.SemiBold),
                    Part(" — ", colors.onSurfaceVariant),
                    Part(word.entry.burmeseWord, colors.onBackground)
                )
            )
            add(
                listOf(Part(word.slang.term, colors.accentText, FontWeight.Bold), Part(" · ", colors.onSurfaceVariant)) +
                    words(word.slang.context, colors.onSurfaceVariant)
            )
            add(words(word.example.english, colors.onBackground))
            val burmeseExample = word.example.burmese.trim()
            if (burmeseExample.isNotEmpty()) {
                add(words(burmeseExample, colors.onSurfaceVariant))
            }
        }
        var top = 0f
        lines = parts.mapIndexed { index, line ->
            val style = if (index == 0) HeadStyle else DetailStyle
            measureLine(line, style, measurer, top, LINE_DELAYS_MS[index.coerceAtMost(LINE_DELAYS_MS.lastIndex)], fans = index > 0)
                .also { (_, lineHeight) -> top += lineHeight + lineGap }
                .first
        }
        height = top - lineGap
    }

    private class Part(val text: String, val color: Color, val weight: FontWeight? = null)

    /** Measures the whole line for exact positions, then each part to draw on its own. */
    private fun measureLine(
        parts: List<Part>, style: TextStyle, measurer: TextMeasurer, top: Float, delayMs: Int, fans: Boolean
    ): Pair<FeaturedLine, Float> {
        val starts = mutableListOf<Int>()
        val whole = measurer.measure(
            text = buildAnnotatedString {
                parts.forEachIndexed { index, part ->
                    if (index > 0) append(' ')
                    starts += length
                    append(AnnotatedString(part.text, SpanStyle(fontWeight = part.weight)))
                }
            },
            style = style, softWrap = false, maxLines = 1
        )
        val width = whole.size.width.toFloat()
        val pieces = parts.mapIndexed { index, part ->
            // The color belongs to the style: drawing fades that, but not the colors of spans.
            val layout = measurer.measure(
                text = part.text, softWrap = false, maxLines = 1,
                style = style.copy(color = part.color, fontWeight = part.weight ?: style.fontWeight)
            )
            val fromMiddle = whole.getHorizontalPosition(starts[index], usePrimaryDirection = true) +
                layout.size.width / 2f - width / 2
            val reach = (abs(fromMiddle) / (width / 2)).coerceIn(0f, 1f)
            Piece(
                layout = layout,
                fromMiddle = fromMiddle,
                // Shares the line's baseline, since Burmese and Latin text differ in height.
                middleY = top + whole.firstBaseline - layout.firstBaseline + layout.size.height / 2f,
                tilt = if (fans) 9f * reach * sign(fromMiddle) else 0f,
                reach = reach,
                startMs = delayMs + SPREAD_MS * reach
            )
        }
        return FeaturedLine(pieces, width, top + whole.size.height / 2f, delayMs.toFloat()) to whole.size.height.toFloat()
    }
}
