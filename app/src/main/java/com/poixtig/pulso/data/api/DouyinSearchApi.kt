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


object DouyinSearchApi {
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
        val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
            add("detail_list" to "1")
            add("source" to "6")
            add("board_type" to "0")
            add("board_sub_type" to "")
            add("publish_video_strategy_type" to "2")
        }
        val path = "/aweme/v1/web/hot/search/list/"
        val signed = DouyinWebSign.signUnprotectedUrl(path, pairs)
        val req = DouyinExploreCore.buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/", DouyinExploreCore.TAG_EXPLORE)
        val nativeList = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val words = if (resp.isSuccessful) parseHotWords(body) else emptyList()
                PulsoDiagnostics.log("Search", "hot src=native http=${resp.code} len=${body.length} count=${words.size} dt=${System.currentTimeMillis() - t0}ms")
                words
            }
        }.onFailure { e ->
            PulsoDiagnostics.log("Search", "hot src=native err=${e.javaClass.simpleName}")
        }.getOrDefault(emptyList())
        if (nativeList.isNotEmpty()) return@withContext nativeList
        if (webBridge != null) {
            val rel = "$path?${DouyinWebSign.encodePairs(pairs)}"
            val wvBody = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                runCatching { webBridge.signedFetch(rel, "GET", null, ck) }.getOrNull()
            }
            val wvWords = parseHotWords(wvBody.orEmpty())
            PulsoDiagnostics.log("Search", "hot src=webview len=${wvBody?.length ?: 0} count=${wvWords.size} dt=${System.currentTimeMillis() - t0}ms")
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
        val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
            add("keyword" to keyword)
            add("source" to "aweme_video_web")
            add("from_group_id" to "")
        }
        val signed = DouyinWebSign.signUnprotectedUrl("/aweme/v1/web/search/sug/", pairs)
        val req = DouyinExploreCore.buildOkHttpRequest(signed.fullUrl, ck, "${DouyinEndpoints.baseOrigin()}/", DouyinExploreCore.TAG_EXPLORE)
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

        suspend fun queryNative(targetTab: String): Pair<ExplorePageResult?, List<Pair<String, String>>> {
            val path = if (targetTab == "video") "/aweme/v1/web/search/item/" else "/aweme/v1/web/general/search/single/"
            val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
                add("search_channel" to if (targetTab == "video") "aweme_video_web" else "aweme_general")
                add("enable_history" to "1")
                add("keyword" to keyword)
                add("search_source" to "normal_search")
                add("query_correct_type" to "1")
                add("is_filter_search" to if (sortType > 0) "1" else "0")
                add("from_group_id" to "")
                if (sortType > 0) add("sort_type" to sortType.toString())
                add("offset" to offset.toString())
                add("count" to "30")
            }
            val signed = if (!uifid.isNullOrBlank()) DouyinWebSign.signProtectedUrl(path, pairs, uifid)
            else DouyinWebSign.signUnprotectedUrl(path, pairs)
            val req = DouyinExploreCore.buildOkHttpRequest(signed.fullUrl, ck, referer, DouyinExploreCore.TAG_EXPLORE, signed.extraHeaders)
            var nativeCode = -1
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    nativeCode = resp.code
                    val stream = resp.body?.charStream()
                    if (resp.isSuccessful && stream != null) {
                        val page = DouyinStreamParser.parseSearchVideosPage(stream, qPref, cPref)
                        PulsoDiagnostics.log("Search", "native tab=$targetTab sort=$sortType off=$offset http=$nativeCode sc=${page.statusCode} count=${page.items.size} dt=${System.currentTimeMillis() - t0}ms")
                        if (page.items.isNotEmpty()) {
                            return ExplorePageResult(page.items, page.nextCursor, page.hasMore, null) to pairs
                        }
                    } else {
                        PulsoDiagnostics.log("Search", "native tab=$targetTab off=$offset http=$nativeCode empty dt=${System.currentTimeMillis() - t0}ms")
                    }
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                PulsoDiagnostics.log("Search", "native tab=$targetTab err=${e.javaClass.simpleName}: ${e.message?.take(40)}")
            }
            return null to pairs
        }

        suspend fun queryWebView(targetTab: String, pairs: List<Pair<String, String>>): ExplorePageResult? {
            val path = if (targetTab == "video") "/aweme/v1/web/search/item/" else "/aweme/v1/web/general/search/single/"
            val relUrl = "$path?${DouyinWebSign.encodePairs(pairs)}"
            // Hard 3.5s cap so WebView bridge can never cause a 10s UI timeout loop
            val wvBody = kotlinx.coroutines.withTimeoutOrNull(3_500L) {
                runCatching { webBridge.signedFetch(relUrl, "GET", null, ck) }.getOrNull()
            }
            if (!wvBody.isNullOrBlank()) {
                val page = DouyinStreamParser.parseSearchVideosPage(java.io.StringReader(wvBody), qPref, cPref)
                PulsoDiagnostics.log("Search", "webview tab=$targetTab sort=$sortType off=$offset len=${wvBody.length} count=${page.items.size} dt=${System.currentTimeMillis() - t0}ms")
                if (page.items.isNotEmpty()) {
                    return ExplorePageResult(page.items, page.nextCursor, page.hasMore, null)
                }
            } else {
                PulsoDiagnostics.log("Search", "webview tab=$targetTab off=$offset fast_cap_3.5s dt=${System.currentTimeMillis() - t0}ms")
            }
            return null
        }

        try {
            val (primaryNative, primaryPairs) = queryNative(tab)
            if (primaryNative != null && primaryNative.items.size >= 16) {
                return@withContext primaryNative.copy(hasMore = true)
            }
            // Fast-path: if primary native was empty/sparse (especially tab=general), try altTab native BEFORE slow WebView!
            val altTab = if (tab == "video") "general" else "video"
            val (altNative, altPairs) = queryNative(altTab)
            val merged = LinkedHashMap<String, ShortVideoItem>()
            primaryNative?.items?.forEach { merged[it.awemeId] = it }
            altNative?.items?.forEach { merged.putIfAbsent(it.awemeId, it) }
            if (merged.isNotEmpty()) {
                val nextCur = maxOf(
                    primaryNative?.nextCursor ?: 0L,
                    altNative?.nextCursor ?: 0L,
                    (offset + merged.size).toLong()
                )
                return@withContext ExplorePageResult(
                    items = merged.values.toList(),
                    nextCursor = nextCur,
                    hasMore = (primaryNative?.hasMore == true) || (altNative?.hasMore == true) || merged.size >= 8,
                    errorHint = null
                )
            }
            // Both native endpoints empty: try at most ONE 3.5s WebView fallback on the video endpoint
            val wvRes = if (tab == "video") queryWebView("video", primaryPairs) else queryWebView("video", altPairs)
            if (wvRes != null && wvRes.items.isNotEmpty()) {
                return@withContext wvRes
            }
            ExplorePageResult(emptyList(), errorHint = "未找到相关视频或触发风控，请重试或登录后搜索")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PulsoDiagnostics.log("Search", "tab=$tab err ${e.javaClass.simpleName}: ${e.message?.take(40)}")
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
        val pairs = DouyinExploreCore.commonPairs(webid, msToken, verifyFp).apply {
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
        val req = DouyinExploreCore.buildOkHttpRequest(signed.fullUrl, ck, referer, DouyinExploreCore.TAG_EXPLORE, signed.extraHeaders)
        try {
            httpClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                if (resp.isSuccessful) {
                    val stream = resp.body?.charStream()
                    if (stream != null) {
                        val page = DouyinStreamParser.parseSearchUsersPage(stream)
                        PulsoDiagnostics.log("Search", "native tab=user count=${page.users.size} sc=${page.statusCode} dt=${dt}ms")
                        if (page.users.isNotEmpty()) {
                            return@withContext SearchUsersResult(page.users, page.nextCursor, page.hasMore, null)
                        }
                    }
                } else {
                    PulsoDiagnostics.log("Search", "native tab=user fail http=${resp.code} dt=${dt}ms")
                }
            }
            // Fast 3.5s capped WebView fallback
            val relUrl = "$path?${DouyinWebSign.encodePairs(pairs)}"
            val wvBody = kotlinx.coroutines.withTimeoutOrNull(3_500L) {
                runCatching { webBridge.signedFetch(relUrl, "GET", null, ck) }.getOrNull()
            }
            if (!wvBody.isNullOrBlank()) {
                val page = DouyinStreamParser.parseSearchUsersPage(java.io.StringReader(wvBody))
                PulsoDiagnostics.log("Search", "webview tab=user count=${page.users.size} dt=${System.currentTimeMillis() - t0}ms")
                if (page.users.isNotEmpty()) {
                    return@withContext SearchUsersResult(page.users, page.nextCursor, page.hasMore, null)
                }
            } else {
                PulsoDiagnostics.log("Search", "webview tab=user fast_cap_3.5s dt=${System.currentTimeMillis() - t0}ms")
            }
            // Smart fallback: extract unique authors from native video search results so User tab never dies!
            val videoFallback = searchVideos(httpClient, webBridge, sessionManager, keyword, offset, tab = "video")
            if (videoFallback.items.isNotEmpty()) {
                val seen = LinkedHashSet<String>()
                val extracted = ArrayList<SearchUserItem>()
                for (v in videoFallback.items) {
                    if (v.authorId.isNotBlank() && seen.add(v.authorId)) {
                        extracted.add(
                            SearchUserItem(
                                secUid = v.authorId,
                                nickname = v.authorName.ifBlank { "抖音作者" },
                                avatarUrl = v.authorAvatarUrl,
                                followerCount = 0L,
                                signature = v.desc.take(48)
                            )
                        )
                    }
                }
                if (extracted.isNotEmpty()) {
                    PulsoDiagnostics.log("Search", "tab=user fallback_from_video authors=${extracted.size} dt=${System.currentTimeMillis() - t0}ms")
                    return@withContext SearchUsersResult(extracted, offset + videoFallback.items.size, videoFallback.hasMore, null)
                }
            }
            SearchUsersResult(emptyList(), errorHint = "未找到匹配博主，请换个关键词重试")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PulsoDiagnostics.log("Search", "tab=user err ${e.javaClass.simpleName}")
            SearchUsersResult(emptyList(), errorHint = "搜索网络异常")
        }
    }
}
