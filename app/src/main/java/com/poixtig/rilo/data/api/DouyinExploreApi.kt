package com.poixtig.rilo.data.api

import com.poixtig.rilo.data.prefs.VideoCodecPref
import com.poixtig.rilo.data.prefs.VideoQualityPref
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder

data class AuthorProfileInfo(
    val secUid: String,
    val nickname: String,
    val signature: String = "",
    val followerCount: Long = 0L,
    val totalFavorited: Long = 0L,
    val awemeCount: Int = 0
)

data class ExplorePageResult(
    val items: List<ShortVideoItem>,
    val nextCursor: Long = 0L,
    val hasMore: Boolean = false,
    val errorHint: String? = null
)

object DouyinExploreApi {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun enc(s: String): String = runCatching { URLEncoder.encode(s, "UTF-8") }.getOrDefault(s)

    suspend fun fetchComments(
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        awemeId: String
    ): List<String> = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext emptyList()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val rel = "/aweme/v1/web/comment/list/?device_platform=webapp&aid=6383&aweme_id=${enc(awemeId)}&cursor=0&count=20&webid=${enc(webid)}"
        val body = webBridge.signedFetch(rel, "GET", null, ck).orEmpty()
        if (body.isBlank()) return@withContext emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@withContext emptyList()
        val arr = root["comments"] as? JsonArray ?: return@withContext emptyList()
        val list = arr.mapNotNull { el -> (el as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() && it.length <= 42 } }
        RiloDiagnostics.log("Explore", "Comments aweme=${awemeId.takeLast(6)} count=${list.size}")
        list
    }

    suspend fun fetchAuthorProfile(
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        secUid: String
    ): AuthorProfileInfo? = withContext(Dispatchers.IO) {
        if (secUid.isBlank()) return@withContext null
        val ck = sessionManager.buildEffectiveCookieHeader()
        val rel = "/aweme/v1/web/user/profile/other/?device_platform=webapp&aid=6383&sec_user_id=${enc(secUid)}&source=channel_pc_web"
        val body = webBridge.signedFetch(rel, "GET", null, ck).orEmpty()
        if (body.isBlank()) return@withContext null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@withContext null
        val u = root["user"] as? JsonObject ?: return@withContext null
        AuthorProfileInfo(
            secUid = secUid,
            nickname = u["nickname"]?.jsonPrimitive?.contentOrNull?.ifBlank { "抖音创作者" } ?: "抖音创作者",
            signature = u["signature"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            followerCount = u["follower_count"]?.jsonPrimitive?.longOrNull ?: u["mplatform_followers_count"]?.jsonPrimitive?.longOrNull ?: 0L,
            totalFavorited = u["total_favorited"]?.jsonPrimitive?.longOrNull ?: 0L,
            awemeCount = u["aweme_count"]?.jsonPrimitive?.intOrNull ?: 0
        )
    }

    suspend fun fetchAuthorVideos(
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        feedApi: DouyinFeedApi,
        secUid: String,
        maxCursor: Long = 0L,
        qPref: VideoQualityPref = VideoQualityPref.AUTO,
        cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ExplorePageResult = withContext(Dispatchers.IO) {
        if (secUid.isBlank()) return@withContext ExplorePageResult(emptyList(), errorHint = "当前视频缺少作者 ID")
        val ck = sessionManager.buildEffectiveCookieHeader()
        val rel = "/aweme/v1/web/aweme/post/?device_platform=webapp&aid=6383&sec_user_id=${enc(secUid)}&max_cursor=$maxCursor&count=18&publish_video_strategy_type=2"
        val body = webBridge.signedFetch(rel, "GET", null, ck).orEmpty()
        if (body.isBlank()) {
            RiloDiagnostics.log("Explore", "AuthorPost empty body (cursor=$maxCursor)")
            return@withContext ExplorePageResult(emptyList(), errorHint = "作者作品接口暂未返回数据（如未登录可尝试扫码登录后重试）")
        }
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return@withContext ExplorePageResult(emptyList(), errorHint = "作者作品数据解析失败")
        val sc = root["status_code"]?.jsonPrimitive?.intOrNull ?: -1
        val arr = root["aweme_list"] as? JsonArray
        val items = arr?.mapNotNull { el -> (el as? JsonObject)?.let { feedApi.parseAweme(it, qPref, cPref) } }.orEmpty()
        val nextCur = root["max_cursor"]?.jsonPrimitive?.longOrNull ?: 0L
        val hasMore = (root["has_more"]?.jsonPrimitive?.intOrNull == 1) || (root["has_more"]?.jsonPrimitive?.booleanOrNull == true)
        RiloDiagnostics.log("Explore", "AuthorPost sc=$sc items=${items.size} hasMore=$hasMore nextCur=$nextCur")
        val hint = if (items.isEmpty()) {
            if (maxCursor > 0L) "未登录状态下仅支持查看该作者第一页作品，登录后可浏览全部作品" else "该作者暂无公开视频作品或触发安全校验（code=$sc）"
        } else null
        ExplorePageResult(items = items, nextCursor = nextCur, hasMore = hasMore && items.isNotEmpty(), errorHint = hint)
    }

    suspend fun fetchMixVideos(
        webBridge: DouyinWebBridge,
        sessionManager: DouyinSessionManager,
        feedApi: DouyinFeedApi,
        mixId: String,
        cursor: Long = 0L,
        qPref: VideoQualityPref = VideoQualityPref.AUTO,
        cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ExplorePageResult = withContext(Dispatchers.IO) {
        if (mixId.isBlank()) return@withContext ExplorePageResult(emptyList(), errorHint = "当前视频不属于任何作品合集")
        val ck = sessionManager.buildEffectiveCookieHeader()
        val rel = "/aweme/v1/web/mix/aweme/?device_platform=webapp&aid=6383&mix_id=${enc(mixId)}&cursor=$cursor&count=20"
        val body = webBridge.signedFetch(rel, "GET", null, ck).orEmpty()
        if (body.isBlank()) {
            RiloDiagnostics.log("Explore", "MixAweme empty body (cursor=$cursor)")
            return@withContext ExplorePageResult(emptyList(), errorHint = "合集剧集接口暂未返回数据（请稍后重试或扫码登录）")
        }
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return@withContext ExplorePageResult(emptyList(), errorHint = "合集剧集数据解析失败")
        val sc = root["status_code"]?.jsonPrimitive?.intOrNull ?: -1
        val arr = root["aweme_list"] as? JsonArray
        val items = arr?.mapNotNull { el -> (el as? JsonObject)?.let { feedApi.parseAweme(it, qPref, cPref) } }.orEmpty()
        val nextCur = root["cursor"]?.jsonPrimitive?.longOrNull ?: (cursor + items.size)
        val hasMore = (root["has_more"]?.jsonPrimitive?.intOrNull == 1) || (root["has_more"]?.jsonPrimitive?.booleanOrNull == true)
        RiloDiagnostics.log("Explore", "MixAweme sc=$sc items=${items.size} hasMore=$hasMore nextCur=$nextCur")
        val hint = if (items.isEmpty()) "暂未获取到合集剧集列表（code=$sc）" else null
        ExplorePageResult(items = items, nextCursor = nextCur, hasMore = hasMore && items.isNotEmpty(), errorHint = hint)
    }
}
