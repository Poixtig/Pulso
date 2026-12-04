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

            // Coral-red offset shadow
            drawContext.canvas.save()
            drawContext.canvas.translate(2.8f * s, 2.2f * s)
            drawPath(trimRibbon, RiloColors.CinemaRed.copy(alpha = a), style = stMain)
            if (legProgress.value > 0.01f) {
                drawLine(RiloColors.CinemaRed.copy(alpha = a), Offset(53f * s, 55f * s), legEnd, strokeWidth = 11.5f * s, cap = StrokeCap.Round)
            }
            drawContext.canvas.restore()

            // Pure white upward-sweeping film ribbon
            drawPath(trimRibbon, RiloColors.TextPrimary.copy(alpha = a), style = stMain)
            if (legProgress.value > 0.01f) {
                drawLine(RiloColors.TextPrimary.copy(alpha = a), Offset(53f * s, 55f * s), legEnd, strokeWidth = 11.5f * s, cap = StrokeCap.Round)
            }

            // Film-strip sprocket perforations
            val sa = sprocketAlpha.value * a
            if (sa > 0.02f) {
                val spColor = RiloColors.Obsidian.copy(alpha = sa)
                val cr = CornerRadius(1.2f * s, 1.2f * s)
                listOf(40.5f, 48.5f, 56.5f).forEach { x ->
                    drawRoundRect(spColor, Offset(x * s, 26f * s), Size(5f * s, 4f * s), cr)
                }
                drawRoundRect(spColor, Offset(34.5f * s, 67.5f * s), Size(4.2f * s, 4.2f * s), cr)
                drawRoundRect(spColor, Offset(39.5f * s, 58.5f * s), Size(4.2f * s, 4.2f * s), cr)
            }
        }
    }
}

/**
 * Whisper-quiet Mini LED friendly hairline film-sprocket loader (zero light pollution).
 * Thin 1.6dp muted silver outline + 3 soft upward-gliding ticks + subtle red anchor dot.
 */
@Composable
fun RiloMiniLoader(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val transition = rememberInfiniteTransition(label = "rilo_film_loader")
    val scrollPhase by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(780, easing = LinearEasing), RepeatMode.Restart),
        label = "sprocket_scroll"
    )

    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stripW = w * 0.42f
        val stripH = h * 0.76f
        val left = (w - stripW) / 2f
        val top = (h - stripH) / 2f
        val strokeW = (w * 0.055f).coerceAtLeast(1.5f)
        val radius = CornerRadius(stripW * 0.30f, stripW * 0.30f)

        // Subtle 1.6dp muted silver capsule outline (no bright white fill!)
        drawRoundRect(
            color = RiloColors.TextPrimary.copy(alpha = 0.42f),
            topLeft = Offset(left, top),
            size = Size(stripW, stripH),
            cornerRadius = radius,
            style = Stroke(width = strokeW)
        )
        // Subtle cinema-red vertical accent hairline on right edge
        drawLine(
            color = RiloColors.CinemaRed.copy(alpha = 0.72f),
            start = Offset(left + stripW + strokeW * 1.4f, top + stripH * 0.28f),
            end = Offset(left + stripW + strokeW * 1.4f, top + stripH * 0.72f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )

        // 3 soft muted ticks gliding smoothly upward inside the outline
        clipRect(left = left + strokeW, top = top + stripH * 0.12f, right = left + stripW - strokeW, bottom = top + stripH * 0.88f) {
            val pitch = stripH / 3f
            val tickW = stripW * 0.44f
            val tickH = strokeW * 1.15f
            val tickLeft = left + (stripW - tickW) / 2f
            val tickCr = CornerRadius(tickH / 2f, tickH / 2f)
            for (idx in 0..3) {
                val y = top + (idx - scrollPhase) * pitch + pitch * 0.25f
                val norm = ((y - top) / stripH).coerceIn(0f, 1f)
                val fade = (1f - kotlin.math.abs(norm - 0.5f) * 2f).coerceIn(0.15f, 0.70f)
                drawRoundRect(
                    color = RiloColors.TextPrimary.copy(alpha = fade),
                    topLeft = Offset(tickLeft, y),
                    size = Size(tickW, tickH),
                    cornerRadius = tickCr
                )
            }
        }
    }
}
