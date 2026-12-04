package com.poixtig.rilo.brand

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun RiloSplashScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val ribbonProgress = remember { Animatable(0f) }
    val legProgress = remember { Animatable(0f) }
    val sprocketAlpha = remember { Animatable(0f) }
    val fadeOut = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch { ribbonProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
        delay(180)
        launch { legProgress.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
        delay(160)
        sprocketAlpha.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
        delay(160)
        fadeOut.animateTo(0f, tween(150, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(modifier.fillMaxSize().background(RiloColors.Obsidian), contentAlignment = Alignment.Center) {
        val fullRibbon = remember { Path() }
        val trimRibbon = remember { Path() }
        val measure = remember { PathMeasure() }

        Canvas(Modifier.size(120.dp)) {
            val s = this.size.minDimension / 108f
            val a = fadeOut.value
            fullRibbon.reset()
            fullRibbon.moveTo(34f * s, 76f * s)
            fullRibbon.cubicTo(37f * s, 62f * s, 42f * s, 56f * s, 54f * s, 54f * s)
            fullRibbon.cubicTo(67f * s, 52f * s, 72f * s, 46f * s, 72f * s, 39f * s)
            fullRibbon.cubicTo(72f * s, 32f * s, 66f * s, 28f * s, 56f * s, 28f * s)
            fullRibbon.lineTo(38f * s, 28f * s)
            trimRibbon.reset()
            measure.setPath(fullRibbon, false)
            measure.getSegment(0f, measure.length * ribbonProgress.value.coerceIn(0f, 1f), trimRibbon, true)
            val stMain = Stroke(12f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val legEnd = Offset((53f + 15f * legProgress.value) * s, (55f + 21f * legProgress.value) * s)
            drawContext.canvas.save()
            drawContext.canvas.translate(2.8f * s, 2.2f * s)
            drawPath(trimRibbon, RiloColors.CinemaRed.copy(alpha = a), style = stMain)
            if (legProgress.value > 0.01f) drawLine(RiloColors.CinemaRed.copy(alpha = a), Offset(53f * s, 55f * s), legEnd, strokeWidth = 11.5f * s, cap = StrokeCap.Round)
            drawContext.canvas.restore()
            drawPath(trimRibbon, RiloColors.TextPrimary.copy(alpha = a), style = stMain)
            if (legProgress.value > 0.01f) drawLine(RiloColors.TextPrimary.copy(alpha = a), Offset(53f * s, 55f * s), legEnd, strokeWidth = 11.5f * s, cap = StrokeCap.Round)
            val sa = sprocketAlpha.value * a
            if (sa > 0.02f) {
                val spColor = RiloColors.Obsidian.copy(alpha = sa)
                val cr = CornerRadius(1.2f * s, 1.2f * s)
                listOf(40.5f, 48.5f, 56.5f).forEach { x -> drawRoundRect(spColor, Offset(x * s, 26f * s), Size(5f * s, 4f * s), cr) }
                drawRoundRect(spColor, Offset(34.5f * s, 67.5f * s), Size(4.2f * s, 4.2f * s), cr)
                drawRoundRect(spColor, Offset(39.5f * s, 58.5f * s), Size(4.2f * s, 4.2f * s), cr)
            }
        }
    }
}

/**
 * Scene A Loader ONLY: Vertical upward-scrolling film-strip capsule.
 * Used strictly for switching videos / fetching next feed batch / pre-first-frame startup.
 */
@Composable
fun RiloMiniLoader(modifier: Modifier = Modifier, size: Dp = 38.dp) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos == 0L) { lastNanos = now; return@withFrameNanos }
                val diff = now - lastNanos
                if (diff >= 16_000_000L) {
                    val dt = (diff / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phase = (phase + dt * 0.95f) % 1f
                    lastNanos = now
                }
            }
        }
    }
    Canvas(modifier.size(width = size * 1.25f, height = size * 0.55f)) {
        val cy = this.size.height / 2f
        val baseR = (this.size.height * 0.19f).coerceAtLeast(3.2f)
        val gap = this.size.width * 0.27f
        val startX = this.size.width / 2f - gap
        for (i in 0..2) {
            val wave = ((sin((phase * 2.0 * PI) - i * 0.85) + 1.0) * 0.5).toFloat()
            val r = baseR * (0.82f + 0.28f * wave)
            val alpha = 0.34f + 0.66f * wave
            val color = if (i == 1 && wave > 0.55f) RiloColors.CinemaRed.copy(alpha = alpha) else RiloColors.TextPrimary.copy(alpha = alpha)
            drawCircle(color = color, radius = r, center = Offset(startX + i * gap, cy))
        }
    }
}

/**
 * Scene B Loader ONLY: Horizontal film-timeline directional glide capsule.
 * Sibling design to Scene A (same 1.6dp silver hairline + cinema-red accent, zero generic circles).
 * Used strictly for mid-playback buffering, fast-forward/rewind, and dialog QR waiting.
 */
@Composable
fun RiloTimelineLoader(
    forward: Boolean = true,
    modifier: Modifier = Modifier,
    width: Dp = 44.dp,
    height: Dp = 20.dp,
    speedMultiplier: Float = 1.0f
) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(speedMultiplier) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos == 0L) { lastNanos = now; return@withFrameNanos }
                val diff = now - lastNanos
                if (diff >= 16_000_000L) {
                    val dt = (diff / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phase = (phase + dt * 1.45f * speedMultiplier.coerceIn(0.8f, 4.2f)) % 1f
                    lastNanos = now
                }
            }
        }
    }
    Canvas(modifier.size(width = width, height = height)) {
        val w = this.size.width; val h = this.size.height
        val strokeW = (h * 0.125f).coerceAtLeast(2.0f)
        val arm = h * 0.29f
        val cy = h / 2f
        val spacing = w * 0.26f
        val centerX = w / 2f
        for (i in 0..2) {
            val orderIdx = if (forward) i else (2 - i)
            val dist = abs(((phase * 3f - orderIdx + 3f) % 3f) - 1.0f)
            val glow = (1f - dist).coerceIn(0f, 1f)
            val alpha = 0.22f + 0.78f * glow
            val cx = centerX + (i - 1) * spacing
            val dir = if (forward) 1f else -1f
            val path = Path().apply {
                moveTo(cx - dir * arm * 0.55f, cy - arm)
                lineTo(cx + dir * arm * 0.45f, cy)
                lineTo(cx - dir * arm * 0.55f, cy + arm)
            }
            val useRed = glow > 0.62f && (speedMultiplier >= 1.5f || orderIdx == 2)
            val color = if (useRed) RiloColors.CinemaRed.copy(alpha = alpha) else RiloColors.TextPrimary.copy(alpha = alpha)
            drawPath(path, color = color, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun RiloNetworkBufferLoader(modifier: Modifier = Modifier, size: Dp = 22.dp) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos == 0L) { lastNanos = now; return@withFrameNanos }
                val diff = now - lastNanos
                if (diff >= 16_000_000L) {
                    val dt = (diff / 1_000_000_000f).coerceIn(0f, 0.05f)
                    t = (t + dt) % 1000f
                    lastNanos = now
                }
            }
        }
    }
    Canvas(modifier.size(size)) {
        val stroke = (this.size.minDimension * 0.11f).coerceAtLeast(2.0f)
        val inset = stroke / 2f
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        val tl = Offset(inset, inset)
        val startDeg = (t * 215f) % 360f
        val sweepDeg = 64f + 52f * ((sin(t * 2.6) + 1.0) * 0.5).toFloat()
        drawArc(RiloColors.TextPrimary.copy(alpha = 0.16f), 0f, 360f, false, tl, arcSize, style = Stroke(width = stroke))
        drawArc(RiloColors.CinemaRed, startDeg, sweepDeg, false, tl, arcSize, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}
