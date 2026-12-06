package com.poixtig.rilo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

enum class RiloThemeMode(val key: String, val label: String) {
    DARK("dark", "深色模式（抖音黑）"),
    LIGHT("light", "浅色模式（清爽白）"),
    SYSTEM("system", "跟随系统");
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: DARK }
}

data class RiloPalette(
    val isDark: Boolean,
    val background: Color,
    val panelBg: Color,
    val panelSidebar: Color,
    val cardBg: Color,
    val cardFocusedBg: Color,
    val chipBg: Color,
    val focusFill: Color,
    val focusText: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val border: Color,
    val divider: Color,
    val douyinRed: Color,
    val douyinCyan: Color,
    val replyBg: Color
)

val RiloDouyinDarkPalette = RiloPalette(
    isDark = true,
    background = Color(0xFF161823),
    panelBg = Color(0xF51B1C24),
    panelSidebar = Color(0xFF161823),
    cardBg = Color(0x0FFFFFFF),
    cardFocusedBg = Color(0x29FFFFFF),
    chipBg = Color(0x14FFFFFF),
    focusFill = Color(0x29FFFFFF),
    focusText = Color(0xFFFFFFFF),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xADFFFFFF),
    textMuted = Color(0x6BFFFFFF),
    border = Color(0x14FFFFFF),
    divider = Color(0x14FFFFFF),
    douyinRed = Color(0xFFFE2C55),
    douyinCyan = Color(0xFF25F4EE),
    replyBg = Color(0xFF222430)
)

val RiloDouyinLightPalette = RiloPalette(
    isDark = false,
    background = Color(0xFFF6F7F9),
    panelBg = Color(0xFAFFFFFF),
    panelSidebar = Color(0xFFF1F2F6),
    cardBg = Color(0xFFF4F5F8),
    cardFocusedBg = Color(0xFFFFF0F3),
    chipBg = Color(0xFFEAECEF),
    focusFill = Color(0xFFFE2C55),
    focusText = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF161823),
    textSecondary = Color(0xFF55596B),
    textMuted = Color(0xFF8A8F9E),
    border = Color(0x18161823),
    divider = Color(0x14161823),
    douyinRed = Color(0xFFFE2C55),
    douyinCyan = Color(0xFF00B8B0),
    replyBg = Color(0xFFF0F1F5)
)

val LocalRiloPalette = staticCompositionLocalOf { RiloDouyinDarkPalette }

/** Backward-compatible colors updated to authentic Douyin Crimson (#FE2C55) & Cyan (#25F4EE) */
object RiloColors {
    val Obsidian = Color(0xFF161823)
    val SurfaceElevated = Color(0xFF1B1C24)
    val SurfaceCapsule = Color(0xCC1B1C24)
    val GlassSurface = Color(0xCC1B1C24)
    val GlassPanel = Color(0xF51B1C24)
    val GlassHighlight = Color(0x14FFFFFF)
    val ItemIdle = Color(0x14FFFFFF)
    val ItemSelected = Color(0x1FFFFFFF)
    val ItemFocused = Color(0x29FFFFFF)
    val ItemFocusedWhite = Color(0x29FFFFFF)
    val TextOnWhite = Color(0xFFFFFFFF)
    val BorderHairline = Color(0x14FFFFFF)
    val BorderFocused = Color(0xB8FFFFFF)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xADFFFFFF)
    val TextMuted = Color(0x6BFFFFFF)
    val ProgressTrack = Color(0x40FFFFFF)
    val ProgressFill = Color(0xFFFFFFFF)
    val CinemaRed = Color(0xFFFE2C55)
    val DouyinCyan = Color(0xFF25F4EE)
}

@OptIn(ExperimentalTvMaterial3Api::class)
private val RiloDarkScheme = darkColorScheme(
    primary = RiloColors.CinemaRed, onPrimary = RiloColors.TextPrimary,
    background = RiloColors.Obsidian, onBackground = RiloColors.TextPrimary,
    surface = RiloColors.SurfaceElevated, onSurface = RiloColors.TextPrimary,
    surfaceVariant = RiloColors.GlassSurface, onSurfaceVariant = RiloColors.TextSecondary,
    border = RiloColors.BorderHairline
)

@OptIn(ExperimentalTvMaterial3Api::class)
private val RiloLightScheme = lightColorScheme(
    primary = Color(0xFFFE2C55), onPrimary = Color.White,
    background = Color(0xFFF6F7F9), onBackground = Color(0xFF161823),
    surface = Color.White, onSurface = Color(0xFF161823),
    surfaceVariant = Color(0xFFF1F2F6), onSurfaceVariant = Color(0xFF55596B),
    border = Color(0x18161823)
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloTheme(mode: RiloThemeMode = RiloThemeMode.DARK, content: @Composable () -> Unit) {
    val isDark = when (mode) {
        RiloThemeMode.DARK -> true
        RiloThemeMode.LIGHT -> false
        RiloThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (isDark) RiloDouyinDarkPalette else RiloDouyinLightPalette
    CompositionLocalProvider(LocalRiloPalette provides palette) {
        MaterialTheme(colorScheme = if (isDark) RiloDarkScheme else RiloLightScheme, content = content)
    }
}
