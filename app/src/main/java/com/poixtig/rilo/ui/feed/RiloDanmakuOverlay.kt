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
import androidx.compose.ui.unit.sp
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.data.api.DouyinExploreApi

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
    val app = ctx.applicationContext as RiloApp
    val density = LocalDensity.current
    val textSizePx = with(density) { 17.sp.toPx() }
    val paint = remember(textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = textSizePx
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(4f, 1.5f, 1.5f, android.graphics.Color.argb(180, 0, 0, 0))
        }
    }
    var pool by remember(awemeId) { mutableStateOf<List<String>>(emptyList()) }
    val active = remember(awemeId) { ArrayList<DanmakuItem>(16) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(awemeId) {
        active.clear()
        pool = runCatching { DouyinExploreApi.fetchComments(app.httpClient, app.sessionManager, awemeId) }.getOrDefault(emptyList())
    }

    LaunchedEffect(awemeId, pool, isPlaying, areaRatio) {
        if (pool.isEmpty()) return@LaunchedEffect
        var lastNanos = 0L
        var spawnTimer = 0f
        var nextIdx = 0
        val lanes = if (areaRatio <= 0.3f) 4 else 7
        while (true) {
            val now = withFrameNanos { it }
            if (lastNanos == 0L) { lastNanos = now; continue }
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = now
            if (isPlaying) {
                spawnTimer += dt
                if (spawnTimer >= 1.15f && active.size < 16) {
                    spawnTimer = 0f
                    val txt = pool[nextIdx % pool.size]
                    nextIdx++
                    val w = paint.measureText(txt)
                    val lane = nextIdx % lanes
                    active.add(DanmakuItem(txt, lane, 2000f, 155f + (lane % 3) * 25f, w))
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
        val _t = frameTick
        val maxH = size.height * areaRatio.coerceIn(0.25f, 0.5f)
        val lanes = if (areaRatio <= 0.3f) 4 else 7
        val laneH = maxH / lanes
        paint.alpha = (opacity.coerceIn(0.3f, 1f) * 255).toInt()
        drawIntoCanvas { c ->
            for (i in 0 until active.size) {
                val d = active[i]
                if (d.x > size.width + 20f) d.x = size.width + 20f
                val y = 36f + d.lane * laneH
                c.nativeCanvas.drawText(d.text, d.x, y, paint)
            }
        }
    }
}
