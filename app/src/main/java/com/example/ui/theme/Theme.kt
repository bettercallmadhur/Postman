package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.ThemeMode

@Immutable
data class GlassTokens(
    val isDark: Boolean,
    val surfaceFill: Color,
    val surfaceFillElevated: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val specularSheen: Color,
    val accentTint: Color,
    val accentBorder: Color,
    val sentBubbleStart: Color,
    val sentBubbleEnd: Color,
    val receivedBubble: Color,
    val ambientOrbPrimary: Color,
    val ambientOrbSecondary: Color,
    val divider: Color
)

private val DarkGlassTokens = GlassTokens(
    isDark = true,
    surfaceFill = Color(0x18FFFFFF),
    surfaceFillElevated = Color(0x26FFFFFF),
    borderTop = Color(0x47FFFFFF),
    borderBottom = Color(0x14FFFFFF),
    specularSheen = Color(0x33FFFFFF),
    accentTint = Color(0x3856CCF2),
    accentBorder = Color(0x887CE7FF),
    sentBubbleStart = Color(0x4D38BDF8),
    sentBubbleEnd = Color(0x402563EB),
    receivedBubble = Color(0x1CFFFFFF),
    ambientOrbPrimary = Color(0x2B38BDF8),
    ambientOrbSecondary = Color(0x226366F1),
    divider = Color(0x1AFFFFFF)
)

private val LightGlassTokens = GlassTokens(
    isDark = false,
    surfaceFill = Color(0xB8FFFFFF),
    surfaceFillElevated = Color(0xDCFFFFFF),
    borderTop = Color(0xFFFFFFFF),
    borderBottom = Color(0x220F172A),
    specularSheen = Color(0x99FFFFFF),
    accentTint = Color(0x240284C7),
    accentBorder = Color(0x660284C7),
    sentBubbleStart = Color(0xFF0284C7),
    sentBubbleEnd = Color(0xFF2563EB),
    receivedBubble = Color(0xCCFFFFFF),
    ambientOrbPrimary = Color(0x3838BDF8),
    ambientOrbSecondary = Color(0x28818CF8),
    divider = Color(0x140F172A)
)

val LocalGlassTokens = staticCompositionLocalOf { DarkGlassTokens }

private val PostmanDarkColorScheme = darkColorScheme(
    primary = GlacialCyan,
    onPrimary = Color(0xFF04131D),
    primaryContainer = Color(0xFF103147),
    onPrimaryContainer = Color(0xFFD5F4FF),
    secondary = Color(0xFFA5B4FC),
    onSecondary = Color(0xFF111827),
    tertiary = LiquidEmerald,
    onTertiary = Color(0xFF032318),
    background = ObsidianBg,
    onBackground = ObsidianInk,
    surface = ObsidianSurface,
    onSurface = ObsidianInk,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianInkMuted,
    outline = Color(0x33FFFFFF),
    error = LiquidRose,
    onError = Color(0xFF29060E)
)

private val PostmanLightColorScheme = lightColorScheme(
    primary = SapphireAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF082F49),
    secondary = Color(0xFF4F46E5),
    onSecondary = Color.White,
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = AlabasterBg,
    onBackground = AlabasterInk,
    surface = AlabasterSurface,
    onSurface = AlabasterInk,
    surfaceVariant = AlabasterSurfaceHigh,
    onSurfaceVariant = AlabasterInkMuted,
    outline = Color(0x260F172A),
    error = Color(0xFFE11D48),
    onError = Color.White
)

private val PostmanShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun PostmanTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
    val colorScheme = if (useDark) PostmanDarkColorScheme else PostmanLightColorScheme
    val glassTokens = if (useDark) DarkGlassTokens else LightGlassTokens

    CompositionLocalProvider(LocalGlassTokens provides glassTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PostmanTypography,
            shapes = PostmanShapes,
            content = content
        )
    }
}
