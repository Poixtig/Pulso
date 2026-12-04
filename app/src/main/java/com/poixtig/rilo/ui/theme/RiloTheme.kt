package com.poixtig.rilo.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object RiloColors {
    val Obsidian = Color(0xFF0B0D12)
    val SurfaceElevated = Color(0xFF151922)
    val SurfaceCapsule = Color(0xCC14171F)
    val GlassSurface = Color(0xCC14171F)
    val GlassPanel = Color(0xEB10131B)
    val GlassHighlight = Color(0x1AFFFFFF)
    val ItemIdle = Color(0x1CFFFFFF)
    val ItemFocusedWhite = Color(0xF5FFFFFF)
    val TextOnWhite = Color(0xFF0E1013)
    val BorderHairline = Color(0x28FFFFFF)
    val BorderFocused = Color(0xF0FFFFFF)
    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFFB8C0CC)
    val TextMuted = Color(0xFF7B8494)
    val CinemaRed = Color(0xFFFF3B30)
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
@Composable
fun RiloTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RiloDarkScheme, content = content)
}
