package com.poixtig.pulso.ui.theme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

enum class PulsoThemeMode(val key: String, val label: String) {
    DARK("dark", "深色模式（抖音黑）"),
    LIGHT("light", "浅色模式（清爽白）"),
    SYSTEM("system", "跟随系统");
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: DARK }
}

data class PulsoPalette(
    val isDark: Boolean,
    val background: Color,
    val panelBg: Color,
    val panelSidebar: Color,
    val cardBg: Color,
    val cardFocusedBg: Color,
    val chipBg: Color,
    val selectedBg: Color,
    val focusFill: Color,
    val focusBorder: Color,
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

val PulsoDouyinDarkPalette = PulsoPalette(
    isDark = true,
    background = Color(0xFF161823),
    panelBg = Color(0xF51B1C24),
    panelSidebar = Color(0xFF161823),
    cardBg = Color(0x0FFFFFFF),
    cardFocusedBg = Color(0x29FFFFFF),
    chipBg = Color(0x14FFFFFF),
    selectedBg = Color(0x1FFFFFFF),
    focusFill = Color(0x29FFFFFF),
    focusBorder = Color(0xB8FFFFFF),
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

val PulsoDouyinLightPalette = PulsoPalette(
    isDark = false,
    background = Color(0xFFF6F7F9),
    panelBg = Color(0xFAFFFFFF),
    panelSidebar = Color(0xFFF1F2F6),
    cardBg = Color(0xFFF4F5F8),
    cardFocusedBg = Color(0xFFE5E8F0),
    chipBg = Color(0xFFEBECEF),
    selectedBg = Color(0xFFE0E3EC),
    focusFill = Color(0xFFDCDFE9),
    focusBorder = Color(0xCC161823),
    focusText = Color(0xFF161823),
    textPrimary = Color(0xFF161823),
    textSecondary = Color(0xFF4A4E60),
    textMuted = Color(0xFF828799),
    border = Color(0x22161823),
    divider = Color(0x16161823),
    douyinRed = Color(0xFFFE2C55),
    douyinCyan = Color(0xFF00B8B0),
    replyBg = Color(0xFFECEEF3)
)

val LocalPulsoPalette = staticCompositionLocalOf { PulsoDouyinDarkPalette }

object PulsoColors {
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
private val PulsoDarkScheme = darkColorScheme(
    primary = PulsoColors.TextPrimary, onPrimary = PulsoColors.Obsidian,
    background = PulsoColors.Obsidian, onBackground = PulsoColors.TextPrimary,
    surface = PulsoColors.SurfaceElevated, onSurface = PulsoColors.TextPrimary,
    surfaceVariant = PulsoColors.GlassSurface, onSurfaceVariant = PulsoColors.TextSecondary,
    border = PulsoColors.BorderHairline
)

@OptIn(ExperimentalTvMaterial3Api::class)
private val PulsoLightScheme = lightColorScheme(
    primary = Color(0xFF161823), onPrimary = Color.White,
    background = Color(0xFFF6F7F9), onBackground = Color(0xFF161823),
    surface = Color.White, onSurface = Color(0xFF161823),
    surfaceVariant = Color(0xFFF1F2F6), onSurfaceVariant = Color(0xFF4A4E60),
    border = Color(0x22161823)
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoTheme(mode: PulsoThemeMode = PulsoThemeMode.DARK, content: @Composable () -> Unit) {
    val useDark = when (mode) {
        PulsoThemeMode.DARK -> true
        PulsoThemeMode.LIGHT -> false
        PulsoThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (useDark) PulsoDouyinDarkPalette else PulsoDouyinLightPalette
    val scheme = if (useDark) PulsoDarkScheme else PulsoLightScheme
    CompositionLocalProvider(LocalPulsoPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}


fun androidx.compose.ui.Modifier.pulsoTvOsGlass(
    shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    focused: Boolean = false
): androidx.compose.ui.Modifier {
    val bg = androidx.compose.ui.graphics.Brush.verticalGradient(
        listOf(
            androidx.compose.ui.graphics.Color(0xDE1B202C),
            androidx.compose.ui.graphics.Color(0xEE0D1017)
        )
    )
    val rim = if (focused) {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(androidx.compose.ui.graphics.Color(0xF0FFFFFF), androidx.compose.ui.graphics.Color(0x88FFFFFF))
        )
    } else {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(androidx.compose.ui.graphics.Color(0x42FFFFFF), androidx.compose.ui.graphics.Color(0x12FFFFFF))
        )
    }
    return this
        .clip(shape)
        .background(bg, shape)
        .border(if (focused) 1.5.dp else 1.dp, rim, shape)
}
