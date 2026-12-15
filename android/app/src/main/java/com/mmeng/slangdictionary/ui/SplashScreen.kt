package com.mmeng.slangdictionary.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mmeng.slangdictionary.R
import com.mmeng.slangdictionary.ui.components.RotatingGlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val REVEAL_MS = 350
private const val SHOWN_MS = 750L
private const val FADE_MS = 280
private const val LONGEST_WAIT_MS = 1_000L

/** The ring of ic_launcher_foreground.xml, on its 108 x 108 canvas. */
private const val BOOK_RING =
    "M38,29.3H42" +
        "C49,29.3 52.4,31.66 54,33.6" +
        "C55.6,31.66 59,29.3 66,29.3" +
        "H70A12.2,12.2 0 0 1 82.2,41.5" +
        "V62.5A12.2,12.2 0 0 1 70,74.7" +
        "H66C59,74.7 55.6,77.4 54,79.6" +
        "C52.4,77.4 49,74.7 42,74.7" +
        "H38A12.2,12.2 0 0 1 25.8,62.5" +
        "V41.5A12.2,12.2 0 0 1 38,29.3" +
        "Z"

private val BookShape = object : Shape {
    private val ring = PathParser().parsePathString(BOOK_RING).toPath()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val toSize = Matrix().apply { scale(size.width / 108f, size.height / 108f) }
        return Outline.Generic(Path().apply { addPath(ring); transform(toSize) })
    }
}

/**
 * Takes over from Android's own splash screen with the emblem in exactly the same place, adds the glow of
 * the search bar and the name, and fades into whatever is below it. Home is already loading there, so this
 * delays nothing but the view. A tap skips it.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val reveal = remember { Animatable(0f) }
    val opacity = remember { Animatable(1f) }
    val finished by rememberUpdatedState(onFinished)
    val scope = rememberCoroutineScope()

    suspend fun fadeOut() {
        opacity.animateTo(0f, tween(FADE_MS))
        finished()
    }
    LaunchedEffect(Unit) {
        awaitSmoothFrames()
        launch { reveal.animateTo(1f, tween(REVEAL_MS)) }
        delay(SHOWN_MS)
        fadeOut()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = opacity.value }
            .background(colorResource(R.color.obsidian))
            .pointerInput(Unit) { detectTapGestures { scope.launch { fadeOut() } } }
    ) {
        val emblem = Modifier.align(Alignment.Center).requiredSize(288.dp)
        RotatingGlow(BookShape, vividness = { 1f }, modifier = emblem.graphicsLayer { alpha = reveal.value }) {}
        Image(painterResource(R.drawable.splash_emblem), contentDescription = null, modifier = emblem)
        // The name goes below the emblem, in the lower half of the screen.
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }) {
            Spacer(Modifier.weight(1f))
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(top = 112.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.app_name), style = NameStyle)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.app_subtitle), style = SubtitleStyle)
            }
        }
    }
}

/**
 * Building Home holds up the first frames. Animating during that time would skip most of the animation,
 * so the still emblem stays until a few frames in a row arrive on time.
 */
private suspend fun awaitSmoothFrames() {
    withTimeoutOrNull(LONGEST_WAIT_MS) {
        var last = withFrameMillis { it }
        var smooth = 0
        while (smooth < 4) {
            val now = withFrameMillis { it }
            smooth = if (now - last <= 34) smooth + 1 else 0
            last = now
        }
    }
}

private val NameStyle = TextStyle(
    color = Color(0xFFF5F5F5),
    fontSize = 30.sp,
    lineHeight = 38.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 7.sp
)

// Burmese needs tall lines, or marks above and below the letters are cut off.
private val SubtitleStyle = TextStyle(color = Color(0xFFA0A0A0), fontSize = 15.sp, lineHeight = 28.sp)
