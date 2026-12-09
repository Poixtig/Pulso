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


object DouyinAuthorMixApi {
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
        val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp)
        pairs.add("sec_user_id" to secUid)
        pairs.add("source" to "channel_pc_web")
        val signed = DouyinWebSign.signUnprotectedUrl("/aweme/v1/web/user/profile/other/", pairs)
        val req = DouyinExploreCore.buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/user/$secUid", DouyinExploreCore.TAG_EXPLORE)
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    PulsoDiagnostics.log("Explore", "AuthorProfile http=${resp.code}")
                    null
                } else {
                    resp.body?.charStream()?.let { DouyinStreamParser.parseAuthorProfile(it, secUid) }?.also { p ->
                        PulsoDiagnostics.log("Explore", "AuthorProfile ok ${System.currentTimeMillis() - t0}ms nick=${p.nickname} fans=${p.followerCount} sign=native_ab")
                    }
                }
            }
        }.getOrNull()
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
        DouyinExploreCore.executeProtectedAwemeList(
            label = "AuthorPost",
            path = "/aweme/v1/web/aweme/post/",
            cursorKey = "max_cursor",
            buildPairs = { webid, msToken, verifyFp ->
                DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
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
        val res = DouyinExploreCore.executeProtectedAwemeList(
            label = "MixAweme",
            path = "/aweme/v1/web/mix/aweme/",
            cursorKey = "cursor",
            buildPairs = { webid, msToken, verifyFp ->
                DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
                    add("mix_id" to mixId)
                    add("cursor" to cursor.toString())
                    add("count" to "30")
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
        val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
            add("aweme_id" to awemeId)
        }
        val signed = if (!uifid.isNullOrBlank()) DouyinWebSign.signProtectedUrl(path, pairs, uifid)
        else DouyinWebSign.signUnprotectedUrl(path, pairs)
        val referer = "${DouyinEndpoints.baseOrigin()}/video/$awemeId"
        val req = DouyinExploreCore.buildOkHttpRequest(signed.fullUrl, ck, referer, DouyinExploreCore.TAG_EXPLORE, signed.extraHeaders)
        val nativeItem = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                parseSingleDetailJson(body, qPref, cPref)
            }
        }.getOrNull()
        if (nativeItem != null) {
            PulsoDiagnostics.log("Player", "403 recover ok native aweme=${awemeId.takeLast(6)} dt=${System.currentTimeMillis() - t0}ms")
            return@withContext nativeItem
        }
        val rel = "$path?${DouyinWebSign.encodePairs(pairs)}"
        val wvBody = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
            runCatching { webBridge.signedFetch(rel, "GET", null, ck) }.getOrNull()
        }.orEmpty()
        val wvItem = parseSingleDetailJson(wvBody, qPref, cPref)
        PulsoDiagnostics.log("Player", "403 recover ${if (wvItem != null) "ok" else "fail"} webview aweme=${awemeId.takeLast(6)} dt=${System.currentTimeMillis() - t0}ms")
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
}
