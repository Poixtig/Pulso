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
import androidx.compose.ui.graphics.asComposeRenderEffect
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
    background = Color(0xFF161823),
    panelBg = Color(0xF51B1C24),
    panelSidebar = Color(0xFF161823),
    cardBg = Color(0x0FFFFFFF),
    cardFocusedBg = Color(0x29FFFFFF),
    chipBg = Color(0x14FFFFFF),
    selectedBg = Color(0x1FFFFFFF),
    focusFill = Color(0x29FFFFFF),
    focusBorder = Color(0xB8FFFFFF),
    focusText = Color(0xFFF0F1F5),
    textPrimary = Color(0xFFF0F1F5),
    textSecondary = Color(0xADFFFFFF),
    textMuted = Color(0xB3FFFFFF),
    border = Color(0x14FFFFFF),
    divider = Color(0x14FFFFFF),
    douyinRed = Color(0xFFFE2C55),
    douyinCyan = Color(0xFFEAECEF),
    replyBg = Color(0xFF222430)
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
    val TextPrimary = Color(0xFFF0F1F5)
    val TextSecondary = Color(0xADFFFFFF)
    val TextMuted = Color(0xB3FFFFFF)
    val ProgressTrack = Color(0x40FFFFFF)
    val ProgressFill = Color(0xFFFFFFFF)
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
                        glint.snapTo(-0.5f)
                        glint.animateTo(1.5f, androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing))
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


private const val PULSO_AGSL_LENS_SHADER = """
    uniform shader content;
    uniform float2 resolution;
    uniform float strength;
    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
        float2 centered = uv - float2(0.5, 0.5);
        float dist = length(centered);
        float warp = 1.0 - strength * smoothstep(0.28, 0.72, dist);
        float2 refracted = (centered * warp + float2(0.5, 0.5)) * resolution;
        half4 col = content.eval(clamp(refracted, float2(0.0), resolution - float2(1.0)));
        return col;
    }
"""

@androidx.compose.runtime.Composable
fun androidx.compose.ui.Modifier.pulsoLiquidGlassBackdrop(active: Boolean): androidx.compose.ui.Modifier {
    if (LocalPulsoGlassMode.current == com.poixtig.pulso.data.prefs.LiquidGlassMode.SOLID) return this
    val blurRadius = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (active) 18f else 0f,
        animationSpec = androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "plg_blur"
    ).value
    val lensStrength = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (active) 0.035f else 0f,
        animationSpec = androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "plg_lens"
    ).value
    val cachedShader = androidx.compose.runtime.remember {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            runCatching { android.graphics.RuntimeShader(PULSO_AGSL_LENS_SHADER) }.getOrNull()
        } else null
    }
    if (!blurRadius.isFinite() || blurRadius < 1.5f) return this
    val safeR = blurRadius.coerceIn(1.5f, 20f)
    return this.graphicsLayer {
        renderEffect = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                val blur = android.graphics.RenderEffect.createBlurEffect(
                    safeR, safeR, android.graphics.Shader.TileMode.CLAMP
                )
                val sh = cachedShader
                if (sh != null && size.width > 1f && size.height > 1f && lensStrength > 0.002f) {
                    sh.setFloatUniform("resolution", size.width, size.height)
                    sh.setFloatUniform("strength", lensStrength.coerceIn(0f, 0.05f))
                    android.graphics.RenderEffect.createChainEffect(
                        android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "content"),
                        blur
                    ).asComposeRenderEffect()
                } else {
                    blur.asComposeRenderEffect()
                }
            } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.graphics.RenderEffect.createBlurEffect(
                    safeR, safeR, android.graphics.Shader.TileMode.CLAMP
                ).asComposeRenderEffect()
            } else null
        }.getOrNull()
    }
}
