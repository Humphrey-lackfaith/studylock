package com.studylock.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF1F6E5C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC8EFE3),
    onPrimaryContainer = Color(0xFF062E25),
    secondary = Color(0xFF4B635B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE8E3),
    onSecondaryContainer = Color(0xFF13241F),
    tertiary = Color(0xFFB35C2E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDCC8),
    onTertiaryContainer = Color(0xFF3A1804),
    background = Color(0xFFF6F8F7),
    onBackground = Color(0xFF161D1B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF161D1B),
    surfaceVariant = Color(0xFFE7EEEC),
    onSurfaceVariant = Color(0xFF42504B),
    outline = Color(0xFFC2CECA),
    error = Color(0xFFBA1A1A)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF6DD4B8),
    onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF0B5142),
    onPrimaryContainer = Color(0xFFC8EFE3),
    secondary = Color(0xFFB2CCC3),
    onSecondary = Color(0xFF1E352E),
    secondaryContainer = Color(0xFF344B44),
    onSecondaryContainer = Color(0xFFDCE8E3),
    tertiary = Color(0xFFFFB68D),
    onTertiary = Color(0xFF562307),
    tertiaryContainer = Color(0xFF753816),
    onTertiaryContainer = Color(0xFFFFDCC8),
    background = Color(0xFF0F1614),
    onBackground = Color(0xFFE1E8E5),
    surface = Color(0xFF17201E),
    onSurface = Color(0xFFE1E8E5),
    surfaceVariant = Color(0xFF24302D),
    onSurfaceVariant = Color(0xFFB4C3BE),
    outline = Color(0xFF3D4C47),
    error = Color(0xFFFFB4AB)
)

@Composable
fun StudyLockTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content
    )
}
