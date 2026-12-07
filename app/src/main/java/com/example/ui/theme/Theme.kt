package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val RaissaDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = ObsidianBlack,
    primaryContainer = CardHighlight,
    onPrimaryContainer = ElectricBlue,
    secondary = NeonViolet,
    onSecondary = TextPrimary,
    secondaryContainer = ElevatedCard,
    onSecondaryContainer = DeepPurple,
    tertiary = DeepPurple,
    onTertiary = TextPrimary,
    background = ObsidianBlack,
    onBackground = TextPrimary,
    surface = DeepSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedCard,
    onSurfaceVariant = TextSecondary,
    outline = SubtleBorder,
    outlineVariant = CardHighlight,
    error = PeakRed,
    onError = TextPrimary,
)

val RaissaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun RaissaEqualizerTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = RaissaDarkColorScheme,
        typography = RaissaTypography,
        shapes = RaissaShapes,
        content = content,
    )
}
