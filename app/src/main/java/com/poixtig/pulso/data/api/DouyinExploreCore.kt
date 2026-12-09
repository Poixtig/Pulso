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


data class SearchUsersResult(
    val users: List<SearchUserItem>,
    val nextCursor: Int = 0,
    val hasMore: Boolean = false,
    val errorHint: String? = null
)


object DouyinExploreCore {
    const val TAG_EXPLORE = "pulso_explore_req"
    const val TAG_DANMAKU = "pulso_danmaku_req"

    fun cancelDanmakuRequests(client: OkHttpClient) {
        for (c in client.dispatcher.queuedCalls()) if (c.request().tag() == TAG_DANMAKU) c.cancel()
        for (c in client.dispatcher.runningCalls()) if (c.request().tag() == TAG_DANMAKU) c.cancel()
    }

    fun cancelExploreRequests(client: OkHttpClient) {
        for (c in client.dispatcher.queuedCalls()) if (c.request().tag() == TAG_EXPLORE) c.cancel()
        for (c in client.dispatcher.runningCalls()) if (c.request().tag() == TAG_EXPLORE) c.cancel()
    }

    internal fun commonPairs(webid: String, msToken: String, verifyFp: String?): MutableList<Pair<String, String>> {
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

    internal fun buildOkHttpRequest(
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

    internal suspend fun executeProtectedAwemeList(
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
                PulsoDiagnostics.log("Explore", "$label uifid missing locally, minting via WebView host")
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
                        PulsoDiagnostics.log("Explore", "$label fail ${dt}ms http=${resp.code} stage=$stage sign=$signMode uifidLen=${uifid?.length ?: 0} body=$errSnippet")
                        if (stage == 1) return ExplorePageResult(emptyList(), errorHint = lastErr, lastPageMs = dt, httpCode = resp.code)
                        return@use
                    }
                    if (contentLen == 0L) {
                        lastErr = "${label}返回空响应（请检查登录态或稍后重试）"
                        PulsoDiagnostics.log("Explore", "$label empty200 ${dt}ms stage=$stage sign=$signMode")
                        return@use
                    }
                    val stream = resp.body?.charStream() ?: return@use
                    val page = DouyinStreamParser.parseAwemeListPage(stream, qPref, cPref, cursorKey)
                    PulsoDiagnostics.log("Explore", "$label ok ${dt}ms http=${resp.code} sc=${page.statusCode} gzip=$isGzip wireKb=$wireKb proto=$proto len=$contentLen items=${page.items.size} hasMore=${page.hasMore} nextCur=${page.nextCursor} sign=$signMode")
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
                PulsoDiagnostics.log("Explore", "$label err stage=$stage sign=$signMode ${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }
            if (stage == 0) delay(250L)
        }
        PulsoDiagnostics.log("Explore", "$label exhausted ${System.currentTimeMillis() - t0}ms err=$lastErr")
        return ExplorePageResult(emptyList(), errorHint = "$lastErr（按确认键重试）")
    }

}
