package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val DarkCinemaColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBlack,
    primaryContainer = CyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = StudioAmber,
    onSecondary = ObsidianBlack,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = StudioAmber,
    tertiary = EmeraldReady,
    onTertiary = ObsidianBlack,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldReady,
    error = CrimsonAlert,
    onError = TextPrimary,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonAlert,
    background = ObsidianBlack,
    onBackground = TextPrimary,
    surface = CinemaSlate,
    onSurface = TextPrimary,
    surfaceVariant = CinemaElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = CinemaSlate,
    surfaceContainer = CinemaElevated,
    surfaceContainerHigh = CinemaSurfaceHighest,
    outline = CinemaBorder,
    outlineVariant = CinemaBorder
)

val StreamVaultShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun StreamVaultTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkCinemaColorScheme,
        typography = StreamVaultTypography,
        shapes = StreamVaultShapes,
        content = content
    )
}
