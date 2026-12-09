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

enum class FeedChannel(val label: String, val key: String, val tagId: String = "") {
    RECOMMEND("推荐", "recommend", ""),
    FEATURED("精选", "featured", ""),
    FOLLOW("关注", "follow", ""),
    KNOWLEDGE("知识", "knowledge", "300203"),
    MOVIE("影视", "movie", "300201"),
    GAME("游戏", "game", "300205"),
    FOOD("美食", "food", "300204"),
    ANIME("二次元", "anime", "300206"),
    MUSIC("音乐", "music", "300209")
}

enum class CookieHealth(val label: String) {
    GUEST("访客态"), VALID("已登录"), EXPIRED("Cookie 已失效"), RISK_CONTROL("触发风控验证")
}


data class AccountCheckResult(
    val health: CookieHealth,
    val nickname: String = "",
    val maskedUid: String = "",
    val cookieKeys: List<String> = emptyList(),
    val detailMessage: String = ""
)

data class ShortVideoItem(
    val awemeId: String, val desc: String, val authorName: String, val authorId: String, val authorUid: String = "", val authorAvatarUrl: String = "",
    val videoUrl: String, val backupUrls: List<String> = emptyList(), val coverUrl: String = "",
    val durationMs: Long = 0L, val width: Int = 1080, val height: Int = 1920,
    val codecLabel: String = "H.264", val resolutionLabel: String = "1080P",
    val likeCount: Long = 0L, val commentCount: Long = 0L, val collectCount: Long = 0L, val shareCount: Long = 0L,
    val isLiked: Boolean = false, val isCollected: Boolean = false,
    val createTimeSec: Long = 0L, val followStatus: Int = 0,
    val mixId: String = "", val mixName: String = "", val mixCurrentEpisode: Int = 0, val mixTotalEpisodes: Int = 0, val h264FallbackUrl: String = "", val isTop: Boolean = false, val liveRoomId: String = "",
    val isImagePost: Boolean = false, val imageUrls: List<String> = emptyList(), val musicUrl: String = ""
)

data class FeedFetchDiagnostic(
    val channel: FeedChannel = FeedChannel.RECOMMEND, val refreshIndex: Int = 1,
    val lastRawCount: Int = 0, val lastUniqueCount: Int = 0,
    val lastDuplicateRatePercent: Int = 0, val backfillAttempts: Int = 0,
    val cookieHealth: CookieHealth = CookieHealth.GUEST, val statusMessage: String = "就绪"
)

sealed class FeedApiError(message: String) : Exception(message) {
    class RiskControl(message: String) : FeedApiError(message)
    class CookieRequired(message: String) : FeedApiError(message)
    class Network(message: String) : FeedApiError(message)
}

data class RawFeedPage(
    val items: List<ShortVideoItem>, val nextCursor: Long? = null,
    val hasMore: Boolean = true, val viaSigningBridge: Boolean = false
)

object DouyinEndpoints {
    const val HOST = "www.douyin.com"
    const val TTWID_HOST = "ttwid.bytedance.com"
    fun baseOrigin(): String = HttpUrl.Builder().scheme("https").host(HOST).build().toString()
    fun apiUrl(path: String): HttpUrl.Builder = HttpUrl.Builder().scheme("https").host(HOST).encodedPath(path)
    fun ttwidRegisterUrl(): HttpUrl = HttpUrl.Builder().scheme("https").host(TTWID_HOST).encodedPath("/ttwid/union/register/").build()
}


object HardwareCodecProbe {
    private val supportedMimes: Set<String> by lazy {
        val set = mutableSetOf<String>()
        runCatching {
            val list = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
            for (info in list.codecInfos) {
                if (info.isEncoder) continue
                val isHw = if (android.os.Build.VERSION.SDK_INT >= 29) !info.isSoftwareOnly else !info.name.lowercase().startsWith("omx.google")
                if (isHw) info.supportedTypes.forEach { set.add(it.lowercase()) }
            }
        }
        set
    }
    fun supportsHevcHw(): Boolean = "video/hevc" in supportedMimes
    fun supportsAv1Hw(): Boolean = "video/av01" in supportedMimes
    fun supportsAvcHw(): Boolean = "video/avc" in supportedMimes || supportedMimes.isEmpty()
}

