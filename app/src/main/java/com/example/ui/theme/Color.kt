package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Brand Professional Navy -> Sky Blue Gradient Palette
val DagusNavy = Color(0xFF0F4C81)
val DagusNavyDark = Color(0xFF09355C)
val DagusSky = Color(0xFF00A8E8)
val DagusSkyLight = Color(0xFFE0F4FD)
val DagusSkySoft = Color(0xFFF0F9FF)

// Neutrals & Surfaces (High-contrast retail POS clarity)
val DagusBackground = Color(0xFFF3F6FA)
val DagusSurface = Color(0xFFFFFFFF)
val DagusSurfaceVariant = Color(0xFFEAF0F6)
val DagusOutline = Color(0xFFD0DCE7)
val DagusInk = Color(0xFF0D1B2A)
val DagusInkMuted = Color(0xFF52657A)

// Semantic Status Accents
val EmeraldPrimary = Color(0xFF059669)
val EmeraldBright = Color(0xFF10B981)
val EmeraldContainer = Color(0xFFD1FAE5)
val EmeraldOnContainer = Color(0xFF064E3B)

val AmberWarning = Color(0xFFD97706)
val AmberContainer = Color(0xFFFEF3C7)
val AmberOnContainer = Color(0xFF78350F)

val RedCritical = Color(0xFFDC2626)
val RedContainer = Color(0xFFFEE2E2)
val RedOnContainer = Color(0xFF7F1D1D)

val DagusHeaderGradient = Brush.horizontalGradient(
    colors = listOf(DagusNavy, Color(0xFF0A6FB3), DagusSky)
)

val DagusCardGradient = Brush.linearGradient(
    colors = listOf(DagusNavy, DagusSky)
)

val DagusEmeraldGradient = Brush.horizontalGradient(
    colors = listOf(Color(0xFF047857), EmeraldBright)
)

// Yape Real-time Payment Alert Accents
val YapePurple = Color(0xFF742284)
val YapePurpleDeep = Color(0xFF4F1461)
val YapeTeal = Color(0xFF00D2A0)
val YapeContainer = Color(0xFFF3E8FF)
val YapeOnContainer = Color(0xFF4C1D95)

val YapeAlertGradient = Brush.horizontalGradient(
    colors = listOf(YapePurpleDeep, YapePurple)
)
