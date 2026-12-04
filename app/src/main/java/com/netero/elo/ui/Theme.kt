package com.netero.elo.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF1F5F5B)
val TealDark = Color(0xFF143F3C)
val Coral = Color(0xFFE86A4A)
val Cream = Color(0xFFF7F4EE)
val Ink = Color(0xFF1E2422)
val Muted = Color(0xFF6B7471)
val SosRed = Color(0xFFD93025)

/** true quando o app está no modo noturno. */
val LocalDarkTheme = staticCompositionLocalOf { false }

private val EloLight = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E8E5),
    onPrimaryContainer = TealDark,
    secondary = Coral,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE1D8),
    onSecondaryContainer = Color(0xFF5A1D0E),
    background = Cream,
    onBackground = Ink,
    surface = Cream,
    onSurface = Ink,
    surfaceVariant = Color(0xFFECE7DF),
    onSurfaceVariant = Muted,
    surfaceTint = Teal,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE4DED5),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCFAF6),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFF1ECE4),
    error = SosRed,
    onError = Color.White,
    outline = Color(0xFFCFC8BD),
    outlineVariant = Color(0xFFE4DED5)
)

private val EloDark = darkColorScheme(
    primary = Color(0xFF7FCBC2),
    onPrimary = Color(0xFF003733),
    primaryContainer = Color(0xFF1F4F4B),
    onPrimaryContainer = Color(0xFFBDEBE4),
    secondary = Color(0xFFFFB59F),
    onSecondary = Color(0xFF5A1D0E),
    secondaryContainer = Color(0xFF5C2A1B),
    onSecondaryContainer = Color(0xFFFFDBD0),
    background = Color(0xFF111513),
    onBackground = Color(0xFFE2E6E3),
    surface = Color(0xFF111513),
    onSurface = Color(0xFFE2E6E3),
    surfaceVariant = Color(0xFF2A302E),
    onSurfaceVariant = Color(0xFFA9B2AE),
    surfaceTint = Color(0xFF7FCBC2),
    surfaceBright = Color(0xFF353B39),
    surfaceDim = Color(0xFF111513),
    // "Lowest" é usado como cor dos cartões e botões sobre o mapa
    surfaceContainerLowest = Color(0xFF1C2220),
    surfaceContainerLow = Color(0xFF171C1A),
    surfaceContainer = Color(0xFF1C2220),
    surfaceContainerHigh = Color(0xFF232927),
    surfaceContainerHighest = Color(0xFF2C3230),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF5C0A05),
    outline = Color(0xFF59615E),
    outlineVariant = Color(0xFF3A413F)
)

@Composable
fun isAppDark(): Boolean = when (AppSettings.theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun EloTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = if (dark) EloDark else EloLight, content = content)
    }
}
