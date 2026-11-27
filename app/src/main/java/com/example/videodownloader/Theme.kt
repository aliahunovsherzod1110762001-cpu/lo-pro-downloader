package com.example.videodownloader

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Brand colours, the same gradient as the app icon. */
val BrandIndigo = Color(0xFF4338CA)
val BrandCyan = Color(0xFF06B6D4)
val BrandGradient = Brush.linearGradient(listOf(BrandIndigo, BrandCyan))

private val LightColors = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF0891B2),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF083344),
    tertiaryContainer = Color(0xFFDCFCE7),
    onTertiaryContainer = Color(0xFF14532D),
    background = Color(0xFFF5F6FB),
    onBackground = Color(0xFF14152B),
    surface = Color.White,
    onSurface = Color(0xFF14152B),
    surfaceVariant = Color(0xFFEDEFF7),
    onSurfaceVariant = Color(0xFF5B5F7A),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF1F2F9),
    outline = Color(0xFFC9CCE0),
    error = Color(0xFFDC2626)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF3730A3),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF67E8F9),
    onSecondary = Color(0xFF083344),
    secondaryContainer = Color(0xFF155E75),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiaryContainer = Color(0xFF14532D),
    onTertiaryContainer = Color(0xFFDCFCE7),
    background = Color(0xFF0E0F1F),
    onBackground = Color(0xFFE7E8F5),
    surface = Color(0xFF17182C),
    onSurface = Color(0xFFE7E8F5),
    surfaceVariant = Color(0xFF25273F),
    onSurfaceVariant = Color(0xFFB4B7CF),
    surfaceContainerLow = Color(0xFF17182C),
    surfaceContainer = Color(0xFF1D1F35),
    outline = Color(0xFF3B3E5C),
    error = Color(0xFFF87171)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content
    )
}
