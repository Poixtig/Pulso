package com.poixtig.rilo.data.api

import com.poixtig.rilo.data.prefs.VideoCodecPref
import com.poixtig.rilo.data.prefs.VideoQualityPref
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.StringReader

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

    private fun buildCommonBuilder(path: String, webid: String, msToken: String): HttpUrl.Builder =
        DouyinEndpoints.apiUrl(path)
            .addQueryParameter("device_platform", "webapp")
            .addQueryParameter("aid", "6383")
            .addQueryParameter("channel", "channel_pc_web")
            .addQueryParameter("pc_client_type", "1")
            .addQueryParameter("version_code", "170400")
            .addQueryParameter("version_name", "17.4.0")
            .addQueryParameter("cookie_enabled", "true")
            .addQueryParameter("screen_width", "1920")
            .addQueryParameter("screen_height", "1080")
            .addQueryParameter("browser_language", "zh-CN")
            .addQueryParameter("browser_platform", "Win32")
            .addQueryParameter("browser_name", "Chrome")
            .addQueryParameter("browser_version", "130.0.0.0")
            .addQueryParameter("browser_online", "true")
            .addQueryParameter("engine_name", "Blink")
            .addQueryParameter("engine_version", "130.0.0.0")
            .addQueryParameter("os_name", "Windows")
            .addQueryParameter("os_version", "10")
            .addQueryParameter("platform", "PC")
            .addQueryParameter("webid", webid)
            .addQueryParameter("msToken", msToken)

    private fun buildSignedRequest(
        baseUrl: HttpUrl,
        cookieHeader: String,
        referer: String,
        tag: String,
        overrideABogus: String? = null
    ): Request {
        val rawQuery = baseUrl.encodedQuery.orEmpty()
        val ab = overrideABogus ?: DouyinABogusSigner.signQuery(rawQuery)
        val finalUrl = baseUrl.newBuilder().addQueryParameter("a_bogus", ab).build()
        return Request.Builder()
            .url(finalUrl)
            .tag(tag)
            .get()
            .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
            .header("Referer", referer)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
            .build()
    }

    suspend fun fetchComments(
        danmakuClient: OkHttpClient,
        sessionManager: DouyinSessionManager,
        awemeId: String,
        cursor: Int = 0
    ): StreamCommentsResult = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext StreamCommentsResult(-1, emptyList())
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val baseUrl = buildCommonBuilder("/aweme/v1/web/comment/list/", webid, msToken)
            .addQueryParameter("aweme_id", awemeId)
            .addQueryParameter("cursor", cursor.toString())
            .addQueryParameter("count", "20")
            .addQueryParameter("item_type", "0")
            .build()
        val req = buildSignedRequest(baseUrl, ck, "${DouyinEndpoints.baseOrigin()}/video/$awemeId", TAG_DANMAKU)
        try {
            danmakuClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                if (!resp.isSuccessful) {
                    RiloDiagnostics.log("Explore", "Comments fail ${dt}ms http=${resp.code} cur=$cursor aweme=${awemeId.takeLast(6)}")
                    return@withContext StreamCommentsResult(-1, emptyList())
                }
                val stream = resp.body?.charStream() ?: return@withContext StreamCommentsResult(-1, emptyList())
                val res = DouyinStreamParser.parseComments(stream)
                val nextCur = if (res.nextCursor > cursor) res.nextCursor else (cursor + res.comments.size)
                RiloDiagnostics.log("Explore", "Comments ok ${dt}ms http=${resp.code} sc=${res.statusCode} cur=$cursor raw=${res.comments.size} more=${res.hasMore} aweme=${awemeId.takeLast(6)}")
                res.copy(nextCursor = nextCur)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val dt = System.currentTimeMillis() - t0
            if (e.message?.contains("Canceled", true) != true) {
                RiloDiagnostics.log("Explore", "Comments err ${dt}ms cur=$cursor ${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }
            StreamCommentsResult(-1, emptyList())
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
        val baseUrl = buildCommonBuilder("/aweme/v1/web/user/profile/other/", webid, msToken)
            .addQueryParameter("sec_user_id", secUid)
            .addQueryParameter("source", "channel_pc_web")
            .build()
        val referer = "${DouyinEndpoints.baseOrigin()}/user/$secUid"
        for (attempt in 0..1) {
            val overrideSig = if (attempt == 1) webBridge.extractABogusSignature(baseUrl.encodedPath + "?" + baseUrl.encodedQuery, ck) else null
            val signMode = if (overrideSig != null) "bridge_sig" else "native_ab"
            val req = buildSignedRequest(baseUrl, ck, referer, TAG_EXPLORE, overrideSig)
            val parsed = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        RiloDiagnostics.log("Explore", "AuthorProfile http=${resp.code} sign=$signMode")
                        null
                    } else {
                        resp.body?.charStream()?.let { DouyinStreamParser.parseAuthorProfile(it, secUid) }
                    }
                }
            }.getOrNull()
            if (parsed != null) {
                RiloDiagnostics.log("Explore", "AuthorProfile ok ${System.currentTimeMillis() - t0}ms nick=${parsed.nickname} fans=${parsed.followerCount} sign=$signMode")
                return@withContext parsed
            }
            if (attempt == 0) delay(350L)
        }
        null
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
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val baseUrl = buildCommonBuilder("/aweme/v1/web/aweme/post/", webid, msToken)
            .addQueryParameter("sec_user_id", secUid)
            .addQueryParameter("max_cursor", maxCursor.toString())
            .addQueryParameter("locate_query", "false")
            .addQueryParameter("show_live_replay_strategy", "1")
            .addQueryParameter("need_time_list", if (maxCursor == 0L) "1" else "0")
            .addQueryParameter("time_list_query", "0")
            .addQueryParameter("whale_cut_token", "")
            .addQueryParameter("cut_version", "1")
            .addQueryParameter("count", "18")
            .addQueryParameter("publish_video_strategy_type", "2")
            .build()
        val referer = "${DouyinEndpoints.baseOrigin()}/user/$secUid"
        var lastErr = "作者作品接口暂未返回数据"
        val backoffs = longArrayOf(0L, 450L, 950L)
        for (attempt in 0..2) {
            if (backoffs[attempt] > 0L) delay(backoffs[attempt])
            val overrideSig = if (attempt == 2) webBridge.extractABogusSignature(baseUrl.encodedPath + "?" + baseUrl.encodedQuery, ck) else null
            val signMode = if (overrideSig != null) "bridge_sig" else "native_ab"
            val req = buildSignedRequest(baseUrl, ck, referer, TAG_EXPLORE, overrideSig)
            val attemptStart = System.currentTimeMillis()
            try {
                httpClient.newCall(req).execute().use { resp ->
                    val dt = System.currentTimeMillis() - attemptStart
                    val contentLen = resp.body?.contentLength() ?: -1L
                    if (!resp.isSuccessful) {
                        lastErr = "作者作品请求失败 (HTTP ${resp.code})"
                        RiloDiagnostics.log("Explore", "AuthorPost fail ${dt}ms http=${resp.code} attempt=$attempt sign=$signMode")
                        return@use
                    }
                    val stream = resp.body?.charStream() ?: return@use
                    val page = DouyinStreamParser.parseAwemeListPage(stream, qPref, cPref, "max_cursor")
                    RiloDiagnostics.log("Explore", "AuthorPost ${dt}ms http=${resp.code} sc=${page.statusCode} len=$contentLen items=${page.items.size} hasMore=${page.hasMore} nextCur=${page.nextCursor} sign=$signMode")
                    if (page.items.isNotEmpty() || (page.statusCode == 0 && attempt >= 1)) {
                        val hint = if (page.items.isEmpty()) {
                            if (maxCursor > 0L) "未登录状态下仅支持查看第一页作品，登录后可浏览全部作品" else "该作者暂无公开视频作品（sc=${page.statusCode}）"
                        } else null
                        return@withContext ExplorePageResult(page.items, page.nextCursor, page.hasMore && page.items.isNotEmpty(), hint)
                    }
                    lastErr = "作者作品接口返回空列表（sc=${page.statusCode}）"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = "网络异常：${e.message?.take(48) ?: "连接超时"}"
                RiloDiagnostics.log("Explore", "AuthorPost err attempt=$attempt ${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }
        }
        RiloDiagnostics.log("Explore", "AuthorPost exhausted ${System.currentTimeMillis() - t0}ms err=$lastErr")
        ExplorePageResult(emptyList(), errorHint = "$lastErr（按确认键重试或扫码更新登录态）")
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
        val t0 = System.currentTimeMillis()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.resolveMsToken(ck)
        val baseUrl = buildCommonBuilder("/aweme/v1/web/mix/aweme/", webid, msToken)
            .addQueryParameter("mix_id", mixId)
            .addQueryParameter("cursor", cursor.toString())
            .addQueryParameter("count", "20")
            .build()
        val referer = "${DouyinEndpoints.baseOrigin()}/collection/$mixId"
        var lastErr = "合集剧集接口暂未返回数据"
        val backoffs = longArrayOf(0L, 450L, 950L)
        for (attempt in 0..2) {
            if (backoffs[attempt] > 0L) delay(backoffs[attempt])
            val overrideSig = if (attempt == 2) webBridge.extractABogusSignature(baseUrl.encodedPath + "?" + baseUrl.encodedQuery, ck) else null
            val signMode = if (overrideSig != null) "bridge_sig" else "native_ab"
            val req = buildSignedRequest(baseUrl, ck, referer, TAG_EXPLORE, overrideSig)
            val attemptStart = System.currentTimeMillis()
            try {
                httpClient.newCall(req).execute().use { resp ->
                    val dt = System.currentTimeMillis() - attemptStart
                    val contentLen = resp.body?.contentLength() ?: -1L
                    if (!resp.isSuccessful) {
                        lastErr = "合集请求失败 (HTTP ${resp.code})"
                        RiloDiagnostics.log("Explore", "MixAweme fail ${dt}ms http=${resp.code} attempt=$attempt sign=$signMode")
                        return@use
                    }
                    val stream = resp.body?.charStream() ?: return@use
                    val page = DouyinStreamParser.parseAwemeListPage(stream, qPref, cPref, "cursor")
                    val nextCur = if (page.nextCursor > 0L) page.nextCursor else (cursor + page.items.size)
                    RiloDiagnostics.log("Explore", "MixAweme ${dt}ms http=${resp.code} sc=${page.statusCode} len=$contentLen items=${page.items.size} hasMore=${page.hasMore} nextCur=$nextCur sign=$signMode")
                    if (page.items.isNotEmpty() || (page.statusCode == 0 && attempt >= 1)) {
                        val hint = if (page.items.isEmpty()) "暂未获取到合集剧集列表（sc=${page.statusCode}）" else null
                        return@withContext ExplorePageResult(page.items, nextCur, page.hasMore && page.items.isNotEmpty(), hint)
                    }
                    lastErr = "合集接口返回空列表（sc=${page.statusCode}）"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = "网络异常：${e.message?.take(48) ?: "连接超时"}"
                RiloDiagnostics.log("Explore", "MixAweme err attempt=$attempt ${e.javaClass.simpleName}: ${e.message?.take(60)}")
            }
        }
        RiloDiagnostics.log("Explore", "MixAweme exhausted ${System.currentTimeMillis() - t0}ms err=$lastErr")
        ExplorePageResult(emptyList(), errorHint = "$lastErr（按确认键重试）")
    }
}
