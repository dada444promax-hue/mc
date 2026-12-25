package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioColorScheme = darkColorScheme(
    primary = StudioOrange,
    onPrimary = StudioBg,
    primaryContainer = StudioOrangeDark,
    onPrimaryContainer = StudioOrange,
    secondary = StudioTeal,
    onSecondary = StudioBg,
    tertiary = StudioPink,
    onTertiary = StudioBg,
    background = StudioBg,
    onBackground = StudioText,
    surface = StudioPanel,
    onSurface = StudioText,
    surfaceVariant = StudioPanel2,
    onSurfaceVariant = StudioMuted,
    outline = StudioBorder,
    outlineVariant = StudioBorderLight,
    error = StudioRed,
    onError = StudioBg
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StudioColorScheme,
        typography = Typography,
        shapes = StudioShapes,
        content = content
    )
}
