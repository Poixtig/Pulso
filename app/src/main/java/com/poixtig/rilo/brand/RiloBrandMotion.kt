package com.poixtig.rilo.brand

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RiloSplashScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val strokeProgress = remember { Animatable(0f) }
    val dotScale = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        launch { strokeProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        delay(240)
        dotScale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
        delay(220)
        alpha.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
        onFinished()
    }
    Box(modifier.fillMaxSize().background(RiloColors.Obsidian), contentAlignment = Alignment.Center) {
        RiloMarkCanvas(strokeProgress.value, dotScale.value, alpha.value, 112.dp)
    }
}

@Composable
fun RiloMarkCanvas(strokeProgress: Float, dotScale: Float, alpha: Float = 1f, size: Dp = 96.dp, modifier: Modifier = Modifier) {
    val fullPath = remember { Path() }
    val trimmedPath = remember { Path() }
    val measure = remember { PathMeasure() }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 108f
        fullPath.reset()
        fullPath.moveTo(37.5f * s, 75f * s)
        fullPath.lineTo(37.5f * s, 35f * s)
        fullPath.quadraticTo(37.5f * s, 33f * s, 39.5f * s, 33f * s)
        fullPath.lineTo(52.5f * s, 33f * s)
        fullPath.arcTo(Rect((52.5f - 14f) * s, (47f - 14f) * s, (52.5f + 14f) * s, (47f + 14f) * s), -90f, 180f, false)
        fullPath.lineTo(49.5f * s, 61f * s)
        trimmedPath.reset()
        measure.setPath(fullPath, false)
        measure.getSegment(0f, measure.length * strokeProgress.coerceIn(0f, 1f), trimmedPath, true)
        drawPath(trimmedPath, RiloColors.TextPrimary.copy(alpha = alpha), style = Stroke(10.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (dotScale > 0.01f) {
            drawCircle(RiloColors.CinemaRed.copy(alpha = alpha), 6.5f * s * dotScale, Offset(69.5f * s, 72f * s))
        }
    }
}

@Composable
fun RiloMiniLoader(modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val t = rememberInfiniteTransition(label = "rilo_loader")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Restart), label = "orbit")
    Canvas(modifier.size(size)) {
        val strokePx = this.size.minDimension * 0.09f
        val arcSize = Size(this.size.width - strokePx * 2f, this.size.height - strokePx * 2f)
        val tl = Offset(strokePx, strokePx)
        val st = Stroke(strokePx, cap = StrokeCap.Round)
        drawArc(Color.White.copy(alpha = 0.92f), angle, 110f, false, tl, arcSize, style = st)
        drawArc(Color.White.copy(alpha = 0.42f), angle + 180f, 95f, false, tl, arcSize, style = st)
        drawCircle(RiloColors.CinemaRed, this.size.minDimension * 0.12f, center)
    }
}
