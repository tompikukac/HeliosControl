package com.tompi.helioscontrol.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * Egyetlen piros árnyalatai a Helios szürkéivel:
 * - primary: aktív fokozat, csúszka, gombok
 * - primaryContainer: fejléc
 * - tertiary: piros szöveg a kártyákon
 * - secondaryContainer: a csúszka és a töltéscsíkok háttere
 */

internal val LightColors = lightColorScheme(
    primary = Color(0xFFC4323B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC4323B),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF575756),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E8E8),
    onSecondaryContainer = Color(0xFF1D1D1B),
    tertiary = Color(0xFFC4323B),
    onTertiary = Color.White,
    background = Color(0xFFF4F4F4),
    onBackground = Color(0xFF1D1D1B),
    surface = Color(0xFFF4F4F4),
    onSurface = Color(0xFF1D1D1B),
    onSurfaceVariant = Color(0xFF575756),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Color(0xFF575756),
    outlineVariant = Color(0xFFE8E8E8),
    error = Color(0xFF98232B),
    onError = Color.White,
    errorContainer = Color(0xFFFBE6E7),
    onErrorContainer = Color(0xFF98232B),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFCC444C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF8A262D),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFB5B5B3),
    onSecondary = Color(0xFF1D1D1B),
    secondaryContainer = Color(0xFF3A3A38),
    onSecondaryContainer = Color(0xFFF4F4F4),
    tertiary = Color(0xFFF6B7BB),
    onTertiary = Color(0xFF481A1D),
    background = Color(0xFF141413),
    onBackground = Color(0xFFF4F4F4),
    surface = Color(0xFF141413),
    onSurface = Color(0xFFF4F4F4),
    onSurfaceVariant = Color(0xFFB5B5B3),
    surfaceContainerHigh = Color(0xFF1D1D1B),
    surfaceContainerHighest = Color(0xFF1D1D1B),
    outline = Color(0xFFB5B5B3),
    outlineVariant = Color(0xFF3A3A38),
    error = Color(0xFFF6B7BB),
    onError = Color(0xFF481A1D),
    errorContainer = Color(0xFF481A1D),
    onErrorContainer = Color(0xFFF6B7BB),
)
