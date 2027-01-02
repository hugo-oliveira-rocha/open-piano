package com.openpiano.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The navy of the launcher icon: the control bar, and the text and selection on its white pill. */
internal val BrandNavy = Color(0xFF1F2A44)

/** The bright amber of the dark scheme, also used by name for what is lit in both system modes. */
internal val AmberOnDark = Color(0xFFFFB454)

// Fixed OpenPiano colours, navy with a warm amber as tertiary, so that the app looks the same on every phone.
// Every role that Material components read is set, so that none falls back to the purple baseline.
// The background is tinted and `surface` is the colour of the cards lying on it, in both modes.
private val LightColors = lightColorScheme(
    primary = Color(0xFF3B5BA9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBE2FF),
    onPrimaryContainer = Color(0xFF0F1F4D),
    inversePrimary = Color(0xFFB2C5FF),
    secondary = Color(0xFF525B78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCD7F6),
    onSecondaryContainer = Color(0xFF151B2C),
    tertiary = Color(0xFF8A5200),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDDB5),
    onTertiaryContainer = Color(0xFF2C1800),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFDDE6FA),
    onBackground = Color(0xFF191C24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF191C24),
    surfaceVariant = Color(0xFFE1E3EF),
    onSurfaceVariant = Color(0xFF444856),
    surfaceTint = Color(0xFF3B5BA9),
    outline = Color(0xFF747887),
    outlineVariant = Color(0xFFC4C7D4),
    inverseSurface = Color(0xFF2E313A),
    inverseOnSurface = Color(0xFFF0F0F8),
    surfaceDim = Color(0xFFD5DCEE),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F8FE),
    surfaceContainer = Color(0xFFF3F5FD),
    surfaceContainerHigh = Color(0xFFEEF1FB),
    surfaceContainerHighest = Color(0xFFE5E9F6),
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
    tertiary = AmberOnDark,
    onTertiary = Color(0xFF2B1B05),
    tertiaryContainer = Color(0xFF5C3D0C),
    onTertiaryContainer = Color(0xFFFFDDB5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF111A30),
    onBackground = Color(0xFFE3E5F0),
    surface = Color(0xFF1C2747),
    onSurface = Color(0xFFE3E5F0),
    surfaceVariant = Color(0xFF414761),
    onSurfaceVariant = Color(0xFFC3C7DA),
    surfaceTint = Color(0xFFB2C5FF),
    outline = Color(0xFF8D92A8),
    outlineVariant = Color(0xFF414761),
    inverseSurface = Color(0xFFE3E5F0),
    inverseOnSurface = Color(0xFF2B3040),
    surfaceDim = Color(0xFF111A30),
    surfaceBright = Color(0xFF36416A),
    surfaceContainerLowest = Color(0xFF0D1426),
    surfaceContainerLow = Color(0xFF18223E),
    surfaceContainer = Color(0xFF222D4E),
    surfaceContainerHigh = BrandNavy,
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
 * The dark scheme whatever the system mode, for the navy control bar under the light sheet, so that standard
 * components and their popups need no colour overrides. The bar's [BrandNavy] is `surfaceContainerHigh`; a `Surface`
 * of that colour also provides the matching content colour.
 */
@Composable
fun DockTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
