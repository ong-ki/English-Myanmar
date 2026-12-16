package com.mmeng.slangdictionary.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import com.mmeng.slangdictionary.ui.theme.isDark

private val Charcoal = arrayOf(0f to Color(0xFF141414), 1f to Color(0xFF141414))
/** A soft, cool light gray rather than paper white, so that white frosted glass shows against it. */
private val Mist = arrayOf(0f to Color(0xFFF4F4F5), 1f to Color(0xFFECECEE))

/** One soft pool of gray. Positions are fractions of the width and height. */
private class Orb(val color: Color, val x: Float, val y: Float, val radius: Float, val followsGlow: Boolean)

/** Neutral grays that only just lift the charcoal. */
private val DarkOrbs = listOf(
    Orb(Color(0xFF1B1B1B).copy(alpha = 0.80f), x = 0.06f, y = -0.07f, radius = 0.95f, followsGlow = true),
    Orb(Color(0xFF1B1B1B).copy(alpha = 0.80f), x = 1.02f, y = 0.16f, radius = 0.95f, followsGlow = true),
    Orb(Color(0xFF1B1B1B).copy(alpha = 0.80f), x = 0.22f, y = 0.88f, radius = 0.90f, followsGlow = false)
)

/** Pools of white light on the gray, which the glass above them picks up. */
private val LightOrbs = listOf(
    Orb(Color.White.copy(alpha = 0.75f), x = 0.06f, y = -0.07f, radius = 0.95f, followsGlow = true),
    Orb(Color.White.copy(alpha = 0.75f), x = 1.02f, y = 0.16f, radius = 0.95f, followsGlow = true),
    Orb(Color.White.copy(alpha = 0.60f), x = 0.22f, y = 0.88f, radius = 0.90f, followsGlow = false)
)

/**
 * The backdrop of every screen: a quiet gradient with three large, soft pools of gray that give the
 * glass something to refract. The upper two follow [glowCenter], a fraction of the height that is
 * read while drawing so that it can follow an animation; the third stays near the bottom.
 */
@Composable
fun Modifier.ambientBackground(glowCenter: () -> Float): Modifier {
    val isDark = MaterialTheme.colorScheme.isDark
    return drawWithCache {
        val base = Brush.verticalGradient(*(if (isDark) Charcoal else Mist))
        val orbs = (if (isDark) DarkOrbs else LightOrbs).map { it to softGlow(it.color, size.width * it.radius) }
        onDrawBehind {
            drawRect(base)
            for ((orb, brush) in orbs) {
                val radius = size.width * orb.radius
                val y = size.height * (orb.y + if (orb.followsGlow) glowCenter() else 0f)
                translate(size.width * orb.x, y) {
                    drawRect(brush, Offset(-radius, -radius), Size(radius * 2, radius * 2))
                }
            }
        }
    }
}

/**
 * The same colors for a floating card, which is shorter than the screen. Slightly see-through: the
 * dimmed screen behind it shows faintly, while the text on it stays as crisp as on the page.
 */
@Composable
fun Modifier.ambientSheetBackground(): Modifier {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.isDark
    return drawWithCache {
        val orbs = if (isDark) DarkOrbs else LightOrbs
        val radius = size.width * 0.8f
        val left = softGlow(orbs[0].color, radius)
        val right = softGlow(orbs[1].color, radius)
        onDrawBehind {
            drawRect(colors.surfaceContainerLow, alpha = if (isDark) 0.96f else 0.95f)
            translate(size.width * 0.05f, 0f) { drawCircle(left, radius, Offset.Zero) }
            translate(size.width, size.width * 0.35f) { drawCircle(right, radius, Offset.Zero) }
        }
    }
}

/** Centered on the origin. The S-shaped falloff leaves neither a hot spot nor a visible rim. */
private fun softGlow(color: Color, radius: Float): Brush {
    fun stop(at: Float, strength: Float) = at to color.copy(alpha = color.alpha * strength)
    return Brush.radialGradient(
        stop(0f, 1f), stop(0.15f, 0.95f), stop(0.3f, 0.79f), stop(0.45f, 0.58f),
        stop(0.6f, 0.35f), stop(0.75f, 0.15f), stop(0.88f, 0.04f), stop(1f, 0f),
        center = Offset.Zero,
        radius = radius
    )
}

/** Fades scrolling content out at the top and bottom, whatever background is behind it. */
fun Modifier.fadingEdges(top: Dp, bottom: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val topPx = top.toPx()
        val bottomPx = bottom.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.1f), 1f to Color.Black, endY = topPx
            ),
            size = Size(size.width, topPx),
            blendMode = BlendMode.DstIn
        )
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.1f), 1f to Color.Transparent, startY = size.height - bottomPx, endY = size.height
            ),
            topLeft = Offset(0f, size.height - bottomPx),
            size = Size(size.width, bottomPx),
            blendMode = BlendMode.DstIn
        )
    }
