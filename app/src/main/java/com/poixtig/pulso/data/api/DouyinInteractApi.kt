package com.poixtig.pulso.data.api

import android.os.SystemClock
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger


object DouyinInteractApi {
    private val nativeCommentEmptyStreak = AtomicInteger(0)
    @Volatile private var nativeCommentBypassUntilMs: Long = 0L
    private val inFlightCommentLists = ConcurrentHashMap<String, CompletableDeferred<StreamRichCommentsPage>>()

    fun resetCommentChannelCircuit() {
        nativeCommentEmptyStreak.set(0)
        nativeCommentBypassUntilMs = 0L
    }

    fun isNativeCommentBypassed(): Boolean = SystemClock.elapsedRealtime() < nativeCommentBypassUntilMs

    private fun recordNativeCommentEmpty() {
        if (nativeCommentEmptyStreak.incrementAndGet() >= 2) {
            nativeCommentBypassUntilMs = SystemClock.elapsedRealtime() + 10L * 60_000L
        }
    }

    private fun recordNativeCommentSuccess() {
        nativeCommentEmptyStreak.set(0)
        nativeCommentBypassUntilMs = 0L
    }
    suspend fun fetchDanmakuSegment(
        danmakuClient: OkHttpClient,
        sessionManager: DouyinSessionManager,
        awemeId: String,
        durationMs: Long,
        startMs: Long,
        endMs: Long
    ): StreamDanmakuSegment = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext StreamDanmakuSegment(-1, startMs, endMs, emptyList())
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp)
        pairs.add("format" to "json")
        pairs.add("item_id" to awemeId)
        val safeDur = if (durationMs > 0L) durationMs else 60_000L
        pairs.add("duration" to safeDur.toString())
        pairs.add("start_time" to startMs.coerceAtLeast(0L).toString())
        pairs.add("end_time" to endMs.coerceAtLeast(startMs + 1_000L).toString())
        val signed = DouyinWebSign.signUnprotectedUrl("/aweme/v1/web/danmaku/get_v2/", pairs)
        val req = DouyinExploreCore.buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/video/$awemeId", DouyinExploreCore.TAG_DANMAKU)
        try {
            danmakuClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                if (!resp.isSuccessful) {
                    PulsoDiagnostics.log("Explore", "Danmaku fail ${dt}ms http=${resp.code} seg=[$startMs..$endMs] aweme=${awemeId.takeLast(6)}")
                    return@withContext StreamDanmakuSegment(-1, startMs, endMs, emptyList())
                }
                val stream = resp.body?.charStream() ?: return@withContext StreamDanmakuSegment(-1, startMs, endMs, emptyList())
                val seg = DouyinStreamParser.parseDanmakuSegment(stream, startMs, endMs)
                PulsoDiagnostics.log("Explore", "Danmaku ok ${dt}ms http=${resp.code} sc=${seg.statusCode} seg=[$startMs..$endMs] count=${seg.items.size} aweme=${awemeId.takeLast(6)}")
                seg
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val dt = System.currentTimeMillis() - t0
            if (e.message?.contains("Canceled", true) != true) {
                PulsoDiagnostics.log("Explore", "Danmaku err ${dt}ms seg=[$startMs..$endMs] ${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }
            StreamDanmakuSegment(-1, startMs, endMs, emptyList())
        }
    }


    suspend fun commitDigg(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        awemeId: String,
        digg: Boolean
    ): DiggResult = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext DiggResult(false, message = "当前视频不可点赞")
        val ck = sessionManager.buildEffectiveCookieHeader()
        val hasLogin = ck.contains("sessionid=") || ck.contains("sessionid_ss=") || ck.contains("sid_tt=")
        if (!hasLogin) {
            PulsoDiagnostics.log("Action", "Digg blocked guest aweme=${awemeId.takeLast(6)}")
            return@withContext DiggResult(false, channel = "guest", message = "请先登录后再点赞", needLogin = true)
        }
        val t1 = System.currentTimeMillis()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
            add("aweme_id" to awemeId)
            add("item_type" to "0")
            add("type" to if (digg) "1" else "0")
        }
        val relUrl = "/aweme/v1/web/commit/item/digg/?" + pairs.joinToString("&") { (k, v) ->
            "${java.net.URLEncoder.encode(k, "UTF-8")}=${java.net.URLEncoder.encode(v, "UTF-8")}"
        }
        val wvRes = runCatching { webBridge.executePostFetch(relUrl, ck) }.getOrNull()
        val dt = System.currentTimeMillis() - t1
        if (!wvRes.isNullOrBlank()) {
            val parts = wvRes.split("|", limit = 2)
            val httpCode = parts.getOrNull(0)?.toIntOrNull() ?: 0
            val wvBody = parts.getOrNull(1).orEmpty()
            val sc = runCatching { org.json.JSONObject(wvBody).optInt("status_code", -1) }.getOrNull()
            if (httpCode in 200..299 && sc == 0) {
                PulsoDiagnostics.log("Action", "Digg ok channel=webview http=$httpCode sc=0 digg=$digg dt=${dt}ms aweme=${awemeId.takeLast(6)}")
                return@withContext DiggResult(true, channel = "webview")
            }
            PulsoDiagnostics.log("Action", "Digg webview fail http=$httpCode sc=${sc ?: -1} dt=${dt}ms aweme=${awemeId.takeLast(6)} body=${wvBody.take(80)}")
            val msg = if (sc == 8) "登录态已过期，请按菜单键重新扫码登录" else "点赞提交受限（sc=${sc ?: -1}）"
            return@withContext DiggResult(false, channel = "webview", message = msg, needLogin = (sc == 8))
        }
        PulsoDiagnostics.log("Action", "Digg webview timeout dt=${dt}ms aweme=${awemeId.takeLast(6)}")
        DiggResult(false, channel = "webview", message = "点赞请求超时，请稍后重试")
    }


    suspend fun fetchRichComments(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        awemeId: String,
        cursor: Int = 0,
        count: Int = 20,
        allowColdWebView: Boolean = true
    ): StreamRichCommentsPage = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext StreamRichCommentsPage(-1, emptyList())
        if (cursor == 0) {
            PulsoExploreCache.getCommentsPage0(awemeId)?.let { cached ->
                PulsoDiagnostics.log("Comments", "list aweme=${awemeId.takeLast(6)} cur=0 count=${cached.comments.size} cache_hit=true dt=0ms")
                return@withContext cached
            }
        }
        // Single-Flight: coalesce concurrent prefetch + user-open requests on the same awemeId+cursor
        val flightKey = "$awemeId:$cursor"
        val newDeferred = CompletableDeferred<StreamRichCommentsPage>()
        val existing = inFlightCommentLists.putIfAbsent(flightKey, newDeferred)
        if (existing != null) {
            return@withContext existing.await()
        }
        try {
            val result = fetchRichCommentsInternal(httpClient, webBridge, sessionManager, awemeId, cursor, count, allowColdWebView)
            newDeferred.complete(result)
            result
        } catch (e: CancellationException) {
            newDeferred.cancel(e)
            throw e
        } catch (e: Exception) {
            val fallback = StreamRichCommentsPage(-1, emptyList())
            newDeferred.complete(fallback)
            fallback
        } finally {
            inFlightCommentLists.remove(flightKey, newDeferred)
        }
    }

    private suspend fun fetchRichCommentsInternal(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        awemeId: String,
        cursor: Int,
        count: Int,
        allowColdWebView: Boolean
    ): StreamRichCommentsPage {
        val t0 = System.currentTimeMillis()
        val path = "/aweme/v1/web/comment/list/"
        val referer = "${DouyinEndpoints.baseOrigin()}/video/$awemeId"
        val webid = sessionManager.getOrCreateWebId()

        fun buildPairs(msToken: String, verifyFp: String?): MutableList<Pair<String, String>> =
            DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
                add("aweme_id" to awemeId)
                add("cursor" to cursor.toString())
                add("count" to count.toString())
                add("item_type" to "0")
            }

        suspend fun tryOkHttp(stageLabel: String, reqUrl: String, ckHeader: String, extraHdrs: Map<String, String>): StreamRichCommentsPage? {
            val req = DouyinExploreCore.buildOkHttpRequest(reqUrl, ckHeader, referer, DouyinExploreCore.TAG_EXPLORE, extraHdrs)
            try {
                httpClient.newCall(req).execute().use { resp ->
                    val dt = System.currentTimeMillis() - t0
                    val clen = resp.body?.contentLength() ?: -1L
                    if (!resp.isSuccessful || clen == 0L) {
                        PulsoDiagnostics.log("Comments", "list empty/fail stage=$stageLabel aweme=${awemeId.takeLast(6)} cur=$cursor http=${resp.code} clen=$clen dt=${dt}ms")
                        if (stageLabel.startsWith("native_") && resp.code == 200 && clen == 0L) recordNativeCommentEmpty()
                        return null
                    }
                    val stream = resp.body?.charStream() ?: return null
                    val page = DouyinStreamParser.parseRichComments(stream)
                    if (page.statusCode == 0 || page.comments.isNotEmpty()) {
                        recordNativeCommentSuccess()
                        if (cursor == 0 && page.statusCode == 0) PulsoExploreCache.putCommentsPage0(awemeId, page)
                        PulsoDiagnostics.log("Comments", "list aweme=${awemeId.takeLast(6)} cur=$cursor count=${page.comments.size} total=${page.total} stage=$stageLabel dt=${dt}ms")
                        return page
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PulsoDiagnostics.log("Comments", "list err stage=$stageLabel aweme=${awemeId.takeLast(6)} ${e.javaClass.simpleName}")
            }
            return null
        }

        var ck = sessionManager.buildEffectiveCookieHeader()
        val bypassNative = isNativeCommentBypassed()

        // Stage 0: fast native signing (skipped when session circuit breaker knows native returns clen=0)
        if (!bypassNative) {
            val msToken = sessionManager.resolveMsToken(ck)
            val verifyFp = DouyinWebSign.pickVerifyFp(ck)
            val uifid = DouyinWebSign.pickUifid(ck)
            val pairs0 = buildPairs(msToken, verifyFp)
            if (!uifid.isNullOrBlank()) {
                val s0 = DouyinWebSign.signProtectedUrl(path, pairs0, uifid)
                tryOkHttp("native_protected", s0.fullUrl, ck, s0.extraHeaders)?.let { return it }
            } else {
                val s0 = DouyinWebSign.signUnprotectedUrl(path, pairs0)
                tryOkHttp("native_unprotected", s0.fullUrl, ck, s0.extraHeaders)?.let { return it }
            }
        }

        // Background prefetch must never trigger a cold WebView initialization on Main thread
        if (!allowColdWebView && !webBridge.isReady()) {
            return StreamRichCommentsPage(-1, emptyList())
        }

        val warmed = if (webBridge.isReady()) true else webBridge.ensureWarmedUp(ck)
        if (!warmed) return StreamRichCommentsPage(-1, emptyList())
        ck = sessionManager.buildEffectiveCookieHeader()

        // Stage 1: direct XHR inside warmed WebView (skipping redundant webview_websign/minted_uifid dead hops)
        try {
            val minUrl = "$path?device_platform=webapp&aid=6383&channel=channel_pc_web&aweme_id=$awemeId&cursor=$cursor&count=$count&item_type=0"
            val wvBody = webBridge.signedFetch(minUrl, "GET", null, ck)
            val dt = System.currentTimeMillis() - t0
            if (!wvBody.isNullOrBlank()) {
                val page = DouyinStreamParser.parseRichComments(java.io.StringReader(wvBody))
                if (page.statusCode == 0 || page.comments.isNotEmpty()) {
                    if (cursor == 0 && page.statusCode == 0) PulsoExploreCache.putCommentsPage0(awemeId, page)
                    PulsoDiagnostics.log("Comments", "list aweme=${awemeId.takeLast(6)} cur=$cursor count=${page.comments.size} total=${page.total} stage=webview_xhr dt=${dt}ms")
                    return page
                }
            }
            PulsoDiagnostics.log("Comments", "list empty/fail stage=webview_xhr aweme=${awemeId.takeLast(6)} cur=$cursor len=${wvBody?.length ?: -1} dt=${dt}ms")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PulsoDiagnostics.log("Comments", "list err stage=webview_xhr aweme=${awemeId.takeLast(6)} ${e.javaClass.simpleName}")
        }
        return StreamRichCommentsPage(-1, emptyList())
    }

    suspend fun fetchCommentReplies(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        awemeId: String,
        commentId: String,
        cursor: Int = 0,
        count: Int = 10
    ): StreamRichCommentsPage = withContext(Dispatchers.IO) {
        if (awemeId.isBlank() || commentId.isBlank()) return@withContext StreamRichCommentsPage(-1, emptyList())
        val t0 = System.currentTimeMillis()
        var ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        var uifid = DouyinWebSign.extractCookieValue(ck, "UIFID")
            ?: DouyinWebSign.extractCookieValue(ck, "UIFID_TEMP")
        if (uifid.isNullOrBlank()) {
            webBridge.ensureWarmedUp(ck)
            ck = sessionManager.buildEffectiveCookieHeader()
            uifid = DouyinWebSign.extractCookieValue(ck, "UIFID")
                ?: DouyinWebSign.extractCookieValue(ck, "UIFID_TEMP")
        }
        val path = "/aweme/v2/web/comment/list/reply/"
        if (!isNativeCommentBypassed()) {
            val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
                add("item_id" to awemeId)
                add("comment_id" to commentId)
                add("cursor" to cursor.toString())
                add("count" to count.toString())
                add("item_type" to "0")
            }
            val signed = if (!uifid.isNullOrBlank()) DouyinWebSign.signProtectedUrl(path, pairs, uifid)
            else DouyinWebSign.signUnprotectedUrl(path, pairs)
            val req = DouyinExploreCore.buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/video/$awemeId", DouyinExploreCore.TAG_EXPLORE, signed.extraHeaders)
            try {
                httpClient.newCall(req).execute().use { resp ->
                    val dt = System.currentTimeMillis() - t0
                    val clen = resp.body?.contentLength() ?: -1L
                    if (resp.isSuccessful && clen != 0L) {
                        val stream = resp.body?.charStream()
                        if (stream != null) {
                            val page = runCatching { DouyinStreamParser.parseRichComments(stream) }.getOrNull()
                            if (page != null && (page.statusCode == 0 || page.comments.isNotEmpty())) {
                                recordNativeCommentSuccess()
                                PulsoDiagnostics.log("Comments", "reply ok channel=native aweme=${awemeId.takeLast(6)} cid=${commentId.takeLast(6)} cur=$cursor count=${page.comments.size} dt=${dt}ms")
                                return@withContext page
                            }
                        }
                    }
                    if (resp.code == 200 && clen == 0L) recordNativeCommentEmpty()
                    PulsoDiagnostics.log("Comments", "reply native empty/fail cid=${commentId.takeLast(6)} http=${resp.code} clen=$clen dt=${dt}ms, trying webview")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PulsoDiagnostics.log("Comments", "reply native err cid=${commentId.takeLast(6)} ${e.javaClass.simpleName}, trying webview")
            }
        }
        // WebView XHR fallback (bdms automatically signs reply endpoint with valid msToken/a_bogus)
        val warmed = if (webBridge.isReady()) true else webBridge.ensureWarmedUp(ck)
        if (warmed) {
            ck = sessionManager.buildEffectiveCookieHeader()
            val v2Url = "$path?device_platform=webapp&aid=6383&channel=channel_pc_web&item_id=$awemeId&comment_id=$commentId&cursor=$cursor&count=$count&item_type=0"
            val v1Url = "/aweme/v1/web/comment/list/reply/?device_platform=webapp&aid=6383&channel=channel_pc_web&item_id=$awemeId&comment_id=$commentId&cursor=$cursor&count=$count&item_type=0"
            for ((stage, relUrl) in listOf("webview_xhr_v2" to v2Url, "webview_xhr_v1" to v1Url)) {
                try {
                    val wvBody = webBridge.signedFetch(relUrl, "GET", null, ck)
                    val dtWv = System.currentTimeMillis() - t0
                    if (!wvBody.isNullOrBlank()) {
                        val page = runCatching { DouyinStreamParser.parseRichComments(java.io.StringReader(wvBody)) }.getOrNull()
                        if (page != null && (page.statusCode == 0 || page.comments.isNotEmpty())) {
                            PulsoDiagnostics.log("Comments", "reply ok channel=$stage aweme=${awemeId.takeLast(6)} cid=${commentId.takeLast(6)} cur=$cursor count=${page.comments.size} dt=${dtWv}ms")
                            return@withContext page
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PulsoDiagnostics.log("Comments", "reply err channel=$stage cid=${commentId.takeLast(6)} ${e.javaClass.simpleName}")
                }
            }
        }
        PulsoDiagnostics.log("Comments", "reply exhausted cid=${commentId.takeLast(6)} dt=${System.currentTimeMillis() - t0}ms")
        StreamRichCommentsPage(-1, emptyList())
    }

}
