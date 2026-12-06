package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DagusLightColorScheme = lightColorScheme(
    primary = DagusNavy,
    onPrimary = Color.White,
    primaryContainer = DagusSkyLight,
    onPrimaryContainer = DagusNavyDark,
    secondary = DagusSky,
    onSecondary = Color.White,
    secondaryContainer = DagusSkySoft,
    onSecondaryContainer = DagusNavy,
    tertiary = EmeraldPrimary,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldOnContainer,
    error = RedCritical,
    onError = Color.White,
    errorContainer = RedContainer,
    onErrorContainer = RedOnContainer,
    background = DagusBackground,
    onBackground = DagusInk,
    surface = DagusSurface,
    onSurface = DagusInk,
    surfaceVariant = DagusSurfaceVariant,
    onSurfaceVariant = DagusInkMuted,
    outline = DagusOutline,
    outlineVariant = Color(0xFFE2E8F0)
)

val DagusShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun DagusPosTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DagusLightColorScheme,
        typography = DagusTypography,
        shapes = DagusShapes,
        content = content
    )
}
