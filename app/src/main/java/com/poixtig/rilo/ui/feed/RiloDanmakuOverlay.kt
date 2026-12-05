package com.poixtig.rilo.ui.feed

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.data.api.DouyinExploreApi
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.delay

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

    fun clean(raw: List<String>, dedupEnabled: Boolean, mergeCount: Boolean): List<String> {
        val mapped = raw.mapNotNull { line ->
            val t = replaceDouyinEmoticons(line.trim())
            t.takeIf { it.isNotBlank() }
        }
        if (!dedupEnabled) return mapped
        val order = LinkedHashMap<String, Pair<String, Int>>(mapped.size)
        for (line in mapped) {
            val key = normalizeKey(line).ifBlank { line }
            val existing = order[key]
            if (existing == null) order[key] = line to 1
            else order[key] = existing.first to (existing.second + 1)
        }
        return order.values.map { (text, count) ->
            if (mergeCount && count >= 2) "$text ×$count" else text
        }
    }
}

private class DanmakuItem(
    val text: String,
    val lane: Int,
    var x: Float,
    val speedPxPerSec: Float,
    val widthPx: Float
)

@Composable
fun RiloDanmakuOverlay(
    awemeId: String,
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
    if (!enabled || awemeId.isBlank()) return
    val ctx = LocalContext.current
    val app = remember(ctx) { ctx.applicationContext as RiloApp }
    val density = LocalDensity.current
    val textSizePx = with(density) { fontSizeSp.coerceIn(14, 28).sp.toPx() }
    val topSafePx = with(density) { 52.dp.toPx() }
    val minHorizGapPx = with(density) { 44.dp.toPx() }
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
            color = android.graphics.Color.argb(215, 10, 12, 16)
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE
            strokeWidth = (textSizePx * 0.16f).coerceIn(3.0f, 5.5f)
            strokeJoin = Paint.Join.ROUND
        }
    }

    var rawComments by remember(awemeId) { mutableStateOf<List<String>>(emptyList()) }
    var nextCursor by remember(awemeId) { mutableIntStateOf(0) }
    var hasMoreComments by remember(awemeId) { mutableStateOf(false) }
    var fetchedPages by remember(awemeId) { mutableIntStateOf(0) }
    var needMoreTrigger by remember(awemeId) { mutableIntStateOf(0) }
    var fetchedOnce by remember(awemeId) { mutableStateOf(false) }

    val pool = remember(rawComments, dedupEnabled, mergeCount) {
        DanmakuCleaner.clean(rawComments, dedupEnabled, mergeCount)
    }
    val active = remember(awemeId) { ArrayList<DanmakuItem>(24) }
    var frameTick by remember { mutableLongStateOf(0L) }
    var canvasWidthPx by remember { mutableFloatStateOf(1920f) }

    val latestPlaying by rememberUpdatedState(isPlaying)
    val latestArea by rememberUpdatedState(areaRatio)
    val latestSpeed by rememberUpdatedState(speedLevel)
    val latestPool by rememberUpdatedState(pool)
    val latestHasMore by rememberUpdatedState(hasMoreComments)
    val latestPages by rememberUpdatedState(fetchedPages)

    // Initial fetch with silent retries (fixes cold-start fake-on bug)
    LaunchedEffect(awemeId, enabled) {
        active.clear()
        DouyinExploreApi.cancelDanmakuRequests(app.danmakuHttpClient)
        var res = com.poixtig.rilo.data.api.StreamCommentsResult(-1, emptyList())
        val delays = longArrayOf(0L, 1_500L, 3_500L)
        for (attempt in delays.indices) {
            if (delays[attempt] > 0L) delay(delays[attempt])
            res = runCatching {
                DouyinExploreApi.fetchComments(app.danmakuHttpClient, app.sessionManager, awemeId, 0)
            }.getOrDefault(com.poixtig.rilo.data.api.StreamCommentsResult(-1, emptyList()))
            if (res.comments.isNotEmpty()) break
        }
        rawComments = res.comments
        nextCursor = res.nextCursor
        hasMoreComments = res.hasMore && res.comments.isNotEmpty()
        fetchedPages = 1
        fetchedOnce = true
        val cleaned = DanmakuCleaner.clean(res.comments, dedupEnabled, mergeCount)
        RiloDiagnostics.log("Danmaku", "Ready raw=${res.comments.size} clean=${cleaned.size} dedup=${res.comments.size - cleaned.size} more=$hasMoreComments aweme=${awemeId.takeLast(6)}")
    }

    // Auto-paginate more comments when approaching end of queue (never loops back to start!)
    LaunchedEffect(awemeId, needMoreTrigger) {
        if (needMoreTrigger == 0 || !hasMoreComments || fetchedPages >= 5) return@LaunchedEffect
        val res = runCatching {
            DouyinExploreApi.fetchComments(app.danmakuHttpClient, app.sessionManager, awemeId, nextCursor)
        }.getOrDefault(com.poixtig.rilo.data.api.StreamCommentsResult(-1, emptyList()))
        if (res.comments.isNotEmpty()) {
            rawComments = rawComments + res.comments
            nextCursor = res.nextCursor
            hasMoreComments = res.hasMore
            fetchedPages += 1
        } else {
            hasMoreComments = false
        }
    }

    // Recovery trigger if playback starts while pool is still empty
    LaunchedEffect(awemeId, isPlaying, fetchedOnce) {
        if (isPlaying && fetchedOnce && rawComments.isEmpty()) {
            delay(800L)
            if (rawComments.isEmpty()) {
                val retry = runCatching {
                    DouyinExploreApi.fetchComments(app.danmakuHttpClient, app.sessionManager, awemeId, 0)
                }.getOrDefault(com.poixtig.rilo.data.api.StreamCommentsResult(-1, emptyList()))
                if (retry.comments.isNotEmpty()) {
                    rawComments = retry.comments
                    nextCursor = retry.nextCursor
                    hasMoreComments = retry.hasMore
                    RiloDiagnostics.log("Danmaku", "Recovered raw=${retry.comments.size} aweme=${awemeId.takeLast(6)}")
                }
            }
        }
    }

    // Single uninterrupted, collision-free, non-looping render loop
    LaunchedEffect(awemeId) {
        var lastNanos = 0L
        var spawnTimer = 0.65f
        var nextIdx = 0
        var lastRequestedPage = 0
        while (true) {
            val now = withFrameNanos { it }
            if (lastNanos == 0L) { lastNanos = now; continue }
            val diff = now - lastNanos
            if (diff < 16_000_000L) continue
            val dt = (diff / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = now
            val curPool = latestPool
            if (latestPlaying) {
                val area = latestArea.coerceIn(0.25f, 1.0f)
                val lanes = when {
                    area <= 0.30f -> 3
                    area <= 0.55f -> 6
                    area <= 0.80f -> 9
                    else -> 12
                }
                val speedMult = when (latestSpeed) {
                    0 -> 0.72f
                    2 -> 1.38f
                    else -> 1.0f
                }
                if (nextIdx < curPool.size) {
                    spawnTimer += dt
                    val spawnInterval = 0.85f / speedMult
                    if (spawnTimer >= spawnInterval) {
                        val txt = curPool[nextIdx]
                        val w = fillPaint.measureText(txt)
                        val startX = canvasWidthPx + 24f
                        val candidateSpeed = (172f + (nextIdx % 3) * 22f) * speedMult
                        // Find a collision-free lane (no entry overlap AND no catch-up overlap!)
                        var chosenLane = -1
                        for (attemptLane in 0 until lanes) {
                            val laneIdx = (nextIdx + attemptLane) % lanes
                            var rightmost: DanmakuItem? = null
                            for (i in 0 until active.size) {
                                val item = active[i]
                                if (item.lane == laneIdx && (rightmost == null || item.x > rightmost.x)) {
                                    rightmost = item
                                }
                            }
                            if (rightmost == null) {
                                chosenLane = laneIdx; break
                            }
                            val tailX = rightmost.x + rightmost.widthPx
                            if (tailX + minHorizGapPx < canvasWidthPx) {
                                val timeForPrevExit = (tailX + 40f).coerceAtLeast(1f) / rightmost.speedPxPerSec
                                val catchupOk = candidateSpeed <= rightmost.speedPxPerSec ||
                                    ((startX - tailX - minHorizGapPx) / (candidateSpeed - rightmost.speedPxPerSec)) > timeForPrevExit
                                if (catchupOk) {
                                    chosenLane = laneIdx; break
                                }
                            }
                        }
                        if (chosenLane >= 0) {
                            spawnTimer = 0f
                            nextIdx++
                            active.add(DanmakuItem(txt, chosenLane, startX, candidateSpeed, w))
                            if (latestHasMore && latestPages < 5 && curPool.size - nextIdx <= 5 && lastRequestedPage < latestPages) {
                                lastRequestedPage = latestPages
                                needMoreTrigger += 1
                            }
                        }
                    }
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

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { if (it.width > 0) canvasWidthPx = it.width.toFloat() }
    ) {
        if (!isPlaying) return@Canvas
        val _t = frameTick
        val area = areaRatio.coerceIn(0.25f, 1.0f)
        val lanes = when {
            area <= 0.30f -> 3
            area <= 0.55f -> 6
            area <= 0.80f -> 9
            else -> 12
        }
        val usableH = (size.height - topSafePx - 32f).coerceAtLeast(140f)
        val maxH = (usableH * area).coerceAtLeast(120f)
        val laneH = (maxH / lanes).coerceAtLeast(textSizePx * 1.42f)
        val alphaInt = (opacity.coerceIn(0.35f, 1f) * 255).toInt()
        fillPaint.alpha = alphaInt
        strokePaint.alpha = (alphaInt * 0.85f).toInt()
        drawIntoCanvas { c ->
            for (i in 0 until active.size) {
                val d = active[i]
                if (d.lane < lanes) {
                    val y = topSafePx + d.lane * laneH + textSizePx * 0.9f
                    if (y <= size.height - 20f) {
                        c.nativeCanvas.drawText(d.text, d.x, y, strokePaint)
                        c.nativeCanvas.drawText(d.text, d.x, y, fillPaint)
                    }
                }
            }
        }
    }
}

