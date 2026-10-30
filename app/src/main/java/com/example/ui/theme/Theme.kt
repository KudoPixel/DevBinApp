package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DevBinDarkColorScheme = darkColorScheme(
    primary = FlatPurple,
    onPrimary = Color.White,
    primaryContainer = FlatPurpleSurface,
    onPrimaryContainer = FlatPurpleBright,
    secondary = FlatBlue,
    onSecondary = Color.White,
    secondaryContainer = FlatBlueSurface,
    onSecondaryContainer = FlatBlueBright,
    tertiary = FlatGreen,
    onTertiary = Color(0xFF062118),
    tertiaryContainer = FlatGreenSurface,
    onTertiaryContainer = FlatGreenBright,
    background = DarkGrayBackground,
    onBackground = TextHighContrast,
    surface = DarkGraySurface,
    onSurface = TextHighContrast,
    surfaceVariant = DarkGraySurfaceElevated,
    onSurfaceVariant = TextMediumContrast,
    outline = DarkGrayBorder,
    error = FlatRedError,
    onError = Color.White
)

private val DevBinShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

@Composable
fun DevBinTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DevBinDarkColorScheme,
        typography = Typography,
        shapes = DevBinShapes,
        content = content
    )
}
