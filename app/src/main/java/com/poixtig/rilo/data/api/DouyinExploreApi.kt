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
import okhttp3.RequestBody.Companion.toRequestBody

data class AuthorProfileInfo(
    val secUid: String,
    val nickname: String,
    val signature: String = "",
    val followerCount: Long = 0L,
    val totalFavorited: Long = 0L,
    val awemeCount: Int = 0,
    val avatarUrl: String = "",
    val liveRoomId: String = ""
)

data class ExplorePageResult(
    val items: List<ShortVideoItem>,
    val nextCursor: Long = 0L,
    val hasMore: Boolean = false,
    val errorHint: String? = null,
    val lastPageMs: Long = 0L,
    val isGzip: Boolean = false,
    val wireKb: Long = -1L,
    val protocol: String = "",
    val httpCode: Int = 200
)

data class DiggResult(
    val success: Boolean,
    val channel: String = "none",
    val message: String = "",
    val needLogin: Boolean = false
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
        val safeDur = if (durationMs > 0L) durationMs else 60_000L
        pairs.add("duration" to safeDur.toString())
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
                    val netResp = resp.networkResponse
                    val enc = netResp?.header("Content-Encoding").orEmpty()
                    val isGzip = enc.contains("gzip", ignoreCase = true) || enc.contains("br", ignoreCase = true)
                    val wireBytes = netResp?.body?.contentLength() ?: -1L
                    val wireKb = if (wireBytes > 0L) (wireBytes + 1023L) / 1024L else -1L
                    val proto = resp.protocol.toString()
                    val contentLen = resp.body?.contentLength() ?: -1L
                    if (!resp.isSuccessful) {
                        val errSnippet = runCatching { resp.body?.string()?.take(90) }.getOrDefault("")
                        lastErr = "${label}请求失败 (HTTP ${resp.code})"
                        RiloDiagnostics.log("Explore", "$label fail ${dt}ms http=${resp.code} stage=$stage sign=$signMode uifidLen=${uifid?.length ?: 0} body=$errSnippet")
                        if (stage == 1) return ExplorePageResult(emptyList(), errorHint = lastErr, lastPageMs = dt, httpCode = resp.code)
                        return@use
                    }
                    if (contentLen == 0L) {
                        lastErr = "${label}返回空响应（请检查登录态或稍后重试）"
                        RiloDiagnostics.log("Explore", "$label empty200 ${dt}ms stage=$stage sign=$signMode")
                        return@use
                    }
                    val stream = resp.body?.charStream() ?: return@use
                    val page = DouyinStreamParser.parseAwemeListPage(stream, qPref, cPref, cursorKey)
                    RiloDiagnostics.log("Explore", "$label ok ${dt}ms http=${resp.code} sc=${page.statusCode} gzip=$isGzip wireKb=$wireKb proto=$proto len=$contentLen items=${page.items.size} hasMore=${page.hasMore} nextCur=${page.nextCursor} sign=$signMode")
                    if (page.items.isNotEmpty() || (page.statusCode == 0 && stage == 1)) {
                        val hint = if (page.items.isEmpty()) emptyHint(page.statusCode) else null
                        return ExplorePageResult(
                            items = page.items,
                            nextCursor = page.nextCursor,
                            hasMore = page.hasMore && page.items.isNotEmpty(),
                            errorHint = hint,
                            lastPageMs = dt,
                            isGzip = isGzip,
                            wireKb = wireKb,
                            protocol = proto,
                            httpCode = resp.code
                        )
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

    /**
     * Session-safe WebView-only digg commit: NEVER sends raw unsigned OkHttp POST to digg,
     * which would trigger Douyin bd_ticket_guard to revoke the user's login session!
     */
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
            RiloDiagnostics.log("Action", "Digg blocked guest aweme=${awemeId.takeLast(6)}")
            return@withContext DiggResult(false, channel = "guest", message = "请先登录后再点赞", needLogin = true)
        }
        val t1 = System.currentTimeMillis()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val pairs = commonPairs(webid, msToken, verifyFp).apply {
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
                RiloDiagnostics.log("Action", "Digg ok channel=webview http=$httpCode sc=0 digg=$digg dt=${dt}ms aweme=${awemeId.takeLast(6)}")
                return@withContext DiggResult(true, channel = "webview")
            }
            RiloDiagnostics.log("Action", "Digg webview fail http=$httpCode sc=${sc ?: -1} dt=${dt}ms aweme=${awemeId.takeLast(6)} body=${wvBody.take(80)}")
            val msg = if (sc == 8) "登录态已过期，请按菜单键重新扫码登录" else "点赞提交受限（sc=${sc ?: -1}）"
            return@withContext DiggResult(false, channel = "webview", message = msg, needLogin = (sc == 8))
        }
        RiloDiagnostics.log("Action", "Digg webview timeout dt=${dt}ms aweme=${awemeId.takeLast(6)}")
        DiggResult(false, channel = "webview", message = "点赞请求超时，请稍后重试")
    }

    data class SearchUsersResult(
        val users: List<SearchUserItem>,
        val nextCursor: Int = 0,
        val hasMore: Boolean = false,
        val errorHint: String? = null
    )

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
            RiloExploreCache.getCommentsPage0(awemeId)?.let { cached ->
                RiloDiagnostics.log("Comments", "list aweme=${awemeId.takeLast(6)} cur=0 count=${cached.comments.size} cache_hit=true dt=0ms")
                return@withContext cached
            }
        }
        val t0 = System.currentTimeMillis()
        val path = "/aweme/v1/web/comment/list/"
        val referer = "${DouyinEndpoints.baseOrigin()}/video/$awemeId"
        val webid = sessionManager.getOrCreateWebId()

        fun buildPairs(msToken: String, verifyFp: String?): MutableList<Pair<String, String>> =
            commonPairs(webid, msToken, verifyFp).apply {
                add("aweme_id" to awemeId)
                add("cursor" to cursor.toString())
                add("count" to count.toString())
                add("item_type" to "0")
            }

        suspend fun tryOkHttp(stageLabel: String, reqUrl: String, ckHeader: String, extraHdrs: Map<String, String>): StreamRichCommentsPage? {
            val req = buildOkHttpRequest(reqUrl, ckHeader, referer, TAG_EXPLORE, extraHdrs)
            try {
                httpClient.newCall(req).execute().use { resp ->
                    val dt = System.currentTimeMillis() - t0
                    val clen = resp.body?.contentLength() ?: -1L
                    if (!resp.isSuccessful || clen == 0L) {
                        RiloDiagnostics.log("Comments", "list empty/fail stage=$stageLabel aweme=${awemeId.takeLast(6)} cur=$cursor http=${resp.code} clen=$clen dt=${dt}ms")
                        return null
                    }
                    val stream = resp.body?.charStream() ?: return null
                    val page = DouyinStreamParser.parseRichComments(stream)
                    if (page.statusCode == 0 || page.comments.isNotEmpty()) {
                        if (cursor == 0 && page.statusCode == 0) RiloExploreCache.putCommentsPage0(awemeId, page)
                        RiloDiagnostics.log("Comments", "list aweme=${awemeId.takeLast(6)} cur=$cursor count=${page.comments.size} total=${page.total} stage=$stageLabel dt=${dt}ms")
                        return page
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RiloDiagnostics.log("Comments", "list err stage=$stageLabel aweme=${awemeId.takeLast(6)} ${e.javaClass.simpleName}")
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
                        if (cursor == 0 && page.statusCode == 0) RiloExploreCache.putCommentsPage0(awemeId, page)
                        RiloDiagnostics.log("Comments", "list aweme=${awemeId.takeLast(6)} cur=$cursor count=${page.comments.size} total=${page.total} stage=webview_xhr dt=${dt}ms")
                        return@withContext page
                    }
                }
                RiloDiagnostics.log("Comments", "list empty/fail stage=webview_xhr aweme=${awemeId.takeLast(6)} cur=$cursor len=${wvBody?.length ?: -1} dt=${dt}ms")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RiloDiagnostics.log("Comments", "list err stage=webview_xhr aweme=${awemeId.takeLast(6)} ${e.javaClass.simpleName}")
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
        val pairs = commonPairs(webid, msToken, verifyFp).apply {
            add("item_id" to awemeId)
            add("comment_id" to commentId)
            add("cursor" to cursor.toString())
            add("count" to count.toString())
            add("item_type" to "0")
        }
        val signed = if (!uifid.isNullOrBlank()) DouyinWebSign.signProtectedUrl(path, pairs, uifid)
        else DouyinWebSign.signUnprotectedUrl(path, pairs)
        val req = buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/video/$awemeId", TAG_EXPLORE, signed.extraHeaders)
        try {
            httpClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                val clen = resp.body?.contentLength() ?: -1L
                if (resp.isSuccessful && clen != 0L) {
                    val stream = resp.body?.charStream()
                    if (stream != null) {
                        val page = runCatching { DouyinStreamParser.parseRichComments(stream) }.getOrNull()
                        if (page != null && (page.statusCode == 0 || page.comments.isNotEmpty())) {
                            RiloDiagnostics.log("Comments", "reply ok channel=native aweme=${awemeId.takeLast(6)} cid=${commentId.takeLast(6)} cur=$cursor count=${page.comments.size} dt=${dt}ms")
                            return@withContext page
                        }
                    }
                }
                RiloDiagnostics.log("Comments", "reply native empty/fail cid=${commentId.takeLast(6)} http=${resp.code} clen=$clen dt=${dt}ms, trying webview")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RiloDiagnostics.log("Comments", "reply native err cid=${commentId.takeLast(6)} ${e.javaClass.simpleName}, trying webview")
        }
        // Second fast native attempt with unprotected a_bogus on v2 (in case uifid was stale)
        val signed2 = DouyinWebSign.signUnprotectedUrl(path, pairs)
        val req2 = buildOkHttpRequest(signed2.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/video/$awemeId", TAG_EXPLORE)
        runCatching {
            httpClient.newCall(req2).execute().use { resp ->
                val dt2 = System.currentTimeMillis() - t0
                if (resp.isSuccessful && (resp.body?.contentLength() ?: -1L) != 0L) {
                    val stream = resp.body?.charStream()
                    if (stream != null) {
                        val page = runCatching { DouyinStreamParser.parseRichComments(stream) }.getOrNull()
                        if (page != null && (page.statusCode == 0 || page.comments.isNotEmpty())) {
                            RiloDiagnostics.log("Comments", "reply ok channel=v2_ab aweme=${awemeId.takeLast(6)} cid=${commentId.takeLast(6)} cur=$cursor count=${page.comments.size} dt=${dt2}ms")
                            return@withContext page
                        }
                    }
                }
            }
        }
        RiloDiagnostics.log("Comments", "reply exhausted cid=${commentId.takeLast(6)} dt=${System.currentTimeMillis() - t0}ms")
        StreamRichCommentsPage(-1, emptyList())
    }

    private fun parseHotWords(body: String): List<String> {
        if (body.isBlank()) return emptyList()
        val root = runCatching { org.json.JSONObject(body) }.getOrNull() ?: return emptyList()
        val dataObj = root.optJSONObject("data")
        val arr = dataObj?.optJSONArray("word_list")
            ?: root.optJSONArray("word_list")
            ?: return emptyList()
        val out = ArrayList<String>(20)
        for (i in 0 until minOf(arr.length(), 20)) {
            val w = arr.optJSONObject(i)?.optString("word").orEmpty().trim()
            if (w.isNotBlank()) out.add(w)
        }
        return out
    }

    suspend fun fetchHotSearch(
        httpClient: OkHttpClient,
        sessionManager: DouyinSessionManager,
        webBridge: DouyinWebBridge? = null
    ): List<String> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val pairs = commonPairs(webid, msToken, verifyFp).apply {
            add("detail_list" to "1")
            add("source" to "6")
            add("board_type" to "0")
            add("board_sub_type" to "")
            add("publish_video_strategy_type" to "2")
        }
        val path = "/aweme/v1/web/hot/search/list/"
        val signed = DouyinWebSign.signUnprotectedUrl(path, pairs)
        val req = buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/", TAG_EXPLORE)
        val nativeList = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val words = if (resp.isSuccessful) parseHotWords(body) else emptyList()
                RiloDiagnostics.log("Search", "hot src=native http=${resp.code} len=${body.length} count=${words.size} dt=${System.currentTimeMillis() - t0}ms")
                words
            }
        }.onFailure { e ->
            RiloDiagnostics.log("Search", "hot src=native err=${e.javaClass.simpleName}")
        }.getOrDefault(emptyList())
        if (nativeList.isNotEmpty()) return@withContext nativeList
        if (webBridge != null) {
            val rel = "$path?${DouyinWebSign.encodePairs(pairs)}"
            val wvBody = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                runCatching { webBridge.signedFetch(rel, "GET", null, ck) }.getOrNull()
            }
            val wvWords = parseHotWords(wvBody.orEmpty())
            RiloDiagnostics.log("Search", "hot src=webview len=${wvBody?.length ?: 0} count=${wvWords.size} dt=${System.currentTimeMillis() - t0}ms")
            if (wvWords.isNotEmpty()) return@withContext wvWords
        }
        emptyList()
    }

    suspend fun fetchSearchSuggest(httpClient: OkHttpClient, sessionManager: DouyinSessionManager, keyword: String): List<String> = withContext(Dispatchers.IO) {
        if (keyword.isBlank()) return@withContext emptyList()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val pairs = commonPairs(webid, msToken, verifyFp).apply {
            add("keyword" to keyword)
            add("source" to "aweme_video_web")
            add("from_group_id" to "")
        }
        val signed = DouyinWebSign.signUnprotectedUrl("/aweme/v1/web/search/sug/", pairs)
        val req = buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/", TAG_EXPLORE)
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                val arr = org.json.JSONObject(body).optJSONArray("sug_list") ?: return@use emptyList()
                val out = ArrayList<String>(10)
                for (i in 0 until minOf(arr.length(), 10)) {
                    val w = arr.optJSONObject(i)?.optString("content").orEmpty().trim()
                    if (w.isNotBlank()) out.add(w)
                }
                out
            }
        }.getOrDefault(emptyList())
    }

    data class DouyinLiveRoom(
        val roomId: String,
        val title: String,
        val anchorName: String,
        val avatarUrl: String,
        val coverUrl: String,
        val userCountStr: String,
        val streamUrl: String,
        val backupUrls: List<String> = emptyList()
    )

    private fun parseLiveRoomsJson(raw: String): List<DouyinLiveRoom> {
        if (raw.isBlank()) return emptyList()
        val root = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return emptyList()
        val dataObj = root.optJSONObject("data")
        val arr = dataObj?.optJSONArray("data")
            ?: root.optJSONArray("data")
            ?: dataObj?.optJSONArray("rooms")
            ?: return emptyList()
        val out = ArrayList<DouyinLiveRoom>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val room = item.optJSONObject("room") ?: item
            val rid = room.optString("id_str").ifBlank { room.optLong("id", 0L).toString() }
            if (rid.isBlank() || rid == "0") continue
            val sUrlObj = room.optJSONObject("stream_url")
            val hlsMap = sUrlObj?.optJSONObject("hls_pull_url_map")
            val flvMap = sUrlObj?.optJSONObject("flv_pull_url")
            val cands = buildList {
                for (k in listOf("FULL_HD1", "HD1", "SD1", "SD2")) {
                    hlsMap?.optString(k)?.takeIf { it.startsWith("http") }?.let { add(it) }
                }
                sUrlObj?.optString("hls_pull_url")?.takeIf { it.startsWith("http") }?.let { add(it) }
                for (k in listOf("FULL_HD1", "HD1", "SD1", "SD2")) {
                    flvMap?.optString(k)?.takeIf { it.startsWith("http") }?.let { add(it) }
                }
                // Parse nested live_core_sdk_data.pull_data.stream_data JSON if present
                val sdRaw = sUrlObj?.optJSONObject("live_core_sdk_data")
                    ?.optJSONObject("pull_data")
                    ?.optString("stream_data")
                if (!sdRaw.isNullOrBlank()) {
                    runCatching {
                        val sdJson = org.json.JSONObject(sdRaw).optJSONObject("data")
                        for (q in listOf("origin", "uhd", "hd", "sd", "ld")) {
                            val mainObj = sdJson?.optJSONObject(q)?.optJSONObject("main") ?: continue
                            mainObj.optString("hls").takeIf { it.startsWith("http") }?.let { add(it) }
                            mainObj.optString("flv").takeIf { it.startsWith("http") }?.let { add(it) }
                        }
                    }
                }
            }.distinct()
            if (cands.isEmpty()) continue
            val owner = room.optJSONObject("owner")
            val cover = room.optJSONObject("cover")?.optJSONArray("url_list")?.optString(0).orEmpty()
            val avatar = owner?.optJSONObject("avatar_thumb")?.optJSONArray("url_list")?.optString(0).orEmpty()
            val stats = room.optJSONObject("room_view_stats")?.optString("display_short")
                ?: room.optLong("user_count", 0L).takeIf { it > 0L }?.toString()
                ?: ""
            out.add(
                DouyinLiveRoom(
                    roomId = rid,
                    title = room.optString("title").ifBlank { owner?.optString("nickname").orEmpty().ifBlank { "抖音直播间" } },
                    anchorName = owner?.optString("nickname").orEmpty().ifBlank { "主播" },
                    avatarUrl = avatar,
                    coverUrl = cover,
                    userCountStr = stats,
                    streamUrl = cands.first(),
                    backupUrls = cands.drop(1)
                )
            )
        }
        return out
    }

    private fun unescapeMultiPass(raw: String): String {
        var cur = raw
            .replace("\\u002F", "/")
            .replace("\\u002f", "/")
            .replace("\\u0026", "&")
            .replace("\\/", "/")
        repeat(3) {
            cur = cur.replace("\\\\\"", "\"").replace("\\\"", "\"")
        }
        return cur
    }

    private fun extractLiveRoomsFromSsrHtml(html: String): List<DouyinLiveRoom> {
        if (html.length < 200) return emptyList()
        val out = ArrayList<DouyinLiveRoom>(24)
        val seen = HashSet<String>()
        // 1. Try URL-encoded RENDER_DATA script if present
        val rdRegex = Regex("""<script[^>]*id="RENDER_DATA"[^>]*>([^<]+)</script>""")
        val rdMatch = rdRegex.find(html)
        if (rdMatch != null) {
            val decoded = runCatching { java.net.URLDecoder.decode(rdMatch.groupValues[1], "UTF-8") }.getOrDefault("")
            if (decoded.isNotBlank()) {
                val found = parseLiveRoomsFromArbitraryJson(unescapeMultiPass(decoded))
                for (r in found) if (seen.add(r.roomId)) out.add(r)
            }
        }
        if (out.isNotEmpty()) return out
        // 2. Multi-pass unescape for self.__pace_f / Next.js hydrated payloads
        val clean = unescapeMultiPass(html)
        val found2 = parseLiveRoomsFromArbitraryJson(clean)
        for (r in found2) if (seen.add(r.roomId)) out.add(r)
        return out
    }

    private fun extractBalancedJsonObject(text: String, openBracePos: Int, maxLen: Int = 28_000): String? {
        if (openBracePos < 0 || openBracePos >= text.length || text[openBracePos] != '{') return null
        var depth = 0
        var inStr = false
        var esc = false
        val limit = (openBracePos + maxLen).coerceAtMost(text.length)
        for (i in openBracePos until limit) {
            val c = text[i]
            if (inStr) {
                if (esc) { esc = false }
                else if (c == '\\') { esc = true }
                else if (c == '"') { inStr = false }
            } else {
                when (c) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return text.substring(openBracePos, i + 1)
                    }
                }
            }
        }
        return null
    }

    private fun parseSingleRoomJsonObj(room: org.json.JSONObject): DouyinLiveRoom? {
        val rid = room.optString("id_str").ifBlank { room.optLong("id", 0L).takeIf { it > 0L }?.toString().orEmpty() }
        if (rid.isBlank() || rid == "0") return null
        val sUrlObj = room.optJSONObject("stream_url") ?: return null
        val hlsMap = sUrlObj.optJSONObject("hls_pull_url_map")
        val flvMap = sUrlObj.optJSONObject("flv_pull_url")
        val cands = buildList {
            for (k in listOf("FULL_HD1", "HD1", "SD1", "SD2")) {
                hlsMap?.optString(k)?.takeIf { it.startsWith("http") }?.let { add(it) }
            }
            sUrlObj.optString("hls_pull_url")?.takeIf { it.startsWith("http") }?.let { add(it) }
            for (k in listOf("FULL_HD1", "HD1", "SD1", "SD2")) {
                flvMap?.optString(k)?.takeIf { it.startsWith("http") }?.let { add(it) }
            }
            val sdRaw = sUrlObj.optJSONObject("live_core_sdk_data")
                ?.optJSONObject("pull_data")
                ?.optString("stream_data")
            if (!sdRaw.isNullOrBlank()) {
                runCatching {
                    val sdJson = org.json.JSONObject(sdRaw).optJSONObject("data")
                    for (q in listOf("origin", "uhd", "hd", "sd", "ld")) {
                        val mainObj = sdJson?.optJSONObject(q)?.optJSONObject("main") ?: continue
                        mainObj.optString("hls").takeIf { it.startsWith("http") }?.let { add(it) }
                        mainObj.optString("flv").takeIf { it.startsWith("http") }?.let { add(it) }
                    }
                }
            }
        }.distinct()
        if (cands.isEmpty()) return null
        val owner = room.optJSONObject("owner")
        val nick = owner?.optString("nickname").orEmpty().trim()
        val title = room.optString("title").trim().ifBlank { nick.ifBlank { return null } }
        val cover = room.optJSONObject("cover")?.optJSONArray("url_list")?.optString(0).orEmpty()
        val avatar = owner?.optJSONObject("avatar_thumb")?.optJSONArray("url_list")?.optString(0).orEmpty()
        val viewers = room.optJSONObject("room_view_stats")?.optString("display_short")
            ?.takeIf { it.isNotBlank() }
            ?: room.optLong("user_count", 0L).takeIf { it > 0L }?.toString()
            ?: ""
        return DouyinLiveRoom(
            roomId = rid,
            title = title,
            anchorName = nick.ifBlank { title.take(12) },
            avatarUrl = avatar,
            coverUrl = cover.ifBlank { avatar },
            userCountStr = viewers,
            streamUrl = cands.first(),
            backupUrls = cands.drop(1)
        )
    }

    private fun parseLiveRoomsFromArbitraryJson(text: String): List<DouyinLiveRoom> {
        val out = ArrayList<DouyinLiveRoom>(24)
        val seenIds = HashSet<String>()
        val seenStreams = HashSet<String>()
        var idx = 0
        while (idx < text.length && out.size < 24) {
            val hit = text.indexOf("\"room\":{", idx)
            if (hit < 0) break
            val bracePos = hit + 7
            val jsonStr = extractBalancedJsonObject(text, bracePos)
            if (jsonStr != null) {
                runCatching {
                    val obj = org.json.JSONObject(jsonStr)
                    parseSingleRoomJsonObj(obj)?.let { r ->
                        if (seenIds.add(r.roomId) && seenStreams.add(r.streamUrl)) {
                            out.add(r)
                        }
                    }
                }
                idx = bracePos + jsonStr.length
            } else {
                idx = bracePos + 8
            }
        }
        return out
    }

    suspend fun fetchLiveRooms(
        httpClient: OkHttpClient,
        sessionManager: DouyinSessionManager,
        webBridge: DouyinWebBridge? = null,
        offset: Int = 0
    ): List<DouyinLiveRoom> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        var ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)

        // Source 1 (Primary): fast live.douyin.com category SSR pages (skip slow 0-room home)
        for ((tag, pageUrl) in listOf("live_ssr_game" to "https://live.douyin.com/categorynew/4_103", "live_ssr_ent" to "https://live.douyin.com/categorynew/4_105")) {
            runCatching {
                val ssrReq = okhttp3.Request.Builder().url(pageUrl)
                    .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .apply { if (ck.isNotBlank()) header("Cookie", ck) }
                    .get().build()
                httpClient.newCall(ssrReq).execute().use { resp ->
                    val setCookies = resp.headers("Set-Cookie").mapNotNull { it.substringBefore(";").trim().takeIf { p -> p.contains("=") } }
                    if (setCookies.isNotEmpty()) {
                        ck = if (ck.isBlank()) setCookies.joinToString("; ") else "$ck; ${setCookies.joinToString("; ")}"
                    }
                    val html = resp.body?.string().orEmpty()
                    val ssrRooms = extractLiveRoomsFromSsrHtml(html)
                    if (ssrRooms.isEmpty()) {
                        val un = unescapeMultiPass(html)
                        val probeKey = listOf("douyinliving", "hls_pull_url", "flv_pull_url", "web_rid", "__pace_f")
                            .firstOrNull { un.contains(it) }
                        val probePos = probeKey?.let { un.indexOf(it) } ?: -1
                        val hint = if (probePos >= 0) {
                            " probe=$probeKey@" + probePos + ":" + un.substring((probePos - 40).coerceAtLeast(0), (probePos + 160).coerceAtMost(un.length)).replace('\n', ' ').replace('\r', ' ')
                        } else " probe=none"
                        RiloDiagnostics.log("Live", "fetch src=$tag http=${resp.code} len=${html.length} rooms=0 dt=${System.currentTimeMillis() - t0}ms$hint")
                    } else {
                        RiloDiagnostics.log("Live", "fetch src=$tag http=${resp.code} len=${html.length} rooms=${ssrRooms.size} dt=${System.currentTimeMillis() - t0}ms")
                        return@withContext ssrRooms
                    }
                }
            }.onFailure { e ->
                RiloDiagnostics.log("Live", "fetch src=$tag err=${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }
        }

        // Source 2: Signed live.douyin.com partition endpoints with msToken + a_bogus + handshake cookies
        for ((tag, partId) in listOf("partition_720" to "720", "partition_1" to "1")) {
            val pPairs = commonPairs(webid, msToken, verifyFp).apply {
                add("aid" to "6383")
                add("app_name" to "douyin_web")
                add("live_id" to "1")
                add("count" to "24")
                add("offset" to offset.toString())
                add("partition" to partId)
                add("partition_type" to "4")
                add("req_from" to "2")
            }
            val signed = DouyinWebSign.signUnprotectedUrl("/webcast/web/partition/detail/room/v2/", pPairs)
            val liveUrl = signed.fullUrl.replace(DouyinEndpoints.baseOrigin(), "https://live.douyin.com")
            val req = okhttp3.Request.Builder().url(liveUrl)
                .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                .header("Referer", "https://live.douyin.com/")
                .header("Origin", "https://live.douyin.com")
                .header("Accept", "application/json, text/plain, */*")
                .apply { if (ck.isNotBlank()) header("Cookie", ck) }
                .get().build()
            val result = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    val rooms = if (resp.isSuccessful) parseLiveRoomsJson(body) else emptyList()
                    val prev = if (rooms.isEmpty()) " prev=${body.replace('\n', ' ').replace('\r', ' ').take(180)}" else ""
                    RiloDiagnostics.log("Live", "fetch src=$tag http=${resp.code} len=${body.length} rooms=${rooms.size} dt=${System.currentTimeMillis() - t0}ms$prev")
                    rooms
                }
            }.onFailure { e ->
                RiloDiagnostics.log("Live", "fetch src=$tag err=${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }.getOrDefault(emptyList())
            if (result.isNotEmpty()) return@withContext result
        }
        emptyList()
    }

    suspend fun searchVideos(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        keyword: String,
        offset: Int = 0,
        tab: String = "video",
        sortType: Int = 0,
        qPref: VideoQualityPref = VideoQualityPref.AUTO,
        cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ExplorePageResult = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val uifid = DouyinWebSign.extractCookieValue(ck, "UIFID") ?: DouyinWebSign.extractCookieValue(ck, "UIFID_TEMP")
        val referer = "${DouyinEndpoints.baseOrigin()}/search/${java.net.URLEncoder.encode(keyword, "UTF-8")}"

        suspend fun queryOnce(targetTab: String): ExplorePageResult? {
            val path = if (targetTab == "video") "/aweme/v1/web/search/item/" else "/aweme/v1/web/general/search/single/"
            val pairs = commonPairs(webid, msToken, verifyFp).apply {
                add("search_channel" to if (targetTab == "video") "aweme_video_web" else "aweme_general")
                add("enable_history" to "1")
                add("keyword" to keyword)
                add("search_source" to "normal_search")
                add("query_correct_type" to "1")
                add("is_filter_search" to if (sortType > 0) "1" else "0")
                add("from_group_id" to "")
                if (sortType > 0) add("sort_type" to sortType.toString())
                add("offset" to offset.toString())
                add("count" to "20")
            }
            val signed = if (!uifid.isNullOrBlank()) DouyinWebSign.signProtectedUrl(path, pairs, uifid)
            else DouyinWebSign.signUnprotectedUrl(path, pairs)
            val req = buildOkHttpRequest(signed.fullUrl, ck, referer, TAG_EXPLORE, signed.extraHeaders)
            var nativeCode = -1
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    nativeCode = resp.code
                    val stream = resp.body?.charStream()
                    if (resp.isSuccessful && stream != null) {
                        val page = DouyinStreamParser.parseSearchVideosPage(stream, qPref, cPref)
                        RiloDiagnostics.log("Search", "native tab=$targetTab sort=$sortType off=$offset http=$nativeCode sc=${page.statusCode} count=${page.items.size} dt=${System.currentTimeMillis() - t0}ms")
                        if (page.items.isNotEmpty()) {
                            return ExplorePageResult(page.items, page.nextCursor, page.hasMore, null)
                        }
                    } else {
                        RiloDiagnostics.log("Search", "native tab=$targetTab off=$offset http=$nativeCode empty dt=${System.currentTimeMillis() - t0}ms")
                    }
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                RiloDiagnostics.log("Search", "native tab=$targetTab err=${e.javaClass.simpleName}: ${e.message?.take(40)}")
            }
            // Fallback via WebView signedFetch with strict 8s timeout
            val relUrl = "$path?${DouyinWebSign.encodePairs(pairs)}"
            val wvBody = kotlinx.coroutines.withTimeoutOrNull(8_000L) {
                runCatching { webBridge.signedFetch(relUrl, "GET", null, ck) }.getOrNull()
            }
            if (!wvBody.isNullOrBlank()) {
                val page = DouyinStreamParser.parseSearchVideosPage(java.io.StringReader(wvBody), qPref, cPref)
                RiloDiagnostics.log("Search", "webview tab=$targetTab sort=$sortType off=$offset len=${wvBody.length} count=${page.items.size} dt=${System.currentTimeMillis() - t0}ms")
                if (page.items.isNotEmpty()) {
                    return ExplorePageResult(page.items, page.nextCursor, page.hasMore, null)
                }
            } else {
                RiloDiagnostics.log("Search", "webview tab=$targetTab off=$offset timeout_or_empty dt=${System.currentTimeMillis() - t0}ms")
            }
            return null
        }

        try {
            queryOnce(tab)?.let { return@withContext it }
            if (tab == "video") {
                queryOnce("general")?.let { return@withContext it }
            }
            ExplorePageResult(emptyList(), errorHint = "未找到相关视频或触发风控，请重试或登录后搜索")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RiloDiagnostics.log("Search", "tab=$tab err ${e.javaClass.simpleName}: ${e.message?.take(40)}")
            ExplorePageResult(emptyList(), errorHint = "搜索网络异常：${e.message?.take(40) ?: "请重试"}")
        }
    }

    suspend fun searchUsers(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        keyword: String,
        offset: Int = 0
    ): SearchUsersResult = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val uifid = DouyinWebSign.extractCookieValue(ck, "UIFID") ?: DouyinWebSign.extractCookieValue(ck, "UIFID_TEMP")
        val path = "/aweme/v1/web/discover/search/"
        val pairs = commonPairs(webid, msToken, verifyFp).apply {
            add("search_channel" to "aweme_user_web")
            add("enable_history" to "1")
            add("keyword" to keyword)
            add("search_source" to "normal_search")
            add("query_correct_type" to "1")
            add("offset" to offset.toString())
            add("count" to "15")
        }
        val signed = if (!uifid.isNullOrBlank()) DouyinWebSign.signProtectedUrl(path, pairs, uifid)
        else DouyinWebSign.signUnprotectedUrl(path, pairs)
        val referer = "${DouyinEndpoints.baseOrigin()}/search/${java.net.URLEncoder.encode(keyword, "UTF-8")}"
        val req = buildOkHttpRequest(signed.fullUrl, ck, referer, TAG_EXPLORE, signed.extraHeaders)
        try {
            httpClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                if (resp.isSuccessful) {
                    val stream = resp.body?.charStream()
                    if (stream != null) {
                        val page = DouyinStreamParser.parseSearchUsersPage(stream)
                        RiloDiagnostics.log("Search", "native tab=user count=${page.users.size} sc=${page.statusCode} dt=${dt}ms")
                        if (page.users.isNotEmpty()) {
                            return@withContext SearchUsersResult(page.users, page.nextCursor, page.hasMore, null)
                        }
                    }
                } else {
                    RiloDiagnostics.log("Search", "native tab=user fail http=${resp.code} dt=${dt}ms")
                }
            }
            val relUrl = "$path?${DouyinWebSign.encodePairs(pairs)}"
            val wvBody = kotlinx.coroutines.withTimeoutOrNull(8_000L) {
                runCatching { webBridge.signedFetch(relUrl, "GET", null, ck) }.getOrNull()
            }
            if (!wvBody.isNullOrBlank()) {
                val page = DouyinStreamParser.parseSearchUsersPage(java.io.StringReader(wvBody))
                RiloDiagnostics.log("Search", "webview tab=user count=${page.users.size} dt=${System.currentTimeMillis() - t0}ms")
                return@withContext SearchUsersResult(page.users, page.nextCursor, page.hasMore, if (page.users.isEmpty()) "未找到匹配用户" else null)
            }
            SearchUsersResult(emptyList(), errorHint = "未找到匹配用户或搜索超时，请重试")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RiloDiagnostics.log("Search", "tab=user err ${e.javaClass.simpleName}")
            SearchUsersResult(emptyList(), errorHint = "搜索网络异常")
        }
    }

    /** Single-video detail refresh for silent HTTP 403 expired URL recovery (never clears feed pool!) */
    suspend fun fetchSingleVideoDetail(
        httpClient: OkHttpClient,
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        awemeId: String,
        qPref: VideoQualityPref = VideoQualityPref.AUTO,
        cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ShortVideoItem? = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext null
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val verifyFp = DouyinWebSign.pickVerifyFp(ck)
        val uifid = DouyinWebSign.extractCookieValue(ck, "UIFID") ?: DouyinWebSign.extractCookieValue(ck, "UIFID_TEMP")
        val path = "/aweme/v1/web/aweme/detail/"
        val pairs = commonPairs(webid, msToken, verifyFp).apply {
            add("aweme_id" to awemeId)
        }
        val signed = if (!uifid.isNullOrBlank()) DouyinWebSign.signProtectedUrl(path, pairs, uifid)
        else DouyinWebSign.signUnprotectedUrl(path, pairs)
        val referer = "${DouyinEndpoints.baseOrigin()}/video/$awemeId"
        val req = buildOkHttpRequest(signed.fullUrl, ck, referer, TAG_EXPLORE, signed.extraHeaders)
        val nativeItem = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                parseSingleDetailJson(body, qPref, cPref)
            }
        }.getOrNull()
        if (nativeItem != null) {
            RiloDiagnostics.log("Player", "403 recover ok native aweme=${awemeId.takeLast(6)} dt=${System.currentTimeMillis() - t0}ms")
            return@withContext nativeItem
        }
        val rel = "$path?${DouyinWebSign.encodePairs(pairs)}"
        val wvBody = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
            runCatching { webBridge.signedFetch(rel, "GET", null, ck) }.getOrNull()
        }.orEmpty()
        val wvItem = parseSingleDetailJson(wvBody, qPref, cPref)
        RiloDiagnostics.log("Player", "403 recover ${if (wvItem != null) "ok" else "fail"} webview aweme=${awemeId.takeLast(6)} dt=${System.currentTimeMillis() - t0}ms")
        wvItem
    }

    private fun parseSingleDetailJson(body: String, qPref: VideoQualityPref, cPref: VideoCodecPref): ShortVideoItem? {
        if (body.length < 40) return null
        return runCatching {
            val root = org.json.JSONObject(body)
            val detail = root.optJSONObject("aweme_detail") ?: return@runCatching null
            val wrapped = "{\"status_code\":0,\"aweme_list\":[${detail}]}"
            DouyinStreamParser.parseAwemeListPage(java.io.StringReader(wrapped), qPref, cPref, "max_cursor").items.firstOrNull()
        }.getOrNull()
    }

    /** Direct live room lookup by roomId for "Creator is LIVE" one-click jump */
    suspend fun fetchLiveRoomById(
        httpClient: OkHttpClient,
        sessionManager: DouyinSessionManager,
        roomId: String,
        fallbackName: String = "",
        fallbackAvatar: String = ""
    ): DouyinLiveRoom? = withContext(Dispatchers.IO) {
        if (roomId.isBlank() || roomId == "0") return@withContext null
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val urls = listOf(
            "https://live.douyin.com/webcast/room/web/enter/?aid=6383&app_name=douyin_web&live_id=1&device_platform=web&enter_from=web_live&room_id=$roomId",
            "https://live.douyin.com/$roomId"
        )
        for (url in urls) {
            val req = okhttp3.Request.Builder().url(url)
                .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                .header("Referer", "https://live.douyin.com/")
                .apply { if (ck.isNotBlank()) header("Cookie", ck) }
                .get().build()
            val found = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful || body.isBlank()) return@use null
                    val rooms = if (url.contains("enter")) parseLiveRoomsJson(body).ifEmpty { parseLiveRoomsFromArbitraryJson(unescapeMultiPass(body)) }
                    else extractLiveRoomsFromSsrHtml(body)
                    rooms.firstOrNull()
                }
            }.getOrNull()
            if (found != null) {
                RiloDiagnostics.log("Live", "direct room ok id=$roomId dt=${System.currentTimeMillis() - t0}ms")
                return@withContext found.copy(
                    anchorName = found.anchorName.ifBlank { fallbackName.ifBlank { "抖音主播" } },
                    avatarUrl = found.avatarUrl.ifBlank { fallbackAvatar }
                )
            }
        }
        RiloDiagnostics.log("Live", "direct room fail id=$roomId dt=${System.currentTimeMillis() - t0}ms")
        null
    }

}
