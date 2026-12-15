package com.mmeng.slangdictionary.ui.components

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mmeng.slangdictionary.ui.theme.isDark

/** The content that glass surfaces float above. They draw a blurred copy of it behind themselves. */
@Stable
class GlassBackdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** Marks the content seen through the glass. Glass surfaces must be siblings of it, not children. */
fun Modifier.glassBackdrop(backdrop: GlassBackdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

/** Android can only blur live content from version 12; older phones get a nearly solid surface. */
private val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Paler than the surfaces around it, like light scattered inside frosted glass: white frost on the light gray page. */
val ColorScheme.glassTint: Color get() = if (isDark) Color(0xFF2B2B2B) else Color.White

/**
 * A translucent glass surface: blurred backdrop, tint, a crisp outline and a soft shadow. All of
 * it is drawn behind the content, so text and icons on top stay perfectly sharp.
 */
@Composable
fun Modifier.liquidGlass(
    backdrop: GlassBackdrop,
    shape: Shape,
    tint: Color = MaterialTheme.colorScheme.glassTint,
    tintAlpha: Float = 0.5f,
    elevation: Dp = 10.dp,
    blurRadius: Dp = 18.dp,
    /** Brightness of the light on the upper half; null picks one for the theme. */
    sheenAlpha: Float? = null
): Modifier {
    val isDark = MaterialTheme.colorScheme.isDark
    val blurred = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }

    val shadowColor = Color.Black.copy(alpha = if (isDark) 1f else 0.3f)
    val sheen = Color.White.copy(alpha = sheenAlpha ?: if (isDark) 0.06f else 0.35f)
    val fill = tint.copy(alpha = if (canBlur) tintAlpha else maxOf(tintAlpha, 0.95f))

    return this
        .shadow(elevation, shape, ambientColor = shadowColor, spotColor = shadowColor)
        .onGloballyPositioned { position = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            if (canBlur) {
                val radius = blurRadius.toPx()
                blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                val shift = backdrop.origin - position
                blurred.record {
                    translate(shift.x, shift.y) { drawLayer(backdrop.layer) }
                }
                drawLayer(blurred)
            }
            drawRect(fill)
            // Light caught by the upper half of the glass.
            drawRect(Brush.verticalGradient(0f to sheen, 0.5f to Color.Transparent))
        }
        .border(HairlineWidth, specularEdge(isDark), shape)
        .innerHighlight(shape, isDark)
}

/** A fainter second line just inside the top rim, where the glass catches the light again. */
internal fun Modifier.innerHighlight(shape: Shape, isDark: Boolean, strength: Float = 1f): Modifier = drawWithCache {
    val line = 0.5.dp.toPx()
    val inset = HairlineWidth.toPx() + line / 2 // the middle of the second line, right under the rim
    val inner = Size((size.width - inset * 2).coerceAtLeast(0f), (size.height - inset * 2).coerceAtLeast(0f))
    val outline = shape.createOutline(inner, layoutDirection, this)
    val light = Brush.verticalGradient(
        0f to Color.White.copy(alpha = (if (isDark) 0.06f else 0.75f) * strength),
        1f to Color.Transparent,
        endY = minOf(12.dp.toPx(), size.height / 2)
    )
    onDrawBehind {
        translate(inset, inset) { drawOutline(outline, light, style = Stroke(line)) }
    }
}

/** The hairline around floating glass: a little brighter than [hairline], as it catches more light. */
internal fun specularEdge(isDark: Boolean): Color = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.09f)
