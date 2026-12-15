package com.mmeng.slangdictionary.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mmeng.slangdictionary.ui.theme.isDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class RadialMenuItem(
    val label: String,
    val icon: ImageVector,
    /** Shows a dot, for example while a filter is on. */
    val isActive: Boolean = false,
    /** Gets the center of the tapped button in root coordinates, for whatever opens to grow out of it. */
    val onClick: (origin: Offset) -> Unit
)

private val FabSize = 52.dp
private val ItemSize = 46.dp
private val EdgeMargin = 20.dp
private val ArcRadius = 156.dp

/** How long the open menu waits for a choice before it closes by itself. */
private const val AUTO_CLOSE_MS = 5_000L

/**
 * A floating button in the bottom-right corner that fans its items out over a quarter circle, from
 * straight up (90°) to straight left (180°), so nothing can reach past the screen edges.
 */
@Composable
fun RadialMenu(
    items: List<RadialMenuItem>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier
) {
    val progress = remember(items.size) { List(items.size) { Animatable(0f) } }
    LaunchedEffect(expanded, progress) {
        progress.forEachIndexed { index, item ->
            launch {
                if (expanded) {
                    delay(index * 35L)
                    item.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 340f))
                } else {
                    delay((progress.lastIndex - index) * 20L)
                    item.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium))
                }
            }
        }
    }
    // Lighter in the light theme, where a heavy black dim looks muddy.
    val scrimAlpha = if (MaterialTheme.colorScheme.isDark) 0.5f else 0.28f
    val scrim = animateFloatAsState(if (expanded) scrimAlpha else 0f, tween(220), label = "scrim")
    val iconRotation by animateFloatAsState(
        targetValue = if (expanded) 135f else 0f, // a plus turned by 135° is a ×
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "fabIcon"
    )

    // The animated values are only read while drawing; these change once, when something appears or is gone.
    val isScrimShown by remember { derivedStateOf { scrim.value > 0f } }

    // Closing the menu or leaving the screen cancels this, so every opening gets its full time.
    val currentOnExpandedChange by rememberUpdatedState(onExpandedChange)
    val accessibilityManager = LocalAccessibilityManager.current
    LaunchedEffect(expanded) {
        if (!expanded) return@LaunchedEffect
        // People who asked their phone for more time to act on controls get it here too.
        delay(accessibilityManager?.calculateRecommendedTimeoutMillis(AUTO_CLOSE_MS, containsControls = true) ?: AUTO_CLOSE_MS)
        currentOnExpandedChange(false)
    }

    BackHandler(enabled = expanded) { onExpandedChange(false) }

    Box(modifier.fillMaxSize()) {
        if (expanded || isScrimShown) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(Color.Black, alpha = scrim.value) }
                    .then(
                        if (expanded) {
                            Modifier.pointerInput(Unit) { detectTapGestures { onExpandedChange(false) } }
                        } else {
                            Modifier
                        }
                    )
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(EdgeMargin)
                .size(FabSize),
            contentAlignment = Alignment.Center
        ) {
            items.forEachIndexed { index, item ->
                val amount = progress[index]
                val isShown by remember(amount) { derivedStateOf { amount.value > 0.01f } }
                if (expanded || isShown) {
                    val degrees = 90.0 + 90.0 * index / (items.size - 1).coerceAtLeast(1)
                    val angle = degrees * PI / 180
                    RadialItem(
                        item = item,
                        backdrop = backdrop,
                        enabled = expanded,
                        modifier = Modifier
                            .offset {
                                val reach = ArcRadius.toPx() * amount.value
                                IntOffset(
                                    x = (cos(angle) * reach).roundToInt(),
                                    y = (-sin(angle) * reach).roundToInt() // screen y points down
                                )
                            }
                            .graphicsLayer {
                                val shown = amount.value.coerceIn(0f, 1f)
                                alpha = shown
                                scaleX = 0.4f + 0.6f * amount.value
                                scaleY = scaleX
                            }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(FabSize)
                    .shadow(10.dp, CircleShape)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .clickable(role = Role.Button) { onExpandedChange(!expanded) }
                    .semantics { contentDescription = if (expanded) "Close menu" else "Open menu" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { rotationZ = iconRotation }
                )
                if (!expanded && items.any { it.isActive }) ActiveDot(MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

@Composable
private fun RadialItem(
    item: RadialMenuItem,
    backdrop: GlassBackdrop,
    enabled: Boolean,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    // Read only when tapped, so a plain holder: as state it would recompose on every frame of the fan-out.
    val center = remember { ButtonCenter() }
    Box(modifier.size(ItemSize), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(ItemSize)
                .onGloballyPositioned { center.value = it.boundsInRoot().center }
                .liquidGlass(backdrop, CircleShape, tintAlpha = 0.72f, sheenAlpha = 0f, elevation = 10.dp)
                .clickable(enabled = enabled, role = Role.Button) { item.onClick(center.value) }
                .semantics { contentDescription = item.label },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            if (item.isActive) ActiveDot(colors.primary)
        }
        Text(
            text = item.label,
            color = colors.onSurface,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .offset(y = ItemSize / 2 + 12.dp)
                .wrapContentSize(unbounded = true)
                .background(colors.glassTint.copy(alpha = 0.82f), CircleShape)
                .border(HairlineWidth, specularEdge(colors.isDark), CircleShape)
                .padding(horizontal = 8.dp, vertical = 1.dp)
                .clearAndSetSemantics { } // the button already announces this
        )
    }
}

private class ButtonCenter {
    var value: Offset = Offset.Unspecified
}

@Composable
private fun ActiveDot(color: Color) {
    Box(
        Modifier
            .offset(x = 10.dp, y = (-10).dp)
            .size(9.dp)
            .background(color, CircleShape)
    )
}
