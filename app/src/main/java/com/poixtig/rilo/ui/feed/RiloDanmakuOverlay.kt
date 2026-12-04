package com.poixtig.rilo.ui.feed

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.data.api.DouyinExploreApi
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.delay

private class DanmakuItem(val text: String, val lane: Int, var x: Float, val speedPxPerSec: Float, val widthPx: Float)

@Composable
fun RiloDanmakuOverlay(
    awemeId: String,
    enabled: Boolean,
    isPlaying: Boolean,
    opacity: Float,
    areaRatio: Float,
    modifier: Modifier = Modifier
) {
    if (!enabled || awemeId.isBlank()) return
    val ctx = LocalContext.current
    val app = remember(ctx) { ctx.applicationContext as RiloApp }
    val density = LocalDensity.current
    val textSizePx = with(density) { 19.sp.toPx() }
    val topSafePx = with(density) { 54.dp.toPx() }
    val fillPaint = remember(textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.FILL
        }
    }
    val strokePaint = remember(textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(210, 10, 12, 16)
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
            strokeJoin = Paint.Join.ROUND
        }
    }
    var pool by remember(awemeId) { mutableStateOf<List<String>>(emptyList()) }
    val active = remember(awemeId) { ArrayList<DanmakuItem>(18) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(awemeId, enabled) {
        active.clear()
        var fetched = runCatching { DouyinExploreApi.fetchComments(app.webBridge, app.sessionManager, awemeId) }.getOrDefault(emptyList())
        if (fetched.isEmpty()) {
            delay(1_400L)
            fetched = runCatching { DouyinExploreApi.fetchComments(app.webBridge, app.sessionManager, awemeId) }.getOrDefault(emptyList())
        }
        pool = fetched
        RiloDiagnostics.log("Danmaku", "Ready count=${fetched.size} aweme=${awemeId.takeLast(6)}")
    }

    LaunchedEffect(awemeId, pool, isPlaying, areaRatio) {
        if (pool.isEmpty()) return@LaunchedEffect
        var lastNanos = 0L
        var spawnTimer = 0.85f
        var nextIdx = 0
        val lanes = if (areaRatio <= 0.3f) 4 else 6
        while (true) {
            val now = withFrameNanos { it }
            if (lastNanos == 0L) { lastNanos = now; continue }
            val diff = now - lastNanos
            if (diff < 16_000_000L) continue
            val dt = (diff / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = now
            if (isPlaying) {
                spawnTimer += dt
                val spawnInterval = when { pool.size <= 3 -> 2.4f; pool.size <= 6 -> 1.6f; else -> 1.05f }
                if (spawnTimer >= spawnInterval && active.size < 16) {
                    spawnTimer = 0f
                    val txt = pool[nextIdx % pool.size]
                    nextIdx++
                    val w = fillPaint.measureText(txt)
                    val lane = (nextIdx - 1) % lanes
                    active.add(DanmakuItem(txt, lane, 2200f, 175f + (lane % 3) * 28f, w))
                }
                val it = active.iterator()
                while (it.hasNext()) {
                    val d = it.next()
                    d.x -= d.speedPxPerSec * dt
                    if (d.x + d.widthPx < -40f) it.remove()
                }
                frameTick = now
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (!isPlaying) return@Canvas
        val _t = frameTick
        val maxH = (size.height * areaRatio.coerceIn(0.25f, 0.5f)).coerceAtLeast(140f)
        val lanes = if (areaRatio <= 0.3f) 4 else 6
        val laneH = maxH / lanes
        val alphaInt = (opacity.coerceIn(0.35f, 1f) * 255).toInt()
        fillPaint.alpha = alphaInt
        strokePaint.alpha = (alphaInt * 0.85f).toInt()
        drawIntoCanvas { c ->
            for (i in 0 until active.size) {
                val d = active[i]
                if (d.x > size.width + 24f) d.x = size.width + 24f
                val y = topSafePx + d.lane * laneH
                c.nativeCanvas.drawText(d.text, d.x, y, strokePaint)
                c.nativeCanvas.drawText(d.text, d.x, y, fillPaint)
            }
        }
    }
}
