package com.nexus.router.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object NexusSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object NexusRadius {
    val xs = 4.dp
    val sm = 6.dp
    val md = 8.dp
    val lg = 12.dp
}

data class NexusColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceSubtle: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentCyan: Color,
    val accentCyanSoft: Color,
    val signalEmerald: Color,
    val signalEmeraldSoft: Color,
    val telemetryAmber: Color,
    val telemetryAmberSoft: Color,
    val alertCrimson: Color,
    val alertCrimsonSoft: Color,
    val band5gIndigo: Color,
    val band5gIndigoSoft: Color
)

val NexusDarkColors = NexusColors(
    isDark = true,
    canvas = Color(0xFF0A0C0F),
    surface = Color(0xFF111419),
    surfaceElevated = Color(0xFF171C23),
    surfaceSubtle = Color(0xFF141820),
    hairline = Color(0xFF212733),
    hairlineStrong = Color(0xFF313B4C),
    textPrimary = Color(0xFFECF1F8),
    textSecondary = Color(0xFF98A4B5),
    textMuted = Color(0xFF637082),
    accentCyan = Color(0xFF00D4FF),
    accentCyanSoft = Color(0x1A00D4FF),
    signalEmerald = Color(0xFF00E5A0),
    signalEmeraldSoft = Color(0x1A00E5A0),
    telemetryAmber = Color(0xFFF5A623),
    telemetryAmberSoft = Color(0x1AF5A623),
    alertCrimson = Color(0xFFFF4D5E),
    alertCrimsonSoft = Color(0x1AFF4D5E),
    band5gIndigo = Color(0xFF818CF8),
    band5gIndigoSoft = Color(0x1A818CF8)
)

val NexusLightColors = NexusColors(
    isDark = false,
    canvas = Color(0xFFF3F5F8),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF8FAFC),
    surfaceSubtle = Color(0xFFEEF2F6),
    hairline = Color(0xFFDCE3EC),
    hairlineStrong = Color(0xFFBFCAD8),
    textPrimary = Color(0xFF0F1621),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF7B8798),
    accentCyan = Color(0xFF0284C7),
    accentCyanSoft = Color(0x140284C7),
    signalEmerald = Color(0xFF059669),
    signalEmeraldSoft = Color(0x14059669),
    telemetryAmber = Color(0xFFD97706),
    telemetryAmberSoft = Color(0x14D97706),
    alertCrimson = Color(0xFFDC2626),
    alertCrimsonSoft = Color(0x14DC2626),
    band5gIndigo = Color(0xFF4F46E5),
    band5gIndigoSoft = Color(0x144F46E5)
)
