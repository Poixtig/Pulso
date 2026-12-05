package com.poixtig.rilo.ui.feed

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Choreographer
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.data.api.DouyinExploreApi
import com.poixtig.rilo.data.api.TimelineDanmaku
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

object DanmakuCleaner {
    private val TRAILING_PUNCT = Regex("[!！?？。.~～,，…·\\s]+$")
    private val WHITESPACE_OR_ZW = Regex("[\\s\\u200B-\\u200D\\uFEFF]+")
    private val REPEAT_CHARS = Regex("(.)\\1{2,}")
    private val BRACKET_TAG = Regex("\\[([^\\[\\]]{1,8})\\]")

    private val EMOTICON_MAP = mapOf(
        "捂脸" to "\uD83E\uDD26", "捂脸哭" to "\uD83E\uDD26", "笑哭" to "\uD83D\uDE02", "破涕为笑" to "\uD83D\uDE02",
        "大笑" to "\uD83D\uDE04", "呲牙" to "\uD83D\uDE01", "偷笑" to "\uD83E\uDD2D", "坏笑" to "\uD83D\uDE0F",
        "奸笑" to "\uD83D\uDE0F", "微笑" to "\uD83D\uDE42", "憨笑" to "\uD83D\uDE05", "害羞" to "\uD83D\uDE33",
        "机智" to "\uD83D\uDE0E", "酷" to "\uD83D\uDE0E", "灵机一动" to "\uD83D\uDCA1", "思考" to "\uD83E\uDD14",
        "流泪" to "\uD83D\uDE2D", "泪奔" to "\uD83D\uDE2D", "大哭" to "\uD83D\uDE2D", "哭惹" to "\uD83D\uDE22",
        "委屈" to "\uD83E\uDD7A", "可怜" to "\uD83E\uDD7A", "发怒" to "\uD83D\uDE21", "生气" to "\uD83D\uDE20",
        "惊讶" to "\uD83D\uDE2E", "惊喜" to "\uD83E\uDD29", "惊恐" to "\uD83D\uDE31", "石化" to "\uD83D\uDE33",
        "无语" to "\uD83D\uDE11", "黑脸" to "\uD83D\uDE11", "翻白眼" to "\uD83D\uDE44", "撇嘴" to "\uD83D\uDE12",
        "摊手" to "\uD83E\uDD37", "晕" to "\uD83D\uDE35", "吐血" to "\uD83E\uDD2E", "吐" to "\uD83E\uDD2E",
        "困" to "\uD83D\uDE34", "色" to "\uD83D\uDE0D", "亲亲" to "\uD83D\uDE18", "飞吻" to "\uD83D\uDE18",
        "赞" to "\uD83D\uDC4D", "赞同" to "\uD83D\uDC4D", "强" to "\uD83D\uDCAA", "加油" to "\uD83D\uDCAA",
        "给力" to "\uD83D\uDD25", "火" to "\uD83D\uDD25", "鼓掌" to "\uD83D\uDC4F", "比心" to "\uD83E\uDEF6",
        "爱心" to "\u2764\uFE0F", "送心" to "\uD83D\uDC96", "心碎" to "\uD83D\uDC94", "玫瑰" to "\uD83C\uDF39",
        "狗头" to "\uD83D\uDC36", "吃瓜" to "\uD83C\uDF49", "看" to "\uD83D\uDC40", "来看我" to "\uD83D\uDC40",
        "谢谢" to "\uD83D\uDE4F", "抱拳" to "\uD83D\uDE4F", "合十" to "\uD83D\uDE4F", "握手" to "\uD83E\uDD1D",
        "再见" to "\uD83D\uDC4B", "OK" to "\uD83D\uDC4C", "庆祝" to "\uD83C\uDF89", "打call" to "\uD83D\uDCE3",
        "骷髅" to "\uD83D\uDC80", "衰" to "\uD83D\uDE1E", "666" to "666", "绝" to "\uD83D\uDC4D"
    )

    fun replaceDouyinEmoticons(text: String): String =
        BRACKET_TAG.replace(text) { m -> EMOTICON_MAP[m.groupValues[1]] ?: m.value }

    fun normalizeKey(raw: String): String {
        val step1 = raw.lowercase().replace(WHITESPACE_OR_ZW, "").replace(TRAILING_PUNCT, "")
        return REPEAT_CHARS.replace(step1, "$1$1")
    }

    /** Windowed timeline dedup (groups identical spam within 6-second buckets). */
    fun cleanTimeline(raw: List<TimelineDanmaku>, dedupEnabled: Boolean, mergeCount: Boolean): List<TimelineDanmaku> {
        val mapped = raw.mapNotNull { item ->
            val t = replaceDouyinEmoticons(item.text.trim())
            if (t.isBlank()) null else item.copy(text = t)
        }.sortedBy { it.offsetTimeMs }
        if (!dedupEnabled) return mapped
        val buckets = LinkedHashMap<String, Pair<TimelineDanmaku, Int>>(mapped.size)
        for (item in mapped) {
            val bucket = item.offsetTimeMs / 6_000L
            val key = "${bucket}_${normalizeKey(item.text).ifBlank { item.text }}"
            val existing = buckets[key]
            if (existing == null) buckets[key] = item to 1
            else buckets[key] = existing.first to (existing.second + 1)
        }
        return buckets.values.map { (item, count) ->
            if (mergeCount && count >= 2) item.copy(text = "${item.text} ×$count") else item
        }
    }
}

private class ActiveDanmaku(
    var text: String = "",
    var lane: Int = 0,
    var x: Float = 0f,
    var speedPxPerSec: Float = 180f,
    var widthPx: Float = 0f
)

/**
 * Hardware-accelerated native View driven by Choreographer VSYNC.
 * Zero Compose recomposition, zero per-frame allocations, single-pass GPU shadow text,
 * strict ExoPlayer clock sync + 60s segmented timeline prefetch + instant seek reset.
 */
class DanmakuOverlayView(
    context: Context,
    private val app: RiloApp,
    private val exoPlayer: ExoPlayer,
    private val scope: CoroutineScope
) : View(context), Choreographer.FrameCallback {

    companion object {
        private const val SEGMENT_MS = 60_000L
        private const val PREFETCH_AHEAD_MS = 15_000L
    }

    private val density = context.resources.displayMetrics.density
    private val scaledDensity = context.resources.displayMetrics.scaledDensity
    private val topSafePx = 48f * density
    private val minHorizGapPx = 44f * density

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 19f * scaledDensity
        setShadowLayer(3.2f * density, 0f, 1.2f * density, Color.argb(220, 0, 0, 0))
    }

    private var currentAwemeId = ""
    private var currentDurationMs = 60_000L
    private var isEnabledFlag = false
    private var opacity = 0.8f
    private var areaRatio = 0.5f
    private var fontSizeSp = 19
    private var speedLevel = 1
    private var dedupEnabled = true
    private var mergeCount = true

    private val rawBySegment = HashMap<Int, List<TimelineDanmaku>>()
    private val loadingSegments = HashSet<Int>()
    private val loadedSegments = HashSet<Int>()
    private var timeline: List<TimelineDanmaku> = emptyList()
    private var cursorIdx = 0
    private val active = ArrayList<ActiveDanmaku>(28)
    private var fetchJobs = ArrayList<Job>(4)

    private var running = false
    private var lastFrameNanos = 0L
    private var lastPlayerPosMs = -1L

    fun updateConfig(
        awemeId: String,
        durationMs: Long,
        enabled: Boolean,
        opacity: Float,
        areaRatio: Float,
        fontSizeSp: Int,
        speedLevel: Int,
        dedupEnabled: Boolean,
        mergeCount: Boolean
    ) {
        val styleChanged = (this.fontSizeSp != fontSizeSp || this.opacity != opacity)
        val filterChanged = (this.dedupEnabled != dedupEnabled || this.mergeCount != mergeCount)
        this.isEnabledFlag = enabled
        this.opacity = opacity.coerceIn(0.35f, 1.0f)
        this.areaRatio = areaRatio.coerceIn(0.25f, 1.0f)
        this.fontSizeSp = fontSizeSp.coerceIn(14, 28)
        this.speedLevel = speedLevel.coerceIn(0, 2)
        this.dedupEnabled = dedupEnabled
        this.mergeCount = mergeCount
        if (durationMs > 0L) this.currentDurationMs = durationMs

        if (styleChanged) {
            textPaint.textSize = this.fontSizeSp * scaledDensity
            textPaint.alpha = (this.opacity * 255).toInt()
        }
        if (awemeId != currentAwemeId) {
            resetForVideo(awemeId, durationMs)
        } else if (filterChanged) {
            rebuildTimeline(exoPlayer.currentPosition.coerceAtLeast(0L))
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
            active.clear()
            visibility = GONE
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
        active.clear()
        cursorIdx = 0
        lastPlayerPosMs = -1L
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
        val startMs = segIdx * SEGMENT_MS
        val realDur = exoPlayer.duration.takeIf { it > 0L } ?: currentDurationMs
        if (segIdx > 0 && startMs >= realDur + 2_000L) return
        val endMs = minOf(startMs + SEGMENT_MS, maxOf(realDur, startMs + SEGMENT_MS))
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
            loadedSegments.add(segIdx)
            if (seg.items.isNotEmpty()) {
                rawBySegment[segIdx] = seg.items
                rebuildTimeline(exoPlayer.currentPosition.coerceAtLeast(0L))
            } else if (segIdx == 0) {
                RiloDiagnostics.log("Danmaku", "Native seg=0 count=0 (video has no danmaku) aweme=${targetAweme.takeLast(6)}")
            }
        }
        fetchJobs.add(job)
    }

    private fun rebuildTimeline(currentPosMs: Long) {
        val merged = ArrayList<TimelineDanmaku>(64)
        for (list in rawBySegment.values) merged.addAll(list)
        val cleaned = DanmakuCleaner.cleanTimeline(merged, dedupEnabled, mergeCount)
        timeline = cleaned
        cursorIdx = findIndexAtOrAfter(cleaned, currentPosMs - 400L)
        RiloDiagnostics.log("Danmaku", "Timeline synced segs=${loadedSegments.size} total=${cleaned.size} pos=${currentPosMs}ms aweme=${currentAwemeId.takeLast(6)}")
    }

    private fun findIndexAtOrAfter(list: List<TimelineDanmaku>, targetMs: Long): Int {
        var lo = 0; var hi = list.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].offsetTimeMs < targetMs) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun startLoop() {
        if (running) return
        running = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopLoop() {
        if (!running) return
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        cancelAllFetches()
        super.onDetachedFromWindow()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val dt = if (lastFrameNanos == 0L) 0.016f else ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastFrameNanos = frameTimeNanos

        if (isEnabledFlag && exoPlayer.isPlaying && width > 0) {
            val posMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val realDur = exoPlayer.duration.takeIf { it > 0L } ?: currentDurationMs
            if (realDur > currentDurationMs) currentDurationMs = realDur

            // Instant seek / video-loop detection
            if (lastPlayerPosMs >= 0L && abs(posMs - lastPlayerPosMs) > 1_800L) {
                active.clear()
                cursorIdx = findIndexAtOrAfter(timeline, posMs - 200L)
                val targetSeg = (posMs / SEGMENT_MS).toInt()
                if (targetSeg !in loadedSegments) {
                    DouyinExploreApi.cancelDanmakuRequests(app.danmakuHttpClient)
                    loadingSegments.clear()
                    requestSegment(targetSeg)
                }
            }
            lastPlayerPosMs = posMs

            // Prefetch current and upcoming 60s segments across full video duration
            val curSeg = (posMs / SEGMENT_MS).toInt()
            if (curSeg !in loadedSegments && curSeg !in loadingSegments) requestSegment(curSeg)
            val segEndMs = (curSeg + 1) * SEGMENT_MS
            if (posMs >= segEndMs - PREFETCH_AHEAD_MS && segEndMs < realDur) {
                requestSegment(curSeg + 1)
            }

            // Spawn timeline-matched danmakus strictly bound to ExoPlayer clock (zero looping!)
            val lanes = laneCount()
            val speedMult = (when (speedLevel) { 0 -> 0.75f; 2 -> 1.35f; else -> 1.0f }) *
                exoPlayer.playbackParameters.speed.coerceIn(0.5f, 2.5f)
            val wF = width.toFloat()

            var spawnedThisFrame = 0
            while (cursorIdx < timeline.size && spawnedThisFrame < 3) {
                val next = timeline[cursorIdx]
                if (next.offsetTimeMs > posMs + 120L) break
                if (posMs - next.offsetTimeMs > 1_500L) {
                    // Missed old danmaku (e.g. after fast scrub) -> skip without flooding
                    cursorIdx++
                    continue
                }
                val tw = textPaint.measureText(next.text)
                val startX = wF + 20f
                val candSpeed = (168f * (density / 2f).coerceAtLeast(0.85f) + (cursorIdx % 3) * 18f) * speedMult
                val lane = findFreeLane(lanes, wF, startX, candSpeed)
                cursorIdx++
                if (lane >= 0 && active.size < lanes * 3) {
                    active.add(ActiveDanmaku(next.text, lane, startX, candSpeed, tw))
                    spawnedThisFrame++
                }
            }

            // Advance active danmakus with zero-allocation indexed loop
            for (i in active.lastIndex downTo 0) {
                val d = active[i]
                d.x -= d.speedPxPerSec * dt
                if (d.x + d.widthPx < -40f) active.removeAt(i)
            }
            invalidate()
        } else if (active.isNotEmpty() && !exoPlayer.isPlaying) {
            // Keep screen clean while paused (QuickBar visible)
            invalidate()
        }

        Choreographer.getInstance().postFrameCallback(this)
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
        if (!isEnabledFlag || !exoPlayer.isPlaying || active.isEmpty()) return
        val lanes = laneCount()
        val usableH = (height - topSafePx - 28f * density).coerceAtLeast(140f)
        val maxH = (usableH * areaRatio).coerceAtLeast(120f)
        val textH = textPaint.textSize
        val laneH = (maxH / lanes).coerceAtLeast(textH * 1.42f)
        textPaint.alpha = (opacity * 255).toInt()
        for (i in 0 until active.size) {
            val d = active[i]
            if (d.lane < lanes) {
                val y = topSafePx + d.lane * laneH + textH * 0.9f
                if (y <= height - 16f) {
                    canvas.drawText(d.text, d.x, y, textPaint)
                }
            }
        }
    }
}

@Composable
fun RiloDanmakuOverlay(
    awemeId: String,
    durationMs: Long,
    exoPlayer: ExoPlayer,
    enabled: Boolean,
    isPlaying: Boolean,
    opacity: Float,
    areaRatio: Float,
    fontSizeSp: Int = 19,
    speedLevel: Int = 1,
    dedupEnabled: Boolean = true,
    mergeCount: Boolean = true,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val app = remember(ctx) { ctx.applicationContext as RiloApp }
    val scope = rememberCoroutineScope()
    val viewRef = remember { arrayOfNulls<DanmakuOverlayView>(1) }

    DisposableEffect(Unit) {
        onDispose { viewRef[0]?.stopLoop() }
    }

    AndroidView(
        factory = { c ->
            DanmakuOverlayView(c, app, exoPlayer, scope).also {
                viewRef[0] = it
                it.updateConfig(awemeId, durationMs, enabled, opacity, areaRatio, fontSizeSp, speedLevel, dedupEnabled, mergeCount)
            }
        },
        update = { v ->
            v.updateConfig(awemeId, durationMs, enabled, opacity, areaRatio, fontSizeSp, speedLevel, dedupEnabled, mergeCount)
        },
        modifier = modifier.fillMaxSize()
    )
}
