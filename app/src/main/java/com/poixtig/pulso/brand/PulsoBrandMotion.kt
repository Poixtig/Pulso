package com.poixtig.pulso.brand

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.ui.theme.LocalPulsoReduceMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val DouyinCyan = Color(0xFF25F4EE)
private val DouyinRed = Color(0xFFFE2C55)
private val DouyinOverlapInk = Color(0xFF161823)

private fun easeInOutCubic(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return if (x < 0.5f) {
        4f * x * x * x
    } else {
        val k = -2f * x + 2f
        1f - (k * k * k) / 2f
    }
}

/** Kept as no-op fallback if ever referenced; MainActivity launches straight into the feed. */
@Composable
fun PulsoSplashScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { onFinished() }
}

/**
 * Category 2: Native Douyin 1:1 Dual-Ball Loader (#25F4EE Cyan × #FE2C55 Red)
 * with Cubic ease-in-out center sweep, depth-of-field scaling, and iconic #161823 ink-black intersection.
 * Reads animation state strictly inside Canvas DrawScope (0 Compose recompositions/sec, 0 offscreen saveLayer).
 */
@Composable
fun PulsoMiniLoader(modifier: Modifier = Modifier, size: Dp = 38.dp) {
    DouyinDualBallLoader(modifier = modifier, width = size * 1.42f, height = size * 0.76f)
}

@Composable
fun PulsoNetworkBufferLoader(modifier: Modifier = Modifier, size: Dp = 24.dp) {
    DouyinDualBallLoader(modifier = modifier, width = size * 1.56f, height = size * 0.84f)
}

@Composable
private fun DouyinDualBallLoader(modifier: Modifier = Modifier, width: Dp, height: Dp) {
    val reduceMotion = LocalPulsoReduceMotion.current
    val phaseState = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "dy_balls")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 820, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dy_phase"
        )
    } else {
        null
    }
    val clipCirclePath = remember { Path() }

    Canvas(modifier.size(width = width, height = height)) {
        val cy = size.height * 0.5f
        val cx = size.width * 0.5f
        val baseR = size.height * 0.34f
        val amp = size.width * 0.24f

        val cyanX: Float
        val redX: Float
        val cyanR: Float
        val redR: Float
        val cyanInFront: Boolean

        if (phaseState == null) {
            cyanX = cx - amp * 0.55f
            redX = cx + amp * 0.55f
            cyanR = baseR
            redR = baseR
            cyanInFront = true
        } else {
            val u = phaseState.value
            val firstHalf = u < 0.5f
            val h = if (firstHalf) u * 2f else (u - 0.5f) * 2f
            val c = easeInOutCubic(h)
            val depth = sin(h * PI).toFloat()

            if (firstHalf) {
                cyanX = (cx - amp) + (amp * 2f) * c
                redX = (cx + amp) - (amp * 2f) * c
                cyanR = baseR * (1f + 0.16f * depth)
                redR = baseR * (1f - 0.22f * depth)
                cyanInFront = true
            } else {
                cyanX = (cx + amp) - (amp * 2f) * c
                redX = (cx - amp) + (amp * 2f) * c
                cyanR = baseR * (1f - 0.22f * depth)
                redR = baseR * (1f + 0.16f * depth)
                cyanInFront = false
            }
        }

        if (cyanInFront) {
            drawCircle(DouyinRed, radius = redR, center = Offset(redX, cy))
            drawCircle(DouyinCyan, radius = cyanR, center = Offset(cyanX, cy))
        } else {
            drawCircle(DouyinCyan, radius = cyanR, center = Offset(cyanX, cy))
            drawCircle(DouyinRed, radius = redR, center = Offset(redX, cy))
        }

        // Exact native Douyin #161823 ink-black overlap intersection via hardware clipPath (zero saveLayer)
        val dist = abs(cyanX - redX)
        if (dist < cyanR + redR - 0.5f) {
            clipCirclePath.reset()
            clipCirclePath.addOval(Rect(cyanX - cyanR, cy - cyanR, cyanX + cyanR, cy + cyanR))
            clipPath(clipCirclePath) {
                drawCircle(DouyinOverlapInk, radius = redR, center = Offset(redX, cy))
            }
        }
    }
}

/**
 * Category 1: Native Douyin Bottom-Edge Hairline Buffer Stream Bar.
 * Expands from center outward with cubic ease-out and feathered tips, zero obstruction of center video.
 */
@Composable
fun PulsoBufferStreamBar(
    modifier: Modifier = Modifier,
    height: Dp = 2.5.dp
) {
    val reduceMotion = LocalPulsoReduceMotion.current
    val tState = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "dy_buf_bar")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1080, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "buf_t"
        )
    } else {
        null
    }

    Canvas(modifier.fillMaxWidth().height(height)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        // Subtle baseline track
        drawRect(color = Color.White.copy(alpha = 0.10f), size = size)

        if (tState == null) {
            val halfW = w * 0.24f
            drawRect(
                color = Color.White.copy(alpha = 0.68f),
                topLeft = Offset(cx - halfW, 0f),
                size = Size(halfW * 2f, h)
            )
            return@Canvas
        }

        val t = tState.value
        val inv = 1f - t
        val eased = 1f - inv * inv * inv
        val halfW = (w * 0.5f) * eased
        if (halfW <= 1f) return@Canvas

        val alpha = if (t < 0.72f) {
            0.94f
        } else {
            ((1f - t) / 0.28f).coerceIn(0f, 1f) * 0.94f
        }

        val startX = (cx - halfW).coerceAtLeast(0f)
        val endX = (cx + halfW).coerceAtMost(w)
        val brush = Brush.horizontalGradient(
            0.0f to Color.White.copy(alpha = 0f),
            0.14f to Color.White.copy(alpha = alpha),
            0.86f to Color.White.copy(alpha = alpha),
            1.0f to Color.White.copy(alpha = 0f),
            startX = startX,
            endX = endX
        )
        drawRect(
            brush = brush,
            topLeft = Offset(startX, 0f),
            size = Size((endX - startX).coerceAtLeast(1f), h)
        )
    }
}

/**
 * Category 3: Native Douyin Dark-Gray Comment Skeleton with 18-degree Diagonal Shimmer Sweep.
 * Rendered in a single Canvas draw pass (0 Compose recompositions/sec, optimal for 192MB TV heap).
 */
@Composable
fun PulsoCommentSkeletonList(
    modifier: Modifier = Modifier,
    rowCount: Int = 5
) {
    val reduceMotion = LocalPulsoReduceMotion.current
    val shimmerState = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "dy_comment_skel")
        inf.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1350, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "skel_x"
        )
    } else {
        null
    }

    val nameFractions = remember { floatArrayOf(0.28f, 0.22f, 0.34f, 0.26f, 0.30f) }
    val line1Fractions = remember { floatArrayOf(0.90f, 0.82f, 0.88f, 0.76f, 0.86f) }
    val line2Fractions = remember { floatArrayOf(0.62f, 0.48f, 0.70f, 0.54f, 0.42f) }

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val baseColor = Color(0x14FFFFFF)
        val peakColor = Color(0x2CFFFFFF)

        val fillBrush: Brush = if (shimmerState == null) {
            Brush.linearGradient(listOf(baseColor, baseColor))
        } else {
            val sweepX = w * shimmerState.value
            val bandHalf = w * 0.28f
            Brush.linearGradient(
                colors = listOf(baseColor, peakColor, baseColor),
                start = Offset(sweepX - bandHalf, 0f),
                end = Offset(sweepX + bandHalf, bandHalf * 0.32f)
            )
        }

        val avatarR = 16.dp.toPx()
        val avatarGap = 12.dp.toPx()
        val textLeft = avatarR * 2f + avatarGap
        val availTextW = (w - textLeft - 8.dp.toPx()).coerceAtLeast(40f)
        val rowHeight = 76.dp.toPx()
        val topPad = 8.dp.toPx()

        val nameH = 10.dp.toPx()
        val lineH = 12.dp.toPx()
        val metaH = 8.dp.toPx()
        val rSmall = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        val rMed = CornerRadius(6.dp.toPx(), 6.dp.toPx())

        for (i in 0 until rowCount) {
            val rowTop = topPad + i * rowHeight
            if (rowTop + 54.dp.toPx() > h) break

            // Avatar circle
            drawCircle(
                brush = fillBrush,
                radius = avatarR,
                center = Offset(avatarR, rowTop + avatarR + 2.dp.toPx())
            )
            // Nickname bar
            drawRoundRect(
                brush = fillBrush,
                topLeft = Offset(textLeft, rowTop + 2.dp.toPx()),
                size = Size(availTextW * nameFractions[i % nameFractions.size], nameH),
                cornerRadius = rSmall
            )
            // Comment line 1
            drawRoundRect(
                brush = fillBrush,
                topLeft = Offset(textLeft, rowTop + 19.dp.toPx()),
                size = Size(availTextW * line1Fractions[i % line1Fractions.size], lineH),
                cornerRadius = rMed
            )
            // Comment line 2
            drawRoundRect(
                brush = fillBrush,
                topLeft = Offset(textLeft, rowTop + 37.dp.toPx()),
                size = Size(availTextW * line2Fractions[i % line2Fractions.size], lineH),
                cornerRadius = rMed
            )
            // Metadata / timestamp pill
            drawRoundRect(
                brush = fillBrush,
                topLeft = Offset(textLeft, rowTop + 55.dp.toPx()),
                size = Size(availTextW * 0.20f, metaH),
                cornerRadius = rSmall
            )
        }
    }
}

/**
 * Category 4: Native Douyin QR Code Placeholder Loader.
 * Clean rounded subtle breathing frame on light QR surface + centered authentic ink-overlap dual-ball.
 */
@Composable
fun PulsoQrPlaceholderLoader(modifier: Modifier = Modifier) {
    val reduceMotion = LocalPulsoReduceMotion.current
    val pulseState = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "dy_qr_frame")
        inf.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.22f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "qr_border_alpha"
        )
    } else {
        null
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val alpha = pulseState?.value ?: 0.14f
            val strokeW = 1.5.dp.toPx()
            val inset = 4.dp.toPx()
            val corner = 10.dp.toPx()
            drawRoundRect(
                color = DouyinOverlapInk.copy(alpha = alpha),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = strokeW)
            )
        }
        PulsoMiniLoader(size = 34.dp)
    }
}

/**
 * Category 5A: Native Douyin Crisp White Dual-Chevron Seek Pulse (» / «).
 * Zero per-frame Path allocation, reads animation state strictly in DrawScope.
 */
@Composable
fun PulsoTimelineLoader(
    forward: Boolean,
    modifier: Modifier = Modifier,
    width: Dp = 28.dp,
    height: Dp = 16.dp,
    speedMultiplier: Float = 1.0f
) {
    val reduceMotion = LocalPulsoReduceMotion.current
    val durMs = (560f / speedMultiplier.coerceIn(0.8f, 3.0f)).toInt().coerceAtLeast(220)
    val tState = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "dy_seek")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durMs, easing = LinearEasing), RepeatMode.Restart),
            label = "seek_t"
        )
    } else {
        null
    }
    val reusablePath = remember { Path() }

    Canvas(modifier.size(width = width, height = height)) {
        val t = tState?.value ?: 0.5f
        val w = size.width
        val h = size.height
        val sw = (h * 0.16f).coerceAtLeast(2.2f)
        val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val dx = if (forward) w * 0.24f else -w * 0.24f

        for (idx in 0..1) {
            val xPos = if (forward) (0.20f + idx * 0.34f) else (0.80f - idx * 0.34f)
            val alpha = if (tState == null) {
                if (idx == 1) 0.95f else 0.50f
            } else {
                val wave = ((t * 2f - idx + 2f) % 2f)
                when {
                    wave < 1f -> 0.26f + 0.74f * wave
                    else -> 1.0f - 0.74f * (wave - 1f)
                }
            }
            reusablePath.reset()
            reusablePath.moveTo(w * xPos, h * 0.18f)
            reusablePath.lineTo(w * xPos + dx, h * 0.50f)
            reusablePath.lineTo(w * xPos, h * 0.82f)
            drawPath(reusablePath, color = Color.White.copy(alpha = alpha), style = st)
        }
    }
}

/**
 * Category 5B: Native Douyin Compact Pagination Loader for list footers (Comments / Explore).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoPaginationLoader(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color(0x99FFFFFF)
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PulsoMiniLoader(size = 16.dp)
        Text(text = text, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Normal)
    }
}
