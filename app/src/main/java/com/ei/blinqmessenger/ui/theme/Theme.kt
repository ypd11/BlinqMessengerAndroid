package com.ei.blinqmessenger.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = BlinqBlue,
    onPrimary = Color.White,
    secondary = BlinqBlueLight,
    onSecondary = BlinqInk,
    tertiary = BlinqMuted,
    background = BlinqPage,
    onBackground = BlinqInk,
    surface = BlinqSurface,
    onSurface = BlinqInk,
    surfaceVariant = Color(0xFFEAF2FB),
    onSurfaceVariant = BlinqMuted
)

@Composable
fun BlinqMessengerTheme(
    themeColor: String = "#1d9bf0",
    content: @Composable () -> Unit
) {
    val primary = parseThemeColor(themeColor)
    MaterialTheme(
        colorScheme = LightColorScheme.copy(
            primary = primary,
            secondary = lightThemeColor(primary),
            primaryContainer = lightThemeColor(primary),
            surfaceVariant = lightThemeColor(primary)
        ),
        typography = Typography,
        content = content
    )
}

private fun parseThemeColor(value: String): Color {
    val cleaned = value.trim().removePrefix("#")
    return runCatching {
        val rgb = cleaned.takeIf { it.length == 6 }?.toLong(16) ?: 0x1d9bf0
        Color(0xFF000000L or rgb)
    }.getOrDefault(BlinqBlue)
}

private fun lightThemeColor(color: Color): Color {
    return Color(
        red = color.red * 0.08f + 0.92f,
        green = color.green * 0.08f + 0.92f,
        blue = color.blue * 0.08f + 0.92f,
        alpha = 1f
    )
}
