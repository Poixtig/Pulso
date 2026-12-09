package com.poixtig.pulso.data.api

import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody


object DouyinInteractApi {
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
        count: Int = 20
    ): StreamRichCommentsPage = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext StreamRichCommentsPage(-1, emptyList())
        if (cursor == 0) {
            PulsoExploreCache.getCommentsPage0(awemeId)?.let { cached ->
                PulsoDiagnostics.log("Comments", "list aweme=${awemeId.takeLast(6)} cur=0 count=${cached.comments.size} cache_hit=true dt=0ms")
                return@withContext cached
            }
        }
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
                        return null
                    }
                    val stream = resp.body?.charStream() ?: return null
                    val page = DouyinStreamParser.parseRichComments(stream)
                    if (page.statusCode == 0 || page.comments.isNotEmpty()) {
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

        // Stage 0: fast native signing if local cookies/uifid already exist
        var ck = sessionManager.buildEffectiveCookieHeader()
        var msToken = sessionManager.resolveMsToken(ck)
        var verifyFp = DouyinWebSign.pickVerifyFp(ck)
        var uifid = DouyinWebSign.pickUifid(ck)
        val pairs0 = buildPairs(msToken, verifyFp)
        if (!uifid.isNullOrBlank()) {
            val s0 = DouyinWebSign.signProtectedUrl(path, pairs0, uifid)
            tryOkHttp("native_protected", s0.fullUrl, ck, s0.extraHeaders)?.let { return@withContext it }
        } else {
            val s0 = DouyinWebSign.signUnprotectedUrl(path, pairs0)
            tryOkHttp("native_unprotected", s0.fullUrl, ck, s0.extraHeaders)?.let { return@withContext it }
        }

        // Stage 1: warm up WebView bridge, re-read fresh cookies/uifid/msToken, sign via window.use('webSignUrl') or minted uifid
        val warmed = webBridge.ensureWarmedUp(ck)
        ck = sessionManager.buildEffectiveCookieHeader()
        msToken = sessionManager.resolveMsToken(ck)
        verifyFp = DouyinWebSign.pickVerifyFp(ck)
        uifid = DouyinWebSign.pickUifid(ck)
        val freshPairs = buildPairs(msToken, verifyFp)
        val encodedFresh = DouyinWebSign.encodePairs(freshPairs)
        if (warmed) {
            val wvSigned = webBridge.signUrlViaWebSign(path, encodedFresh, ck)
            if (!wvSigned.isNullOrBlank() && wvSigned.contains("x-secsdk-web-signature=")) {
                val reqUrl = if (wvSigned.startsWith("http")) wvSigned else "${DouyinEndpoints.baseOrigin()}$wvSigned"
                val hdrs = if (!uifid.isNullOrBlank()) mapOf("uifid" to uifid) else emptyMap()
                tryOkHttp("webview_websign", reqUrl, ck, hdrs)?.let { return@withContext it }
            }
        }
        if (!uifid.isNullOrBlank()) {
            val s1 = DouyinWebSign.signProtectedUrl(path, freshPairs, uifid)
            tryOkHttp("minted_uifid", s1.fullUrl, ck, s1.extraHeaders)?.let { return@withContext it }
        }

        // Stage 2: direct XHR inside warmed WebView with minimal clean query (let bdms attach its own msToken/a_bogus)
        if (warmed) {
            try {
                val minUrl = "$path?device_platform=webapp&aid=6383&channel=channel_pc_web&aweme_id=$awemeId&cursor=$cursor&count=$count&item_type=0"
                val wvBody = webBridge.signedFetch(minUrl, "GET", null, ck)
                val dt = System.currentTimeMillis() - t0
                if (!wvBody.isNullOrBlank()) {
                    val page = DouyinStreamParser.parseRichComments(java.io.StringReader(wvBody))
                    if (page.statusCode == 0 || page.comments.isNotEmpty()) {
                        if (cursor == 0 && page.statusCode == 0) PulsoExploreCache.putCommentsPage0(awemeId, page)
                        PulsoDiagnostics.log("Comments", "list aweme=${awemeId.takeLast(6)} cur=$cursor count=${page.comments.size} total=${page.total} stage=webview_xhr dt=${dt}ms")
                        return@withContext page
                    }
                }
                PulsoDiagnostics.log("Comments", "list empty/fail stage=webview_xhr aweme=${awemeId.takeLast(6)} cur=$cursor len=${wvBody?.length ?: -1} dt=${dt}ms")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PulsoDiagnostics.log("Comments", "list err stage=webview_xhr aweme=${awemeId.takeLast(6)} ${e.javaClass.simpleName}")
            }
        }
        StreamRichCommentsPage(-1, emptyList())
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
                            PulsoDiagnostics.log("Comments", "reply ok channel=native aweme=${awemeId.takeLast(6)} cid=${commentId.takeLast(6)} cur=$cursor count=${page.comments.size} dt=${dt}ms")
                            return@withContext page
                        }
                    }
                }
                PulsoDiagnostics.log("Comments", "reply native empty/fail cid=${commentId.takeLast(6)} http=${resp.code} clen=$clen dt=${dt}ms, trying webview")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PulsoDiagnostics.log("Comments", "reply native err cid=${commentId.takeLast(6)} ${e.javaClass.simpleName}, trying webview")
        }
        // Second fast native attempt with unprotected a_bogus on v2 (in case uifid was stale)
        val signed2 = DouyinWebSign.signUnprotectedUrl(path, pairs)
        val req2 = DouyinExploreCore.buildOkHttpRequest(signed2.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/video/$awemeId", DouyinExploreCore.TAG_EXPLORE)
        runCatching {
            httpClient.newCall(req2).execute().use { resp ->
                val dt2 = System.currentTimeMillis() - t0
                if (resp.isSuccessful && (resp.body?.contentLength() ?: -1L) != 0L) {
                    val stream = resp.body?.charStream()
                    if (stream != null) {
                        val page = runCatching { DouyinStreamParser.parseRichComments(stream) }.getOrNull()
                        if (page != null && (page.statusCode == 0 || page.comments.isNotEmpty())) {
                            PulsoDiagnostics.log("Comments", "reply ok channel=v2_ab aweme=${awemeId.takeLast(6)} cid=${commentId.takeLast(6)} cur=$cursor count=${page.comments.size} dt=${dt2}ms")
                            return@withContext page
                        }
                    }
                }
            }
        }
        PulsoDiagnostics.log("Comments", "reply exhausted cid=${commentId.takeLast(6)} dt=${System.currentTimeMillis() - t0}ms")
        StreamRichCommentsPage(-1, emptyList())
    }

}
