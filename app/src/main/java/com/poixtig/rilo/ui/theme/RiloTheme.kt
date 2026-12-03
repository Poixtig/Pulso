package com.poixtig.rilo.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object RiloColors {
    val Obsidian = Color(0xFF0E1013)
    val SurfaceElevated = Color(0xFF161920)
    val SurfaceCapsule = Color(0xCC12151B)
    val BorderHairline = Color(0x33FFFFFF)
    val BorderFocused = Color(0xE6FFFFFF)
    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFFA8B0BD)
    val TextMuted = Color(0xFF6E7685)
    val CinemaRed = Color(0xFFFF3B30)
}

@OptIn(ExperimentalTvMaterial3Api::class)
private val RiloDarkScheme = darkColorScheme(
    primary = RiloColors.CinemaRed, onPrimary = RiloColors.TextPrimary,
    background = RiloColors.Obsidian, onBackground = RiloColors.TextPrimary,
    surface = RiloColors.SurfaceElevated, onSurface = RiloColors.TextPrimary,
    surfaceVariant = RiloColors.SurfaceCapsule, onSurfaceVariant = RiloColors.TextSecondary,
    border = RiloColors.BorderHairline
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RiloDarkScheme, content = content)
}
