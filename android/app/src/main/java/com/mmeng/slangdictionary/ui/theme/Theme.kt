package com.mmeng.slangdictionary.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Neutral grays, as in the Claude app; only errors have a color. Every role is set, because Material fills in its own for the rest.

/** Black on a light gray page with white frosted glass. */
private val MonoLightColorScheme = lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE5E5E5),
    onPrimaryContainer = Color(0xFF111111),
    inversePrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF5F5F5F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDEDEDE),
    onSecondaryContainer = Color(0xFF111111),
    tertiary = Color(0xFF000000),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE5E5E5),
    onTertiaryContainer = Color(0xFF111111),
    background = Color(0xFFF2F2F3), // the light gray page that the white glass floats on
    onBackground = Color(0xFF111111),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFEBEBEB),
    onSurfaceVariant = Color(0xFF5F5F5F),
    surfaceTint = Color(0xFF000000),
    inverseSurface = Color(0xFF2B2B2B),
    inverseOnSurface = Color(0xFFF5F5F5),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFADCDC),
    onErrorContainer = Color(0xFF410A0A),
    outline = Color(0xFF7A7A7A),
    outlineVariant = Color(0xFFD6D6D6),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDCDCDC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF7F7F7),
    surfaceContainerHigh = Color(0xFFF2F2F2),
    surfaceContainerHighest = Color(0xFFEBEBEB)
)

/** White on charcoal. */
private val MonoDarkColorScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF404040),
    onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF000000),
    secondary = Color(0xFFA0A0A0),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF484848),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = Color(0xFFFFFFFF),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF404040),
    onTertiaryContainer = Color(0xFFFFFFFF),
    background = Color(0xFF141414),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF242424),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF2B2B2B),
    onSurfaceVariant = Color(0xFFA0A0A0),
    surfaceTint = Color(0xFFFFFFFF),
    inverseSurface = Color(0xFFF5F5F5),
    inverseOnSurface = Color(0xFF2B2B2B),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF000000),
    errorContainer = Color(0xFF5C1A1A),
    onErrorContainer = Color(0xFFFFDADA),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF404040),
    surfaceBright = Color(0xFF3A3A3A),
    surfaceDim = Color(0xFF141414),
    surfaceContainerLowest = Color(0xFF0F0F0F),
    surfaceContainerLow = Color(0xFF242424),
    surfaceContainer = Color(0xFF242424),
    surfaceContainerHigh = Color(0xFF2B2B2B),
    surfaceContainerHighest = Color(0xFF363636)
)

/** Whether the app's own theme is dark, which can differ from the phone's setting. */
val ColorScheme.isDark: Boolean get() = background.luminance() < 0.5f

/** For text that should stand out, such as slang terms. */
val ColorScheme.accentText: Color get() = tertiary

@Composable
fun MmEngSlangDictionaryTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) MonoDarkColorScheme else MonoLightColorScheme,
        typography = DictionaryTypography
    ) {
        // The screens draw their own backgrounds instead of using Surface, which would set this.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
    }
}
