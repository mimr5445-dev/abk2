package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val EngineDarkColorScheme = darkColorScheme(
    primary = SignalAmber,
    onPrimary = OnSignalAmber,
    primaryContainer = SignalAmberSoft,
    onPrimaryContainer = SignalAmber,
    secondary = RadarCyan,
    onSecondary = OnRadarCyan,
    secondaryContainer = RadarCyanSoft,
    onSecondaryContainer = RadarCyan,
    tertiary = TelemetryEmerald,
    onTertiary = OnRadarCyan,
    tertiaryContainer = TelemetryEmeraldSoft,
    onTertiaryContainer = TelemetryEmerald,
    error = ThermalCrimson,
    onError = InkPrimary,
    errorContainer = ThermalCrimsonSoft,
    onErrorContainer = ThermalCrimson,
    background = ObsidianVoid,
    onBackground = InkPrimary,
    surface = ChassisDark,
    onSurface = InkPrimary,
    surfaceVariant = PanelGraphite,
    onSurfaceVariant = InkSecondary,
    surfaceContainerHigh = PanelElevated,
    outline = PanelBorder,
    outlineVariant = PanelGraphite
)

val EngineShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun EnginePreviewTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = EngineDarkColorScheme,
        typography = EngineTypography,
        shapes = EngineShapes,
        content = content
    )
}
