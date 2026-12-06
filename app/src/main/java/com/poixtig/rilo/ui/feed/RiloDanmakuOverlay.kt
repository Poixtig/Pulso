package com.poixtig.rilo.ui.feed

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.data.api.DouyinExploreApi
import com.poixtig.rilo.data.api.RiloExploreCache
import com.poixtig.rilo.data.api.TimelineDanmaku
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.LinkedHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object DanmakuCleaner {
    private val TRAILING_PUNCT = Regex("[!！?？。.~～,，…·\\s]+$")
    private val WHITESPACE_OR_ZW = Regex("[\\s\\u200B-\\u200D\\uFEFF]+")
    private val REPEAT_CHARS = Regex("(.)\\1{2,}")
    private val BRACKET_TAG = Regex("\\[([^\\[\\]]{1,10})\\]")

    private val EMOTICON_MAP = mapOf(
        "捂脸" to "\uD83E\uDD26", "捂脸哭" to "\uD83E\uDD26", "笑哭" to "\uD83D\uDE02", "破涕为笑" to "\uD83D\uDE02",
        "大笑" to "\uD83D\uDE04", "呲牙" to "\uD83D\uDE01", "偷笑" to "\uD83E\uDD2D", "坏笑" to "\uD83D\uDE0F",
        "奸笑" to "\uD83D\uDE0F", "微笑" to "\uD83D\uDE42", "憨笑" to "\uD83D\uDE05", "害羞" to "\uD83D\uDE33",
        "尬笑" to "\uD83D\uDE05", "机智" to "\uD83D\uDE0E", "酷" to "\uD83D\uDE0E", "灵机一动" to "\uD83D\uDCA1",
        "思考" to "\uD83E\uDD14", "流泪" to "\uD83D\uDE2D", "泪奔" to "\uD83D\uDE2D", "大哭" to "\uD83D\uDE2D",
        "哭惹" to "\uD83D\uDE22", "委屈" to "\uD83E\uDD7A", "可怜" to "\uD83E\uDD7A", "发怒" to "\uD83D\uDE21",
        "生气" to "\uD83D\uDE20", "抓狂" to "\uD83D\uDE2B", "咒骂" to "\uD83E\uDD2C", "惊讶" to "\uD83D\uDE2E",
        "惊喜" to "\uD83E\uDD29", "惊恐" to "\uD83D\uDE31", "石化" to "\uD83D\uDE33", "裂开" to "\uD83E\uDD2F",
        "无语" to "\uD83D\uDE11", "黑脸" to "\uD83D\uDE11", "翻白眼" to "\uD83D\uDE44", "白眼" to "\uD83D\uDE44",
        "撇嘴" to "\uD83D\uDE12", "鄙视" to "\uD83D\uDE12", "摊手" to "\uD83E\uDD37", "晕" to "\uD83D\uDE35",
        "吐血" to "\uD83E\uDD2E", "吐" to "\uD83E\uDD2E", "困" to "\uD83D\uDE34", "汗" to "\uD83D\uDE13",
        "叹气" to "\uD83D\uDE2E\u200D\uD83D\uDCA8", "疑问" to "\u2753", "嘘" to "\uD83E\uDD2B", "闭嘴" to "\uD83E\uDD10",
        "阴险" to "\uD83D\uDE0F", "打脸" to "\uD83E\uDD26", "抠鼻" to "\uD83E\uDD14", "色" to "\uD83D\uDE0D",
        "亲亲" to "\uD83D\uDE18", "飞吻" to "\uD83D\uDE18", "赞" to "\uD83D\uDC4D", "赞同" to "\uD83D\uDC4D",
        "赞啊" to "\uD83D\uDC4D", "强" to "\uD83D\uDCAA", "加油" to "\uD83D\uDCAA", "加油鸭" to "\uD83D\uDCAA",
        "给力" to "\uD83D\uDD25", "火" to "\uD83D\uDD25", "鼓掌" to "\uD83D\uDC4F", "比心" to "\uD83E\uDEF6",
        "爱心" to "\u2764\uFE0F", "送心" to "\uD83D\uDC96", "心碎" to "\uD83D\uDC94", "玫瑰" to "\uD83C\uDF39",
        "送花" to "\uD83C\uDF39", "狗头" to "\uD83D\uDC36", "doge" to "\uD83D\uDC36", "吃瓜" to "\uD83C\uDF49",
        "看" to "\uD83D\uDC40", "来看我" to "\uD83D\uDC40", "暗中观察" to "\uD83D\uDC40", "谢谢" to "\uD83D\uDE4F",
        "抱拳" to "\uD83D\uDE4F", "合十" to "\uD83D\uDE4F", "握手" to "\uD83E\uDD1D", "再见" to "\uD83D\uDC4B",
        "OK" to "\uD83D\uDC4C", "耶" to "\u270C\uFE0F", "庆祝" to "\uD83C\uDF89", "打call" to "\uD83D\uDCE3",
        "骷髅" to "\uD83D\uDC80", "衰" to "\uD83D\uDE1E", "666" to "666", "绝" to "\uD83D\uDC4D",
        "满分" to "\uD83D\uDCAF", "干杯" to "\uD83C\uDF7B", "啤酒" to "\uD83C\uDF7A", "咖啡" to "\u2615",
        "蛋糕" to "\uD83C\uDF82", "礼物" to "\uD83C\uDF81", "红包" to "\uD83E\uDDE7", "发财" to "\uD83D\uDCB0",
        "互粉" to "\uD83E\uDD1D", "笑" to "\uD83D\uDE04", "哭" to "\uD83D\uDE2D", "爱了" to "\u2764\uFE0F"
    )

    fun replaceDouyinEmoticons(text: String): String =
        BRACKET_TAG.replace(text) { m ->
            val tag = m.groupValues[1]
            EMOTICON_MAP[tag] ?: EMOTICON_MAP[tag.lowercase()] ?: ""
        }

    fun normalizeKey(raw: String): String {
        val step1 = raw.lowercase().replace(WHITESPACE_OR_ZW, "").replace(TRAILING_PUNCT, "")
        return REPEAT_CHARS.replace(step1, "$1$1")
    }

    fun cleanTimeline(raw: List<TimelineDanmaku>, dedupEnabled: Boolean, mergeCount: Boolean): List<TimelineDanmaku> {
        val mapped = ArrayList<TimelineDanmaku>(raw.size)
        for (i in 0 until raw.size) {
            val item = raw[i]
            val t = replaceDouyinEmoticons(item.text.trim()).trim()
            if (t.isNotBlank()) mapped.add(item.copy(text = t))
        }
        mapped.sortBy { it.offsetTimeMs }
        if (!dedupEnabled) return mapped
        val buckets = LinkedHashMap<String, Pair<TimelineDanmaku, Int>>(mapped.size)
        for (i in 0 until mapped.size) {
            val item = mapped[i]
            val bucket = item.offsetTimeMs / 6_000L
            val norm = normalizeKey(item.text)
            val key = "${bucket}_${if (norm.isNotBlank()) norm else item.text}"
            val existing = buckets[key]
            if (existing == null) buckets[key] = item to 1
            else buckets[key] = existing.first to (existing.second + 1)
        }
        return buckets.values.map { (item, count) ->
            if (mergeCount && count >= 2) item.copy(text = "${item.text} ×$count") else item
        }
    }
}

/**
 * Dedicated Render-Thread 60fps Hardware-Accelerated Danmaku TextureView for Rilo TV.
 * Fixes danmaku_fps=28.6 / dropped=214 by moving rendering off the Main UI Thread onto a
 * Process.THREAD_PRIORITY_DISPLAY HandlerThread with independent Choreographer VSync,
 * Surface.lockHardwareCanvas(), bounded 80-entry LRU Bitmap cache, and CountDownLatch teardown.
 */
class RiloDanmakuTextureView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private class ActiveDm {
        var lane: Int = 0
        var x: Float = 0f
        var speedPxPerMs: Float = 0.24f
        var widthPx: Float = 0f
        var bitmap: Bitmap? = null
    }

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 20f * scaledDensity
        isFakeBoldText = true
    }
    private val strokePaint = Paint(textPaint).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.0f
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(195, 0, 0, 0)
    }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var rowBmpH = (textPaint.fontMetrics.descent - textPaint.fontMetrics.ascent + 8f).toInt().coerceAtLeast(24)
    private var textBaseline = -textPaint.fontMetrics.ascent + 3f

    private var renderThread: HandlerThread? = null
    private var renderHandler: Handler? = null
    private var renderChoreographer: Choreographer? = null
    private val pendingLock = Any()
    private val pendingActions = ArrayDeque<() -> Unit>(16)
    private var drawSurface: Surface? = null
    @Volatile private var surfaceW = 0
    @Volatile private var surfaceH = 0

    private val itemPool = ArrayDeque<ActiveDm>(40)
    private val active = ArrayList<ActiveDm>(40)
    private val laneFreeAt = LongArray(11)
    private val bitmapCache = LinkedHashMap<String, Bitmap>(96, 0.75f, true)

    private var timeline: List<TimelineDanmaku> = emptyList()
    private var cursorIdx = 0
    private var enabledFlag = true
    private var playing = false
    private var opacity = 0.85f
    private var areaRatio = 0.35f
    private var speedMult = 1.0f
    private var offsetShiftMs = 0L
    private var virtualPosMs = 0.0
    private var lastFrameNanos = 0L
    private var loopRunning = false
    private var canvasCleared = true

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!loopRunning) return
            stepAndRender(frameTimeNanos)
            renderChoreographer?.postFrameCallback(this)
        }
    }

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    private fun postRender(action: () -> Unit) {
        val h = synchronized(pendingLock) {
            val cur = renderHandler
            if (cur == null) {
                if (pendingActions.size < 32) pendingActions.addLast(action)
                null
            } else cur
        }
        h?.post(action)
    }

    fun setTimeline(items: List<TimelineDanmaku>, curPosMs: Long) {
        postRender {
            timeline = items
            clearActiveItems()
            laneFreeAt.fill(0L)
            virtualPosMs = curPosMs.toDouble()
            val eff = curPosMs + offsetShiftMs
            cursorIdx = items.indexOfFirst { it.offsetTimeMs >= eff }.let { if (it < 0) items.size else it }
            lastFrameNanos = 0L
            canvasCleared = false
        }
    }

    fun updateConfig(
        enabled: Boolean,
        isPlaying: Boolean,
        alpha: Float,
        area: Float,
        fontSizeSp: Int,
        speedLevel: Int,
        offsetMs: Long,
        curPosMs: Long
    ) {
        postRender {
            enabledFlag = enabled
            playing = isPlaying
            opacity = alpha.coerceIn(0.2f, 1.0f)
            areaRatio = area.coerceIn(0.20f, 1.0f)
            offsetShiftMs = offsetMs
            speedMult = when (speedLevel) {
                0 -> 0.80f
                2 -> 1.25f
                else -> 1.0f
            }
            val desiredPx = fontSizeSp.coerceIn(14, 30) * scaledDensity
            if (kotlin.math.abs(textPaint.textSize - desiredPx) > 0.5f) {
                textPaint.textSize = desiredPx
                strokePaint.textSize = desiredPx
                val fm = textPaint.fontMetrics
                rowBmpH = (fm.descent - fm.ascent + 8f).toInt().coerceAtLeast(24)
                textBaseline = -fm.ascent + 3f
                clearActiveItems()
                clearBitmapCache()
            }
            if (curPosMs >= 0L) virtualPosMs = curPosMs.toDouble()
            lastFrameNanos = 0L
            if (!enabled) {
                clearActiveItems()
                clearSurfaceOnce()
                stopLoopOnRenderThread()
            } else if (isPlaying && drawSurface != null) {
                startLoopOnRenderThread()
            } else {
                stopLoopOnRenderThread()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (renderThread == null) {
            val ht = HandlerThread("RiloDanmakuRender", Process.THREAD_PRIORITY_DISPLAY)
            ht.start()
            renderThread = ht
            val h = Handler(ht.looper)
            val queued = synchronized(pendingLock) {
                renderHandler = h
                val copy = pendingActions.toList()
                pendingActions.clear()
                copy
            }
            h.post {
                renderChoreographer = Choreographer.getInstance()
                queued.forEach { it.invoke() }
            }
        }
    }

    override fun onDetachedFromWindow() {
        val ht = renderThread
        val h = synchronized(pendingLock) {
            val cur = renderHandler
            renderHandler = null
            pendingActions.clear()
            cur
        }
        renderThread = null
        h?.post {
            stopLoopOnRenderThread()
            clearActiveItems()
            clearBitmapCache()
            drawSurface?.release()
            drawSurface = null
            renderChoreographer = null
            ht?.quitSafely()
        }
        super.onDetachedFromWindow()
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        surfaceW = width
        surfaceH = height
        val s = Surface(st)
        postRender {
            drawSurface?.release()
            drawSurface = s
            canvasCleared = false
            clearSurfaceOnce()
            if (enabledFlag && playing) startLoopOnRenderThread()
        }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        surfaceW = width
        surfaceH = height
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        val h = synchronized(pendingLock) { renderHandler }
        if (h != null) {
            val latch = CountDownLatch(1)
            h.post {
                stopLoopOnRenderThread()
                drawSurface?.release()
                drawSurface = null
                latch.countDown()
            }
            runCatching { latch.await(50L, TimeUnit.MILLISECONDS) }
        }
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    private fun startLoopOnRenderThread() {
        if (!loopRunning && drawSurface != null) {
            loopRunning = true
            lastFrameNanos = 0L
            renderChoreographer?.postFrameCallback(frameCallback)
        }
    }

    private fun stopLoopOnRenderThread() {
        if (loopRunning) {
            loopRunning = false
            lastFrameNanos = 0L
            renderChoreographer?.removeFrameCallback(frameCallback)
        }
    }

    private fun getOrRenderBitmap(text: String, textWidth: Float): Bitmap? {
        bitmapCache[text]?.let { if (!it.isRecycled) return it }
        val bw = (textWidth + 10f).toInt().coerceIn(8, 1280)
        val bmp = runCatching {
            val b = Bitmap.createBitmap(bw, rowBmpH, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawText(text, 4f, textBaseline, strokePaint)
            c.drawText(text, 4f, textBaseline, textPaint)
            b
        }.getOrNull() ?: return null
        bitmapCache[text] = bmp
        while (bitmapCache.size > 80) {
            val iter = bitmapCache.entries.iterator()
            var evicted = false
            while (iter.hasNext()) {
                val e = iter.next()
                var inUse = false
                for (i in 0 until active.size) {
                    if (active[i].bitmap === e.value) { inUse = true; break }
                }
                if (!inUse) {
                    e.value.recycle()
                    iter.remove()
                    evicted = true
                    break
                }
            }
            if (!evicted) break
        }
        return bmp
    }

    private fun clearActiveItems() {
        for (i in active.lastIndex downTo 0) {
            val a = active.removeAt(i)
            a.bitmap = null
            if (itemPool.size < 40) itemPool.addLast(a)
        }
    }

    private fun clearBitmapCache() {
        for (b in bitmapCache.values) if (!b.isRecycled) b.recycle()
        bitmapCache.clear()
    }

    private fun clearSurfaceOnce() {
        if (canvasCleared) return
        val s = drawSurface ?: return
        if (!s.isValid) return
        runCatching {
            val c = s.lockHardwareCanvas()
            try { c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR) }
            finally { s.unlockCanvasAndPost(c) }
            canvasCleared = true
        }
    }

    private fun stepAndRender(frameTimeNanos: Long) {
        val dtMs = if (lastFrameNanos == 0L) 16.67f else ((frameTimeNanos - lastFrameNanos) / 1_000_000f).coerceIn(0f, 40f)
        lastFrameNanos = frameTimeNanos
        virtualPosMs += dtMs.toDouble()
        val nowMs = virtualPosMs.toLong() + offsetShiftMs

        val w = surfaceW.toFloat().coerceAtLeast(1f)
        if (enabledFlag && active.size < 36 && timeline.isNotEmpty()) {
            val maxLanes = ((laneFreeAt.size * areaRatio).toInt()).coerceIn(2, laneFreeAt.size)
            while (cursorIdx < timeline.size && timeline[cursorIdx].offsetTimeMs <= nowMs) {
                val e = timeline[cursorIdx++]
                if (nowMs - e.offsetTimeMs > 1500L) continue
                val tw = textPaint.measureText(e.text)
                val spd = ((w + tw) / 7400f) * speedMult
                var picked = -1
                for (l in 0 until maxLanes) {
                    if (laneFreeAt[l] <= nowMs) { picked = l; break }
                }
                if (picked < 0) continue
                laneFreeAt[picked] = nowMs + ((tw + 56f) / spd).toLong()
                val bmp = getOrRenderBitmap(e.text, tw) ?: continue
                val item = if (itemPool.isNotEmpty()) itemPool.removeFirst() else ActiveDm()
                item.lane = picked
                item.widthPx = tw
                item.speedPxPerMs = spd
                item.x = w
                item.bitmap = bmp
                active.add(item)
            }
        }

        for (i in active.lastIndex downTo 0) {
            val a = active[i]
            a.x -= a.speedPxPerMs * dtMs
            if (a.x + a.widthPx < -24f) {
                active.removeAt(i)
                a.bitmap = null
                if (itemPool.size < 40) itemPool.addLast(a)
            }
        }

        if (!enabledFlag || active.isEmpty()) {
            clearSurfaceOnce()
            return
        }

        val s = drawSurface ?: return
        if (!s.isValid) return
        runCatching {
            val c = s.lockHardwareCanvas()
            try {
                c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                bmpPaint.alpha = (opacity * 255).toInt().coerceIn(40, 255)
                val lineH = rowBmpH * 1.15f
                val topPad = 18f * density
                for (i in 0 until active.size) {
                    val a = active[i]
                    val bmp = a.bitmap ?: continue
                    if (bmp.isRecycled) continue
                    c.drawBitmap(bmp, a.x, topPad + a.lane * lineH, bmpPaint)
                }
                canvasCleared = false
            } finally {
                s.unlockCanvasAndPost(c)
            }
        }
    }
}

@Composable
fun RiloDanmakuOverlay(
    awemeId: String,
    durationMs: Long,
    firstFrameRendered: Boolean,
    exoPlayer: ExoPlayer,
    enabled: Boolean,
    isPlaying: Boolean,
    opacity: Float,
    areaRatio: Float,
    fontSizeSp: Int,
    speedLevel: Int,
    dedupEnabled: Boolean,
    mergeCount: Boolean,
    offsetMs: Long
) {
    val ctx = LocalContext.current
    val dmView = remember { RiloDanmakuTextureView(ctx) }

    LaunchedEffect(awemeId, enabled, dedupEnabled, mergeCount) {
        if (!enabled || awemeId.isBlank()) {
            dmView.setTimeline(emptyList(), 0L)
            return@LaunchedEffect
        }
        val app = ctx.applicationContext as RiloApp
        val realDur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
        val seg0 = RiloExploreCache.getDanmakuSeg(awemeId, 0) ?: withContext(Dispatchers.IO) {
            val endMs = minOf(60_000L, maxOf(realDur, 60_000L))
            val fetched = DouyinExploreApi.fetchDanmakuSegment(
                app.danmakuHttpClient, app.sessionManager, awemeId, realDur, 0L, endMs
            )
            RiloExploreCache.putDanmakuSeg(awemeId, 0, fetched)
            fetched
        }
        val cleaned = withContext(Dispatchers.Default) {
            DanmakuCleaner.cleanTimeline(seg0.items, dedupEnabled, mergeCount)
        }
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        dmView.setTimeline(cleaned, pos)
        RiloDiagnostics.log("Danmaku", "Timeline synced total=${cleaned.size} pos=${pos}ms aweme=${awemeId.takeLast(6)}")
    }

    LaunchedEffect(enabled, isPlaying, firstFrameRendered, opacity, areaRatio, fontSizeSp, speedLevel, offsetMs) {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        dmView.updateConfig(
            enabled = enabled && firstFrameRendered,
            isPlaying = isPlaying,
            alpha = opacity,
            area = areaRatio,
            fontSizeSp = fontSizeSp,
            speedLevel = speedLevel,
            offsetMs = offsetMs,
            curPosMs = pos
        )
    }

    DisposableEffect(Unit) {
        onDispose { dmView.setTimeline(emptyList(), 0L) }
    }

    AndroidView(
        factory = { dmView },
        modifier = Modifier.fillMaxSize()
    )
}
