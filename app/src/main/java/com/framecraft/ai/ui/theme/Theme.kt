package com.framecraft.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val ObsidianBg = Color(0xFF0A0D14)
val StudioSurface = Color(0xFF121722)
val StudioSurfaceElevated = Color(0xFF1B2333)
val StudioBorder = Color(0xFF283247)

val StudioAmber = Color(0xFFFFB300)
val StudioAmberSoft = Color(0xFF332400)
val StudioCyan = Color(0xFF22D3EE)
val StudioEmerald = Color(0xFF34D399)
val StudioCoral = Color(0xFFFB7185)

val TextPrimary = Color(0xFFF3F6FC)
val TextSecondary = Color(0xFF9AA7BD)

private val FrameCraftDarkColors = darkColorScheme(
    primary = StudioAmber,
    onPrimary = Color(0xFF1A1200),
    primaryContainer = StudioAmberSoft,
    onPrimaryContainer = Color(0xFFFFE082),
    secondary = StudioCyan,
    onSecondary = Color(0xFF002026),
    secondaryContainer = Color(0xFF083344),
    onSecondaryContainer = Color(0xFFA5F3FC),
    tertiary = StudioEmerald,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = StudioBorder,
    error = StudioCoral,
    onError = Color(0xFF2B060D)
)

private val FrameCraftTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun FrameCraftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FrameCraftDarkColors,
        typography = FrameCraftTypography,
        content = content
    )
}
