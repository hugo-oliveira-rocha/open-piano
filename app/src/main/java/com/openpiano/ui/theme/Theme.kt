package com.openpiano.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Fixed OpenPiano colours, navy with a warm amber as tertiary, so that the app looks the same on every phone.
// Every role that Material components read is set, so that none falls back to the purple baseline.
private val LightColors = lightColorScheme(
    primary = Color(0xFF3B5BA9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBE2FF),
    onPrimaryContainer = Color(0xFF0F1F4D),
    inversePrimary = Color(0xFFB2C5FF),
    secondary = Color(0xFF525B78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE2F9),
    onSecondaryContainer = Color(0xFF151B2C),
    tertiary = Color(0xFF8A5200),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDDB5),
    onTertiaryContainer = Color(0xFF2C1800),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF9F9FE),
    onBackground = Color(0xFF191C24),
    surface = Color(0xFFF9F9FE),
    onSurface = Color(0xFF191C24),
    surfaceVariant = Color(0xFFE1E3EF),
    onSurfaceVariant = Color(0xFF444856),
    surfaceTint = Color(0xFF3B5BA9),
    outline = Color(0xFF747887),
    outlineVariant = Color(0xFFC4C7D4),
    inverseSurface = Color(0xFF2E313A),
    inverseOnSurface = Color(0xFFF0F0F8),
    surfaceDim = Color(0xFFD9DAE2),
    surfaceBright = Color(0xFFF9F9FE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F3FA),
    surfaceContainer = Color(0xFFEDEEF5),
    surfaceContainerHigh = Color(0xFFE7E8F0),
    surfaceContainerHighest = Color(0xFFE1E3EC),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB2C5FF),
    onPrimary = Color(0xFF0F2A68),
    primaryContainer = Color(0xFF2C4478),
    onPrimaryContainer = Color(0xFFDBE2FF),
    inversePrimary = Color(0xFF3B5BA9),
    secondary = Color(0xFFBFC6E0),
    onSecondary = Color(0xFF283047),
    secondaryContainer = Color(0xFF3A4360),
    onSecondaryContainer = Color(0xFFDCE2F9),
    tertiary = Color(0xFFFFB454),
    onTertiary = Color(0xFF2B1B05),
    tertiaryContainer = Color(0xFF5C3D0C),
    onTertiaryContainer = Color(0xFFFFDDB5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0B0F1A),
    onBackground = Color(0xFFE3E5F0),
    surface = Color(0xFF0B0F1A),
    onSurface = Color(0xFFE3E5F0),
    surfaceVariant = Color(0xFF414761),
    onSurfaceVariant = Color(0xFFC3C7DA),
    surfaceTint = Color(0xFFB2C5FF),
    outline = Color(0xFF8D92A8),
    outlineVariant = Color(0xFF414761),
    inverseSurface = Color(0xFFE3E5F0),
    inverseOnSurface = Color(0xFF2B3040),
    surfaceDim = Color(0xFF0B0F1A),
    surfaceBright = Color(0xFF313851),
    surfaceContainerLowest = Color(0xFF070A13),
    surfaceContainerLow = Color(0xFF121826),
    surfaceContainer = Color(0xFF161D2F),
    surfaceContainerHigh = Color(0xFF1F2A44),
    surfaceContainerHighest = Color(0xFF2A3554),
)

@Composable
fun OpenPianoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}

/**
 * The dark scheme whatever the system mode, for the controls that float over the light sheet, so that standard
 * components and their popups need no colour overrides. Their navy background (`#1F2A44`) is
 * `surfaceContainerHigh`; a `Surface` of that colour also provides the matching content colour.
 */
@Composable
fun DockTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
