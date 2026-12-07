package com.poixtig.pulso.brand

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val DouyinCyan = Color(0xFF25F4EE)
private val DouyinRed = Color(0xFFFE2C55)

/** Kept as no-op fallback if ever referenced; MainActivity launches straight into the feed. */
@Composable
fun PulsoSplashScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { onFinished() }
}

/**
 * Silky 60fps Draw-Phase-Only Douyin Dual-Ball Interlaced Orbit Loader (#25F4EE Cyan × #FE2C55 Red).
 * Reads animation state strictly inside Canvas draw scope (0 Compose recompositions/sec)
 * and avoids BlendMode.Screen offscreen GPU saveLayer passes that stutter on TV GPUs.
 */
@Composable
fun PulsoMiniLoader(modifier: Modifier = Modifier, size: Dp = 38.dp) {
    DouyinDualBallLoader(modifier = modifier, width = size * 1.38f, height = size * 0.72f)
}

@Composable
fun PulsoNetworkBufferLoader(modifier: Modifier = Modifier, size: Dp = 24.dp) {
    DouyinDualBallLoader(modifier = modifier, width = size * 1.65f, height = size * 0.85f)
}

@Composable
private fun DouyinDualBallLoader(modifier: Modifier = Modifier, width: Dp, height: Dp) {
    val inf = rememberInfiniteTransition(label = "dy_balls")
    val phaseState = inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dy_phase"
    )

    Canvas(modifier.size(width = width, height = height)) {
        val phase = phaseState.value
        val cy = size.height * 0.5f
        val cx = size.width * 0.5f
        val baseR = size.height * 0.34f
        val amp = size.width * 0.25f

        val sinP = sin(phase)
        val cosP = cos(phase)

        val cyanX = cx - amp * cosP
        val redX = cx + amp * cosP
        val cyanR = baseR * (1f + 0.18f * sinP)
        val redR = baseR * (1f - 0.18f * sinP)

        if (sinP >= 0f) {
            drawCircle(DouyinRed, radius = redR, center = Offset(redX, cy))
            drawCircle(DouyinCyan, radius = cyanR, center = Offset(cyanX, cy))
        } else {
            drawCircle(DouyinCyan, radius = cyanR, center = Offset(cyanX, cy))
            drawCircle(DouyinRed, radius = redR, center = Offset(redX, cy))
        }
        // Subtle crisp white overlap core when balls cross center (zero BlendMode saveLayer!)
        val dist = abs(cyanX - redX)
        val overlap = (cyanR + redR - dist)
        if (overlap > 1f) {
            val mixAlpha = (overlap / (baseR * 2f)).coerceIn(0f, 1f) * 0.72f
            drawCircle(
                Color.White.copy(alpha = mixAlpha),
                radius = (overlap * 0.42f).coerceAtMost(baseR * 0.78f),
                center = Offset(cx, cy)
            )
        }
    }
}

/**
 * Silky 60fps Draw-Phase-Only Fast-Forward / Rewind Double-Chevron Pulse (zero per-frame Path allocation).
 */
@Composable
fun PulsoTimelineLoader(
    forward: Boolean,
    modifier: Modifier = Modifier,
    width: Dp = 40.dp,
    height: Dp = 18.dp,
    speedMultiplier: Float = 1.0f
) {
    val inf = rememberInfiniteTransition(label = "dy_seek")
    val durMs = (600f / speedMultiplier.coerceIn(0.8f, 3.0f)).toInt().coerceAtLeast(220)
    val tState = inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durMs, easing = LinearEasing), RepeatMode.Restart),
        label = "seek_t"
    )
    val reusablePath = remember { Path() }

    Canvas(modifier.size(width = width, height = height)) {
        val t = tState.value
        val w = size.width
        val h = size.height
        val sw = (h * 0.14f).coerceAtLeast(2.2f)
        val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val dx = if (forward) w * 0.18f else -w * 0.18f
        for (idx in 0..2) {
            val xPos = if (forward) (0.14f + idx * 0.28f) else (0.86f - idx * 0.28f)
            val wave = ((t * 3f - idx + 3f) % 3f)
            val alpha = when {
                wave < 1f -> 0.28f + 0.72f * wave
                wave < 2f -> 1.0f - 0.72f * (wave - 1f)
                else -> 0.28f
            }
            val color = when (idx) {
                0 -> DouyinCyan.copy(alpha = alpha)
                1 -> Color.White.copy(alpha = alpha)
                else -> DouyinRed.copy(alpha = alpha)
            }
            reusablePath.reset()
            reusablePath.moveTo(w * xPos, h * 0.18f)
            reusablePath.lineTo(w * xPos + dx, h * 0.50f)
            reusablePath.lineTo(w * xPos, h * 0.82f)
            drawPath(reusablePath, color = color, style = st)
        }
    }
}
