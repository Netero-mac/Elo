package com.netero.elo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF1F5F5B)
val TealDark = Color(0xFF143F3C)
val Coral = Color(0xFFE86A4A)
val Cream = Color(0xFFF7F4EE)
val Ink = Color(0xFF1E2422)
val Muted = Color(0xFF6B7471)
val SosRed = Color(0xFFD93025)

private val EloColors = lightColorScheme(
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

@Composable
fun EloTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = EloColors, content = content)
}
