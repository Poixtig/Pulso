package com.poixtig.pulso.ui.feed

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.brand.PulsoMiniLoader
import com.poixtig.pulso.brand.PulsoNetworkBufferLoader
import com.poixtig.pulso.brand.PulsoTimelineLoader
import com.poixtig.pulso.data.api.CookieHealth
import com.poixtig.pulso.data.api.FeedApiError
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.api.FeedFetchDiagnostic
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.dedup.ThreeLayerDedupEngine
import com.poixtig.pulso.data.pairing.LanCookieServer
import com.poixtig.pulso.data.prefs.PulsoPreferences
import com.poixtig.pulso.data.prefs.PulsoSettings
import com.poixtig.pulso.diag.PulsoDiagnostics
import com.poixtig.pulso.player.PlayerUiState
import com.poixtig.pulso.player.SinglePlayerHost
import com.poixtig.pulso.ui.drawer.DouyinQrLoginDialog
import com.poixtig.pulso.ui.drawer.UpdateDialog
import com.poixtig.pulso.update.PulsoUpdater
import com.poixtig.pulso.update.UpdateReleaseInfo
import com.poixtig.pulso.ui.drawer.PulsoSettingsDrawer
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.poixtig.pulso.ui.icons.CommentVectorIcon
import com.poixtig.pulso.ui.icons.StarVectorIcon
import com.poixtig.pulso.ui.icons.HeartVectorIcon
import com.poixtig.pulso.ui.icons.MenuVectorIcon
import com.poixtig.pulso.ui.icons.SearchVectorIcon
import com.poixtig.pulso.ui.icons.ShareVectorIcon
import com.poixtig.pulso.ui.icons.PauseVectorIcon
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.ui.icons.PlayVectorIcon
import com.poixtig.pulso.ui.icons.SeekDirectionVectorIcon
import com.poixtig.pulso.ui.theme.PulsoColors
import com.poixtig.pulso.ui.theme.pulsoLiquidGlassBackdrop
import com.poixtig.pulso.ui.theme.pulsoTvOsGlass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.math.abs

object AmbientColorExtractor {
    private val tints = listOf(Color(0xFF141821), Color(0xFF19141B), Color(0xFF121A18), Color(0xFF1C1614), Color(0xFF13161E), Color(0xFF17181C))
    fun sideTintFor(key: String): Color = if (key.isBlank()) tints[0] else tints[abs(key.hashCode()) % tints.size]
}

enum class PlayContext(val key: String) { FEED("feed"), AUTHOR("author"), MIX("mix"), SEARCH("search"), JINGXUAN("jingxuan") }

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

