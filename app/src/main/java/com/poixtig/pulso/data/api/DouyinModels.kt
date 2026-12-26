package com.poixtig.pulso.data.api

import androidx.compose.runtime.Immutable
import okhttp3.HttpUrl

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


@Immutable
data class AccountCheckResult(
    val health: CookieHealth,
    val nickname: String = "",
    val maskedUid: String = "",
    val cookieKeys: List<String> = emptyList(),
    val detailMessage: String = ""
)

@Immutable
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

@Immutable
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
    private val hevc10BitHwSupported: Boolean by lazy {
        runCatching {
            val list = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
            for (info in list.codecInfos) {
                if (info.isEncoder) continue
                val isHw = if (android.os.Build.VERSION.SDK_INT >= 29) !info.isSoftwareOnly else !info.name.lowercase().startsWith("omx.google")
                if (!isHw) continue
                if (info.supportedTypes.any { it.equals("video/hevc", ignoreCase = true) }) {
                    val caps = runCatching { info.getCapabilitiesForType("video/hevc") }.getOrNull() ?: continue
                    val ok = caps.profileLevels.any { pl ->
                        pl.profile == android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
                            pl.profile == android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                            (android.os.Build.VERSION.SDK_INT >= 29 &&
                                pl.profile == android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus)
                    }
                    if (ok) return@runCatching true
                }
            }
            false
        }.getOrDefault(false)
    }
    fun supportsHevcHw(): Boolean = "video/hevc" in supportedMimes
    fun supportsHevc10BitHw(): Boolean = hevc10BitHwSupported
    fun supportsAv1Hw(): Boolean = "video/av01" in supportedMimes
    fun supportsAvcHw(): Boolean = "video/avc" in supportedMimes || supportedMimes.isEmpty()
}

