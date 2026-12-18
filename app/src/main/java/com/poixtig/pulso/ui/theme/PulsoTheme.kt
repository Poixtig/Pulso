package com.poixtig.pulso.ui.theme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.border
import androidx.compose.foundation.background

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
    background = Color(0xFF0E1015),
    panelBg = Color(0xEB14171F),
    panelSidebar = Color(0xFF14171F),
    cardBg = Color(0xFF1C202B),
    cardFocusedBg = Color(0xFF282E3D),
    chipBg = Color(0x1AD8DDE6),
    selectedBg = Color(0x29D8DDE6),
    focusFill = Color(0xFF282E3D),
    focusBorder = Color(0xCCD8DDE6),
    focusText = Color(0xFFE4E7EE),
    textPrimary = Color(0xFFE4E7EE),
    textSecondary = Color(0xFFA6AEBF),
    textMuted = Color(0xFF8891A5),
    border = Color(0x1ED8DDE6),
    divider = Color(0x1AD8DDE6),
    douyinRed = Color(0xFFFE2C55),
    douyinCyan = Color(0xFFE4E7EE),
    replyBg = Color(0xFF1C202B)
)

val PulsoDouyinLightPalette = PulsoPalette(
    isDark = false,
    background = Color(0xFFDDE2E8),
    panelBg = Color(0xF5E6EAF0),
    panelSidebar = Color(0xFFD8DEE6),
    cardBg = Color(0xFFE5E9EF),
    cardFocusedBg = Color(0xFFD2D8E2),
    chipBg = Color(0xFFD7DCE4),
    selectedBg = Color(0xFFCCD2DC),
    focusFill = Color(0xFF1F242D),
    focusBorder = Color(0xCC161823),
    focusText = Color(0xFFF2F4F8),
    textPrimary = Color(0xFF161823),
    textSecondary = Color(0xFF424756),
    textMuted = Color(0xFF565B6B),
    border = Color(0x24161823),
    divider = Color(0x18161823),
    douyinRed = Color(0xFFFE2C55),
    douyinCyan = Color(0xFF1F242D),
    replyBg = Color(0xFFDCE1E8)
)

val LocalPulsoPalette = staticCompositionLocalOf { PulsoDouyinDarkPalette }

object PulsoColors {
    val Obsidian = Color(0xFF0E1015)
    val SurfaceElevated = Color(0xFF14171F)
    val SurfaceCapsule = Color(0xCC14171F)
    val GlassSurface = Color(0xCC14171F)
    val GlassPanel = Color(0xEB14171F)
    val GlassHighlight = Color(0x14FFFFFF)
    val ItemIdle = Color(0x14FFFFFF)
    val ItemSelected = Color(0x1FFFFFFF)
    val ItemFocused = Color(0x29FFFFFF)
    val ItemFocusedWhite = Color(0x29FFFFFF)
    val TextOnWhite = Color(0xFFE4E7EE)
    val BorderHairline = Color(0x18FFFFFF)
    val BorderFocused = Color(0xCCD8DDE6)
    val TextPrimary = Color(0xFFE4E7EE)
    val TextSecondary = Color(0xFFA6AEBF)
    val TextMuted = Color(0xFF8891A5)
    val ProgressTrack = Color(0x40D8DDE6)
    val ProgressFill = Color(0xFFE2E6EE)
    val CinemaRed = Color(0xFFFE2C55)
    val DouyinCyan = Color(0xFFEAECEF)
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

val LocalPulsoReduceMotion = staticCompositionLocalOf { false }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoTheme(mode: PulsoThemeMode = PulsoThemeMode.DARK, reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    val useDark = when (mode) {
        PulsoThemeMode.DARK -> true
        PulsoThemeMode.LIGHT -> false
        PulsoThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (useDark) PulsoDouyinDarkPalette else PulsoDouyinLightPalette
    val scheme = if (useDark) PulsoDarkScheme else PulsoLightScheme
    CompositionLocalProvider(LocalPulsoPalette provides palette, LocalPulsoReduceMotion provides reduceMotion) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}


val LocalPulsoGlassMode = androidx.compose.runtime.compositionLocalOf {
    com.poixtig.pulso.data.prefs.LiquidGlassMode.BALANCED
}

@androidx.compose.runtime.Composable
fun androidx.compose.ui.Modifier.pulsoTvOsGlass(
    shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    focused: Boolean = false
): androidx.compose.ui.Modifier {
    val mode = LocalPulsoGlassMode.current
    val dark = LocalPulsoPalette.current.isDark
    if (mode == com.poixtig.pulso.data.prefs.LiquidGlassMode.SOLID) {
        val solidBg = if (dark) Color(0xFF161823) else Color(0xFFE4E9F0)
        val solidRim = when {
            focused && dark -> Color(0xD9FFFFFF)
            focused -> Color(0xCC161823)
            dark -> Color(0x38FFFFFF)
            else -> Color(0x28161823)
        }
        return this
            .clip(shape)
            .background(solidBg, shape)
            .border(if (focused) 1.5.dp else 1.dp, solidRim, shape)
    }
    val bg = if (dark) {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(
                androidx.compose.ui.graphics.Color(0xFF141927).copy(alpha = mode.alphaTop),
                androidx.compose.ui.graphics.Color(0xFF0A0D16).copy(alpha = mode.alphaBottom)
            )
        )
    } else {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(
                androidx.compose.ui.graphics.Color(0xFFE6EBF1).copy(alpha = mode.alphaTop),
                androidx.compose.ui.graphics.Color(0xFFD5DCE5).copy(alpha = mode.alphaBottom)
            )
        )
    }
    val rim = if (focused) {
        if (dark) {
            androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(
                    androidx.compose.ui.graphics.Color(0xF2FFFFFF),
                    androidx.compose.ui.graphics.Color(0x55FFFFFF),
                    androidx.compose.ui.graphics.Color(0xB8FFFFFF)
                )
            )
        } else {
            androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(
                    androidx.compose.ui.graphics.Color(0xCC161823),
                    androidx.compose.ui.graphics.Color(0x44161823),
                    androidx.compose.ui.graphics.Color(0x99161823)
                )
            )
        }
    } else if (dark) {
        androidx.compose.ui.graphics.Brush.linearGradient(
            colors = listOf(
                androidx.compose.ui.graphics.Color.White.copy(alpha = mode.rimAlpha),
                androidx.compose.ui.graphics.Color(0x16FFFFFF),
                androidx.compose.ui.graphics.Color.White.copy(alpha = mode.rimAlpha * 0.52f)
            )
        )
    } else {
        androidx.compose.ui.graphics.Brush.linearGradient(
            colors = listOf(
                androidx.compose.ui.graphics.Color(0x48FFFFFF),
                androidx.compose.ui.graphics.Color(0x18161823),
                androidx.compose.ui.graphics.Color(0x28161823)
            )
        )
    }
    return this
        .clip(shape)
        .background(bg, shape)
        .then(
            run {
                val reduceMotion = LocalPulsoReduceMotion.current
                val glint = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(-0.6f) }
                androidx.compose.runtime.LaunchedEffect(focused, reduceMotion) {
                    if (focused && !reduceMotion) {
                        kotlinx.coroutines.delay(120L)
                        glint.snapTo(-0.5f)
                        glint.animateTo(1.5f, androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                    } else {
                        glint.snapTo(-0.6f)
                    }
                }
                val gp = glint.value
                androidx.compose.ui.Modifier.drawWithCache {
                    val topSheen = androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(
                            androidx.compose.ui.graphics.Color.White.copy(alpha = if (focused) 0.18f else 0.11f),
                            androidx.compose.ui.graphics.Color.Transparent
                        ),
                        startY = 0f,
                        endY = (size.height * 0.20f).coerceAtLeast(14f)
                    )
                    val bottomCaustic = androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(
                            androidx.compose.ui.graphics.Color.Transparent,
                            androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f)
                        ),
                        startY = (size.height * 0.78f).coerceAtLeast(0f),
                        endY = size.height
                    )
                    onDrawBehind {
                        drawRect(brush = topSheen)
                        drawRect(brush = bottomCaustic)
                        if (focused && gp > -0.45f && gp < 1.45f) {
                            val cx = size.width * gp
                            val sweep = androidx.compose.ui.graphics.Brush.linearGradient(
                                colors = listOf(
                                    androidx.compose.ui.graphics.Color.Transparent,
                                    androidx.compose.ui.graphics.Color(0x30FFFFFF),
                                    androidx.compose.ui.graphics.Color.Transparent
                                ),
                                start = androidx.compose.ui.geometry.Offset(cx - size.height * 0.7f, 0f),
                                end = androidx.compose.ui.geometry.Offset(cx + size.height * 0.7f, size.height)
                            )
                            drawRect(brush = sweep)
                        }
                    }
                }
            }
        )
        .border(if (focused) 1.5.dp else 1.dp, rim, shape)
}


@androidx.compose.runtime.Composable
fun androidx.compose.ui.Modifier.pulsoLiquidGlassBackdrop(active: Boolean): androidx.compose.ui.Modifier {
    val reduceMotion = LocalPulsoReduceMotion.current
    val dimAlpha = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (active) 0.56f else 0f,
        animationSpec = androidx.compose.animation.core.tween(if (reduceMotion) 0 else 160, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "plg_dim"
    ).value
    val backdropScale = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (active && !reduceMotion) 0.985f else 1f,
        animationSpec = androidx.compose.animation.core.tween(if (reduceMotion) 0 else 160, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "plg_scale"
    ).value
    if (dimAlpha < 0.01f) return this
    return this
        .graphicsLayer {
            scaleX = backdropScale
            scaleY = backdropScale
            alpha = (1f - dimAlpha * 0.45f).coerceIn(0.65f, 1f)
        }
}
