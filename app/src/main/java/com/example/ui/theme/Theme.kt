package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

private val DarkColorScheme = darkColorScheme(
    primary = BackpackPrimaryBrightBlue,
    onPrimary = Color.White,
    primaryContainer = BackpackDarkPillActive,
    onPrimaryContainer = BackpackDarkPillText,
    secondary = BackpackSkyAccent,
    onSecondary = Color.Black,
    background = BackpackDarkBg,
    onBackground = BackpackDarkTextMain,
    surface = BackpackDarkSurface,
    onSurface = BackpackDarkTextMain,
    surfaceVariant = BackpackDarkCardNested,
    onSurfaceVariant = BackpackDarkTextMuted,
    outline = BackpackDarkBorder
)

private val HighContrastDarkColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFFACC15),
    onSecondary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF09090B),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF18181B),
    onSurfaceVariant = Color(0xFFE4E4E7),
    outline = Color(0xFFFAFAFA)
)

private val LightColorScheme = lightColorScheme(
    primary = BackpackPrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = BackpackLightHeaderTint,
    onPrimaryContainer = BackpackPrimaryBlue,
    secondary = BackpackPrimaryBrightBlue,
    onSecondary = Color.White,
    background = BackpackLightBg,
    onBackground = BackpackLightTextMain,
    surface = BackpackLightSurface,
    onSurface = BackpackLightTextMain,
    surfaceVariant = BackpackLightHeaderTint,
    onSurfaceVariant = BackpackLightTextMuted,
    outline = BackpackLightCardBorder
)

private val HighContrastLightColorScheme = lightColorScheme(
    primary = Color(0xFF004E8C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6ECFF),
    onPrimaryContainer = Color(0xFF002B4E),
    secondary = Color(0xFF003B6F),
    onSecondary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF0F172A),
    outline = Color(0xFF0F172A)
)

private fun TextStyle.applyAccessibility(
    dyslexicFont: Boolean,
    lineHeightScale: Float
): TextStyle {
    val nextLineHeight: TextUnit = if (lineHeight.isSpecified && lineHeightScale > 1.01f) {
        (lineHeight.value * lineHeightScale).sp
    } else {
        lineHeight
    }
    val nextLetterSpacing: TextUnit = if (dyslexicFont) {
        val base = if (letterSpacing.isSpecified) letterSpacing.value else 0f
        (base + 0.65f).sp
    } else {
        letterSpacing
    }
    return copy(
        fontFamily = if (dyslexicFont) FontFamily.SansSerif else fontFamily,
        lineHeight = nextLineHeight,
        letterSpacing = nextLetterSpacing
    )
}

private fun buildAccessibleTypography(
    base: Typography,
    dyslexicFont: Boolean,
    lineSpacing: String
): Typography {
    val scale = when (lineSpacing) {
        "relaxed" -> 1.22f
        "loose" -> 1.45f
        else -> 1.0f
    }
    if (!dyslexicFont && scale <= 1.01f) return base
    return Typography(
        displayLarge = base.displayLarge.applyAccessibility(dyslexicFont, scale),
        displayMedium = base.displayMedium.applyAccessibility(dyslexicFont, scale),
        displaySmall = base.displaySmall.applyAccessibility(dyslexicFont, scale),
        headlineLarge = base.headlineLarge.applyAccessibility(dyslexicFont, scale),
        headlineMedium = base.headlineMedium.applyAccessibility(dyslexicFont, scale),
        headlineSmall = base.headlineSmall.applyAccessibility(dyslexicFont, scale),
        titleLarge = base.titleLarge.applyAccessibility(dyslexicFont, scale),
        titleMedium = base.titleMedium.applyAccessibility(dyslexicFont, scale),
        titleSmall = base.titleSmall.applyAccessibility(dyslexicFont, scale),
        bodyLarge = base.bodyLarge.applyAccessibility(dyslexicFont, scale),
        bodyMedium = base.bodyMedium.applyAccessibility(dyslexicFont, scale),
        bodySmall = base.bodySmall.applyAccessibility(dyslexicFont, scale),
        labelLarge = base.labelLarge.applyAccessibility(dyslexicFont, scale),
        labelMedium = base.labelMedium.applyAccessibility(dyslexicFont, scale),
        labelSmall = base.labelSmall.applyAccessibility(dyslexicFont, scale)
    )
}

@Composable
fun BackpackTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Preserve web app Backpack Blue identity
    highContrast: Boolean = false,
    dyslexicFont: Boolean = false,
    lineSpacing: String = "normal",
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        highContrast && darkTheme -> HighContrastDarkColorScheme
        highContrast && !darkTheme -> HighContrastLightColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val effectiveTypography = remember(dyslexicFont, lineSpacing) {
        buildAccessibleTypography(Typography, dyslexicFont, lineSpacing)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = effectiveTypography,
        content = content
    )
}
