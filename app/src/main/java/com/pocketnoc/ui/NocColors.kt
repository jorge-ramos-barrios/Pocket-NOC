package com.pocketnoc.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object NocColors {
    var isLightTheme by mutableStateOf(false)
    var isCompactMode by mutableStateOf(false)

    val BgDark: Color
        get() = if (isLightTheme) Color(0xFFF1F5F9) else Color(0xFF07070D)

    val SurfaceDark: Color
        get() = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF10111A)

    val SurfaceElevated: Color
        get() = if (isLightTheme) Color(0xFFE2E8F0) else Color(0xFF171825)

    val SurfaceCard: Color
        get() = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF12131E)

    val NavBarDark: Color
        get() = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF0B0C14)

    val BorderSubtle: Color
        get() = if (isLightTheme) Color(0xFFCBD5E1) else Color(0xFF26283B)

    val TrackDark: Color
        get() = if (isLightTheme) Color(0xFFE2E8F0) else Color(0xFF1F2235)

    val NeonPink: Color
        get() = if (isLightTheme) Color(0xFFE11D48) else Color(0xFFFF1744)

    val NeonPurple: Color
        get() = if (isLightTheme) Color(0xFF6D28D9) else Color(0xFF7C3AED)

    val NeonPurpleVibrant: Color
        get() = if (isLightTheme) Color(0xFF7C3AED) else Color(0xFF8B5CF6)

    val NeonPurpleLight: Color
        get() = if (isLightTheme) Color(0xFF5B21B6) else Color(0xFFA78BFA)

    val NeonBlue: Color
        get() = if (isLightTheme) Color(0xFF0284C7) else Color(0xFF38BDF8)

    val NeonMint: Color
        get() = if (isLightTheme) Color(0xFF059669) else Color(0xFF34D399)

    val NeonGreen: Color
        get() = if (isLightTheme) Color(0xFF16A34A) else Color(0xFF22C55E)

    val NeonAmber: Color
        get() = if (isLightTheme) Color(0xFFD97706) else Color(0xFFF59E0B)

    val NeonRed: Color
        get() = if (isLightTheme) Color(0xFFDC2626) else Color(0xFFEF4444)

    val ShieldPurple = Color(0xFF9333EA)
    val ShieldBlue = Color(0xFF3B82F6)
    val ShieldMint = Color(0xFF2DD4BF)

    val GreenTintBg: Color
        get() = if (isLightTheme) Color(0xFFECFDF5) else Color(0xFF0D231B)

    val AmberTintBg: Color
        get() = if (isLightTheme) Color(0xFFFFFBEB) else Color(0xFF241B0E)

    val RedTintBg: Color
        get() = if (isLightTheme) Color(0xFFFEF2F2) else Color(0xFF261218)

    val PurpleTintBg: Color
        get() = if (isLightTheme) Color(0xFFF5F3FF) else Color(0xFF18142C)

    val TextPrimary: Color
        get() = if (isLightTheme) Color(0xFF0F172A) else Color(0xFFF8FAFC)

    val TextSecondary: Color
        get() = if (isLightTheme) Color(0xFF475569) else Color(0xFF94A3B8)

    val TextMuted: Color
        get() = if (isLightTheme) Color(0xFF64748B) else Color(0xFF64748B)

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
