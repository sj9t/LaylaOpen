package com.laylaopen.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB8AEFF),
    onPrimary = Color(0xFF221A55),
    primaryContainer = Color(0xFF3D3184),
    onPrimaryContainer = Color(0xFFE8E3FF),
    secondary = Color(0xFF8FD6C6),
    onSecondary = Color(0xFF06352D),
    secondaryContainer = Color(0xFF1D4A42),
    onSecondaryContainer = Color(0xFFB5EFE1),
    tertiary = Color(0xFFFFC98A),
    onTertiary = Color(0xFF4A2800),
    background = Color(0xFF0E1016),
    onBackground = Color(0xFFE8E6F0),
    surface = Color(0xFF12151F),
    onSurface = Color(0xFFE8E6F0),
    surfaceVariant = Color(0xFF232838),
    onSurfaceVariant = Color(0xFFC6C8D6),
    surfaceContainer = Color(0xFF171B27),
    surfaceContainerHigh = Color(0xFF1C2130),
    surfaceContainerHighest = Color(0xFF232838),
    outline = Color(0xFF5C6278),
    outlineVariant = Color(0xFF343A4D),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF5A1B1B),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF5B4BD6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE5DFFF),
    onPrimaryContainer = Color(0xFF1B1150),
    secondary = Color(0xFF2E7D6E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB5EFE1),
    onSecondaryContainer = Color(0xFF062E27),
    tertiary = Color(0xFF8A5200),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFBFAFF),
    onBackground = Color(0xFF1A1B22),
    surface = Color(0xFFFBFAFF),
    onSurface = Color(0xFF1A1B22),
    surfaceVariant = Color(0xFFE7E5F0),
    onSurfaceVariant = Color(0xFF474858),
    surfaceContainer = Color(0xFFF1EFF8),
    surfaceContainerHigh = Color(0xFFEBE9F4),
    surfaceContainerHighest = Color(0xFFE5E3EE),
    outline = Color(0xFF787887),
    outlineVariant = Color(0xFFC9C7D4),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

@Composable
fun LaylaOpenTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        content = content
    )
}
