package com.poixtig.rilo.data.api

import com.poixtig.rilo.data.prefs.VideoCodecPref
import com.poixtig.rilo.data.prefs.VideoQualityPref
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object DouyinExploreApi {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun fetchComments(httpClient: OkHttpClient, sessionManager: DouyinSessionManager, awemeId: String): List<String> = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext emptyList()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.generateMsToken()
        val url = DouyinEndpoints.apiUrl("/aweme/v1/web/comment/list/")
            .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
            .addQueryParameter("aweme_id", awemeId).addQueryParameter("cursor", "0").addQueryParameter("count", "20")
            .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build()
        val quick = httpClient.newBuilder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()
        val req = Request.Builder().url(url).get()
            .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
            .header("Referer", DouyinEndpoints.baseOrigin())
            .apply { if (ck.isNotBlank()) header("Cookie", ck) }.build()
        val body = runCatching { quick.newCall(req).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" } }.getOrDefault("")
        if (body.isBlank()) return@withContext emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@withContext emptyList()
        val arr = root["comments"] as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { el -> (el as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() && it.length <= 42 } }
    }

    suspend fun fetchAuthorVideos(
        httpClient: OkHttpClient, sessionManager: DouyinSessionManager, feedApi: DouyinFeedApi,
        secUid: String, qPref: VideoQualityPref, cPref: VideoCodecPref
    ): List<ShortVideoItem> = withContext(Dispatchers.IO) {
        if (secUid.isBlank()) return@withContext emptyList()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.generateMsToken()
        val url = DouyinEndpoints.apiUrl("/aweme/v1/web/aweme/post/")
            .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
            .addQueryParameter("sec_user_id", secUid).addQueryParameter("max_cursor", "0").addQueryParameter("count", "18")
            .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build()
        val req = Request.Builder().url(url).get()
            .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
            .header("Referer", DouyinEndpoints.baseOrigin())
            .apply { if (ck.isNotBlank()) header("Cookie", ck) }.build()
        val body = runCatching { httpClient.newCall(req).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" } }.getOrDefault("")
        if (body.isBlank()) return@withContext emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@withContext emptyList()
        val arr = root["aweme_list"] as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { el -> (el as? JsonObject)?.let { feedApi.parseAweme(it, qPref, cPref) } }
    }

    suspend fun fetchMixVideos(
        httpClient: OkHttpClient, sessionManager: DouyinSessionManager, feedApi: DouyinFeedApi,
        mixId: String, qPref: VideoQualityPref, cPref: VideoCodecPref
    ): List<ShortVideoItem> = withContext(Dispatchers.IO) {
        if (mixId.isBlank()) return@withContext emptyList()
        val ck = sessionManager.buildEffectiveCookieHeader()
        val webid = sessionManager.getOrCreateWebId()
        val msToken = sessionManager.generateMsToken()
        val url = DouyinEndpoints.apiUrl("/aweme/v1/web/mix/aweme/")
            .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
            .addQueryParameter("mix_id", mixId).addQueryParameter("cursor", "0").addQueryParameter("count", "20")
            .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build()
        val req = Request.Builder().url(url).get()
            .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
            .header("Referer", DouyinEndpoints.baseOrigin())
            .apply { if (ck.isNotBlank()) header("Cookie", ck) }.build()
        val body = runCatching { httpClient.newCall(req).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" } }.getOrDefault("")
        if (body.isBlank()) return@withContext emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@withContext emptyList()
        val arr = root["aweme_list"] as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { el -> (el as? JsonObject)?.let { feedApi.parseAweme(it, qPref, cPref) } }
    }
}
