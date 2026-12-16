package com.poixtig.pulso.ui.feed

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderNode
import android.graphics.Typeface
import android.os.Build
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Choreographer
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.data.api.DouyinExploreApi
import com.poixtig.pulso.data.api.PulsoExploreCache
import com.poixtig.pulso.data.api.TimelineDanmaku
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil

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

private class ActiveDanmaku {
    var text: String = ""
    var lane: Int = 0
    var x: Float = 0f
    var speedPxPerSec: Float = 180f
    var widthPx: Float = 0f
    var heightPx: Float = 0f
    var renderNode: RenderNode? = null
    var staticLayout: StaticLayout? = null

    fun reset() {
        text = ""
        renderNode?.discardDisplayList()
        staticLayout = null
    }
}

/**
 * Hardware-accelerated native View driven by Choreographer VSYNC:
 * - Strictly aligned to ExoPlayer STATE_READY + firstFrameRendered + monotonic clock interpolation
 * - Entry lead compensation (900ms) + user calibration offset (-3s..+3s)
 * - Full color ZWJ Emoji via StaticLayout cached into GPU RenderNode (API 29+, 0 Dalvik Bitmap RAM!)
 * - Pooled ActiveDanmaku objects + background cleaning + fps/frame_ms telemetry
 */
class DanmakuOverlayView(
    context: Context,
    private val app: PulsoApp,
    private val exoPlayer: ExoPlayer,
    private val scope: CoroutineScope
) : View(context), Choreographer.FrameCallback {

    companion object {
        private const val SEGMENT_MS = 60_000L
        private const val PREFETCH_AHEAD_MS = 15_000L
        private const val ENTRY_LEAD_MS = 900L
        private const val MAX_ACTIVE_HARD_CAP = 14
    }

    private val density = context.resources.displayMetrics.density
    private val scaledDensity = context.resources.displayMetrics.scaledDensity
    private val topSafePx = 48f * density
    private val minHorizGapPx = 46f * density

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 19f * scaledDensity
    }
    private val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.argb(200, 0, 0, 0)
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeJoin = Paint.Join.ROUND
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 19f * scaledDensity
    }
    private val cachedFontMetrics = Paint.FontMetrics().also { textPaint.getFontMetrics(it) }

    private var currentAwemeId = ""
    private var currentDurationMs = 60_000L
    private var isEnabledFlag = false
    private var firstFrameReady = false
    private var opacity = 0.8f
    private var areaRatio = 0.5f
    private var fontSizeSp = 19
    private var speedLevel = 1
    private var dedupEnabled = true
    private var mergeCount = true
    private var userOffsetMs = 0

    private val rawBySegment = HashMap<Int, List<TimelineDanmaku>>()
    private val loadingSegments = HashSet<Int>()
    private val loadedSegments = HashSet<Int>()
    private var timeline: List<TimelineDanmaku> = emptyList()
    private var cursorIdx = 0

    private val active = ArrayList<ActiveDanmaku>(MAX_ACTIVE_HARD_CAP)
    private val pool = ArrayList<ActiveDanmaku>(MAX_ACTIVE_HARD_CAP)
    private var fetchJobs = ArrayList<Job>(4)

    private var running = false
    private var lastFrameNanos = 0L
    private var anchorPlayerPosMs = -1L
    private var anchorNanos = 0L
    private var lastRawPlayerPosMs = -1L

    // Telemetry counters
    private var perfFrames = 0
    private var perfDropped = 0
    private var perfDrawNsSum = 0L
    private var perfActiveMax = 0
    private var perfActiveNs = 0L

    fun updateConfig(
        awemeId: String,
        durationMs: Long,
        firstFrameRendered: Boolean,
        enabled: Boolean,
        opacity: Float,
        areaRatio: Float,
        fontSizeSp: Int,
        speedLevel: Int,
        dedupEnabled: Boolean,
        mergeCount: Boolean,
        offsetMs: Int
    ) {
        val styleChanged = (this.fontSizeSp != fontSizeSp || this.opacity != opacity)
        val filterChanged = (this.dedupEnabled != dedupEnabled || this.mergeCount != mergeCount)
        val offsetChanged = (this.userOffsetMs != offsetMs)
        this.isEnabledFlag = enabled
        this.firstFrameReady = firstFrameRendered
        this.opacity = opacity.coerceIn(0.35f, 1.0f)
        this.areaRatio = areaRatio.coerceIn(0.25f, 1.0f)
        this.fontSizeSp = fontSizeSp.coerceIn(14, 28)
        this.speedLevel = speedLevel.coerceIn(0, 2)
        this.dedupEnabled = dedupEnabled
        this.mergeCount = mergeCount
        this.userOffsetMs = offsetMs.coerceIn(-3000, 3000)
        if (durationMs > 0L) this.currentDurationMs = durationMs

        if (styleChanged) {
            val px = this.fontSizeSp * scaledDensity
            textPaint.textSize = px
            strokePaint.textSize = px
            textPaint.getFontMetrics(cachedFontMetrics)
            val a = (this.opacity * 255).toInt().coerceIn(60, 255)
            textPaint.alpha = a
            strokePaint.alpha = (a * 0.78f).toInt().coerceIn(45, 210)
            // Re-record active RenderNodes on font/opacity change
            for (i in 0 until active.size) recordSprite(active[i])
        }
        if (awemeId != currentAwemeId) {
            flushPerfTelemetry()
            resetForVideo(awemeId, durationMs)
        } else if (filterChanged) {
            rebuildTimelineAsync(currentEffectivePosMs())
        } else if (offsetChanged) {
            cursorIdx = findIndexAtOrAfter(timeline, currentEffectivePosMs() - 250L)
        }
        if (enabled && awemeId.isNotBlank()) {
            visibility = VISIBLE
            if (loadedSegments.isEmpty() && loadingSegments.isEmpty()) {
                val seg = (exoPlayer.currentPosition.coerceAtLeast(0L) / SEGMENT_MS).toInt()
                requestSegment(seg, retryOnEmpty = true)
            }
            startLoop()
        } else {
            stopLoop()
            recycleAllActive()
            visibility = GONE
        }
    }

    private fun currentEffectivePosMs(): Long =
        (exoPlayer.currentPosition.coerceAtLeast(0L) + ENTRY_LEAD_MS + userOffsetMs).coerceAtLeast(0L)

    private fun obtainItem(): ActiveDanmaku =
        if (pool.isNotEmpty()) pool.removeAt(pool.lastIndex) else ActiveDanmaku()

    private fun recycleItem(d: ActiveDanmaku) {
        d.reset()
        if (pool.size < MAX_ACTIVE_HARD_CAP) pool.add(d)
    }

    private fun recycleAllActive() {
        for (i in active.lastIndex downTo 0) recycleItem(active.removeAt(i))
    }

    private fun recordSprite(d: ActiveDanmaku) {
        val rawW = ceil(textPaint.measureText(d.text).toDouble()).toInt().coerceAtLeast(16)
        val fm = textPaint.fontMetrics
        val padX = (6f * density).toInt()
        val padY = (4f * density).toInt()
        val w = rawW + padX * 2
        val h = (ceil((fm.descent - fm.ascent).toDouble()).toInt() + padY * 2).coerceAtLeast(16)
        val baseline = padY - fm.ascent
        d.widthPx = w.toFloat()
        d.heightPx = h.toFloat()
        d.staticLayout = null
        if (Build.VERSION.SDK_INT >= 29) {
            val node = d.renderNode ?: RenderNode("dm").also { d.renderNode = it }
            node.setPosition(0, 0, w, h)
            val rec = node.beginRecording(w, h)
            rec.drawText(d.text, padX.toFloat(), baseline, strokePaint)
            rec.drawText(d.text, padX.toFloat(), baseline, textPaint)
            node.endRecording()
        }
    }

    private fun resetForVideo(awemeId: String, durationMs: Long) {
        currentAwemeId = awemeId
        currentDurationMs = durationMs.coerceAtLeast(30_000L)
        cancelAllFetches()
        rawBySegment.clear()
        loadingSegments.clear()
        loadedSegments.clear()
        timeline = emptyList()
        recycleAllActive()
        cursorIdx = 0
        anchorPlayerPosMs = -1L
        anchorNanos = 0L
        lastRawPlayerPosMs = -1L
        perfFrames = 0; perfDropped = 0; perfDrawNsSum = 0L; perfActiveMax = 0; perfActiveNs = 0L
        if (isEnabledFlag && awemeId.isNotBlank()) {
            requestSegment(0, retryOnEmpty = true)
        }
    }

    private fun cancelAllFetches() {
        for (i in 0 until fetchJobs.size) fetchJobs[i].cancel()
        fetchJobs.clear()
        DouyinExploreApi.cancelDanmakuRequests(app.danmakuHttpClient)
    }

    private fun requestSegment(segIdx: Int, retryOnEmpty: Boolean = false) {
        if (segIdx < 0 || currentAwemeId.isBlank()) return
        if (segIdx in loadedSegments || segIdx in loadingSegments) return
        val cached = PulsoExploreCache.getDanmakuSeg(currentAwemeId, segIdx)
        if (cached != null) {
            loadedSegments.add(segIdx)
            PulsoDiagnostics.log("Danmaku", "danmaku_cache_hit=true seg=$segIdx count=${cached.items.size} aweme=${currentAwemeId.takeLast(6)}")
            if (cached.items.isNotEmpty()) {
                rawBySegment[segIdx] = cached.items
                rebuildTimelineAsync(currentEffectivePosMs())
            }
            return
        }
        val startMs = segIdx * SEGMENT_MS
        val realDur = exoPlayer.duration.takeIf { it > 0L } ?: currentDurationMs
        if (segIdx > 0 && startMs >= realDur + 2_000L) return
        val endMs = if (realDur > startMs) minOf(startMs + SEGMENT_MS, realDur) else startMs + SEGMENT_MS
        loadingSegments.add(segIdx)
        val targetAweme = currentAwemeId
        val job = scope.launch {
            var seg = DouyinExploreApi.fetchDanmakuSegment(
                app.danmakuHttpClient, app.sessionManager, targetAweme, realDur, startMs, endMs
            )
            if (retryOnEmpty && seg.statusCode != 0 && targetAweme == currentAwemeId) {
                delay(1_200L)
                seg = DouyinExploreApi.fetchDanmakuSegment(
                    app.danmakuHttpClient, app.sessionManager, targetAweme, realDur, startMs, endMs
                )
            }
            if (targetAweme != currentAwemeId) return@launch
            loadingSegments.remove(segIdx)
            if (seg.statusCode == 0) {
                loadedSegments.add(segIdx)
                PulsoExploreCache.putDanmakuSeg(targetAweme, segIdx, seg)
                if (seg.items.isNotEmpty()) {
                    rawBySegment[segIdx] = seg.items
                    rebuildTimelineAsync(currentEffectivePosMs())
                } else if (segIdx == 0) {
                    PulsoDiagnostics.log("Danmaku", "Native seg=0 count=0 (no danmaku) aweme=${targetAweme.takeLast(6)}")
                }
            } else {
                PulsoDiagnostics.log("Danmaku", "Seg=$segIdx failed status=${seg.statusCode}, will allow retry")
            }
        }
        fetchJobs.add(job)
    }

    private fun rebuildTimelineAsync(targetEffPosMs: Long) {
        val snapshot = ArrayList<TimelineDanmaku>(128)
        for (list in rawBySegment.values) snapshot.addAll(list)
        val targetAweme = currentAwemeId
        val dedup = dedupEnabled
        val merge = mergeCount
        scope.launch {
            val cleaned = withContext(Dispatchers.Default) {
                DanmakuCleaner.cleanTimeline(snapshot, dedup, merge)
            }
            if (targetAweme != currentAwemeId) return@launch
            timeline = cleaned
            val liveEff = currentEffectivePosMs()
            cursorIdx = findIndexAtOrAfter(cleaned, maxOf(targetEffPosMs, liveEff) - 300L)
            PulsoDiagnostics.log("Danmaku", "Timeline synced segs=${loadedSegments.size} total=${cleaned.size} pos=${exoPlayer.currentPosition}ms eff=${liveEff}ms aweme=${targetAweme.takeLast(6)}")
        }
    }

    private fun findIndexAtOrAfter(list: List<TimelineDanmaku>, targetMs: Long): Int {
        var lo = 0; var hi = list.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].offsetTimeMs < targetMs) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun flushPerfTelemetry() {
        if (perfFrames >= 60 && perfActiveNs > 200_000_000L) {
            val elapsedSec = (perfActiveNs / 1_000_000_000.0).coerceAtLeast(0.1)
            val fps = (perfFrames / elapsedSec).coerceAtMost(60.0)
            val avgMs = (perfDrawNsSum / perfFrames.toDouble()) / 1_000_000.0
            PulsoDiagnostics.log("Danmaku", String.format("Perf danmaku_fps=%.1f frame_ms=%.2f dropped=%d activeMax=%d aweme=%s", fps, avgMs, perfDropped, perfActiveMax, currentAwemeId.takeLast(6)))
        }
        perfFrames = 0; perfDropped = 0; perfDrawNsSum = 0L; perfActiveMax = 0; perfActiveNs = 0L
    }

    private val idleWakeRunnable = Runnable {
        if (running) {
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun startLoop() {
        if (running) return
        running = true
        lastFrameNanos = 0L
        perfActiveNs = 0L
        removeCallbacks(idleWakeRunnable)
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopLoop() {
        if (!running) return
        running = false
        removeCallbacks(idleWakeRunnable)
        Choreographer.getInstance().removeFrameCallback(this)
        flushPerfTelemetry()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        cancelAllFetches()
        super.onDetachedFromWindow()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val readyAndPlaying = isEnabledFlag && firstFrameReady &&
            exoPlayer.isPlaying && exoPlayer.playbackState == Player.STATE_READY && width > 0
        if (!readyAndPlaying) {
            lastFrameNanos = 0L
            if (active.isNotEmpty() && !exoPlayer.isPlaying) invalidate()
            postDelayed(idleWakeRunnable, 220L)
            return
        }
        // Cap Mali-G52 danmaku canvas redraws to ~60fps even on 120Hz/144Hz Mini LED panels
        val minFrameIntervalNs = 15_500_000L
        if (lastFrameNanos != 0L && (frameTimeNanos - lastFrameNanos) < minFrameIntervalNs) {
            Choreographer.getInstance().postFrameCallback(this)
            return
        }
        val refreshHz = (display?.refreshRate ?: 60f).coerceIn(24f, 60f)
        val expectedFrameNs = (1_000_000_000f / refreshHz).toLong()
        val dropThresholdNs = maxOf((expectedFrameNs * 1.65).toLong(), 36_000_000L)
        val dtNs = if (lastFrameNanos == 0L) expectedFrameNs else (frameTimeNanos - lastFrameNanos)
        val dt = (dtNs / 1_000_000_000f).coerceIn(0f, 0.06f)
        if (lastFrameNanos != 0L && active.isNotEmpty()) {
            perfActiveNs += dtNs.coerceAtMost(100_000_000L)
            if (dtNs > dropThresholdNs) perfDropped++
        }
        lastFrameNanos = frameTimeNanos

        if (readyAndPlaying) {
            val rawPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val playSpeed = exoPlayer.playbackParameters.speed.coerceIn(0.5f, 2.5f)
            val realDur = exoPlayer.duration.takeIf { it > 0L } ?: currentDurationMs
            if (realDur > currentDurationMs) currentDurationMs = realDur

            // Seek / loop detection
            if (lastRawPlayerPosMs >= 0L && abs(rawPosMs - lastRawPlayerPosMs) > 1_800L) {
                recycleAllActive()
                anchorPlayerPosMs = rawPosMs
                anchorNanos = frameTimeNanos
                val eff = (rawPosMs + ENTRY_LEAD_MS + userOffsetMs).coerceAtLeast(0L)
                cursorIdx = findIndexAtOrAfter(timeline, eff - 200L)
                val targetSeg = (rawPosMs / SEGMENT_MS).toInt()
                if (targetSeg !in loadedSegments) {
                    cancelAllFetches()
                    loadingSegments.clear()
                    requestSegment(targetSeg)
                }
            } else if (anchorPlayerPosMs < 0L || rawPosMs != lastRawPlayerPosMs) {
                anchorPlayerPosMs = rawPosMs
                anchorNanos = frameTimeNanos
            }
            lastRawPlayerPosMs = rawPosMs

            // High-precision monotonic clock interpolation
            val interpDeltaMs = (((frameTimeNanos - anchorNanos) / 1_000_000.0) * playSpeed).toLong().coerceIn(0L, 600L)
            val smoothPosMs = anchorPlayerPosMs + interpDeltaMs
            val effectivePosMs = (smoothPosMs + ENTRY_LEAD_MS + userOffsetMs).coerceAtLeast(0L)

            // Prefetch current and upcoming 60s segments
            val curSeg = (smoothPosMs / SEGMENT_MS).toInt()
            if (curSeg !in loadedSegments && curSeg !in loadingSegments) requestSegment(curSeg)
            val segEndMs = (curSeg + 1) * SEGMENT_MS
            if (smoothPosMs >= segEndMs - PREFETCH_AHEAD_MS && segEndMs < realDur) {
                requestSegment(curSeg + 1)
            }

            // Spawn timeline-matched danmakus with entry lead & collision avoidance
            val lanes = laneCount()
            val maxActive = minOf(lanes * 3, MAX_ACTIVE_HARD_CAP)
            val speedMult = (when (speedLevel) { 0 -> 0.75f; 2 -> 1.35f; else -> 1.0f }) * playSpeed
            val vRect = computeVideoRect()
            val vRight = vRect.right
            val vLeft = vRect.left

            var spawned = 0
            while (cursorIdx < timeline.size && spawned < 2 && active.size < maxActive) {
                val next = timeline[cursorIdx]
                if (next.offsetTimeMs > effectivePosMs + 120L) break
                if (effectivePosMs - next.offsetTimeMs > 2_600L) {
                    cursorIdx++
                    continue
                }
                val startX = vRight + 8f
                val candSpeed = (158f * (density / 2f).coerceAtLeast(0.85f) + (cursorIdx % 3) * 14f) * speedMult
                val lane = findFreeLane(lanes, vRight, startX, candSpeed)
                cursorIdx++
                if (lane >= 0) {
                    val item = obtainItem()
                    item.text = next.text
                    item.lane = lane
                    item.x = startX
                    item.speedPxPerSec = candSpeed
                    recordSprite(item)
                    active.add(item)
                    spawned++
                }
            }

            for (i in active.lastIndex downTo 0) {
                val d = active[i]
                d.x -= d.speedPxPerSec * dt
                if (d.x + d.widthPx < vLeft - 16f) recycleItem(active.removeAt(i))
            }
            if (active.size > perfActiveMax) perfActiveMax = active.size
            if (active.isNotEmpty()) {
                perfFrames++
                if (perfFrames >= 1200) flushPerfTelemetry()
                invalidate()
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                // No active danmaku on screen: avoid 30-60Hz empty Choreographer spin
                val nextUpcomingMs = timeline.getOrNull(cursorIdx)?.offsetTimeMs
                val waitMs = if (nextUpcomingMs != null && nextUpcomingMs - effectivePosMs <= 1_200L) 40L else 220L
                lastFrameNanos = 0L
                postDelayed(idleWakeRunnable, waitMs)
            }
            return
        } else if (active.isNotEmpty() && !exoPlayer.isPlaying) {
            invalidate()
        }

        postDelayed(idleWakeRunnable, 220L)
    }

    private val videoRect = android.graphics.RectF()

    private fun computeVideoRect(): android.graphics.RectF {
        val vw = width.toFloat().coerceAtLeast(1f)
        val vh = height.toFloat().coerceAtLeast(1f)
        val sz = exoPlayer.videoSize
        if (sz.width <= 0 || sz.height <= 0) {
            videoRect.set(0f, 0f, vw, vh)
            return videoRect
        }
        val videoAspect = sz.width.toFloat() / sz.height.toFloat()
        val viewAspect = vw / vh
        if (viewAspect > videoAspect) {
            // Portrait or narrower video centered horizontally
            val drawW = vh * videoAspect
            val left = (vw - drawW) * 0.5f
            videoRect.set(left, 0f, left + drawW, vh)
        } else {
            // Wider video centered vertically
            val drawH = vw / videoAspect
            val top = (vh - drawH) * 0.5f
            videoRect.set(0f, top, vw, top + drawH)
        }
        return videoRect
    }

    private fun laneCount(): Int = when {
        areaRatio <= 0.30f -> 3
        areaRatio <= 0.55f -> 6
        areaRatio <= 0.80f -> 9
        else -> 12
    }

    private fun findFreeLane(lanes: Int, canvasW: Float, startX: Float, candSpeed: Float): Int {
        for (attempt in 0 until lanes) {
            val laneIdx = (cursorIdx + attempt) % lanes
            var rightmost: ActiveDanmaku? = null
            for (i in 0 until active.size) {
                val it = active[i]
                if (it.lane == laneIdx && (rightmost == null || it.x > rightmost.x)) rightmost = it
            }
            if (rightmost == null) return laneIdx
            val tailX = rightmost.x + rightmost.widthPx
            if (tailX + minHorizGapPx < canvasW) {
                val timePrevExit = (tailX + 40f).coerceAtLeast(1f) / rightmost.speedPxPerSec
                val noCatchUp = candSpeed <= rightmost.speedPxPerSec ||
                    ((startX - tailX - minHorizGapPx) / (candSpeed - rightmost.speedPxPerSec)) > timePrevExit
                if (noCatchUp) return laneIdx
            }
        }
        return -1
    }

    override fun onDraw(canvas: Canvas) {
        if (!isEnabledFlag || !firstFrameReady || !exoPlayer.isPlaying || active.isEmpty()) return
        val t0 = System.nanoTime()
        val vRect = computeVideoRect()
        val saveClip = canvas.save()
        canvas.clipRect(vRect)
        val lanes = laneCount()
        val baseTop = vRect.top + topSafePx
        val usableH = (vRect.height() - topSafePx - 24f * density).coerceAtLeast(120f)
        val maxH = (usableH * areaRatio).coerceAtLeast(100f)
        val laneH = (maxH / lanes).coerceAtLeast(textPaint.textSize * 1.48f)
        for (i in 0 until active.size) {
            val d = active[i]
            if (d.lane < lanes) {
                val y = baseTop + d.lane * laneH
                if (y + d.heightPx <= vRect.bottom - 10f) {
                    val node = d.renderNode
                    val drawX = d.x
                    val drawY = kotlin.math.round(y)
                    if (Build.VERSION.SDK_INT >= 29 && node != null && node.hasDisplayList()) {
                        canvas.save()
                        canvas.translate(drawX, drawY)
                        canvas.drawRenderNode(node)
                        canvas.restore()
                    } else {
                        val baseline = drawY + (4f * density) - cachedFontMetrics.ascent
                        canvas.drawText(d.text, drawX + 6f * density, baseline, strokePaint)
                        canvas.drawText(d.text, drawX + 6f * density, baseline, textPaint)
                    }
                }
            }
        }
        canvas.restoreToCount(saveClip)
        perfDrawNsSum += (System.nanoTime() - t0)
    }
}

@Composable
fun PulsoDanmakuOverlay(
    awemeId: String,
    durationMs: Long,
    firstFrameRendered: Boolean,
    exoPlayer: ExoPlayer,
    enabled: Boolean,
    isPlaying: Boolean,
    opacity: Float,
    areaRatio: Float,
    fontSizeSp: Int = 19,
    speedLevel: Int = 1,
    dedupEnabled: Boolean = true,
    mergeCount: Boolean = true,
    offsetMs: Int = 0,
    modifier: Modifier = Modifier
) {
    if (!enabled || awemeId.isBlank()) return
    val ctx = LocalContext.current
    val app = remember(ctx) { ctx.applicationContext as PulsoApp }
    val scope = rememberCoroutineScope()
    val viewRef = remember { arrayOfNulls<DanmakuOverlayView>(1) }

    DisposableEffect(Unit) {
        onDispose { viewRef[0]?.stopLoop() }
    }

    AndroidView(
        factory = { c ->
            DanmakuOverlayView(c, app, exoPlayer, scope).also {
                viewRef[0] = it
                it.updateConfig(awemeId, durationMs, firstFrameRendered, enabled, opacity, areaRatio, fontSizeSp, speedLevel, dedupEnabled, mergeCount, offsetMs)
            }
        },
        update = { v ->
            v.updateConfig(awemeId, durationMs, firstFrameRendered, enabled, opacity, areaRatio, fontSizeSp, speedLevel, dedupEnabled, mergeCount, offsetMs)
        },
        modifier = modifier.fillMaxSize()
    )
}
