package com.poixtig.rilo.brand

import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val DouyinCyan = Color(0xFF25F4EE)
private val DouyinRed = Color(0xFFFE2C55)

/** Kept as no-op fallback if ever referenced; MainActivity now launches straight into the feed. */
@Composable
fun RiloSplashScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { onFinished() }
}

/**
 * Authentic Douyin Dual-Ball Interlaced Orbit Loader (#25F4EE Cyan × #FE2C55 Red).
 * Used for video switching / cold-start pre-first-frame loading.
 */
@Composable
fun RiloMiniLoader(modifier: Modifier = Modifier, size: Dp = 38.dp) {
    DouyinDualBallLoader(modifier = modifier, width = size * 1.35f, height = size * 0.72f)
}

/**
 * Authentic Douyin Dual-Ball Buffering Loader (#25F4EE Cyan × #FE2C55 Red).
 * Used for mid-playback network buffering HUD.
 */
@Composable
fun RiloNetworkBufferLoader(modifier: Modifier = Modifier, size: Dp = 24.dp) {
    DouyinDualBallLoader(modifier = modifier, width = size * 1.65f, height = size * 0.85f)
}

@Composable
private fun DouyinDualBallLoader(modifier: Modifier = Modifier, width: Dp, height: Dp) {
    val inf = rememberInfiniteTransition(label = "dy_balls")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dy_phase"
    )

    Canvas(modifier.size(width = width, height = height)) {
        val cy = size.height / 2f
        val cx = size.width / 2f
        val baseR = size.height * 0.34f
        val amp = size.width * 0.24f

        val sinP = sin(phase)
        val cosP = cos(phase)

        // Cyan ball & Red ball orbit horizontally in opposite phases with subtle depth scale
        val cyanX = cx - amp * cosP
        val redX = cx + amp * cosP
        val cyanR = baseR * (1f + 0.20f * sinP)
        val redR = baseR * (1f - 0.20f * sinP)

        // Draw back ball first, front ball second for authentic 3D crossing depth
        if (sinP >= 0f) {
            drawCircle(DouyinRed, radius = redR, center = Offset(redX, cy))
            drawCircle(DouyinCyan, radius = cyanR, center = Offset(cyanX, cy), blendMode = BlendMode.Screen)
        } else {
            drawCircle(DouyinCyan, radius = cyanR, center = Offset(cyanX, cy))
            drawCircle(DouyinRed, radius = redR, center = Offset(redX, cy), blendMode = BlendMode.Screen)
        }
    }
}

/**
 * Authentic Douyin Fast-Forward / Rewind Animated Double-Chevron Pulse (#25F4EE × #FE2C55 × White).
 */
@Composable
fun RiloTimelineLoader(
    forward: Boolean,
    modifier: Modifier = Modifier,
    width: Dp = 40.dp,
    height: Dp = 18.dp,
    speedMultiplier: Float = 1.0f
) {
    val inf = rememberInfiniteTransition(label = "dy_seek")
    val durMs = (560f / speedMultiplier.coerceIn(0.8f, 3.0f)).toInt().coerceAtLeast(180)
    val t by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durMs, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "seek_t"
    )

    Canvas(modifier.size(width = width, height = height)) {
        val w = size.width
        val h = size.height
        val sw = (h * 0.14f).coerceAtLeast(2.2f)
        val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val chevrons = if (forward) listOf(0.14f, 0.42f, 0.70f) else listOf(0.86f, 0.58f, 0.30f)
        chevrons.forEachIndexed { idx, xPos ->
            val wave = ((t * 3f - idx + 3f) % 3f)
            val alpha = when {
                wave < 1f -> 0.30f + 0.70f * wave
                wave < 2f -> 1.0f - 0.70f * (wave - 1f)
                else -> 0.30f
            }
            val color = when (idx) {
                0 -> DouyinCyan.copy(alpha = alpha)
                1 -> Color.White.copy(alpha = alpha)
                else -> DouyinRed.copy(alpha = alpha)
            }
            val dx = if (forward) w * 0.18f else -w * 0.18f
            val p = Path().apply {
                moveTo(w * xPos, h * 0.18f)
                lineTo(w * xPos + dx, h * 0.50f)
                lineTo(w * xPos, h * 0.82f)
            }
            drawPath(p, color = color, style = st)
        }
    }
}
