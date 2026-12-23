package com.pocketnoc.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object NocColors {
    val BgDark = Color(0xFF07070D)
    val SurfaceDark = Color(0xFF10111A)
    val SurfaceElevated = Color(0xFF171825)
    val SurfaceCard = Color(0xFF12131E)
    val NavBarDark = Color(0xFF0B0C14)
    val BorderSubtle = Color(0xFF26283B)
    val TrackDark = Color(0xFF1F2235)

    val NeonPink = Color(0xFFFF1744)
    val NeonPurple = Color(0xFF7C3AED)
    val NeonPurpleVibrant = Color(0xFF8B5CF6)
    val NeonPurpleLight = Color(0xFFA78BFA)
    val NeonBlue = Color(0xFF38BDF8)
    val NeonMint = Color(0xFF34D399)
    val NeonGreen = Color(0xFF22C55E)
    val NeonAmber = Color(0xFFF59E0B)
    val NeonRed = Color(0xFFEF4444)

    val ShieldPurple = Color(0xFF9333EA)
    val ShieldBlue = Color(0xFF3B82F6)
    val ShieldMint = Color(0xFF2DD4BF)

    val GreenTintBg = Color(0xFF0D231B)
    val AmberTintBg = Color(0xFF241B0E)
    val RedTintBg = Color(0xFF261218)
    val PurpleTintBg = Color(0xFF18142C)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val LogoGradient = Brush.linearGradient(
        colors = listOf(ShieldPurple, ShieldBlue, ShieldMint)
    )

    val ButtonGradient = Brush.horizontalGradient(
        colors = listOf(Color(0xFF7C3AED), Color(0xFF6D5DF6))
    )

    val PillPurpleGradient = Brush.horizontalGradient(
        colors = listOf(Color(0xFF8B5CF6), Color(0xFF6366F1))
    )
}
