package com.pocketnoc.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object NocColors {
    val BgDark = Color(0xFF07070B)
    val SurfaceDark = Color(0xFF11121A)
    val SurfaceElevated = Color(0xFF171924)
    val NavBarDark = Color(0xFF0D0E15)
    val BorderSubtle = Color(0xFF232634)

    val NeonPink = Color(0xFFFF1744)
    val NeonPurple = Color(0xFF7C3AED)
    val NeonPurpleLight = Color(0xFFA78BFA)
    val NeonBlue = Color(0xFF38BDF8)
    val NeonGreen = Color(0xFF22C55E)
    val NeonAmber = Color(0xFFF59E0B)
    val NeonRed = Color(0xFFEF4444)

    val GreenTintBg = Color(0xFF0E2219)
    val AmberTintBg = Color(0xFF241B0E)
    val RedTintBg = Color(0xFF261217)
    val PurpleTintBg = Color(0xFF171429)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val LogoGradient = Brush.linearGradient(
        colors = listOf(NeonPink, NeonPurple, NeonBlue, NeonGreen)
    )

    val ButtonGradient = Brush.horizontalGradient(
        colors = listOf(Color(0xFF7C3AED), Color(0xFF6366F1))
    )
}
