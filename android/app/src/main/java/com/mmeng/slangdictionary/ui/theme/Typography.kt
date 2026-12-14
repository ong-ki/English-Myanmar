package com.mmeng.slangdictionary.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/**
 * Typography scale tuned specifically for Burmese (Myanmar Unicode) script legibility.
 * Every Burmese text style enforces a generous 1.6x line height so stacked sub-joined
 * consonants and upper/lower diacritics never clip vertically.
 */
private val BurmeseLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

@Suppress("DEPRECATION")
private val BurmesePlatformStyle = PlatformTextStyle(includeFontPadding = true)

val BurmeseDisplayStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Bold,
    fontSize = 28.sp,
    lineHeight = 45.sp, // 1.6x line height
    platformStyle = BurmesePlatformStyle,
    lineHeightStyle = BurmeseLineHeightStyle
)

val BurmeseTitleStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 19.sp,
    lineHeight = 31.sp, // 1.63x line height
    platformStyle = BurmesePlatformStyle,
    lineHeightStyle = BurmeseLineHeightStyle
)

val BurmeseBodyStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Normal,
    fontSize = 15.sp,
    lineHeight = 24.sp, // 1.6x line height
    platformStyle = BurmesePlatformStyle,
    lineHeightStyle = BurmeseLineHeightStyle
)

val DictionaryTypography = Typography(
    headlineMedium = BurmeseDisplayStyle,
    titleLarge = BurmeseTitleStyle,
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 26.sp // 1.62x line height
    ),
    bodyLarge = BurmeseBodyStyle,
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 23.sp // 1.64x line height
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 19.sp
    )
)
