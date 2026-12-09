package com.poixtig.pulso.data.api

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.poixtig.pulso.data.prefs.PulsoPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class DouyinFeedApi(
    private val httpClient: OkHttpClient,
    private val sessionManager: DouyinSessionManager,
    private val webBridge: DouyinWebBridge? = null
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun fetchFeedPage(
        channel: FeedChannel, refreshIndex: Int, cursor: Long = 0L, count: Int = 12,
        qualityPref: com.poixtig.pulso.data.prefs.VideoQualityPref = com.poixtig.pulso.data.prefs.VideoQualityPref.AUTO, codecPref: com.poixtig.pulso.data.prefs.VideoCodecPref = com.poixtig.pulso.data.prefs.VideoCodecPref.AUTO
    ): RawFeedPage = withContext(Dispatchers.IO) {
        val cookieHeader = sessionManager.buildEffectiveCookieHeader()
        // CRITICAL FIX: use REAL session msToken (not random fake token every pull!) so Douyin tracks seen videos!
        val msToken = sessionManager.resolveMsToken(cookieHeader)
        val webid = sessionManager.getOrCreateWebId()
        val safeIdx = refreshIndex.coerceIn(1, 50)

        val (urlObj, method, bodyJson) = when (channel) {
            FeedChannel.RECOMMEND -> Triple(
                DouyinEndpoints.apiUrl("/aweme/v1/web/tab/feed/")
                    .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
                    .addQueryParameter("channel", "channel_pc_web").addQueryParameter("live_insert_room", "0")
                    .addQueryParameter("refresh_index", safeIdx.toString())
                    .addQueryParameter("globalwid", webid)
                    .addQueryParameter("fresh_type", "0")
                    .addQueryParameter("pull_type", if (safeIdx <= 1) "0" else "2")
                    .addQueryParameter("count", count.coerceAtLeast(20).toString())
                    .addQueryParameter("pc_client_type", "1").addQueryParameter("version_code", "190500").addQueryParameter("publish_video_strategy_type", "2")
                    .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build(),
                "GET", null
            )
            FeedChannel.FEATURED -> Triple(
                DouyinEndpoints.apiUrl("/aweme/v2/web/module/feed/")
                    .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
                    .addQueryParameter("channel", "channel_pc_web").addQueryParameter("module_id", "3003101")
                    .addQueryParameter("count", "20").addQueryParameter("refresh_index", safeIdx.toString())
                    .addQueryParameter("refer_type", "10").addQueryParameter("pc_client_type", "1").addQueryParameter("publish_video_strategy_type", "2")
                    .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build(),
                "POST", "{}"
            )
            FeedChannel.FOLLOW -> {
                if (!cookieHeader.contains("sessionid")) throw FeedApiError.CookieRequired("关注流需要有效登录态，请扫码推送 Cookie")
                Triple(
                    DouyinEndpoints.apiUrl("/aweme/v1/web/follow/feed/")
                        .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
                        .addQueryParameter("channel", "channel_pc_web").addQueryParameter("cursor", cursor.toString())
                        .addQueryParameter("level", "1").addQueryParameter("count", "20")
                        .addQueryParameter("pull_type", if (cursor == 0L) "0" else "2")
                        .addQueryParameter("pc_client_type", "1").addQueryParameter("publish_video_strategy_type", "2").addQueryParameter("webid", webid)
                        .addQueryParameter("msToken", msToken).build(),
                    "GET", null
                )
            }
            else -> Triple(
                DouyinEndpoints.apiUrl("/aweme/v1/web/channel/feed/")
                    .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
                    .addQueryParameter("channel", "channel_pc_web")
                    .addQueryParameter("tag_id", channel.tagId)
                    .addQueryParameter("count", "16")
                    .addQueryParameter("refresh_index", safeIdx.toString())
                    .addQueryParameter("pull_type", if (safeIdx <= 1) "0" else "2")
                    .addQueryParameter("pc_client_type", "1").addQueryParameter("version_code", "190500").addQueryParameter("publish_video_strategy_type", "2")
                    .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build(),
                "GET", null
            )
        }

        var usedBridge = false
        var bodyText = ""
        val rel = buildString {
            append(urlObj.encodedPath)
            urlObj.encodedQuery?.let { append('?').append(it) }
        }
        fun executeOkHttp(targetUrl: okhttp3.HttpUrl): String {
            val req = Request.Builder().url(targetUrl)
                .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                .header("Referer", DouyinEndpoints.baseOrigin() + "/")
                .header("Accept", "application/json, text/plain, */*")
                .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
                .apply {
                    if (method == "POST") post((bodyJson ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaType()))
                    else get()
                }.build()
            return runCatching {
                httpClient.newCall(req).execute().use { r ->
                    if (r.isSuccessful) r.body?.string().orEmpty() else ""
                }
            }.onFailure { err ->
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Api", "OkHttp err=${err.message}")
            }.getOrDefault("")
        }

        val rawQ = urlObj.encodedQuery.orEmpty()
        val nativeAb = runCatching { DouyinABogusSigner.signQuery(rawQ, bodyJson.orEmpty(), DouyinSessionManager.DESKTOP_USER_AGENT) }.getOrNull().orEmpty()
        val signedUrl = if (nativeAb.isNotBlank()) urlObj.newBuilder().addQueryParameter("a_bogus", nativeAb).build() else urlObj
        val t0 = System.currentTimeMillis()
        bodyText = executeOkHttp(signedUrl)
        if (bodyText.isNotBlank() && !bodyText.contains("verify_check", true)) {
            com.poixtig.pulso.diag.PulsoDiagnostics.log("FeedApi", "Native OK ch=${channel.name} ${System.currentTimeMillis() - t0}ms len=${bodyText.length}")
        } else {
            if (webBridge != null) {
                val bridgeAb = webBridge.extractABogusSignature(rel, cookieHeader)
                if (!bridgeAb.isNullOrBlank()) {
                    val bUrl = urlObj.newBuilder().addQueryParameter("a_bogus", bridgeAb).build()
                    usedBridge = true
                    bodyText = executeOkHttp(bUrl)
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("FeedApi", "BridgeSig OK ch=${channel.name} ${System.currentTimeMillis() - t0}ms len=${bodyText.length}")
                }
            }
            if ((bodyText.isBlank() || bodyText.contains("verify_check", true)) && channel == FeedChannel.FOLLOW && webBridge != null) {
                val bridgeBody = webBridge.signedFetch(rel, method, bodyJson, cookieHeader)
                if (!bridgeBody.isNullOrBlank()) { bodyText = bridgeBody; usedBridge = true }
            }
        }
        if (bodyText.isBlank() && channel == FeedChannel.FOLLOW) {
            throw FeedApiError.RiskControl("关注接口签名请求未返回数据（请先在账号页校验登录态是否显示真实昵称，或按确认键重试）")
        }

        if (bodyText.isBlank()) throw FeedApiError.RiskControl("接口返回空体（可能触发风控或需扫码更新 Cookie）")
        if (bodyText.contains("verify_check", true)) throw FeedApiError.RiskControl("触发抖音风控校验（verify_check），请在网页端完成滑块验证后刷新 Cookie")
        val root = runCatching { json.parseToJsonElement(bodyText).jsonObject }.getOrElse { throw FeedApiError.Network("接口 JSON 解析失败") }
        if ((root["status_code"]?.jsonPrimitive?.intOrNull ?: 0) == 8) throw FeedApiError.CookieRequired("登录态已过期，请扫码重新推送 Cookie")

        val arr: JsonArray = when (channel) {
            FeedChannel.FOLLOW -> (root["data"] as? JsonArray) ?: (root["aweme_list"] as? JsonArray) ?: JsonArray(emptyList())
            else -> root["aweme_list"]?.jsonArray ?: JsonArray(emptyList())
        }
        val items = arr.mapNotNull { elem ->
            val o = elem as? JsonObject ?: return@mapNotNull null
            val aweme = if (channel == FeedChannel.FOLLOW && o.containsKey("aweme")) (o["aweme"] as? JsonObject) ?: o else o
            parseAweme(aweme, qualityPref, codecPref)
        }
        val finalItems = if (channel == FeedChannel.FOLLOW) {
            val onlyFollowed = items.filter { it.followStatus >= 1 }
            val ckKeyList = cookieHeader.split(";").mapNotNull { it.trim().substringBefore("=", "").takeIf { k -> k.isNotBlank() } }; val missingCore = listOf("sessionid", "ttwid", "UIFID_TEMP").filter { k -> ckKeyList.none { it.equals(k, true) } }; com.poixtig.pulso.diag.PulsoDiagnostics.log("Follow", "ckCount=${ckKeyList.size} missingCore=$missingCore raw=${items.size} followed=${onlyFollowed.size} dropped=${items.size - onlyFollowed.size}")
            if (items.isNotEmpty() && onlyFollowed.isEmpty()) {
                throw FeedApiError.CookieRequired("关注接口仅返回推荐内容（未识别到有效登录态），请重新扫码登录")
            }
            onlyFollowed
        } else items
        val nc = root["cursor"]?.jsonPrimitive?.longOrNull ?: root["min_time"]?.jsonPrimitive?.longOrNull ?: root["max_time"]?.jsonPrimitive?.longOrNull
        val hm = (root["has_more"]?.jsonPrimitive?.intOrNull ?: 1) != 0
        RawFeedPage(finalItems, nc, hm, usedBridge)
    }

    @Volatile private var cachedCsrfToken: String = ""

    private fun fetchCsrfToken(cookieHeader: String, forceRefresh: Boolean = false): String {
        if (!forceRefresh && cachedCsrfToken.isNotBlank()) return cachedCsrfToken
        val headReq = Request.Builder()
            .url(DouyinEndpoints.apiUrl("/aweme/v1/web/history/write/").build())
            .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
            .header("Referer", DouyinEndpoints.baseOrigin() + "/")
            .header("Origin", DouyinEndpoints.baseOrigin())
            .header("Cookie", cookieHeader)
            .header("x-secsdk-csrf-request", "1")
            .header("x-secsdk-csrf-version", "1.2.22")
            .head()
            .build()
        val token = runCatching {
            httpClient.newCall(headReq).execute().use { resp ->
                val raw = resp.header("x-ware-csrf-token").orEmpty().trim()
                if (raw.contains(",")) raw.split(",").getOrNull(1).orEmpty().trim() else raw
            }
        }.getOrDefault("")
        if (token.isNotBlank()) cachedCsrfToken = token
        return token
    }

    suspend fun reportWatchHistory(
        awemeId: String,
        authorUid: String,
        preItemId: String,
        preItemSeen: Boolean
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext Result.success(false)
        val cookieHeader = sessionManager.buildEffectiveCookieHeader()
        if (!cookieHeader.contains("sessionid=") && !cookieHeader.contains("sessionid_ss=")) {
            return@withContext Result.success(false)
        }
        val msToken = sessionManager.resolveMsToken(cookieHeader)
        val webid = sessionManager.getOrCreateWebId()
        val urlObj = DouyinEndpoints.apiUrl("/aweme/v1/web/history/write/")
            .addQueryParameter("device_platform", "webapp")
            .addQueryParameter("aid", "6383")
            .addQueryParameter("channel", "channel_pc_web")
            .addQueryParameter("pc_client_type", "1")
            .addQueryParameter("version_code", "190500")
            .addQueryParameter("version_name", "19.5.0")
            .addQueryParameter("cookie_enabled", "true")
            .addQueryParameter("platform", "PC")
            .addQueryParameter("webid", webid)
            .addQueryParameter("msToken", msToken)
            .build()
        val encId = java.net.URLEncoder.encode(awemeId, "UTF-8")
        val formParts = buildList {
            add("aweme_id=$encId")
            add("item_id=$encId")
            if (authorUid.isNotBlank() && authorUid.all { it.isDigit() }) {
                add("author_id=$authorUid")
            }
            if (preItemId.isNotBlank()) {
                add("pre_item_id=${java.net.URLEncoder.encode(preItemId, "UTF-8")}")
                add("pre_item_seen=${if (preItemSeen) "1" else "0"}")
            }
        }
        val formBody = formParts.joinToString("&")
        val rawQ = urlObj.encodedQuery.orEmpty()
        val ab = runCatching { DouyinABogusSigner.signQuery(rawQ, formBody, DouyinSessionManager.DESKTOP_USER_AGENT) }.getOrNull().orEmpty()
        val finalUrl = if (ab.isNotBlank()) urlObj.newBuilder().addQueryParameter("a_bogus", ab).build() else urlObj
        var code = -1
        var statusCode = -1
        for (attempt in 0..1) {
            val csrf = fetchCsrfToken(cookieHeader, forceRefresh = attempt > 0)
            val req = Request.Builder().url(finalUrl)
                .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                .header("Referer", DouyinEndpoints.baseOrigin() + "/?recommend=1")
                .header("Origin", DouyinEndpoints.baseOrigin())
                .header("Accept", "application/json, text/plain, */*")
                .header("Sec-Fetch-Dest", "empty")
                .header("Sec-Fetch-Mode", "cors")
                .header("Sec-Fetch-Site", "same-origin")
                .apply { if (csrf.isNotBlank()) header("X-Secsdk-Csrf-Token", csrf) }
                .header("Cookie", cookieHeader)
                .post(formBody.toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType()))
                .build()
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    code = resp.code
                    val txt = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && txt.isNotBlank()) {
                        statusCode = runCatching { json.parseToJsonElement(txt).jsonObject["status_code"]?.jsonPrimitive?.intOrNull ?: -1 }.getOrDefault(-1)
                    }
                }
            }
            if (statusCode == 0 || code != 403) break
            cachedCsrfToken = ""
        }
        if (statusCode != 0 && webBridge != null && webBridge.isReady()) {
            val rel = "${urlObj.encodedPath}?${urlObj.encodedQuery.orEmpty()}"
            val br = webBridge.executePostForm(rel, formBody, cookieHeader).orEmpty()
            val parts = br.split("|", limit = 2)
            val bCode = parts.getOrNull(0)?.toIntOrNull() ?: 0
            val bTxt = parts.getOrNull(1).orEmpty()
            if (bCode in 200..299 && bTxt.contains("\"status_code\":0")) {
                code = bCode
                statusCode = 0
            }
        }
        com.poixtig.pulso.diag.PulsoDiagnostics.log("HistorySync", "aweme=${awemeId.takeLast(6)} http=$code sc=$statusCode")
        if (statusCode == 0) Result.success(true) else Result.failure(IllegalStateException("http=$code sc=$statusCode"))
    }

    internal fun parseAweme(
        obj: JsonObject,
        qualityPref: com.poixtig.pulso.data.prefs.VideoQualityPref,
        codecPref: com.poixtig.pulso.data.prefs.VideoCodecPref
    ): ShortVideoItem? {
        val id = obj["aweme_id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val awemeType = obj["aweme_type"]?.jsonPrimitive?.intOrNull ?: 0
        val rawImages = obj["images"] as? JsonArray
        val imagePostUrls = buildList {
            rawImages?.forEach { elem ->
                val imgObj = elem as? JsonObject ?: return@forEach
                val urls = (imgObj["url_list"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf { u -> u.startsWith("http") } }.orEmpty()
                val best = urls.firstOrNull { !it.contains(".heic", true) && !it.contains(".avif", true) }
                    ?: urls.firstOrNull { !it.contains(".heic", true) }
                    ?: urls.firstOrNull()
                if (!best.isNullOrBlank()) add(best)
            }
        }
        val a = obj["author"] as? JsonObject
        val st = obj["statistics"] as? JsonObject
        val avatarUrl = ((a?.get("avatar_thumb") as? JsonObject)?.get("url_list") as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?: ((a?.get("avatar_medium") as? JsonObject)?.get("url_list") as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?: ((a?.get("avatar_larger") as? JsonObject)?.get("url_list") as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?: ""
        val vObj = obj["video"] as? JsonObject
        if (imagePostUrls.isNotEmpty() && (awemeType in setOf(68, 2, 150) || vObj == null)) {
            val musicUrl = ((obj["music"] as? JsonObject)?.get("play_url") as? JsonObject)
                ?.get("url_list")?.let { it as? JsonArray }?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
            val firstImgObj = rawImages?.firstOrNull() as? JsonObject
            val imgW = firstImgObj?.get("width")?.jsonPrimitive?.intOrNull ?: 1080
            val imgH = firstImgObj?.get("height")?.jsonPrimitive?.intOrNull ?: 1440
            val coverImg = (vObj?.get("cover") as? JsonObject)?.get("url_list")?.let { it as? JsonArray }?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { imagePostUrls.first() }
            return ShortVideoItem(
                awemeId = id, desc = obj["desc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                authorName = a?.get("nickname")?.jsonPrimitive?.contentOrNull ?: "抖音创作者",
                authorId = a?.get("sec_uid")?.jsonPrimitive?.contentOrNull.orEmpty(),
                authorUid = a?.get("uid")?.jsonPrimitive?.contentOrNull.orEmpty(),
                authorAvatarUrl = avatarUrl,
                liveRoomId = a?.get("room_id_str")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "0" } ?: a?.get("room_id")?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }?.toString().orEmpty(),
                videoUrl = musicUrl, backupUrls = emptyList(), coverUrl = coverImg,
                durationMs = (vObj?.get("duration")?.jsonPrimitive?.longOrNull ?: 0L).coerceAtLeast(imagePostUrls.size * 4000L),
                width = imgW, height = imgH,
                codecLabel = if (musicUrl.isNotBlank()) "BGM" else "纯图",
                resolutionLabel = "图文 ${imagePostUrls.size}P",
                likeCount = st?.get("digg_count")?.jsonPrimitive?.longOrNull ?: 0L,
                commentCount = st?.get("comment_count")?.jsonPrimitive?.longOrNull ?: 0L,
                collectCount = st?.get("collect_count")?.jsonPrimitive?.longOrNull ?: 0L,
                shareCount = st?.get("share_count")?.jsonPrimitive?.longOrNull ?: 0L,
                createTimeSec = obj["create_time"]?.jsonPrimitive?.longOrNull ?: 0L,
                followStatus = a?.get("follow_status")?.jsonPrimitive?.intOrNull ?: 0,
                mixId = (obj["mix_info"] as? JsonObject)?.get("mix_id")?.jsonPrimitive?.contentOrNull.orEmpty(),
                mixName = (obj["mix_info"] as? JsonObject)?.get("mix_name")?.jsonPrimitive?.contentOrNull.orEmpty(),
                mixCurrentEpisode = ((obj["mix_info"] as? JsonObject)?.get("statis") as? JsonObject)?.get("current_episode")?.jsonPrimitive?.intOrNull ?: 0,
                mixTotalEpisodes = ((obj["mix_info"] as? JsonObject)?.get("statis") as? JsonObject)?.get("updated_to_episode")?.jsonPrimitive?.intOrNull ?: 0,
                h264FallbackUrl = "", isTop = (obj["is_top"]?.jsonPrimitive?.intOrNull ?: 0) == 1,
                isImagePost = true, imageUrls = imagePostUrls, musicUrl = musicUrl
            )
        }
        val v = vObj ?: return null
        val sel = selectStream(v, qualityPref, codecPref) ?: return null
        val cover = (v["cover"] as? JsonObject)?.get("url_list")?.let { it as? JsonArray }?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
        val h264Urls = ((v["play_addr_h264"] as? JsonObject)?.get("url_list") as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf { u -> u.startsWith("http") } }
            .orEmpty()
        val videoUri = (v["play_addr"] as? JsonObject)?.get("uri")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: (v["play_addr_h264"] as? JsonObject)?.get("uri")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val playRedirectUrl = videoUri?.let {
            DouyinEndpoints.apiUrl("/aweme/v1/play/")
                .addQueryParameter("video_id", it)
                .addQueryParameter("ratio", "1080p")
                .addQueryParameter("line", "0")
                .build().toString()
        }.orEmpty()
        val nonPrimeUrls = (sel.urls + h264Urls).filter { !it.contains("v3-web-prime") }.distinct()
        val primaryUrl = playRedirectUrl.ifBlank { nonPrimeUrls.firstOrNull() ?: sel.urls.first() }
        val h264Fallback = h264Urls.firstOrNull { !it.contains("v3-web-prime") && it != primaryUrl } ?: h264Urls.firstOrNull { it != primaryUrl }.orEmpty()
        val allBackups = (nonPrimeUrls + sel.urls + h264Urls).distinct().filter { it != primaryUrl }
        return ShortVideoItem(
            awemeId = id, desc = obj["desc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            authorName = a?.get("nickname")?.jsonPrimitive?.contentOrNull ?: "抖音创作者",
            authorId = a?.get("sec_uid")?.jsonPrimitive?.contentOrNull.orEmpty(),
            authorUid = a?.get("uid")?.jsonPrimitive?.contentOrNull.orEmpty(),
            authorAvatarUrl = avatarUrl,
            liveRoomId = a?.get("room_id_str")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "0" } ?: a?.get("room_id")?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }?.toString().orEmpty(),
            videoUrl = primaryUrl, backupUrls = allBackups, coverUrl = cover,
            durationMs = v["duration"]?.jsonPrimitive?.longOrNull ?: 0L,
            width = sel.w, height = sel.h, codecLabel = sel.codecLabel,
            resolutionLabel = when {
                minOf(sel.w, sel.h) >= 2160 || maxOf(sel.w, sel.h) >= 3840 -> "4K"
                minOf(sel.w, sel.h) >= 1440 -> "2K"
                minOf(sel.w, sel.h) >= 1080 -> "1080P"
                minOf(sel.w, sel.h) >= 720 -> "720P"
                else -> "540P"
            },
            likeCount = st?.get("digg_count")?.jsonPrimitive?.longOrNull ?: 0L,
            commentCount = st?.get("comment_count")?.jsonPrimitive?.longOrNull ?: 0L,
            collectCount = st?.get("collect_count")?.jsonPrimitive?.longOrNull ?: 0L,
            shareCount = st?.get("share_count")?.jsonPrimitive?.longOrNull ?: 0L,
                      createTimeSec = obj["create_time"]?.jsonPrimitive?.longOrNull ?: 0L,
                      followStatus = a?.get("follow_status")?.jsonPrimitive?.intOrNull ?: 0,
            mixId = (obj["mix_info"] as? JsonObject)?.get("mix_id")?.jsonPrimitive?.contentOrNull.orEmpty(),
            mixName = (obj["mix_info"] as? JsonObject)?.get("mix_name")?.jsonPrimitive?.contentOrNull.orEmpty(),
            mixCurrentEpisode = ((obj["mix_info"] as? JsonObject)?.get("statis") as? JsonObject)?.get("current_episode")?.jsonPrimitive?.intOrNull ?: 0,
            mixTotalEpisodes = ((obj["mix_info"] as? JsonObject)?.get("statis") as? JsonObject)?.get("updated_to_episode")?.jsonPrimitive?.intOrNull ?: 0,
            h264FallbackUrl = h264Fallback
        )
    }

    private data class Cand(val urls: List<String>, val w: Int, val h: Int, val codec: com.poixtig.pulso.data.prefs.VideoCodecPref, val codecLabel: String, val br: Long)

    private fun selectStream(
        v: JsonObject,
        qualityPref: com.poixtig.pulso.data.prefs.VideoQualityPref,
        codecPref: com.poixtig.pulso.data.prefs.VideoCodecPref
    ): Cand? {
        val list = mutableListOf<Cand>()
        val bitRates = v["bit_rate"] as? JsonArray
        if (bitRates != null) {
            for (e in bitRates) {
                val bo = e as? JsonObject ?: continue
                val pa = bo["play_addr"] as? JsonObject ?: continue
                val urls = (pa["url_list"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.filter { it.startsWith("http") }.orEmpty()
                if (urls.isEmpty()) continue
                val w = pa["width"]?.jsonPrimitive?.intOrNull ?: v["width"]?.jsonPrimitive?.intOrNull ?: 1080
                val h = pa["height"]?.jsonPrimitive?.intOrNull ?: v["height"]?.jsonPrimitive?.intOrNull ?: 1920
                val gear = bo["gear_name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
                val isHdrOr10Bit = (bo["HDR_type"]?.jsonPrimitive?.intOrNull ?: 0) > 0 || (bo["hdr_type"]?.jsonPrimitive?.intOrNull ?: 0) > 0 || gear.contains("hdr") || gear.contains("10bit")
                if (isHdrOr10Bit) continue
                val isHevc = (bo["is_h265"]?.jsonPrimitive?.intOrNull ?: 0) == 1 || gear.contains("bytevc1") || gear.contains("hevc")
                val isAv1 = gear.contains("av1") || (bo["is_bytevc2"]?.jsonPrimitive?.intOrNull ?: 0) == 1
                val (cPref, cLabel) = when {
                    isAv1 -> com.poixtig.pulso.data.prefs.VideoCodecPref.AV1 to "AV1"
                    isHevc -> com.poixtig.pulso.data.prefs.VideoCodecPref.H265 to "H.265"
                    else -> com.poixtig.pulso.data.prefs.VideoCodecPref.H264 to "H.264"
                }
                list.add(Cand(urls, w, h, cPref, cLabel, bo["bit_rate"]?.jsonPrimitive?.longOrNull ?: 0L))
            }
        }
        if (list.isEmpty()) {
            val pa = v["play_addr"] as? JsonObject ?: return null
            val urls = (pa["url_list"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.filter { it.startsWith("http") }.orEmpty()
            if (urls.isEmpty()) return null
            return Cand(urls, pa["width"]?.jsonPrimitive?.intOrNull ?: v["width"]?.jsonPrimitive?.intOrNull ?: 1080,
                pa["height"]?.jsonPrimitive?.intOrNull ?: v["height"]?.jsonPrimitive?.intOrNull ?: 1920,
                com.poixtig.pulso.data.prefs.VideoCodecPref.H264, "H.264", 0L)
        }

        // 1. Hardware-capable codec pool
        val hwSafe = list.filter { c ->
            when (c.codec) {
                com.poixtig.pulso.data.prefs.VideoCodecPref.AV1 -> HardwareCodecProbe.supportsAv1Hw()
                com.poixtig.pulso.data.prefs.VideoCodecPref.H265 -> HardwareCodecProbe.supportsHevcHw()
                else -> HardwareCodecProbe.supportsAvcHw()
            }
        }.ifEmpty { list }

        // 2. Apply user codec preference with graceful fallback
        val byCodec = when (codecPref) {
            com.poixtig.pulso.data.prefs.VideoCodecPref.AUTO -> hwSafe
            else -> hwSafe.filter { it.codec == codecPref }.ifEmpty { hwSafe }
        }

        // 3. Apply user quality preference (4K fully unlocked!)
        val byQuality = when (qualityPref) {
            com.poixtig.pulso.data.prefs.VideoQualityPref.ORIGINAL_4K,
            com.poixtig.pulso.data.prefs.VideoQualityPref.AUTO -> byCodec
            com.poixtig.pulso.data.prefs.VideoQualityPref.P1080 -> byCodec.filter { minOf(it.w, it.h) <= 1080 }.ifEmpty { byCodec }
            com.poixtig.pulso.data.prefs.VideoQualityPref.P720 -> byCodec.filter { minOf(it.w, it.h) <= 720 }.ifEmpty { byCodec }
        }

        return byQuality.maxWithOrNull(compareBy<Cand> { minOf(it.w, it.h) }.thenBy { it.br })
    }
}
