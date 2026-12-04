package com.poixtig.rilo.ui.icons

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Sleek Apple TV / Material Symbols Rounded geometric vector icons.
 * Zero system Emoji, optically balanced proportions for 10-foot dark cinema UI.
 */
@Composable
fun PlayVectorIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.31f, h * 0.21f)
            lineTo(w * 0.78f, h * 0.50f)
            lineTo(w * 0.31f, h * 0.79f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = w * 0.08f, join = StrokeJoin.Round, cap = StrokeCap.Round))
        drawPath(path, color = color, style = Fill)
    }
}

@Composable
fun PauseVectorIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val barW = w * 0.16f; val barH = h * 0.56f
        val top = (h - barH) / 2f
        val r = CornerRadius(barW * 0.5f, barW * 0.5f)
        drawRoundRect(color, Offset(w * 0.27f, top), Size(barW, barH), r)
        drawRoundRect(color, Offset(w * 0.57f, top), Size(barW, barH), r)
    }
}

/** Dedicated minimalist circular arc spinner ONLY for in-player buffering / seeking (never reused for feed switching). */
@Composable
fun PlayerBufferingSpinner(color: Color = Color(0xCCF5F7FA), size: Dp = 28.dp, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "player_buf_spinner")
    val angle by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(780, easing = LinearEasing), RepeatMode.Restart),
        label = "spinner_angle"
    )
    Canvas(modifier.size(size)) {
        val sw = (this.size.minDimension * 0.085f).coerceAtLeast(2.2f)
        val inset = sw
        val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
        val tl = Offset(inset, inset)
        drawArc(color.copy(alpha = 0.18f), 0f, 360f, false, tl, arcSize, style = Stroke(sw))
        drawArc(color, angle, 98f, false, tl, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
    }
}

/** Clean double-chevron vector icon for fast-forward / rewind overlay pill. */
@Composable
fun SeekDirectionVectorIcon(forward: Boolean, color: Color = Color(0xF0F5F7FA), size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val st = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val offsets = if (forward) listOf(0.24f, 0.52f) else listOf(0.48f, 0.76f)
        for (ox in offsets) {
            val p = Path().apply {
                if (forward) {
                    moveTo(w * ox, h * 0.24f); lineTo(w * (ox + 0.24f), h * 0.50f); lineTo(w * ox, h * 0.76f)
                } else {
                    moveTo(w * ox, h * 0.24f); lineTo(w * (ox - 0.24f), h * 0.50f); lineTo(w * ox, h * 0.76f)
                }
            }
            drawPath(p, color, style = st)
        }
    }
}

@Composable
fun HeartVectorIcon(color: Color, filled: Boolean = false, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.84f)
            cubicTo(w * 0.14f, h * 0.58f, w * 0.10f, h * 0.28f, w * 0.31f, h * 0.19f)
            cubicTo(w * 0.41f, h * 0.15f, w * 0.48f, h * 0.22f, w * 0.50f, h * 0.29f)
            cubicTo(w * 0.52f, h * 0.22f, w * 0.59f, h * 0.15f, w * 0.69f, h * 0.19f)
            cubicTo(w * 0.90f, h * 0.28f, w * 0.86f, h * 0.58f, w * 0.50f, h * 0.84f)
            close()
        }
        if (filled) drawPath(path, color = color, style = Fill)
        else drawPath(path, color = color, style = Stroke(width = w * 0.095f, join = StrokeJoin.Round, cap = StrokeCap.Round))
    }
}

@Composable
fun MenuVectorIcon(color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val sw = h * 0.11f
        listOf(0.26f, 0.50f, 0.74f).forEach { y ->
            drawLine(color, Offset(w * 0.16f, h * y), Offset(w * 0.84f, h * y), sw, StrokeCap.Round)
        }
    }
}

@Composable
fun ChevronRightVectorIcon(color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.36f, h * 0.24f); lineTo(w * 0.64f, h * 0.50f); lineTo(w * 0.36f, h * 0.76f)
        }
        drawPath(p, color = color, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun CategoryVectorIcon(kind: String, color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val st = Stroke(width = w * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            "account" -> {
                drawCircle(color, w * 0.18f, Offset(w * 0.50f, h * 0.33f), style = st)
                val arc = Path().apply { moveTo(w * 0.20f, h * 0.82f); cubicTo(w * 0.22f, h * 0.58f, w * 0.78f, h * 0.58f, w * 0.80f, h * 0.82f) }
                drawPath(arc, color, style = st)
            }
            "playback" -> {
                drawRoundRect(color, Offset(w * 0.14f, h * 0.22f), Size(w * 0.72f, h * 0.56f), CornerRadius(w * 0.14f, w * 0.14f), style = st)
                val tri = Path().apply { moveTo(w * 0.44f, h * 0.38f); lineTo(w * 0.62f, h * 0.50f); lineTo(w * 0.44f, h * 0.62f); close() }
                drawPath(tri, color, style = Fill)
            }
            "display" -> {
                drawRoundRect(color, Offset(w * 0.14f, h * 0.20f), Size(w * 0.72f, h * 0.48f), CornerRadius(w * 0.12f, w * 0.12f), style = st)
                drawLine(color, Offset(w * 0.36f, h * 0.82f), Offset(w * 0.64f, h * 0.82f), w * 0.095f, StrokeCap.Round)
            }
            "storage" -> {
                drawOval(color, Offset(w * 0.20f, h * 0.18f), Size(w * 0.60f, h * 0.22f), style = st)
                drawLine(color, Offset(w * 0.20f, h * 0.29f), Offset(w * 0.20f, h * 0.72f), w * 0.095f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.80f, h * 0.29f), Offset(w * 0.80f, h * 0.72f), w * 0.095f, StrokeCap.Round)
                drawArc(color, 0f, 180f, false, Offset(w * 0.20f, h * 0.61f), Size(w * 0.60f, h * 0.22f), style = st)
            }
            else -> {
                drawCircle(color, w * 0.34f, center, style = st)
                drawLine(color, Offset(w * 0.50f, h * 0.46f), Offset(w * 0.50f, h * 0.68f), w * 0.10f, StrokeCap.Round)
                drawCircle(color, w * 0.055f, Offset(w * 0.50f, h * 0.33f))
            }
        }
    }
}
