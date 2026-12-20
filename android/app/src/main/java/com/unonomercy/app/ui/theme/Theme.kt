package com.unonomercy.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The game has ONE look: no light/dark mode and no dynamic colors.
// The Material components we have not restyled yet take their colors from here,
// so they stay readable on the crimson background.
private val UnoColorScheme = darkColorScheme(
    primary = UnoColors.Yellow,
    onPrimary = Color(0xFF17120A),
    secondary = UnoColors.Blue,
    onSecondary = Color.White,
    tertiary = UnoColors.Green,
    onTertiary = Color.White,

    background = UnoColors.Crimson,
    onBackground = Color.White,
    surface = UnoColors.CrimsonLight,
    onSurface = Color.White,
    surfaceVariant = UnoColors.Wine,
    onSurfaceVariant = UnoColors.SoftWhite,
    outline = Color(0xFFFFB9B3),

    // errors are yellow and bold in the wireframe: red would be unreadable on crimson
    error = UnoColors.Yellow,
    onError = Color(0xFF17120A),
    errorContainer = Color(0xFF3A000B),
    onErrorContainer = Color.White
)

@Composable
fun UNO_no_mercyTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = UnoColorScheme,
        typography = Typography,
        content = content
    )
}