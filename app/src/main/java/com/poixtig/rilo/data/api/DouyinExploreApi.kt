package com.poixtig.rilo.data.api

import com.poixtig.rilo.data.prefs.VideoCodecPref
import com.poixtig.rilo.data.prefs.VideoQualityPref
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class AuthorProfileInfo(
    val secUid: String,
    val nickname: String,
    val signature: String = "",
    val followerCount: Long = 0L,
    val totalFavorited: Long = 0L,
    val awemeCount: Int = 0,
    val avatarUrl: String = ""
)

data class ExplorePageResult(
    val items: List<ShortVideoItem>,
    val nextCursor: Long = 0L,
    val hasMore: Boolean = false,
    val errorHint: String? = null
)

object DouyinExploreApi {
    const val TAG_EXPLORE = "rilo_explore_req"
    const val TAG_DANMAKU = "rilo_danmaku_req"

    fun cancelDanmakuRequests(client: OkHttpClient) {
        for (c in client.dispatcher.queuedCalls()) if (c.request().tag() == TAG_DANMAKU) c.cancel()
        for (c in client.dispatcher.runningCalls()) if (c.request().tag() == TAG_DANMAKU) c.cancel()
    }

    fun cancelExploreRequests(client: OkHttpClient) {
        for (c in client.dispatcher.queuedCalls()) if (c.request().tag() == TAG_EXPLORE) c.cancel()
        for (c in client.dispatcher.runningCalls()) if (c.request().tag() == TAG_EXPLORE) c.cancel()
    }

    private fun commonPairs(webid: String, msToken: String, verifyFp: String?): MutableList<Pair<String, String>> {
        val list = mutableListOf(
            "device_platform" to "webapp",
            "aid" to "6383",
            "channel" to "channel_pc_web",
            "pc_client_type" to "1",
            "version_code" to "170400",
            "version_name" to "17.4.0",
            "cookie_enabled" to "true",
            "screen_width" to "1920",
            "screen_height" to "1080",
            "browser_language" to "zh-CN",
            "browser_platform" to "Win32",
            "browser_name" to "Chrome",
            "browser_version" to "130.0.0.0",
            "browser_online" to "true",
            "engine_name" to "Blink",
            "engine_version" to "130.0.0.0",
            "os_name" to "Windows",
            "os_version" to "10",
            "platform" to "PC",
            "webid" to webid,
            "msToken" to msToken
        )
        if (!verifyFp.isNullOrBlank()) {
            list.add("verifyFp" to verifyFp)
            list.add("fp" to verifyFp)
        }
        return list
    }

    private fun buildOkHttpRequest(
        fullUrl: String,
        cookieHeader: String,
        referer: String,
        tag: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): Request {
        val b = Request.Builder()
            .url(fullUrl)
            .tag(tag)
            .get()
            .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
            .header("Referer", referer)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Sec-Fetch-Site", "same-origin")
            .header("Sec-Fetch-Mode", "cors")
            .header("Sec-Fetch-Dest", "empty")
            .header("sec-ch-ua", "\"Chromium\";v=\"130\", \"Google Chrome\";v=\"130\", \"Not?A_Brand\";v=\"99\"")
            .header("sec-ch-ua-mobile", "?0")
            .header("sec-ch-ua-platform", "\"Windows\"")
        if (cookieHeader.isNotBlank()) b.header("Cookie", cookieHeader)
        extraHeaders.forEach { (k, v) -> b.header(k, v) }
        return b.build()
    }

    /** Native segmented timeline danmaku endpoint: /aweme/v1/web/danmaku/get_v2/ */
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
        val pairs = commonPairs(webid, msToken, verifyFp)
        pairs.add("format" to "json")
        pairs.add("item_id" to awemeId)
        pairs.add("duration" to durationMs.coerceAtLeast(10_000L).toString())
        pairs.add("start_time" to startMs.coerceAtLeast(0L).toString())
        pairs.add("end_time" to endMs.coerceAtLeast(startMs + 1_000L).toString())
        val signed = DouyinWebSign.signUnprotectedUrl("/aweme/v1/web/danmaku/get_v2/", pairs)
        val req = buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/video/$awemeId", TAG_DANMAKU)
        try {
            danmakuClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                if (!resp.isSuccessful) {
                    RiloDiagnostics.log("Explore", "Danmaku fail ${dt}ms http=${resp.code} seg=[$startMs..$endMs] aweme=${awemeId.takeLast(6)}")
                    return@withContext StreamDanmakuSegment(-1, startMs, endMs, emptyList())
                }
                val stream = resp.body?.charStream() ?: return@withContext StreamDanmakuSegment(-1, startMs, endMs, emptyList())
                val seg = DouyinStreamParser.parseDanmakuSegment(stream, startMs, endMs)
                RiloDiagnostics.log("Explore", "Danmaku ok ${dt}ms http=${resp.code} sc=${seg.statusCode} seg=[$startMs..$endMs] count=${seg.items.size} aweme=${awemeId.takeLast(6)}")
                seg
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val dt = System.currentTimeMillis() - t0
            if (e.message?.contains("Canceled", true) != true) {
                RiloDiagnostics.log("Explore", "Danmaku err ${dt}ms seg=[$startMs..$endMs] ${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }
            StreamDanmakuSegment(-1, startMs, endMs, emptyList())
        }
    }

    suspend fun fetchAuthorProfile(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        secUid: String
    ): AuthorProfileInfo? = withContext(Dispatchers.IO) {
        if (secUid.isBlank()) return@withContext null
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val pairs = commonPairs(webid, msToken, verifyFp)
        pairs.add("sec_user_id" to secUid)
        pairs.add("source" to "channel_pc_web")
        val signed = DouyinWebSign.signUnprotectedUrl("/aweme/v1/web/user/profile/other/", pairs)
        val req = buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/user/$secUid", TAG_EXPLORE)
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    RiloDiagnostics.log("Explore", "AuthorProfile http=${resp.code}")
                    null
                } else {
                    resp.body?.charStream()?.let { DouyinStreamParser.parseAuthorProfile(it, secUid) }?.also { p ->
                        RiloDiagnostics.log("Explore", "AuthorProfile ok ${System.currentTimeMillis() - t0}ms nick=${p.nickname} fans=${p.followerCount} sign=native_ab")
                    }
                }
            }
        }.getOrNull()
    }

    private suspend fun executeProtectedAwemeList(
        label: String,
        path: String,
        cursorKey: String,
        buildPairs: (webid: String, msToken: String, verifyFp: String?) -> MutableList<Pair<String, String>>,
        referer: String,
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        qPref: VideoQualityPref,
        cPref: VideoCodecPref,
        emptyHint: (Int) -> String
    ): ExplorePageResult {
        val t0 = System.currentTimeMillis()
        var ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        var msToken = sessionManager.resolveMsToken(ck)
        var verifyFp = DouyinWebSign.pickVerifyFp(ck)
        var uifid = DouyinWebSign.pickUifid(ck)
        var lastErr = "${label}接口暂未返回数据"

        // Stage 1: Pure native a_bogus + x-secsdk-web-signature (if uifid already available)
        // Stage 2: If uifid missing OR Stage 1 returns 403/empty, warm up WebView ONCE to mint real UIFID_TEMP + webSignUrl
        for (stage in 0..1) {
            if (stage == 0 && uifid.isNullOrBlank()) {
                RiloDiagnostics.log("Explore", "$label uifid missing locally, minting via WebView host")
                continue
            }
            var signMode = "native_ab_websign"
            var reqUrl: String
            var extraHdrs: Map<String, String> = emptyMap()

            if (stage == 1) {
                val warmed = webBridge.ensureWarmedUp(ck)
                ck = sessionManager.buildEffectiveCookieHeader()
                msToken = sessionManager.resolveMsToken(ck)
                verifyFp = DouyinWebSign.pickVerifyFp(ck)
                uifid = DouyinWebSign.pickUifid(ck)
                val pairs = buildPairs(webid, msToken, verifyFp)
                val wvSigned = if (warmed) {
                    webBridge.signUrlViaWebSign(path, DouyinWebSign.encodePairs(pairs), ck)
                } else null
                if (!wvSigned.isNullOrBlank() && wvSigned.contains("x-secsdk-web-signature=")) {
                    signMode = "webview_websign"
                    reqUrl = if (wvSigned.startsWith("http")) wvSigned else "${DouyinEndpoints.baseOrigin()}$wvSigned"
                    val u = uifid.orEmpty()
                    if (u.isNotBlank()) extraHdrs = mapOf("uifid" to u)
                } else if (!uifid.isNullOrBlank()) {
                    signMode = "native_ab_minted_uifid"
                    val signed = DouyinWebSign.signProtectedUrl(path, pairs, uifid!!)
                    reqUrl = signed.fullUrl
                    extraHdrs = signed.extraHeaders
                } else {
                    signMode = "native_ab_no_uifid"
                    val signed = DouyinWebSign.signUnprotectedUrl(path, pairs)
                    reqUrl = signed.fullUrl
                }
            } else {
                val pairs = buildPairs(webid, msToken, verifyFp)
                val signed = DouyinWebSign.signProtectedUrl(path, pairs, uifid!!)
                reqUrl = signed.fullUrl
                extraHdrs = signed.extraHeaders
            }

            val req = buildOkHttpRequest(reqUrl, ck, referer, TAG_EXPLORE, extraHdrs)
            val a0 = System.currentTimeMillis()
            try {
                httpClient.newCall(req).execute().use { resp ->
                    val dt = System.currentTimeMillis() - a0
                    val contentLen = resp.body?.contentLength() ?: -1L
                    if (!resp.isSuccessful) {
                        val errSnippet = runCatching { resp.body?.string()?.take(90) }.getOrDefault("")
                        lastErr = "${label}请求失败 (HTTP ${resp.code})"
                        RiloDiagnostics.log("Explore", "$label fail ${dt}ms http=${resp.code} stage=$stage sign=$signMode uifidLen=${uifid?.length ?: 0} body=$errSnippet")
                        return@use
                    }
                    val stream = resp.body?.charStream() ?: return@use
                    val page = DouyinStreamParser.parseAwemeListPage(stream, qPref, cPref, cursorKey)
                    RiloDiagnostics.log("Explore", "$label ok ${dt}ms http=${resp.code} sc=${page.statusCode} len=$contentLen items=${page.items.size} hasMore=${page.hasMore} nextCur=${page.nextCursor} sign=$signMode uifidLen=${uifid?.length ?: 0}")
                    if (page.items.isNotEmpty() || (page.statusCode == 0 && stage == 1)) {
                        val hint = if (page.items.isEmpty()) emptyHint(page.statusCode) else null
                        return ExplorePageResult(page.items, page.nextCursor, page.hasMore && page.items.isNotEmpty(), hint)
                    }
                    lastErr = "${label}返回空列表（sc=${page.statusCode}）"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = "网络异常：${e.message?.take(48) ?: "连接超时"}"
                RiloDiagnostics.log("Explore", "$label err stage=$stage sign=$signMode ${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }
            if (stage == 0) delay(250L)
        }
        RiloDiagnostics.log("Explore", "$label exhausted ${System.currentTimeMillis() - t0}ms err=$lastErr")
        return ExplorePageResult(emptyList(), errorHint = "$lastErr（按确认键重试）")
    }

    suspend fun fetchAuthorVideos(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        secUid: String,
        maxCursor: Long = 0L,
        qPref: VideoQualityPref = VideoQualityPref.AUTO,
        cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ExplorePageResult = withContext(Dispatchers.IO) {
        if (secUid.isBlank()) return@withContext ExplorePageResult(emptyList(), errorHint = "当前视频缺少作者 ID")
        executeProtectedAwemeList(
            label = "AuthorPost",
            path = "/aweme/v1/web/aweme/post/",
            cursorKey = "max_cursor",
            buildPairs = { webid, msToken, verifyFp ->
                commonPairs(webid, msToken, verifyFp).apply {
                    add("sec_user_id" to secUid)
                    add("max_cursor" to maxCursor.toString())
                    add("locate_query" to "false")
                    add("show_live_replay_strategy" to "1")
                    add("need_time_list" to if (maxCursor == 0L) "1" else "0")
                    add("time_list_query" to "0")
                    add("whale_cut_token" to "")
                    add("cut_version" to "1")
                    add("count" to "18")
                    add("publish_video_strategy_type" to "2")
                }
            },
            referer = "${DouyinEndpoints.baseOrigin()}/user/$secUid",
            httpClient = httpClient,
            webBridge = webBridge,
            sessionManager = sessionManager,
            qPref = qPref,
            cPref = cPref,
            emptyHint = { sc ->
                if (maxCursor > 0L) "未登录状态下仅支持查看第一页作品，登录后可浏览全部作品"
                else "该作者暂无公开视频作品（sc=$sc）"
            }
        )
    }

    suspend fun fetchMixVideos(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        mixId: String,
        cursor: Long = 0L,
        qPref: VideoQualityPref = VideoQualityPref.AUTO,
        cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ExplorePageResult = withContext(Dispatchers.IO) {
        if (mixId.isBlank()) return@withContext ExplorePageResult(emptyList(), errorHint = "当前视频不属于任何作品合集")
        val res = executeProtectedAwemeList(
            label = "MixAweme",
            path = "/aweme/v1/web/mix/aweme/",
            cursorKey = "cursor",
            buildPairs = { webid, msToken, verifyFp ->
                commonPairs(webid, msToken, verifyFp).apply {
                    add("mix_id" to mixId)
                    add("cursor" to cursor.toString())
                    add("count" to "20")
                }
            },
            referer = "${DouyinEndpoints.baseOrigin()}/collection/$mixId",
            httpClient = httpClient,
            webBridge = webBridge,
            sessionManager = sessionManager,
            qPref = qPref,
            cPref = cPref,
            emptyHint = { sc -> "暂未获取到合集剧集列表（sc=$sc）" }
        )
        val nextCur = if (res.nextCursor > 0L) res.nextCursor else (cursor + res.items.size)
        res.copy(nextCursor = nextCur)
    }
}
