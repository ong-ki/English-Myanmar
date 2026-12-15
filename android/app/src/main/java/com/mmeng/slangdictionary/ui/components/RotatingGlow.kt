package com.mmeng.slangdictionary.ui.components

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.SweepGradient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.mmeng.slangdictionary.ui.theme.isDark
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.ceil

/**
 * Blue, violet, rose, coral and teal. The ring ends where it began, so there is no seam.
 */
private val RingColors = listOf(
    Color(0xFF3D8BFF), Color(0xFF7B61FF), Color(0xFFE65C9C), Color(0xFFFF7F66), Color(0xFF22C7C7), Color(0xFF3D8BFF)
).map { it.toArgb() }.toIntArray()

private const val IDLE_TURN_SECONDS = 9f
private const val VIVID_TURN_SECONDS = 4.5f

/** About 60 steps a second. The colors drift slowly, so more would only cost battery on a 120 Hz screen. */
private const val STEP_NANOS = 15_000_000L

/**
 * Surrounds [content] with a thin ring of slowly rotating colors that radiate outward: a bright halo
 * close to the edge, and a wide, faint bloom around it. Neither is drawn inside the shape.
 *
 * Glow and ring are drawn in layers of their own, below and above the content, so a turning ring
 * never redraws the content itself. [vividness] goes from 0, calm, to 1, bright and faster. [bloom]
 * is the strength of the wide part, for when there is text nearby that it should not tint.
 */
@Composable
fun RotatingGlow(
    shape: Shape,
    vividness: () -> Float,
    modifier: Modifier = Modifier,
    bloom: () -> Float = { 1f },
    content: @Composable BoxScope.() -> Unit
) {
    val angle = rememberRotation(vividness)
    val isDark = MaterialTheme.colorScheme.isDark
    Box(modifier) {
        Spacer(
            Modifier.matchParentSize().graphicsLayer().drawWithCache {
                val ring = RingShader(size)
                val outline = outlineOf(shape)
                // The ring covers the edge of the hole, so no gap shows between it and the glow.
                val hole = outlineOf(shape, inset = 0.5.dp.toPx())
                // How far each part may go past the edge.
                val haloReach = 26.dp.toPx()
                val bloomReach = 56.dp.toPx()
                val haloMask = glowMask(outline, hole, size, haloReach, strokeWidth = 5.dp.toPx(), blur = 8.dp.toPx())
                val bloomMask = glowMask(outline, hole, size, bloomReach, strokeWidth = 14.dp.toPx(), blur = 22.dp.toPx())
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                onDrawBehind {
                    paint.shader = ring.at(angle.value)
                    // The masks have no color of their own, so they take those of the ring.
                    drawIntoCanvas {
                        paint.alpha = (255 * bloom() * lerp(if (isDark) 0.55f else 0.6f, 0.8f, vividness())).toInt()
                        it.nativeCanvas.drawBitmap(bloomMask, -bloomReach, -bloomReach, paint)
                        paint.alpha = (255 * lerp(if (isDark) 0.7f else 0.75f, 1f, vividness())).toInt()
                        it.nativeCanvas.drawBitmap(haloMask, -haloReach, -haloReach, paint)
                    }
                }
            }
        )
        content()
        Spacer(
            Modifier.matchParentSize().graphicsLayer().drawWithCache {
                val ring = RingShader(size)
                val width = 1.dp.toPx()
                // Centered on the edge, so the rim of the glass does not show outside it at the corners.
                val path = outlineOf(shape)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = width
                }
                onDrawBehind {
                    paint.shader = ring.at(angle.value)
                    paint.alpha = (255 * lerp(0.95f, 1f, vividness())).toInt()
                    drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) }
                }
            }
        )
    }
}

/** Degrees, advancing by itself. Stands still when the phone has animations turned off. */
@Composable
private fun rememberRotation(vividness: () -> Float): State<Float> {
    val angle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val passed = now - last
                if (passed >= STEP_NANOS) {
                    last = now
                    // After a pause in the background, the ring goes on from where it stopped.
                    val seconds = passed.coerceAtMost(100_000_000L) / 1e9f
                    val turn = lerp(IDLE_TURN_SECONDS, VIVID_TURN_SECONDS, vividness())
                    angle.floatValue = (angle.floatValue + 360f * seconds / turn) % 360f
                }
            }
        }
    }
    return angle
}

/** A sweep gradient flattened to the shape's proportions, so colors also move evenly along a wide bar. */
private class RingShader(private val size: Size) {
    private val shader = SweepGradient(0f, 0f, RingColors, null)
    private val matrix = Matrix()

    fun at(degrees: Float) = shader.apply {
        matrix.setRotate(degrees)
        matrix.postScale(1f, size.height / size.width)
        matrix.postTranslate(size.width / 2, size.height / 2)
        setLocalMatrix(matrix)
    }
}

private fun CacheDrawScope.outlineOf(shape: Shape, inset: Float = 0f): android.graphics.Path {
    val inner = Size(size.width - inset * 2, size.height - inset * 2)
    val path = Path().apply { addOutline(shape.createOutline(inner, layoutDirection, this@outlineOf)) }
    return path.asAndroidPath().apply { offset(inset, inset) }
}

/**
 * The glow's softness as a picture, blurred only once and then reused for every frame. Everything
 * within [hole] is cleared, which keeps the colors out of the glass.
 */
private fun glowMask(
    outline: android.graphics.Path, hole: android.graphics.Path, size: Size, reach: Float, strokeWidth: Float, blur: Float
): Bitmap {
    val mask = Bitmap.createBitmap(
        ceil(size.width + reach * 2).toInt().coerceAtLeast(1), ceil(size.height + reach * 2).toInt().coerceAtLeast(1), Bitmap.Config.ALPHA_8
    )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        this.strokeWidth = strokeWidth
        maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
    }
    android.graphics.Canvas(mask).apply {
        translate(reach, reach)
        drawPath(outline, paint)
        drawPath(hole, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
    }
    return mask
}
