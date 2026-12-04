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
import kotlin.math.abs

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
fun RiloMiniLoader(modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val transition = rememberInfiniteTransition(label = "rilo_scene_a_vertical")
    val scrollPhase by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(720, easing = LinearEasing), RepeatMode.Restart),
        label = "vertical_sprocket"
    )
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val stripW = w * 0.44f; val stripH = h * 0.78f
        val left = (w - stripW) / 2f; val top = (h - stripH) / 2f
        val strokeW = (w * 0.055f).coerceAtLeast(1.6f)
        val radius = CornerRadius(stripW * 0.30f, stripW * 0.30f)
        drawRoundRect(RiloColors.TextPrimary.copy(alpha = 0.50f), Offset(left, top), Size(stripW, stripH), radius, style = Stroke(width = strokeW))
        drawLine(RiloColors.CinemaRed.copy(alpha = 0.78f), Offset(left + stripW + strokeW * 1.4f, top + stripH * 0.26f), Offset(left + stripW + strokeW * 1.4f, top + stripH * 0.74f), strokeW, StrokeCap.Round)
        clipRect(left + strokeW, top + stripH * 0.12f, left + stripW - strokeW, top + stripH * 0.88f) {
            val pitch = stripH / 3f; val tickW = stripW * 0.46f; val tickH = strokeW * 1.2f
            val tickLeft = left + (stripW - tickW) / 2f; val tickCr = CornerRadius(tickH / 2f, tickH / 2f)
            for (idx in 0..3) {
                val y = top + (idx - scrollPhase) * pitch + pitch * 0.25f
                val norm = ((y - top) / stripH).coerceIn(0f, 1f)
                val fade = (1f - abs(norm - 0.5f) * 2f).coerceIn(0.18f, 0.78f)
                drawRoundRect(RiloColors.TextPrimary.copy(alpha = fade), Offset(tickLeft, y), Size(tickW, tickH), tickCr)
            }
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
                if (lastNanos > 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phase = (phase + dt * 1.45f * speedMultiplier.coerceIn(0.6f, 5.0f)) % 1f
                }
                lastNanos = now
            }
        }
    }
    Canvas(modifier.size(width = width, height = height)) {
        val w = this.size.width; val h = this.size.height
        val stripW = w * 0.88f; val stripH = h * 0.66f
        val left = (w - stripW) / 2f; val top = (h - stripH) / 2f
        val strokeW = (h * 0.085f).coerceAtLeast(1.6f)
        val radius = CornerRadius(stripH * 0.34f, stripH * 0.34f)
        drawRoundRect(RiloColors.TextPrimary.copy(alpha = 0.48f), Offset(left, top), Size(stripW, stripH), radius, style = Stroke(width = strokeW))
        val accentAlpha = (0.72f + (speedMultiplier - 1f) * 0.12f).coerceIn(0.72f, 1.0f)
        drawLine(RiloColors.CinemaRed.copy(alpha = accentAlpha), Offset(left + stripW * 0.22f, top + stripH + strokeW * 1.35f), Offset(left + stripW * 0.78f, top + stripH + strokeW * 1.35f), strokeW, StrokeCap.Round)
        clipRect(left + strokeW, top + strokeW, left + stripW - strokeW, top + stripH - strokeW) {
            val pitch = stripW / 3f; val tickW = strokeW * 1.3f; val tickH = stripH * 0.46f
            val tickTop = top + (stripH - tickH) / 2f; val tickCr = CornerRadius(tickW / 2f, tickW / 2f)
            for (idx in -1..3) {
                val x = if (forward) left + (idx + phase) * pitch else left + (idx - phase + 1f) * pitch
                val norm = ((x - left) / stripW).coerceIn(0f, 1f)
                val fade = (1f - abs(norm - 0.5f) * 2f).coerceIn(0.18f, 0.92f)
                val c = if (speedMultiplier >= 2.5f && fade > 0.65f) RiloColors.CinemaRed.copy(alpha = fade) else RiloColors.TextPrimary.copy(alpha = fade)
                drawRoundRect(c, Offset(x, tickTop), Size(tickW, tickH), tickCr)
            }
        }
    }
}

@Composable
fun RiloNetworkBufferLoader(modifier: Modifier = Modifier, size: Dp = 22.dp) {
    var deg by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos > 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    deg = (deg + dt * 360f) % 360f
                }
                lastNanos = now
            }
        }
    }
    Canvas(modifier.size(size)) {
        val stroke = (this.size.minDimension * 0.115f).coerceAtLeast(2.2f)
        val inset = stroke / 2f
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        val tl = Offset(inset, inset)
        drawArc(RiloColors.TextPrimary.copy(alpha = 0.18f), 0f, 360f, false, tl, arcSize, style = Stroke(width = stroke))
        drawArc(RiloColors.CinemaRed, deg, 108f, false, tl, arcSize, style = Stroke(width = stroke, cap = StrokeCap.Round))
        drawArc(RiloColors.TextPrimary.copy(alpha = 0.65f), (deg + 195f) % 360f, 54f, false, tl, arcSize, style = Stroke(width = stroke * 0.85f, cap = StrokeCap.Round))
    }
}
