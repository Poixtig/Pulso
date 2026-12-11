package com.poixtig.pulso.ui.feed

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.update.UpdateReleaseInfo
import kotlin.math.abs

object AmbientColorExtractor {
    private val tints = listOf(Color(0xFF141821), Color(0xFF19141B), Color(0xFF121A18), Color(0xFF1C1614), Color(0xFF13161E), Color(0xFF17181C))
    fun sideTintFor(key: String): Color = if (key.isBlank()) tints[0] else tints[abs(key.hashCode()) % tints.size]
}

enum class PlayContext(val key: String) { FEED("feed"), AUTHOR("author"), MIX("mix"), SEARCH("search"), JINGXUAN("jingxuan"), RECENT("recent") }

data class FeedScreenState(
    val items: List<ShortVideoItem> = emptyList(),
    val currentIndex: Int = 0,
    val isLoadingFeed: Boolean = false,
    val feedError: String? = null,
    val hudVisible: Boolean = false,
    val isUserPaused: Boolean = false,
    val seekBarActive: Boolean = false,
    val seekForward: Boolean = true,
    val seekSpeedLevel: Int = 1,
    val seekStepSec: Float = 1.0f,
    val seekPreviewMs: Long = -1L,
    val seekCapsuleVisible: Boolean = false,
    val drawerOpen: Boolean = false,
    val showExitDialog: Boolean = false,
    val showQrLogin: Boolean = false,
    val showLogsQr: Boolean = false,
    val availableUpdate: UpdateReleaseInfo? = null,
    val isDownloadingUpdate: Boolean = false,
    val updateProgress: Int = 0,
    val isCheckingAuth: Boolean = false,
    val isTempDoubleSpeed: Boolean = false,
    val commentDrawerOpen: Boolean = false,
    val commentTotalCount: Long = 0L,
    val commentItems: List<com.poixtig.pulso.data.api.CommentItem> = emptyList(),
    val isLoadingComments: Boolean = false,
    val isLoadingMoreComments: Boolean = false,
    val commentHasMore: Boolean = false,
    val commentError: String? = null,
    val commentReplyThreads: Map<String, com.poixtig.pulso.ui.drawer.ReplyThreadState> = emptyMap(),
    val searchScreenOpen: Boolean = false,
    val jingxuanOpen: Boolean = false,
    val dlnaCastActive: Boolean = false,
    val dlnaCastTitle: String = "",
    val dlnaCastUrl: String = "",
    val dlnaStatusText: String = "",
    val isCheckingUpdate: Boolean = false,
    val infoDialogTitle: String? = null,
    val infoDialogBody: String? = null,
    val exploreTitle: String? = null,
    val exploreAuthorProfile: com.poixtig.pulso.data.api.AuthorProfileInfo? = null,
    val exploreIsMix: Boolean = false,
    val exploreIsRecent: Boolean = false,
    val exploreItems: List<ShortVideoItem> = emptyList(),
    val isLoadingExplore: Boolean = false,
    val isLoadingMoreExplore: Boolean = false,
    val isAutoLoadingExplore: Boolean = false,
    val exploreAutoLoadCapped: Boolean = false,
    val exploreHasMore: Boolean = false,
    val exploreError: String? = null,
    val activeSubFeedTitle: String? = null,
    val playContext: PlayContext = PlayContext.FEED,
    val toastMessage: String? = null,
    val centerActionSymbol: String? = null,
    val pairingUrl: String? = null,
    val logsUrl: String? = null,
    val watchedRecordCount: Int = 0,
    val sleepRemainingMinutes: Int = 0,
    val autoplayCancelledForCurrent: Boolean = false,
    val cacheSizeText: String = "计算中...",
    val isClearingCache: Boolean = false
) {
    val currentItem: ShortVideoItem? get() = items.getOrNull(currentIndex)
}


internal fun formatCount(n: Long) = if (n >= 10_000L) String.format("%.1fw", n / 10_000f) else n.toString()
internal fun formatMs(ms: Long): String { val s = (ms / 1000L).coerceAtLeast(0L); return String.format("%02d:%02d", s / 60, s % 60) }

internal fun formatPublishTime(epochSec: Long): String {
    if (epochSec <= 0L) return ""
    val diffSec = (System.currentTimeMillis() / 1000L) - epochSec
    return when {
        diffSec < 60L -> "刚刚"
        diffSec < 3600L -> "${diffSec / 60L}分钟前"
        diffSec < 86400L -> "${diffSec / 3600L}小时前"
        diffSec < 86400L * 7L -> "${diffSec / 86400L}天前"
        else -> java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(epochSec * 1000L))
    }
}

