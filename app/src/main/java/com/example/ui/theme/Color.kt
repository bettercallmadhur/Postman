package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// --- Obsidian Glass (Dark Palette) ---
val ObsidianBg = Color(0xFF070A12)
val ObsidianSurface = Color(0xFF0E1422)
val ObsidianSurfaceHigh = Color(0xFF151E31)
val ObsidianInk = Color(0xFFF8FAFC)
val ObsidianInkMuted = Color(0xFF94A3B8)
val GlacialCyan = Color(0xFF56CCF2)
val GlacialCyanBright = Color(0xFF8BE9FD)
val GlacialBlue = Color(0xFF2F80ED)
val LiquidEmerald = Color(0xFF34D399)
val LiquidRose = Color(0xFFFB7185)
val LiquidAmber = Color(0xFFFBBF24)

// --- Alabaster Crystal (Light Palette) ---
val AlabasterBg = Color(0xFFF2F6FC)
val AlabasterSurface = Color(0xFFFFFFFF)
val AlabasterSurfaceHigh = Color(0xFFE6EEF9)
val AlabasterInk = Color(0xFF0B1220)
val AlabasterInkMuted = Color(0xFF526077)
val SapphireAccent = Color(0xFF0284C7)
val SapphireDeep = Color(0xFF0369A1)

// Avatar gradient presets (calm, refined, editorial)
val AvatarGradients: List<Pair<Color, Color>> = listOf(
    Color(0xFF38BDF8) to Color(0xFF2563EB), // Glacial Blue
    Color(0xFF34D399) to Color(0xFF059669), // Mint Emerald
    Color(0xFFA78BFA) to Color(0xFF6366F1), // Iris Mist
    Color(0xFFF472B6) to Color(0xFFE11D48), // Rose Quartz
    Color(0xFFFBBF24) to Color(0xFFEA580C), // Amber Glow
    Color(0xFF2DD4BF) to Color(0xFF0284C7), // Seafoam Cyan
)

// Status card gradient presets
val StatusBackdropGradients: List<List<Color>> = listOf(
    listOf(Color(0xFF0F2027), Color(0xFF203A43), Color(0xFF2C5364)),
    listOf(Color(0xFF1A1C2C), Color(0xFF2D2B55), Color(0xFF4A3F78)),
    listOf(Color(0xFF0D2818), Color(0xFF14452F), Color(0xFF1B6B46)),
    listOf(Color(0xFF2B1224), Color(0xFF521D3A), Color(0xFF7C2D4F)),
    listOf(Color(0xFF102A43), Color(0xFF1E4E79), Color(0xFF0F766E)),
    listOf(Color(0xFF1F1C18), Color(0xFF3D3428), Color(0xFF6B5335)),
)
