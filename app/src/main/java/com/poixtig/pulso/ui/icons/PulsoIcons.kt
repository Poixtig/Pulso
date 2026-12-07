package com.poixtig.pulso.ui.icons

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
        val sw = (w * 0.085f).coerceAtLeast(2.0f)
        val path = Path().apply {
            moveTo(w * 0.30f, h * 0.22f)
            lineTo(w * 0.78f, h * 0.50f)
            lineTo(w * 0.30f, h * 0.78f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = sw, join = StrokeJoin.Round, cap = StrokeCap.Round))
        drawCircle(Color(0xCCFF3B30), radius = sw * 0.65f, center = Offset(w * 0.78f, h * 0.50f))
    }
}

@Composable
fun PauseVectorIcon(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val sw = (w * 0.095f).coerceAtLeast(2.2f)
        drawLine(color, Offset(w * 0.34f, h * 0.24f), Offset(w * 0.34f, h * 0.76f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.66f, h * 0.24f), Offset(w * 0.66f, h * 0.76f), strokeWidth = sw, cap = StrokeCap.Round)
        drawCircle(Color(0xCCFF3B30), radius = sw * 0.60f, center = Offset(w * 0.66f, h * 0.76f))
    }
}

/** Unified minimalist hairline double-chevron with subtle cinema-red focal dot (matches Play/Pause & film loaders). */
@Composable
fun SeekDirectionVectorIcon(forward: Boolean, color: Color = Color(0xE6F5F7FA), size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val sw = (w * 0.085f).coerceAtLeast(1.8f)
        val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val offsets = if (forward) listOf(0.20f, 0.48f) else listOf(0.52f, 0.80f)
        offsets.forEachIndexed { idx, ox ->
            val alpha = if (idx == 1) 0.95f else 0.55f
            val p = Path().apply {
                if (forward) { moveTo(w * ox, h * 0.25f); lineTo(w * (ox + 0.26f), h * 0.50f); lineTo(w * ox, h * 0.75f) }
                else { moveTo(w * ox, h * 0.25f); lineTo(w * (ox - 0.26f), h * 0.50f); lineTo(w * ox, h * 0.75f) }
            }
            drawPath(p, color.copy(alpha = alpha), style = st)
        }
        val dotX = if (forward) w * 0.74f else w * 0.26f
        drawCircle(Color(0xCCFF3B30), radius = sw * 0.58f, center = Offset(dotX, h * 0.50f))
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


@Composable
fun CommentVectorIcon(color: Color, filled: Boolean = false, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val sw = (w * 0.09f).coerceAtLeast(1.8f)
        val p = Path().apply {
            moveTo(w * 0.14f, h * 0.26f)
            quadraticTo(w * 0.14f, h * 0.12f, w * 0.30f, h * 0.12f)
            lineTo(w * 0.70f, h * 0.12f)
            quadraticTo(w * 0.86f, h * 0.12f, w * 0.86f, h * 0.26f)
            lineTo(w * 0.86f, h * 0.60f)
            quadraticTo(w * 0.86f, h * 0.74f, w * 0.70f, h * 0.74f)
            lineTo(w * 0.44f, h * 0.74f)
            lineTo(w * 0.24f, h * 0.88f)
            lineTo(w * 0.27f, h * 0.74f)
            quadraticTo(w * 0.14f, h * 0.74f, w * 0.14f, h * 0.60f)
            close()
        }
        if (filled) {
            drawPath(p, color = color, style = Fill)
            val dotColor = Color(0xFF161823)
            val r = (w * 0.055f).coerceAtLeast(1.6f)
            drawCircle(dotColor, r, Offset(w * 0.35f, h * 0.44f))
            drawCircle(dotColor, r, Offset(w * 0.50f, h * 0.44f))
            drawCircle(dotColor, r, Offset(w * 0.65f, h * 0.44f))
        } else {
            drawPath(p, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val r = (w * 0.055f).coerceAtLeast(1.3f)
            drawCircle(color, r, Offset(w * 0.36f, h * 0.44f))
            drawCircle(color, r, Offset(w * 0.50f, h * 0.44f))
            drawCircle(color, r, Offset(w * 0.64f, h * 0.44f))
        }
    }
}

@Composable
fun ShareVectorIcon(color: Color, size: Dp = 26.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.54f, h * 0.16f)
            lineTo(w * 0.90f, h * 0.45f)
            lineTo(w * 0.54f, h * 0.74f)
            lineTo(w * 0.54f, h * 0.57f)
            quadraticTo(w * 0.26f, h * 0.57f, w * 0.12f, h * 0.80f)
            quadraticTo(w * 0.14f, h * 0.36f, w * 0.54f, h * 0.34f)
            close()
        }
        drawPath(p, color = color, style = Fill)
    }
}

@Composable
fun SearchVectorIcon(color: Color, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.30f
        val cx = w * 0.44f
        val cy = h * 0.44f
        val sw = (w * 0.10f).coerceAtLeast(2.2f)
        drawCircle(color = color, radius = r, center = Offset(cx, cy), style = Stroke(width = sw))
        drawLine(
            color = color,
            start = Offset(cx + r * 0.72f, cy + r * 0.72f),
            end = Offset(w * 0.86f, h * 0.86f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun StarVectorIcon(color: Color, filled: Boolean = false, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val cx = this.size.width / 2f; val cy = this.size.height / 2f
        val outerR = this.size.minDimension * 0.42f
        val innerR = this.size.minDimension * 0.19f
        val star = Path()
        for (k in 0 until 10) {
            val rad = if (k % 2 == 0) outerR else innerR
            val a = (-90.0 + k * 36.0) * kotlin.math.PI / 180.0
            val sx = cx + (kotlin.math.cos(a) * rad).toFloat()
            val sy = cy + (kotlin.math.sin(a) * rad).toFloat()
            if (k == 0) star.moveTo(sx, sy) else star.lineTo(sx, sy)
        }
        star.close()
        if (filled) drawPath(star, color = color, style = Fill)
        else drawPath(star, color = color, style = Stroke(width = (this.size.minDimension * 0.09f).coerceAtLeast(1.8f), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
