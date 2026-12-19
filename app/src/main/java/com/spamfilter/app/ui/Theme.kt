package com.spamfilter.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BrandGreen = Color(0xFF087451)
val BrandGreenLight = Color(0xFF34D399)
val BrandNavy = Color(0xFF14263D)
val BrandRed = Color(0xFFDC2626)
val BrandAmber = Color(0xFFB45309)

private val LightColors = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF1E3A5F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBE7F5),
    onSecondaryContainer = Color(0xFF0F2440),
    tertiary = BrandAmber,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    background = Color(0xFFF3F6F8),
    onBackground = Color(0xFF14202E),
    surface = Color.White,
    onSurface = Color(0xFF14202E),
    surfaceVariant = Color(0xFFE8EEF3),
    onSurfaceVariant = Color(0xFF516173),
    outline = Color(0xFFB6C2CE),
    outlineVariant = Color(0xFFDCE4EB),
    error = BrandRed,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkColors = darkColorScheme(
    primary = BrandGreenLight,
    onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF065F46),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF9DBBE0),
    onSecondary = Color(0xFF0F2440),
    secondaryContainer = Color(0xFF243B59),
    onSecondaryContainer = Color(0xFFDBE7F5),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF3B2500),
    tertiaryContainer = Color(0xFF5B3A00),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF0E1722),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF16212E),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF223141),
    onSurfaceVariant = Color(0xFFA9B8C7),
    outline = Color(0xFF4A5B6D),
    outlineVariant = Color(0xFF2B3A4B),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

private val AmoledColors = DarkColors.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFF171717),
    outlineVariant = Color(0xFF262626),
    primaryContainer = Color(0xFF043D2C)
)

@Composable
fun SpamFilterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = when {
            amoled -> AmoledColors
            darkTheme -> DarkColors
            else -> LightColors
        },
        content = content
    )
}
