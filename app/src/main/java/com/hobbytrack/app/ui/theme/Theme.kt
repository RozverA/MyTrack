package com.hobbytrack.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Тема (SPEC раздел 1): тёмная, монохром + красный акцент.
 * Dot-matrix — только внутри приложения (FR-6.4: в виджете системный моноширинный).
 */
private val MonochromeRed = darkColorScheme(
    primary = Color(0xFFFF3B30),      // красный акцент
    onPrimary = Color(0xFF000000),
    secondary = Color(0xFFEDEDED),
    onSecondary = Color(0xFF000000),
    background = Color(0xFF000000),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFF9E9E9E),
    error = Color(0xFFFF3B30),
    onError = Color(0xFF000000),
    outline = Color(0xFF3A3A3A),
)

@Composable
fun HobbyTheme(content: @Composable () -> Unit) {
    // Приложение всегда тёмное по SPEC; isSystemInDarkTheme учитываем как fallback
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) MonochromeRed else MonochromeRed,
        typography = HobbyTypography,
        content = content,
    )
}
