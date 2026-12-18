package com.manting.player.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val LimeAccent = Color(0xFFC8F560)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFC8F560),
    onPrimary = Color(0xFF121600),
    primaryContainer = Color(0xFF2B3512),
    onPrimaryContainer = Color(0xFFDDF9A4),
    secondary = Color(0xFF9BD8C0),
    onSecondary = Color(0xFF082018),
    secondaryContainer = Color(0xFF1A2E28),
    onSecondaryContainer = Color(0xFFC2F2E1),
    tertiary = Color(0xFF9FB4FF),
    onTertiary = Color(0xFF0E1633),
    background = Color(0xFF0B0C0F),
    onBackground = Color(0xFFF2F4EF),
    surface = Color(0xFF111316),
    onSurface = Color(0xFFF2F4EF),
    surfaceVariant = Color(0xFF1C1F24),
    onSurfaceVariant = Color(0xFFA4AAB4),
    surfaceContainerLowest = Color(0xFF0B0C0F),
    surfaceContainerLow = Color(0xFF101215),
    surfaceContainer = Color(0xFF14171B),
    surfaceContainerHigh = Color(0xFF1B1E23),
    surfaceContainerHighest = Color(0xFF23272E),
    outline = Color(0xFF3B414B),
    outlineVariant = Color(0xFF242931),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0808)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF4D7C00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9F7A0),
    onPrimaryContainer = Color(0xFF172200),
    secondary = Color(0xFF3E6B5A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC8EEDD),
    onSecondaryContainer = Color(0xFF0A2119),
    tertiary = Color(0xFF4762B8),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF5F6F1),
    onBackground = Color(0xFF171A16),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF171A16),
    surfaceVariant = Color(0xFFE9EBE3),
    onSurfaceVariant = Color(0xFF5D645C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFBF7),
    surfaceContainer = Color(0xFFF0F2EB),
    surfaceContainerHigh = Color(0xFFEAEDE5),
    surfaceContainerHighest = Color(0xFFE4E7DE),
    outline = Color(0xFFB4B9AF),
    outlineVariant = Color(0xFFDCE0D6),
    error = Color(0xFFC0392B),
    onError = Color(0xFFFFFFFF)
)

@Composable
fun ManTingTheme(themeMode: String, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = Typography(),
        content = content
    )
}