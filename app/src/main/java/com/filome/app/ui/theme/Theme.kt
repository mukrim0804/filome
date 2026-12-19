package com.filome.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Unified Design Tokens — MX Player UX x Cal.com Monochrome Aesthetic
 * Source of truth: DESIGN.md Section 8A
 */
object CalMediaColors {
    // Light Mode (Cal.com Core)
    val LightCanvas = Color(0xFFFFFFFF)
    val LightSurfaceSoft = Color(0xFFF8F9FA)
    val LightSurfaceCard = Color(0xFFF5F5F5)
    val LightSurfaceElevated = Color(0xFFFFFFFF)
    val LightSurfaceStrong = Color(0xFFE5E7EB)
    val LightPrimary = Color(0xFF111111)
    val LightPrimaryActive = Color(0xFF242424)
    val LightInk = Color(0xFF111111)
    val LightBody = Color(0xFF374151)
    val LightMuted = Color(0xFF6B7280)
    val LightMutedSoft = Color(0xFF898989)
    val LightHairline = Color(0xFFE5E7EB)
    val LightHairlineSoft = Color(0xFFF3F4F6)

    // Dark Mode (Cal.com Surface Dark Extension)
    val DarkCanvas = Color(0xFF101010)
    val DarkSurfaceSoft = Color(0xFF161618)
    val DarkSurfaceCard = Color(0xFF1A1A1A)
    val DarkSurfaceElevated = Color(0xFF242426)
    val DarkPrimary = Color(0xFFFFFFFF)
    val DarkPrimaryActive = Color(0xFFE5E7EB)
    val DarkInk = Color(0xFFFFFFFF)
    val DarkBody = Color(0xFFD4D4D8)
    val DarkMuted = Color(0xFFA1A1AA)
    val DarkMutedSoft = Color(0xFF71717A)
    val DarkHairline = Color(0xFF27272A)
    val DarkHairlineSoft = Color(0xFF1F1F22)

    // Fullscreen Video Player Stage (Always Dark)
    val PlayerCanvas = Color(0xFF000000)
    val PlayerScrimTop = Color(0xD1101010)
    val PlayerScrimBottom = Color(0xE6101010)
    val PlayerPanelBg = Color(0xF0101010)
    val PlayerPanelCard = Color(0xFF1A1A1A)
    val PlayerHairline = Color(0x1FFFFFFF)
    val PlayerControlBg = Color(0xB81A1A1A)
    val PlayerControlActive = Color(0xFFFFFFFF)
    val PlayerOnControlActive = Color(0xFF111111)
    val PlayerSeekTrack = Color(0x3DFFFFFF)
    val PlayerSeekBuffered = Color(0x73FFFFFF)
    val PlayerSeekProgress = Color(0xFFFFFFFF)
    val PlayerBookmarkDot = Color(0xB3FFFFFF)
    val PlayerBadgeBg = Color(0xD1101010)

    // Semantic & Sparingly Used Accents
    val BrandAccent = Color(0xFF3B82F6)
    val Success = Color(0xFF10B981)
    val Warning = Color(0xFFF59E0B)
    val Error = Color(0xFFEF4444)
}

@Immutable
data class CalSemanticPalette(
    val isDark: Boolean,
    val canvas: Color,
    val surfaceSoft: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val primary: Color,
    val onPrimary: Color,
    val ink: Color,
    val body: Color,
    val muted: Color,
    val mutedSoft: Color,
    val hairline: Color,
    val hairlineSoft: Color,
)

val LightCalPalette = CalSemanticPalette(
    isDark = false,
    canvas = CalMediaColors.LightCanvas,
    surfaceSoft = CalMediaColors.LightSurfaceSoft,
    surfaceCard = CalMediaColors.LightSurfaceCard,
    surfaceElevated = CalMediaColors.LightSurfaceElevated,
    primary = CalMediaColors.LightPrimary,
    onPrimary = Color.White,
    ink = CalMediaColors.LightInk,
    body = CalMediaColors.LightBody,
    muted = CalMediaColors.LightMuted,
    mutedSoft = CalMediaColors.LightMutedSoft,
    hairline = CalMediaColors.LightHairline,
    hairlineSoft = CalMediaColors.LightHairlineSoft,
)

val DarkCalPalette = CalSemanticPalette(
    isDark = true,
    canvas = CalMediaColors.DarkCanvas,
    surfaceSoft = CalMediaColors.DarkSurfaceSoft,
    surfaceCard = CalMediaColors.DarkSurfaceCard,
    surfaceElevated = CalMediaColors.DarkSurfaceElevated,
    primary = CalMediaColors.DarkPrimary,
    onPrimary = CalMediaColors.LightPrimary,
    ink = CalMediaColors.DarkInk,
    body = CalMediaColors.DarkBody,
    muted = CalMediaColors.DarkMuted,
    mutedSoft = CalMediaColors.DarkMutedSoft,
    hairline = CalMediaColors.DarkHairline,
    hairlineSoft = CalMediaColors.DarkHairlineSoft,
)

val LocalCalPalette = staticCompositionLocalOf { LightCalPalette }

val CalLightColorScheme = lightColorScheme(
    primary = CalMediaColors.LightPrimary,
    onPrimary = Color.White,
    background = CalMediaColors.LightCanvas,
    onBackground = CalMediaColors.LightInk,
    surface = CalMediaColors.LightCanvas,
    onSurface = CalMediaColors.LightInk,
    surfaceVariant = CalMediaColors.LightSurfaceCard,
    onSurfaceVariant = CalMediaColors.LightMuted,
    surfaceContainerLow = CalMediaColors.LightSurfaceSoft,
    surfaceContainer = CalMediaColors.LightSurfaceCard,
    surfaceContainerHigh = CalMediaColors.LightSurfaceElevated,
    outline = CalMediaColors.LightHairline,
    outlineVariant = CalMediaColors.LightHairlineSoft,
    error = CalMediaColors.Error,
    onError = Color.White,
)

val CalDarkColorScheme = darkColorScheme(
    primary = CalMediaColors.DarkPrimary,
    onPrimary = CalMediaColors.LightPrimary,
    background = CalMediaColors.DarkCanvas,
    onBackground = CalMediaColors.DarkInk,
    surface = CalMediaColors.DarkCanvas,
    onSurface = CalMediaColors.DarkInk,
    surfaceVariant = CalMediaColors.DarkSurfaceCard,
    onSurfaceVariant = CalMediaColors.DarkMuted,
    surfaceContainerLow = CalMediaColors.DarkSurfaceSoft,
    surfaceContainer = CalMediaColors.DarkSurfaceCard,
    surfaceContainerHigh = CalMediaColors.DarkSurfaceElevated,
    outline = CalMediaColors.DarkHairline,
    outlineVariant = CalMediaColors.DarkHairlineSoft,
    error = CalMediaColors.Error,
    onError = Color.White,
)

val CalMediaShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

object CalMediaTextStyles {
    val DisplayMd = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    )
    val TitleLg = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp,
    )
    val TitleMd = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    )
    val TitleSm = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    )
    val BodyMd = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    )
    val BodySm = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    )
    val Caption = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    )
    val Micro = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
    )
    val Button = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 14.sp,
    )
    val MonoTime = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    )
    val MonoHud = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    )
}

val CalMediaTypography = Typography(
    headlineMedium = CalMediaTextStyles.DisplayMd,
    titleLarge = CalMediaTextStyles.TitleLg,
    titleMedium = CalMediaTextStyles.TitleMd,
    titleSmall = CalMediaTextStyles.TitleSm,
    bodyLarge = CalMediaTextStyles.BodyMd,
    bodyMedium = CalMediaTextStyles.BodySm,
    bodySmall = CalMediaTextStyles.Caption,
    labelLarge = CalMediaTextStyles.Button,
    labelMedium = CalMediaTextStyles.Caption,
    labelSmall = CalMediaTextStyles.Micro,
)

@Composable
fun CalMediaTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkCalPalette else LightCalPalette
    val colorScheme = if (darkTheme) CalDarkColorScheme else CalLightColorScheme

    CompositionLocalProvider(LocalCalPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CalMediaTypography,
            shapes = CalMediaShapes,
            content = content,
        )
    }
}
