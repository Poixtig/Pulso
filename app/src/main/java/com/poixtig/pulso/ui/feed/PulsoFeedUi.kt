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

@Composable
private fun PulsoClockCapsule(modifier: Modifier = Modifier) {
    var clockText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        while (true) {
            clockText = fmt.format(java.util.Date())
            delay(15_000L)
        }
    }
    if (clockText.isNotBlank()) {
        Box(
            modifier
                .background(Color(0x660E1013), RoundedCornerShape(999.dp))
                .border(0.75.dp, Color(0x26FFFFFF), RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = clockText,
                color = Color(0xCCFFFFFF),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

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

class FeedViewModel(
    private val dedupEngine: ThreeLayerDedupEngine,
    private val playerHost: SinglePlayerHost,
    private val preferences: PulsoPreferences,
    private val lanCookieServer: LanCookieServer,
    private val dlnaReceiver: com.poixtig.pulso.cast.PulsoDlnaCastReceiver,
    private val scope: CoroutineScope,
    private val onRequestExitApp: () -> Unit
) {
    private val _screenState = MutableStateFlow(FeedScreenState())
    val screenState: StateFlow<FeedScreenState> = _screenState.asStateFlow()
    val playerState: StateFlow<PlayerUiState> = playerHost.uiState
    val settings: StateFlow<PulsoSettings> = preferences.settings
    val diagnostic: StateFlow<FeedFetchDiagnostic> = dedupEngine.diagnostic

    private var hudJob: Job? = null
    private var seekJob: Job? = null
    private var toastJob: Job? = null
    private var symJob: Job? = null
    private var sleepJob: Job? = null
    private var lastBackMs = 0L
    private var pendingAdvanceAfterLoad = false
    private var autoHealTriggered = false
    private var lastSeekKeyMs = 0L
    private var seekEnteredBuffering = false

    init {
        playerHost.setCallbacks(
            onVideoEnded = { handleVideoEnded() },
            onHttpExpired = {
                // Never wipe/replace the active queue on single-item 403; single-item 403 recovery handles it in place!
                PulsoDiagnostics.log("Player", "Single-item 403 detected, keeping active queue intact")
            },
            onFirstFrame = { item ->
                autoHealTriggered = false
                scope.launch(Dispatchers.IO) { dedupEngine.markWatched(item.awemeId, preferences.settings.value.activeChannel) }
                val st = preferences.settings.value
                if (st.preloadEnabled) {
                    scope.launch {
                        delay(800L)
                        if (playerHost.bufferedAheadSec() >= 3.0f && playerHost.uiState.value.isPlaying) {
                            val curI = _screenState.value.currentIndex
                            val nextUrls = (1..2).mapNotNull { off ->
                                val cand = _screenState.value.items.getOrNull(curI + off)
                                if (cand != null && !cand.isImagePost) {
                                    com.poixtig.pulso.player.PulsoCdnHealthTracker.rankUrls(listOf(cand.videoUrl) + cand.backupUrls).firstOrNull()
                                } else null
                            }
                            if (nextUrls.isNotEmpty()) playerHost.prebufferManager.prebufferQueue(nextUrls)
                        }
                    }
                }
            }
        )
        scope.launch { playerHost.uiState.collect { ps -> if (_screenState.value.seekBarActive) { if (ps.isBuffering) { seekEnteredBuffering = true } else if (seekEnteredBuffering && ps.isPlaying && (System.currentTimeMillis() - lastSeekKeyMs) >= 350L) { seekEnteredBuffering = false; seekJob?.cancel(); seekJob = scope.launch { delay(300L); val c = playerHost.uiState.value; if (!c.isBuffering && (System.currentTimeMillis() - lastSeekKeyMs) >= 350L) { _screenState.value = _screenState.value.copy(seekBarActive = false, hudVisible = false) } } } } else { seekEnteredBuffering = false } } }
        scope.launch { dedupEngine.observeWatchedCount().collect { c -> _screenState.value = _screenState.value.copy(watchedRecordCount = c) } }
        scope.launch(Dispatchers.IO) { delay(4_000L); dedupEngine.purgeExpiredHistory(); dedupEngine.refreshCookieHealth() }
        scope.launch {
            val ch = preferences.settings.value.activeChannel
            val cached = dedupEngine.loadColdStartCache(ch)
            if (cached.isNotEmpty()) {
                _screenState.value = _screenState.value.copy(items = cached, currentIndex = 0)
                playAt(0, cached.first())
                delay(2_500L)
                loadMore(resetQueue = false)
            } else {
                loadMore(resetQueue = true)
            }
        }
    }

    fun loadMore(resetQueue: Boolean = false, advanceOnReady: Boolean = false) {
        if (advanceOnReady) pendingAdvanceAfterLoad = true
        if (_screenState.value.isLoadingFeed) return
        val ch = preferences.settings.value.activeChannel
        _screenState.value = _screenState.value.copy(isLoadingFeed = true, feedError = null)
        PulsoDiagnostics.log("Feed", "loadMore reset=$resetQueue advance=$advanceOnReady ch=${ch.key}")
        scope.launch {
            try {
                val batch = dedupEngine.fetchNextUniqueBatch(ch)
                val prevItems = if (resetQueue) emptyList() else _screenState.value.items
                val rawMerged = prevItems + batch
                val trimShift = if (!resetQueue && rawMerged.size > 90 && _screenState.value.currentIndex > 35) 30 else 0
                val merged = if (trimShift > 0) rawMerged.drop(trimShift) else rawMerged
                if (batch.isEmpty()) {
                    pendingAdvanceAfterLoad = false
                    val reason = dedupEngine.diagnostic.value.statusMessage.ifBlank { "未拉取到新的未看视频，按确认键重试或按菜单键切换精选/更新 Cookie" }
                    PulsoDiagnostics.log("Feed", "Empty batch: $reason")
                    _screenState.value = _screenState.value.copy(items = merged, feedError = reason)
                } else {
                    val curIdx = if (resetQueue) 0 else (_screenState.value.currentIndex - trimShift).coerceAtLeast(0)
                    val shouldAdvance = pendingAdvanceAfterLoad && !resetQueue && (curIdx + 1) < merged.size
                    val targetIdx = if (shouldAdvance) curIdx + 1 else curIdx
                    pendingAdvanceAfterLoad = false
                    _screenState.value = _screenState.value.copy(items = merged, currentIndex = targetIdx, feedError = null)
                    if (resetQueue || shouldAdvance || prevItems.isEmpty()) {
                        merged.getOrNull(targetIdx)?.let { playAt(targetIdx, it) }
                        if (preferences.settings.value.preloadEnabled) {
                            val nextUrls = (1..preferences.settings.value.preloadCount.coerceAtLeast(3)).mapNotNull { off -> merged.getOrNull(targetIdx + off)?.let { v -> com.poixtig.pulso.player.PulsoCdnHealthTracker.rankUrls(listOf(v.videoUrl) + v.backupUrls).firstOrNull() } }
                            playerHost.prebufferManager.prebufferQueue(nextUrls)
                        }
                        if (merged.size - targetIdx <= 8) {
                            scope.launch { delay(900L); if (!_screenState.value.isLoadingFeed && _screenState.value.items.size - _screenState.value.currentIndex <= 4) loadMore(resetQueue = false) }
                        }
                    } else if (preferences.settings.value.preloadEnabled) {
                        val nextUrls = (1..preferences.settings.value.preloadCount.coerceAtLeast(3)).mapNotNull { off -> merged.getOrNull(targetIdx + off)?.let { v -> com.poixtig.pulso.player.PulsoCdnHealthTracker.rankUrls(listOf(v.videoUrl) + v.backupUrls).firstOrNull() } }
                        playerHost.prebufferManager.prebufferQueue(nextUrls)
                    }
                }
            } catch (e: FeedApiError) {
                pendingAdvanceAfterLoad = false
                PulsoDiagnostics.log("Feed", "FeedApiError: ${e.message}")
                _screenState.value = _screenState.value.copy(feedError = e.message ?: "接口请求受限，按确认键重试")
            } catch (e: Exception) {
                pendingAdvanceAfterLoad = false
                PulsoDiagnostics.log("Feed", "Exception: ${e.message}")
                _screenState.value = _screenState.value.copy(feedError = "加载异常：${e.message ?: "请稍后重试"}")
            } finally {
                _screenState.value = _screenState.value.copy(isLoadingFeed = false)
            }
        }
    }

    fun nextVideo() { resetTempDoubleSpeedIfActive();
        val s = _screenState.value
        if (s.items.isEmpty()) { loadMore(resetQueue = true); return }
        val n = s.currentIndex + 1
        if (n < s.items.size) {
            playAt(n, s.items[n])
            if (s.activeSubFeedTitle == null && s.items.size - n <= 4) loadMore(resetQueue = false)
        } else {
            showToast("正在拉取下一批未看视频...")
            loadMore(resetQueue = false, advanceOnReady = true)
        }
    }

    fun previousVideo() { resetTempDoubleSpeedIfActive();
        val s = _screenState.value
        val p = s.currentIndex - 1
        if (p in s.items.indices) playAt(p, s.items[p]) else showToast("已经是第一条视频")
    }

    private val videoPosMemory = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 30
    }

    private fun saveOutgoingPosition() {
        val outgoing = _screenState.value.currentItem ?: return
        val pos = playerHost.exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = playerHost.exoPlayer.duration.coerceAtLeast(0L)
        if (pos > 1_500L && (dur <= 0L || pos < dur - 3_000L)) {
            videoPosMemory[outgoing.awemeId] = pos
        } else if (dur > 0L && pos >= dur - 3_000L) {
            videoPosMemory.remove(outgoing.awemeId)
        }
    }

    private fun playAt(index: Int, item: ShortVideoItem) {
        if (_screenState.value.currentItem?.awemeId != item.awemeId) saveOutgoingPosition()
        hudJob?.cancel()
        pendingSeekTargetMs = -1L; seekCommitJob?.cancel(); seekJob?.cancel(); playerHost.setScrubbingMode(false)
        val stNow = _screenState.value
        val trimmedItems = if (stNow.playContext == PlayContext.FEED && stNow.items.size > 120 && index > 80) stNow.items.drop(40) else stNow.items
        val trimmedIdx = if (trimmedItems !== stNow.items) (index - 40).coerceAtLeast(0) else index
        _screenState.value = stNow.copy(items = trimmedItems, currentIndex = trimmedIdx, seekBarActive = false, seekCapsuleVisible = false, seekPreviewMs = -1L, hudVisible = false, isUserPaused = false, autoplayCancelledForCurrent = false)
        val resumeMs = videoPosMemory[item.awemeId] ?: 0L
        playerHost.playItem(item, startPositionMs = resumeMs)
        if (resumeMs > 1_500L) showToast("已从 ${formatMs(resumeMs)} 续播")
        if (preferences.settings.value.preloadEnabled) {
            val list = _screenState.value.items
            val nextUrls = buildList {
                list.getOrNull(trimmedIdx + 1)?.videoUrl?.let { add(it) }
                list.getOrNull(trimmedIdx + 2)?.videoUrl?.let { add(it) }
                list.getOrNull(trimmedIdx - 1)?.let { v -> com.poixtig.pulso.player.PulsoCdnHealthTracker.rankUrls(listOf(v.videoUrl) + v.backupUrls).firstOrNull() }?.let { add(it) }
            }
            playerHost.prebufferManager.prebufferQueue(nextUrls)
        }
        revealHud()
    }

    fun togglePlayPause() {
        if (_screenState.value.dlnaCastActive) {
            if (playerHost.uiState.value.errorMessage != null && _screenState.value.dlnaCastUrl.isNotBlank()) {
                playerHost.playExternalUrl(_screenState.value.dlnaCastUrl)
                return
            }
            playerHost.setScrubbingMode(false)
            val playing = playerHost.togglePlayPause()
            _screenState.value = _screenState.value.copy(isUserPaused = !playing)
            return
        }
        if (_screenState.value.feedError != null || playerHost.uiState.value.isHttpStatusError) {
            scope.launch { dedupEngine.clearUnseenCache() }
            dedupEngine.resetPoolForManualRefresh(preferences.settings.value.activeChannel)
            loadMore(resetQueue = true)
            return
        }
        playerHost.setScrubbingMode(false)
        val playing = playerHost.togglePlayPause()
        pendingSeekTargetMs = -1L; seekCommitJob?.cancel(); seekJob?.cancel()
        hudJob?.cancel()
        if (playing) {
            _screenState.value = _screenState.value.copy(seekBarActive = false, seekCapsuleVisible = false, seekPreviewMs = -1L, hudVisible = false, isUserPaused = false)
            showSym("play")
        } else {
            symJob?.cancel()
            _screenState.value = _screenState.value.copy(seekBarActive = false, seekCapsuleVisible = false, seekPreviewMs = -1L, hudVisible = true, isUserPaused = true, centerActionSymbol = null)
        }
    }

    private var pendingSeekTargetMs: Long = -1L
    private var lastSeekCommitMs: Long = 0L
    private var seekCommitJob: Job? = null
    fun seekStep(forward: Boolean, repeat: Int) {
        val rawDurMs = playerHost.uiState.value.durationMs.takeIf { it > 0L } ?: (_screenState.value.currentItem?.durationMs ?: 60_000L)
        val durSec = (rawDurMs / 1000f).coerceAtLeast(10f)
        val maxStepSec = (durSec * 0.025f).coerceIn(3.0f, 15.0f)
        val stepSec = (1.0f + (repeat / 2) * 1.0f).coerceIn(1.0f, maxStepSec)
        val step = (stepSec * 1000f).toLong()
        val lvl = when { stepSec >= maxStepSec * 0.65f -> 3; stepSec >= 2.2f -> 2; else -> 1 }
        val now = System.currentTimeMillis()
        lastSeekKeyMs = now
        val baseMs = if (pendingSeekTargetMs >= 0L) pendingSeekTargetMs else playerHost.exoPlayer.currentPosition.coerceAtLeast(0L)
        val targetMs = (baseMs + if (forward) step else -step).coerceIn(0L, rawDurMs)
        pendingSeekTargetMs = targetMs
        hudJob?.cancel()
        _screenState.value = _screenState.value.copy(
            seekBarActive = true, seekCapsuleVisible = true, seekForward = forward,
            seekSpeedLevel = lvl, seekStepSec = stepSec, seekPreviewMs = targetMs, hudVisible = false
        )
        if (repeat >= 1) playerHost.setScrubbingMode(true)
        if (repeat == 0 || (now - lastSeekCommitMs) >= 180L) {
            lastSeekCommitMs = now
            playerHost.exoPlayer.seekTo(targetMs)
        }
        seekCommitJob?.cancel()
        seekCommitJob = scope.launch {
            delay(150L)
            playerHost.setScrubbingMode(false)
            val finalTarget = pendingSeekTargetMs
            if (finalTarget >= 0L) {
                lastSeekCommitMs = System.currentTimeMillis()
                playerHost.exoPlayer.seekTo(finalTarget)
            }
            val waitStart = System.currentTimeMillis()
            var stableTicks = 0
            while (System.currentTimeMillis() - waitStart < 4_000L) {
                delay(120L)
                if (System.currentTimeMillis() - lastSeekKeyMs < 160L) return@launch
                if (!playerHost.uiState.value.isBuffering) {
                    stableTicks++
                    if (stableTicks >= 2) break
                } else {
                    stableTicks = 0
                }
            }
            if (System.currentTimeMillis() - lastSeekKeyMs >= 160L) {
                pendingSeekTargetMs = -1L
                _screenState.value = _screenState.value.copy(seekCapsuleVisible = false, seekPreviewMs = -1L)
            }
        }
        seekJob?.cancel()
        seekJob = scope.launch {
            delay(2_000L)
            if (System.currentTimeMillis() - lastSeekKeyMs >= 1_800L && !_screenState.value.seekCapsuleVisible) {
                _screenState.value = _screenState.value.copy(seekBarActive = false, seekPreviewMs = -1L)
            }
        }
    }

    fun openQrLogin() { _screenState.value = _screenState.value.copy(drawerOpen = false, showQrLogin = true) }
    fun closeQrLogin() { _screenState.value = _screenState.value.copy(showQrLogin = false) }
    fun onQrLoginSuccess(cookie: String, webBridge: com.poixtig.pulso.data.api.DouyinWebBridge) {
        preferences.update { it.copy(cookie = cookie, cachedNickname = "", cachedMaskedUid = "") }
        webBridge.resetBridgeForAccountChange()
        _screenState.value = _screenState.value.copy(showQrLogin = false)
        scope.launch {
            dedupEngine.clearUnseenCache()
            verifyRealAccountNow(webBridge)
            loadMore(resetQueue = true)
        }
    }
    fun toggleShowDetailsOnSwitch() { preferences.update { it.copy(showDetailsOnSwitch = !it.showDetailsOnSwitch) } }
    fun stepDetailDisplayMode(delta: Int = 1) {
        val all = com.poixtig.pulso.data.prefs.DetailDisplayMode.entries
        val cur = preferences.settings.value.detailDisplayMode
        val next = all[(all.indexOf(cur) + delta + all.size) % all.size]
        preferences.update { it.copy(detailDisplayMode = next, showDetailsOnSwitch = next != com.poixtig.pulso.data.prefs.DetailDisplayMode.CLEAN) }
        showToast("播放详情：${next.label}")
    }
    fun toggleResetDecoderOnSwitch() {
        val next = !preferences.settings.value.resetDecoderOnSwitch
        preferences.update { it.copy(resetDecoderOnSwitch = next) }
        showToast(if (next) "已开启切集重置解码器（兼容模式）" else "已关闭切集重置解码器")
    }
    fun toggleShowClockCapsule() {
        val next = !preferences.settings.value.showClockCapsule
        preferences.update { it.copy(showClockCapsule = next) }
    }
    fun refreshCacheSize(context: android.content.Context) {
        scope.launch(Dispatchers.IO) {
            val videoBytes = playerHost.getVideoCacheSizeBytes()
            val imgDir = java.io.File(context.applicationContext.cacheDir, "image_cache")
            val imgBytes = runCatching {
                if (imgDir.exists()) imgDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
            }.getOrDefault(0L)
            val totalMb = (videoBytes + imgBytes) / (1024.0 * 1024.0)
            _screenState.value = _screenState.value.copy(cacheSizeText = String.format("%.1f MB", totalMb))
        }
    }
    fun stepCacheLimitTier(delta: Int, context: android.content.Context) {
        val all = com.poixtig.pulso.data.prefs.CacheLimitTier.entries
        val cur = preferences.settings.value.cacheLimitTier
        val next = all[(all.indexOf(cur) + delta + all.size) % all.size]
        preferences.update { it.copy(cacheLimitTier = next) }
        showToast("缓存上限：${next.label}")
        enforceCacheQuota(context)
    }
    fun enforceCacheQuota(context: android.content.Context) {
        scope.launch(Dispatchers.IO) {
            val cap = preferences.settings.value.cacheLimitTier.effectiveCapBytes(context.applicationContext.cacheDir)
            val videoCap = (cap * 75L) / 100L
            val imgCap = (cap * 25L) / 100L
            playerHost.enforceVideoCacheQuota(videoCap)
            runCatching {
                val imgDir = java.io.File(context.applicationContext.cacheDir, "image_cache")
                if (imgDir.exists()) {
                    val files = imgDir.walkTopDown().filter { it.isFile }.toMutableList()
                    var total = files.sumOf { it.length() }
                    if (total > imgCap) {
                        val target = (imgCap * 85L) / 100L
                        files.sortBy { it.lastModified() }
                        for (f in files) {
                            if (total <= target) break
                            val len = f.length()
                            if (runCatching { f.delete() }.getOrDefault(false)) total = (total - len).coerceAtLeast(0L)
                        }
                    }
                }
            }
            refreshCacheSize(context)
        }
    }
    fun clearAllMediaCache(context: android.content.Context) {
        if (_screenState.value.isClearingCache) return
        _screenState.value = _screenState.value.copy(isClearingCache = true)
        scope.launch(Dispatchers.IO) {
            val freedVideo = playerHost.clearVideoCache()
            var freedImg = 0L
            runCatching {
                val imgDir = java.io.File(context.applicationContext.cacheDir, "image_cache")
                if (imgDir.exists()) {
                    freedImg = imgDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                }
                context.imageLoader.memoryCache?.clear()
                context.imageLoader.diskCache?.clear()
            }
            val freedMb = (freedVideo + freedImg) / (1024.0 * 1024.0)
            val remVideo = playerHost.getVideoCacheSizeBytes()
            val remMb = remVideo / (1024.0 * 1024.0)
            _screenState.value = _screenState.value.copy(
                isClearingCache = false,
                cacheSizeText = String.format("%.1f MB", remMb)
            )
            showToast(String.format("已清理 %.1f MB 缓存", freedMb))
        }
    }
    fun cycleThemeMode() {
        val all = com.poixtig.pulso.ui.theme.PulsoThemeMode.entries
        val cur = preferences.settings.value.themeMode
        val next = all[(all.indexOf(cur) + 1) % all.size]
        preferences.update { it.copy(themeMode = next) }
        showToast("已切换至 ${next.label}")
    }
    fun toggleDanmaku() { preferences.update { it.copy(danmakuEnabled = !it.danmakuEnabled) } }
    fun toggleDanmakuDedup() { preferences.update { it.copy(danmakuDedupEnabled = !it.danmakuDedupEnabled) } }
    fun toggleDanmakuMergeCount() { preferences.update { it.copy(danmakuMergeCount = !it.danmakuMergeCount) } }
    fun stepDanmakuFontSize(delta: Int = 1) {
        val tiers = listOf(14, 16, 19, 22, 26)
        val idx = tiers.indexOfFirst { it >= preferences.settings.value.danmakuFontSizeSp }.takeIf { it >= 0 } ?: 2
        val next = tiers[(idx + delta + tiers.size) % tiers.size]
        preferences.update { it.copy(danmakuFontSizeSp = next) }
    }
    fun stepDanmakuArea(delta: Int = 1) {
        val tiers = listOf(0.25f, 0.50f, 0.75f, 1.0f)
        val cur = preferences.settings.value.danmakuAreaRatio
        val idx = tiers.indices.minByOrNull { kotlin.math.abs(tiers[it] - cur) } ?: 1
        val next = tiers[(idx + delta + tiers.size) % tiers.size]
        preferences.update { it.copy(danmakuAreaRatio = next) }
    }
    fun stepDanmakuOpacity(delta: Int = 1) {
        val tiers = listOf(0.4f, 0.6f, 0.8f, 1.0f)
        val cur = preferences.settings.value.danmakuOpacity
        val idx = tiers.indices.minByOrNull { kotlin.math.abs(tiers[it] - cur) } ?: 2
        val next = tiers[(idx + delta + tiers.size) % tiers.size]
        preferences.update { it.copy(danmakuOpacity = next) }
    }
    fun stepDanmakuSpeed(delta: Int = 1) {
        val cur = preferences.settings.value.danmakuSpeedLevel.coerceIn(0, 2)
        val next = (cur + delta + 3) % 3
        preferences.update { it.copy(danmakuSpeedLevel = next) }
    }
    fun stepDanmakuOffset(deltaMs: Int) {
        val cur = preferences.settings.value.danmakuOffsetMs
        val next = (cur + deltaMs).coerceIn(-3000, 3000)
        preferences.update { it.copy(danmakuOffsetMs = next) }
    }
    fun stepAutoplayMode(delta: Int = 1) {
        val list = com.poixtig.pulso.data.prefs.AutoplayMode.entries
        val cur = preferences.settings.value.autoplayMode
        val next = list[(list.indexOf(cur) + delta + list.size) % list.size]
        preferences.update { it.copy(autoplayMode = next, autoAdvanceNext = next != com.poixtig.pulso.data.prefs.AutoplayMode.OFF) }
        playerHost.applyAutoAdvance(next != com.poixtig.pulso.data.prefs.AutoplayMode.OFF)
        PulsoDiagnostics.log("Player", "autoplay_dir=${next.name}")
        showToast("连播模式：${next.label}")
    }
    fun cancelUpcomingAutoplay() {
        _screenState.value = _screenState.value.copy(autoplayCancelledForCurrent = true)
        showToast("已取消本条自动连播")
    }
    private fun handleVideoEnded() {
        val st = _screenState.value
        if (st.dlnaCastActive) return
        val mode = preferences.settings.value.autoplayMode
        if (mode == com.poixtig.pulso.data.prefs.AutoplayMode.OFF || st.autoplayCancelledForCurrent) return
        val inSubFeed = st.playContext != PlayContext.FEED
        val effectiveDir = if (mode == com.poixtig.pulso.data.prefs.AutoplayMode.UP && inSubFeed) "UP" else "DOWN"
        PulsoDiagnostics.log("Player", "VideoEnded play_context=${st.playContext.key} autoplay_dir=$effectiveDir idx=${st.currentIndex}/${st.items.size}")
        if (effectiveDir == "UP") {
            if (st.currentIndex > 0) previousVideo()
            else showToast("已看到最新作品")
        } else {
            nextVideo()
        }
    }
    private var smartPrefetchJob: Job? = null
    fun scheduleSmartPrefetch(app: com.poixtig.pulso.PulsoApp, item: ShortVideoItem?) {
        // Disabled background 2.2MB AuthorPost/MixAweme prefetch to prevent Wi-Fi starvation during video playback.
        smartPrefetchJob?.cancel()
    }
    private var savedMainItems: List<ShortVideoItem>? = null
    private var savedMainIndex: Int = 0
    private var exploreTargetId: String = ""
    private var exploreNextCursor: Long = 0L

    private var authorAutoLoadJob: Job? = null

    fun dismissExploreDrawer() {
        authorAutoLoadJob?.cancel()
        authorAutoLoadJob = null
        exploreTargetId = ""
        _screenState.value = _screenState.value.copy(
            exploreTitle = null, exploreAuthorProfile = null, exploreItems = emptyList(),
            isLoadingExplore = false, isLoadingMoreExplore = false, isAutoLoadingExplore = false,
            exploreAutoLoadCapped = false, exploreHasMore = false, exploreError = null
        )
    }
    private var needSyncMainPlayerAfterSearch = false

    private var needSyncMainPlayerAfterJingxuan = false

    fun exitSubFeedIfActive(): Boolean {
        val wasSearch = (_screenState.value.playContext == PlayContext.SEARCH)
        val wasJingxuan = (_screenState.value.playContext == PlayContext.JINGXUAN)
        val saved = savedMainItems ?: return false
        val idx = savedMainIndex.coerceIn(0, (saved.size - 1).coerceAtLeast(0))
        savedMainItems = null
        if (wasSearch) {
            needSyncMainPlayerAfterSearch = true
            if (playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
            _screenState.value = _screenState.value.copy(
                items = saved, currentIndex = idx, activeSubFeedTitle = null,
                playContext = PlayContext.FEED, feedError = null, searchScreenOpen = true
            )
            return true
        }
        if (wasJingxuan) {
            needSyncMainPlayerAfterJingxuan = true
            if (playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
            _screenState.value = _screenState.value.copy(
                items = saved, currentIndex = idx, activeSubFeedTitle = null,
                playContext = PlayContext.FEED, feedError = null, jingxuanOpen = true
            )
            return true
        }
        _screenState.value = _screenState.value.copy(items = saved, currentIndex = idx, activeSubFeedTitle = null, playContext = PlayContext.FEED, feedError = null)
        saved.getOrNull(idx)?.let { playAt(idx, it) }
        showToast("已返回推荐流")
        return true
    }
    fun playFromExplore(orderedList: List<ShortVideoItem>, idx: Int) {
        authorAutoLoadJob?.cancel()
        authorAutoLoadJob = null
        val s = _screenState.value
        val profAvatar = s.exploreAuthorProfile?.avatarUrl.orEmpty()
        val profLiveId = s.exploreAuthorProfile?.liveRoomId.orEmpty()
        val list = if (profAvatar.isNotBlank() || profLiveId.isNotBlank()) {
            orderedList.map { it.copy(
                authorAvatarUrl = it.authorAvatarUrl.ifBlank { profAvatar },
                liveRoomId = it.liveRoomId.ifBlank { profLiveId }
            ) }
        } else orderedList
        val target = list.getOrNull(idx) ?: return
        if (savedMainItems == null && s.items.isNotEmpty()) {
            savedMainItems = s.items
            savedMainIndex = s.currentIndex
        }
        val label = s.exploreTitle
        val ctx = if (s.exploreIsMix) PlayContext.MIX else PlayContext.AUTHOR
        PulsoDiagnostics.log("Player", "Enter subfeed play_context=${ctx.key} size=${list.size} idx=$idx")
        _screenState.value = s.copy(
            items = list, currentIndex = idx, drawerOpen = false,
            exploreTitle = null, exploreAuthorProfile = null, exploreItems = emptyList(),
            exploreHasMore = false, isLoadingMoreExplore = false, isAutoLoadingExplore = false,
            exploreAutoLoadCapped = false, activeSubFeedTitle = label, playContext = ctx, feedError = null
        )
        playAt(idx, target)
    }

    private fun startAuthorAutoFullLoad(app: com.poixtig.pulso.PulsoApp, targetId: String) {
        authorAutoLoadJob?.cancel()
        val curState = _screenState.value
        if (!curState.exploreHasMore || curState.exploreIsMix || exploreTargetId != targetId) return
        _screenState.value = curState.copy(isAutoLoadingExplore = true)
        authorAutoLoadJob = scope.launch(Dispatchers.IO) {
            val s = preferences.settings.value
            var pages = 0
            val maxItems = 400
            while (pages < 20 && exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
                val stNow = _screenState.value
                if (!stNow.exploreHasMore || stNow.exploreItems.size >= maxItems) break
                delay(320L)
                if (exploreTargetId != targetId || _screenState.value.exploreTitle == null) break
                val page = runCatching {
                    com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorVideos(
                        app.httpClient, app.webBridge, app.sessionManager, targetId, exploreNextCursor, s.qualityPref, s.codecPref
                    )
                }.getOrNull() ?: break
                if (exploreTargetId != targetId || _screenState.value.exploreTitle == null) break
                if (page.items.isEmpty()) {
                    com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, _screenState.value.exploreItems, exploreNextCursor, false)
                    _screenState.value = _screenState.value.copy(exploreHasMore = false)
                    break
                }
                exploreNextCursor = page.nextCursor
                val existingIds = _screenState.value.exploreItems.map { it.awemeId }.toHashSet()
                val fresh = page.items.filter { it.awemeId !in existingIds }
                if (fresh.isEmpty()) {
                    com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, _screenState.value.exploreItems, exploreNextCursor, false)
                    _screenState.value = _screenState.value.copy(exploreHasMore = false)
                    break
                }
                val merged = _screenState.value.exploreItems + fresh
                val capped = page.hasMore && merged.size >= maxItems
                com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, merged, exploreNextCursor, page.hasMore)
                _screenState.value = _screenState.value.copy(
                    exploreItems = merged,
                    exploreHasMore = page.hasMore,
                    exploreAutoLoadCapped = capped
                )
                pages++
            }
            if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
                val stEnd = _screenState.value
                val total = stEnd.exploreAuthorProfile?.awemeCount ?: stEnd.exploreItems.size
                _screenState.value = stEnd.copy(isAutoLoadingExplore = false)
                PulsoDiagnostics.log("Explore", "author_auto_load(${stEnd.exploreItems.size}/$total, capped=${stEnd.exploreAutoLoadCapped}, pages=$pages)")
            }
        }
    }

    fun openCurrentAuthorVideos(app: com.poixtig.pulso.PulsoApp) {
        val cur = _screenState.value.items.getOrNull(_screenState.value.currentIndex) ?: return
        if (cur.authorId.isBlank()) { showToast("当前视频缺少作者 ID"); return }
        authorAutoLoadJob?.cancel()
        smartPrefetchJob?.cancel()
        exploreTargetId = cur.authorId
        exploreNextCursor = 0L
        val cachedProf = com.poixtig.pulso.data.api.PulsoExploreCache.getProfile(cur.authorId)
        val cachedList = com.poixtig.pulso.data.api.PulsoExploreCache.getAuthorList(cur.authorId)
        PulsoDiagnostics.log("Explore", "AuthorOpen author_cache_hit=${cachedList != null} full=${cachedList?.isFullyLoaded ?: false} cachedCount=${cachedList?.items?.size ?: 0} profile_hit=${cachedProf != null}")
        if (cachedList != null) exploreNextCursor = cachedList.nextCursor
        _screenState.value = _screenState.value.copy(
            drawerOpen = false, isUserPaused = false, hudVisible = false,
            exploreTitle = "@${cur.authorName} 的主页", exploreAuthorProfile = cachedProf, exploreIsMix = false,
            exploreItems = cachedList?.items ?: emptyList(), isLoadingExplore = cachedList == null,
            isLoadingMoreExplore = false, isAutoLoadingExplore = false,
            exploreAutoLoadCapped = (cachedList != null && cachedList.hasMore && cachedList.items.size >= 240),
            exploreHasMore = cachedList?.hasMore ?: false, exploreError = null
        )
        val targetId = cur.authorId
        val s = preferences.settings.value
        // Launch Profile & Page-0 strictly concurrently on Dispatchers.IO
        if (cachedProf == null) {
            scope.launch(Dispatchers.IO) {
                val prof = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorProfile(app.httpClient, app.webBridge, app.sessionManager, targetId) }.getOrNull()
                if (prof != null) {
                    com.poixtig.pulso.data.api.PulsoExploreCache.putProfile(targetId, prof)
                    if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
                        _screenState.value = _screenState.value.copy(exploreAuthorProfile = prof)
                    }
                }
            }
        }
        if (cachedList != null) {
            if (!cachedList.isFullyLoaded && cachedList.items.size < 240) {
                startAuthorAutoFullLoad(app, targetId)
            }
            return
        }
        scope.launch(Dispatchers.IO) {
            val page = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, 0L, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList(), errorHint = "获取作者作品失败") }
            if (page.items.isNotEmpty()) {
                com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, page.items, page.nextCursor, page.hasMore)
            }
            if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
                exploreNextCursor = page.nextCursor
                _screenState.value = _screenState.value.copy(
                    exploreItems = page.items, isLoadingExplore = false,
                    exploreHasMore = page.hasMore, exploreError = page.errorHint
                )
                if (page.hasMore && page.items.isNotEmpty()) {
                    startAuthorAutoFullLoad(app, targetId)
                } else if (page.items.isNotEmpty()) {
                    val total = _screenState.value.exploreAuthorProfile?.awemeCount ?: page.items.size
                    PulsoDiagnostics.log("Explore", "author_auto_load(${page.items.size}/$total, capped=false, pages=0)")
                }
            }
        }
    }

    fun openCurrentMixVideos(app: com.poixtig.pulso.PulsoApp) {
        val cur = _screenState.value.items.getOrNull(_screenState.value.currentIndex) ?: return
        if (cur.mixId.isBlank()) { showToast("当前视频不属于任何合集"); return }
        authorAutoLoadJob?.cancel()
        exploreTargetId = cur.mixId
        exploreNextCursor = 0L
        val cachedList = com.poixtig.pulso.data.api.PulsoExploreCache.getMixList(cur.mixId)
        PulsoDiagnostics.log("Explore", "MixOpen mix_cache_hit=${cachedList != null} full=${cachedList?.isFullyLoaded ?: false} cachedCount=${cachedList?.items?.size ?: 0}")
        if (cachedList != null) exploreNextCursor = cachedList.nextCursor
        _screenState.value = _screenState.value.copy(
            drawerOpen = false, isUserPaused = false, hudVisible = false,
            exploreTitle = "合集：${cur.mixName.ifBlank { "剧集列表" }}", exploreAuthorProfile = null, exploreIsMix = true,
            exploreItems = cachedList?.items ?: emptyList(), isLoadingExplore = cachedList == null,
            isLoadingMoreExplore = false, isAutoLoadingExplore = false, exploreAutoLoadCapped = false,
            exploreHasMore = cachedList?.hasMore ?: false, exploreError = null
        )
        val targetId = cur.mixId
        if (cachedList != null) {
            if (!cachedList.isFullyLoaded && cachedList.items.size < 160) startMixAutoFullLoad(app, targetId)
            return
        }
        scope.launch(Dispatchers.IO) {
            val s = preferences.settings.value
            val page = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchMixVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, 0L, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList(), errorHint = "获取合集列表失败") }
            if (page.items.isNotEmpty()) {
                com.poixtig.pulso.data.api.PulsoExploreCache.putMixList(targetId, page.items, page.nextCursor, page.hasMore)
            }
            if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
                exploreNextCursor = page.nextCursor
                _screenState.value = _screenState.value.copy(
                    exploreItems = page.items, isLoadingExplore = false,
                    exploreHasMore = page.hasMore, exploreError = page.errorHint
                )
                if (page.hasMore && page.items.isNotEmpty()) startMixAutoFullLoad(app, targetId)
            }
        }
    }

    private fun startMixAutoFullLoad(app: com.poixtig.pulso.PulsoApp, targetId: String) {
        authorAutoLoadJob?.cancel()
        val curState = _screenState.value
        if (!curState.exploreHasMore || !curState.exploreIsMix || exploreTargetId != targetId) return
        _screenState.value = curState.copy(isAutoLoadingExplore = true)
        authorAutoLoadJob = scope.launch(Dispatchers.IO) {
            val s = preferences.settings.value
            var pages = 0
            while (pages < 8 && exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
                val stNow = _screenState.value
                if (!stNow.exploreHasMore || stNow.exploreItems.size >= 160) break
                delay(160L)
                if (exploreTargetId != targetId || _screenState.value.exploreTitle == null) break
                val page = runCatching {
                    com.poixtig.pulso.data.api.DouyinExploreApi.fetchMixVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, exploreNextCursor, s.qualityPref, s.codecPref)
                }.getOrNull() ?: break
                if (exploreTargetId != targetId || _screenState.value.exploreTitle == null) break
                if (page.items.isEmpty()) {
                    com.poixtig.pulso.data.api.PulsoExploreCache.putMixList(targetId, _screenState.value.exploreItems, exploreNextCursor, false)
                    _screenState.value = _screenState.value.copy(exploreHasMore = false)
                    break
                }
                exploreNextCursor = page.nextCursor
                val existingIds = _screenState.value.exploreItems.map { it.awemeId }.toHashSet()
                val merged = _screenState.value.exploreItems + page.items.filter { it.awemeId !in existingIds }
                com.poixtig.pulso.data.api.PulsoExploreCache.putMixList(targetId, merged, exploreNextCursor, page.hasMore)
                _screenState.value = _screenState.value.copy(exploreItems = merged, exploreHasMore = page.hasMore)
                pages++
            }
            if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
                _screenState.value = _screenState.value.copy(isAutoLoadingExplore = false)
                PulsoDiagnostics.log("Explore", "MixAutoLoad done pages=$pages total=${_screenState.value.exploreItems.size}")
            }
        }
    }

    fun openAuthorById(app: com.poixtig.pulso.PulsoApp, secUid: String, nickname: String) {
        if (secUid.isBlank()) return
        _screenState.value = _screenState.value.copy(searchScreenOpen = false)
        authorAutoLoadJob?.cancel()
        smartPrefetchJob?.cancel()
        exploreTargetId = secUid
        exploreNextCursor = 0L
        val cachedProf = com.poixtig.pulso.data.api.PulsoExploreCache.getProfile(secUid)
        val cachedList = com.poixtig.pulso.data.api.PulsoExploreCache.getAuthorList(secUid)
        if (cachedList != null) exploreNextCursor = cachedList.nextCursor
        _screenState.value = _screenState.value.copy(
            drawerOpen = false, isUserPaused = false, hudVisible = false, commentDrawerOpen = false,
            exploreTitle = "@${nickname.ifBlank { "作者" }} 的主页", exploreAuthorProfile = cachedProf, exploreIsMix = false,
            exploreItems = cachedList?.items ?: emptyList(), isLoadingExplore = cachedList == null,
            isLoadingMoreExplore = false, isAutoLoadingExplore = false,
            exploreAutoLoadCapped = (cachedList != null && cachedList.hasMore && cachedList.items.size >= 240),
            exploreHasMore = cachedList?.hasMore ?: false, exploreError = null
        )
        val s = preferences.settings.value
        if (cachedProf == null) {
            scope.launch(Dispatchers.IO) {
                val prof = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorProfile(app.httpClient, app.webBridge, app.sessionManager, secUid) }.getOrNull()
                if (prof != null) {
                    com.poixtig.pulso.data.api.PulsoExploreCache.putProfile(secUid, prof)
                    if (exploreTargetId == secUid && _screenState.value.exploreTitle != null) {
                        _screenState.value = _screenState.value.copy(exploreAuthorProfile = prof)
                    }
                }
            }
        }
        if (cachedList != null) {
            if (!cachedList.isFullyLoaded && cachedList.items.size < 240) startAuthorAutoFullLoad(app, secUid)
            return
        }
        scope.launch(Dispatchers.IO) {
            val page = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorVideos(app.httpClient, app.webBridge, app.sessionManager, secUid, 0L, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList(), errorHint = "获取作者作品失败") }
            if (page.items.isNotEmpty()) com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(secUid, page.items, page.nextCursor, page.hasMore)
            if (exploreTargetId == secUid && _screenState.value.exploreTitle != null) {
                exploreNextCursor = page.nextCursor
                _screenState.value = _screenState.value.copy(exploreItems = page.items, isLoadingExplore = false, exploreHasMore = page.hasMore, exploreError = page.errorHint)
                if (page.hasMore && page.items.isNotEmpty()) startAuthorAutoFullLoad(app, secUid)
            }
        }
    }

    private var commentJob: Job? = null
    private var commentTargetAwemeId: String = ""
    private var commentNextCursor: Int = 0

    fun openCommentDrawer(app: com.poixtig.pulso.PulsoApp) {
        val cur = _screenState.value.currentItem ?: return
        if (_screenState.value.isUserPaused) {
            if (!playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
        }
        val cached = com.poixtig.pulso.data.api.PulsoExploreCache.getCommentsPage0(cur.awemeId)
        commentJob?.cancel()
        commentTargetAwemeId = cur.awemeId
        commentNextCursor = cached?.nextCursor ?: 0
        _screenState.value = _screenState.value.copy(
            isUserPaused = false, hudVisible = false, drawerOpen = false,
            commentDrawerOpen = true,
            commentTotalCount = maxOf(cur.commentCount, cached?.total ?: 0L),
            commentItems = cached?.comments ?: emptyList(),
            isLoadingComments = cached == null,
            isLoadingMoreComments = false,
            commentHasMore = cached?.hasMore ?: false,
            commentError = null,
            commentReplyThreads = emptyMap()
        )
        if (cached != null) return
        commentJob = scope.launch(Dispatchers.IO) {
            val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchRichComments(app.httpClient, app.webBridge, app.sessionManager, cur.awemeId, 0, 20)
            if (commentTargetAwemeId != cur.awemeId || !_screenState.value.commentDrawerOpen) return@launch
            commentNextCursor = page.nextCursor
            _screenState.value = _screenState.value.copy(
                commentTotalCount = maxOf(_screenState.value.commentTotalCount, page.total),
                commentItems = page.comments,
                isLoadingComments = false,
                commentHasMore = page.hasMore && page.comments.isNotEmpty(),
                commentError = if (page.statusCode != 0 && page.comments.isEmpty()) "评论加载失败，请重试" else null
            )
        }
    }

    fun loadMoreComments(app: com.poixtig.pulso.PulsoApp) {
        val st = _screenState.value
        if (!st.commentDrawerOpen || st.isLoadingComments || st.isLoadingMoreComments || !st.commentHasMore) return
        val awemeId = commentTargetAwemeId
        if (awemeId.isBlank()) return
        _screenState.value = st.copy(isLoadingMoreComments = true)
        scope.launch(Dispatchers.IO) {
            val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchRichComments(app.httpClient, app.webBridge, app.sessionManager, awemeId, commentNextCursor, 20)
            if (commentTargetAwemeId != awemeId || !_screenState.value.commentDrawerOpen) return@launch
            commentNextCursor = page.nextCursor
            val seen = _screenState.value.commentItems.map { it.cid }.toHashSet()
            val merged = _screenState.value.commentItems + page.comments.filter { it.cid !in seen }
            _screenState.value = _screenState.value.copy(
                commentItems = merged,
                isLoadingMoreComments = false,
                commentHasMore = page.hasMore && page.comments.isNotEmpty()
            )
        }
    }

    private var lastReplyToggleMs = 0L
    private var lastReplyToggleCid = ""

    fun toggleCommentReplies(app: com.poixtig.pulso.PulsoApp, comment: com.poixtig.pulso.data.api.CommentItem) {
        val now = System.currentTimeMillis()
        if (comment.cid == lastReplyToggleCid && now - lastReplyToggleMs < 350L) return
        val st = _screenState.value
        val curThread = st.commentReplyThreads[comment.cid]
        if (curThread?.isLoading == true) return
        lastReplyToggleMs = now
        lastReplyToggleCid = comment.cid
        if (curThread != null && curThread.expanded) {
            _screenState.value = st.copy(commentReplyThreads = st.commentReplyThreads + (comment.cid to curThread.copy(expanded = false)))
            return
        }
        if (curThread != null && curThread.replies.isNotEmpty()) {
            _screenState.value = st.copy(commentReplyThreads = st.commentReplyThreads + (comment.cid to curThread.copy(expanded = true)))
            return
        }
        val awemeId = commentTargetAwemeId
        if (awemeId.isBlank()) return
        val loading = com.poixtig.pulso.ui.drawer.ReplyThreadState(expanded = true, isLoading = true)
        _screenState.value = st.copy(commentReplyThreads = st.commentReplyThreads + (comment.cid to loading))
        scope.launch(Dispatchers.IO) {
            val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchCommentReplies(app.httpClient, app.webBridge, app.sessionManager, awemeId, comment.cid, 0, 10)
            if (commentTargetAwemeId != awemeId) return@launch
            val updated = com.poixtig.pulso.ui.drawer.ReplyThreadState(
                replies = page.comments,
                expanded = true,
                isLoading = false,
                nextCursor = page.nextCursor,
                hasMore = page.hasMore && page.comments.isNotEmpty()
            )
            _screenState.value = _screenState.value.copy(commentReplyThreads = _screenState.value.commentReplyThreads + (comment.cid to updated))
        }
    }

    fun loadMoreCommentReplies(app: com.poixtig.pulso.PulsoApp, comment: com.poixtig.pulso.data.api.CommentItem) {
        val st = _screenState.value
        val curThread = st.commentReplyThreads[comment.cid] ?: return
        if (curThread.isLoading || !curThread.hasMore) return
        val awemeId = commentTargetAwemeId
        _screenState.value = st.copy(commentReplyThreads = st.commentReplyThreads + (comment.cid to curThread.copy(isLoading = true)))
        scope.launch(Dispatchers.IO) {
            val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchCommentReplies(app.httpClient, app.webBridge, app.sessionManager, awemeId, comment.cid, curThread.nextCursor, 10)
            if (commentTargetAwemeId != awemeId) return@launch
            val seen = curThread.replies.map { it.cid }.toHashSet()
            val merged = curThread.replies + page.comments.filter { it.cid !in seen }
            val updated = curThread.copy(replies = merged, isLoading = false, nextCursor = page.nextCursor, hasMore = page.hasMore && page.comments.isNotEmpty())
            _screenState.value = _screenState.value.copy(commentReplyThreads = _screenState.value.commentReplyThreads + (comment.cid to updated))
        }
    }

    fun syncCommentDrawerForCurrent(app: com.poixtig.pulso.PulsoApp) {
        val st = _screenState.value
        val cur = st.currentItem ?: return
        if (!st.commentDrawerOpen || commentTargetAwemeId == cur.awemeId) return
        openCommentDrawer(app)
    }
    fun closeCommentDrawer() {
        commentJob?.cancel()
        _screenState.value = _screenState.value.copy(commentDrawerOpen = false)
    }

    fun openJingxuanScreen() {
        if (playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
        _screenState.value = _screenState.value.copy(isUserPaused = false, hudVisible = false, drawerOpen = false, commentDrawerOpen = false, searchScreenOpen = false, jingxuanOpen = true)
    }

    fun closeJingxuanScreen() {
        val st = _screenState.value
        _screenState.value = st.copy(jingxuanOpen = false)
        val cur = st.items.getOrNull(st.currentIndex)
        if (needSyncMainPlayerAfterJingxuan && cur != null) {
            needSyncMainPlayerAfterJingxuan = false
            playAt(st.currentIndex, cur)
        } else if (!playerHost.uiState.value.isPlaying) {
            playerHost.togglePlayPause()
        }
    }

    fun playFromJingxuan(list: List<ShortVideoItem>, index: Int, title: String) {
        if (list.isEmpty()) return
        val st = _screenState.value
        if (savedMainItems == null && st.items.isNotEmpty()) {
            savedMainItems = st.items
            savedMainIndex = st.currentIndex
        }
        val safeIdx = index.coerceIn(0, list.lastIndex)
        _screenState.value = st.copy(
            jingxuanOpen = false, isUserPaused = false, hudVisible = true,
            items = list, currentIndex = safeIdx,
            activeSubFeedTitle = title, playContext = PlayContext.JINGXUAN
        )
        playAt(safeIdx, list[safeIdx])
    }

    fun openSearchScreen() {
        if (playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
        _screenState.value = _screenState.value.copy(isUserPaused = false, hudVisible = false, drawerOpen = false, commentDrawerOpen = false, jingxuanOpen = false, searchScreenOpen = true)
    }

    fun closeSearchScreen() {
        val st = _screenState.value
        _screenState.value = st.copy(searchScreenOpen = false)
        val cur = st.items.getOrNull(st.currentIndex)
        if (needSyncMainPlayerAfterSearch && cur != null) {
            needSyncMainPlayerAfterSearch = false
            playAt(st.currentIndex, cur)
        } else if (!playerHost.uiState.value.isPlaying) {
            playerHost.togglePlayPause()
        }
    }

    fun toggleDlnaCast() {
        val next = !preferences.settings.value.dlnaCastEnabled
        preferences.update { it.copy(dlnaCastEnabled = next) }
        if (next) {
            dlnaReceiver.start()
            scope.launch { delay(300L); _screenState.value = _screenState.value.copy(dlnaStatusText = dlnaReceiver.statusSummary()) }
            showToast("已开启原生投屏接收（设备名：Pulso）")
        } else {
            dlnaReceiver.stop()
            _screenState.value = _screenState.value.copy(dlnaStatusText = "已关闭")
            showToast("已关闭原生投屏接收")
        }
    }

    fun onDlnaSetMediaUri(url: String, title: String) {
        scope.launch(Dispatchers.Main) {
            _screenState.value = _screenState.value.copy(
                dlnaCastActive = true,
                dlnaCastTitle = title.ifBlank { "投屏视频" },
                dlnaCastUrl = url,
                isUserPaused = false,
                hudVisible = false,
                drawerOpen = false,
                commentDrawerOpen = false,
                searchScreenOpen = false,
                exploreTitle = null,
                showExitDialog = false
            )
            playerHost.playExternalUrl(url)
            showToast("原生投屏已连接：${title.take(20).ifBlank { "正在播放" }}")
        }
    }

    fun onDlnaPlay() {
        scope.launch(Dispatchers.Main) {
            if (_screenState.value.dlnaCastActive) {
                playerHost.setPlaying(true)
                _screenState.value = _screenState.value.copy(isUserPaused = false)
            }
        }
    }

    fun onDlnaPause() {
        scope.launch(Dispatchers.Main) {
            if (_screenState.value.dlnaCastActive) {
                playerHost.setPlaying(false)
                _screenState.value = _screenState.value.copy(isUserPaused = true)
            }
        }
    }

    fun onDlnaStop() {
        scope.launch(Dispatchers.Main) {
            if (_screenState.value.dlnaCastActive) exitDlnaCast()
        }
    }

    fun onDlnaSeek(positionMs: Long) {
        scope.launch(Dispatchers.Main) {
            if (_screenState.value.dlnaCastActive) playerHost.seekToMs(positionMs)
        }
    }

    fun getDlnaSnapshot(): com.poixtig.pulso.cast.DlnaPlaybackSnapshot {
        val st = _screenState.value
        val ps = playerHost.uiState.value
        return com.poixtig.pulso.cast.DlnaPlaybackSnapshot(
            isActive = st.dlnaCastActive,
            isPlaying = ps.isPlaying,
            isBuffering = ps.isBuffering,
            positionMs = playerHost.positionMs.value,
            durationMs = ps.durationMs,
            currentUri = st.dlnaCastUrl
        )
    }

    fun exitDlnaCast() {
        val st = _screenState.value
        if (!st.dlnaCastActive) return
        _screenState.value = st.copy(dlnaCastActive = false, dlnaCastTitle = "", dlnaCastUrl = "", isUserPaused = false)
        val cur = st.currentItem
        if (cur != null) playAt(st.currentIndex, cur)
        showToast("已退出原生投屏")
    }

    private val recover403Attempts = mutableMapOf<String, Int>()
    private var recover403InFlightId: String? = null

    fun recoverExpiredCurrentVideo(app: com.poixtig.pulso.PulsoApp) {
        val st = _screenState.value
        val cur = st.currentItem ?: return
        if (recover403InFlightId == cur.awemeId) return
        val used = recover403Attempts[cur.awemeId] ?: 0
        if (used >= 2) return
        if (recover403Attempts.size > 100) recover403Attempts.clear()
        recover403Attempts[cur.awemeId] = used + 1
        recover403InFlightId = cur.awemeId
        val resumePos = playerHost.positionMs.value.coerceAtLeast(0L)
        scope.launch(Dispatchers.IO) {
            try {
                val s = preferences.settings.value
                val fresh = com.poixtig.pulso.data.api.DouyinExploreApi.fetchSingleVideoDetail(
                    app.httpClient, app.webBridge, app.sessionManager, cur.awemeId, s.qualityPref, s.codecPref
                )
                if (fresh != null && _screenState.value.currentItem?.awemeId == cur.awemeId) {
                    val idx = _screenState.value.currentIndex
                    val mergedItem = cur.copy(
                        videoUrl = fresh.videoUrl,
                        backupUrls = fresh.backupUrls,
                        h264FallbackUrl = fresh.h264FallbackUrl.ifBlank { cur.h264FallbackUrl },
                        authorAvatarUrl = fresh.authorAvatarUrl.ifBlank { cur.authorAvatarUrl },
                        commentCount = maxOf(cur.commentCount, fresh.commentCount),
                        shareCount = maxOf(cur.shareCount, fresh.shareCount)
                    )
                    val newList = _screenState.value.items.toMutableList()
                    if (idx in newList.indices) {
                        newList[idx] = mergedItem
                        _screenState.value = _screenState.value.copy(items = newList, feedError = null)
                        playerHost.playItem(mergedItem, startPositionMs = resumePos)
                    }
                }
            } finally {
                if (recover403InFlightId == cur.awemeId) recover403InFlightId = null
            }
        }
    }

    fun playFromSearch(list: List<ShortVideoItem>, index: Int, title: String) {
        if (list.isEmpty()) return
        val st = _screenState.value
        if (savedMainItems == null) {
            savedMainItems = st.items
            savedMainIndex = st.currentIndex
        }
        val safeIdx = index.coerceIn(0, list.lastIndex)
        _screenState.value = st.copy(
            searchScreenOpen = false, isUserPaused = false, hudVisible = true,
            items = list, currentIndex = safeIdx,
            activeSubFeedTitle = title, playContext = PlayContext.SEARCH
        )
        playAt(safeIdx, list[safeIdx])
    }

    fun loadMoreExplore(app: com.poixtig.pulso.PulsoApp) {
        val st = _screenState.value
        if (st.isLoadingMoreExplore || st.isAutoLoadingExplore || !st.exploreHasMore || exploreTargetId.isBlank()) return
        _screenState.value = st.copy(isLoadingMoreExplore = true)
        val targetId = exploreTargetId
        scope.launch(Dispatchers.IO) {
            val s = preferences.settings.value
            val page = if (st.exploreIsMix) {
                runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchMixVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, exploreNextCursor, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList()) }
            } else {
                runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, exploreNextCursor, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList()) }
            }
            if (exploreTargetId != targetId) return@launch
            exploreNextCursor = page.nextCursor
            val existingIds = _screenState.value.exploreItems.map { it.awemeId }.toHashSet()
            val merged = _screenState.value.exploreItems + page.items.filter { it.awemeId !in existingIds }
            if (st.exploreIsMix) {
                com.poixtig.pulso.data.api.PulsoExploreCache.putMixList(targetId, merged, exploreNextCursor, page.hasMore)
            } else {
                com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, merged, exploreNextCursor, page.hasMore)
            }
            _screenState.value = _screenState.value.copy(
                exploreItems = merged, isLoadingMoreExplore = false, exploreHasMore = page.hasMore
            )
            if (page.items.isEmpty() && !page.errorHint.isNullOrBlank()) showToast(page.errorHint)
        }
    }
    fun logoutAndClearAll(webBridge: com.poixtig.pulso.data.api.DouyinWebBridge) {
        preferences.update { it.copy(cookie = "", ttwid = "", cachedNickname = "", cachedMaskedUid = "") }
        webBridge.resetBridgeForAccountChange()
        runCatching {
            android.webkit.WebStorage.getInstance().deleteAllData()
            val cm = android.webkit.CookieManager.getInstance()
            cm.removeAllCookies { cm.flush() }
        }
        scope.launch {
            dedupEngine.clearUnseenCache()
            val guestTtwid = dedupEngine.ensureGuestTtwid()
            playerHost.refreshGuestCookieHeader(guestTtwid)
            com.poixtig.pulso.diag.PulsoDiagnostics.log("Auth", "Logout done, reinit guest ttwidLen=${guestTtwid.length}")
            dedupEngine.refreshCookieHealth()
            _screenState.value = _screenState.value.copy(infoDialogTitle = "已退出登录", infoDialogBody = "已彻底清空登录态并自动重建访客环境，现在可以顺畅刷推荐或重新扫码登录。")
        }
    }

    fun openDrawer() {
        val u = lanCookieServer.start(scope)
        _screenState.value = _screenState.value.copy(drawerOpen = true, pairingUrl = u, logsUrl = lanCookieServer.buildLogsUrl(), dlnaStatusText = dlnaReceiver.statusSummary(), hudVisible = true)
        hudJob?.cancel()
    }

    fun closeDrawer() {
        lanCookieServer.stop()
        _screenState.value = _screenState.value.copy(drawerOpen = false)
        revealHud()
    }

    fun checkForUpdates(httpClient: OkHttpClient, manual: Boolean = false) {
        if (!manual && !PulsoUpdater.claimAutoCheckOnce()) return
        if (_screenState.value.isCheckingUpdate) return
        _screenState.value = _screenState.value.copy(isCheckingUpdate = true)
        if (manual) showToast("正在通过国内加速线路检查更新...")
        scope.launch {
            try {
                val res = PulsoUpdater.checkLatestRelease(httpClient)
                res.onSuccess { outcome ->
                    if (outcome.latest != null) {
                        _screenState.value = _screenState.value.copy(drawerOpen = false, availableUpdate = outcome.latest)
                    } else if (manual) {
                        _screenState.value = _screenState.value.copy(
                            infoDialogTitle = "已是最新版本",
                            infoDialogBody = "当前版本：v${com.poixtig.pulso.BuildConfig.VERSION_NAME}\n线上最新：v${outcome.remoteVersion}\n检测线路：${outcome.sourceUsed}"
                        )
                    }
                }.onFailure { err ->
                    if (manual) {
                        _screenState.value = _screenState.value.copy(
                            infoDialogTitle = "检查更新失败",
                            infoDialogBody = "无法获取最新版本信息，请检查电视网络连接：\n${err.message ?: "未知网络异常"}"
                        )
                    }
                }
            } finally {
                _screenState.value = _screenState.value.copy(isCheckingUpdate = false)
            }
        }
    }
    fun dismissInfoDialog() { _screenState.value = _screenState.value.copy(infoDialogTitle = null, infoDialogBody = null) }
    fun verifyRealAccountNow(webBridge: com.poixtig.pulso.data.api.DouyinWebBridge) {
        if (_screenState.value.isCheckingAuth) return
        _screenState.value = _screenState.value.copy(isCheckingAuth = true)
        showToast("正在向抖音验证真实账号信息...")
        scope.launch {
            try {
                val res = dedupEngine.verifyRealAccount(webBridge)
                val title = if (res.health == CookieHealth.VALID) "登录态有效：@${res.nickname}" else "登录态校验：${res.health.label}"
                _screenState.value = _screenState.value.copy(infoDialogTitle = title, infoDialogBody = res.detailMessage)
            } finally {
                _screenState.value = _screenState.value.copy(isCheckingAuth = false)
            }
        }
    }
    fun dismissUpdateDialog() { _screenState.value = _screenState.value.copy(availableUpdate = null, isDownloadingUpdate = false, updateProgress = 0) }
    fun startUpdateDownload(ctx: Context, httpClient: OkHttpClient) {
        val info = _screenState.value.availableUpdate ?: return
        if (_screenState.value.isDownloadingUpdate) return
        _screenState.value = _screenState.value.copy(isDownloadingUpdate = true, updateProgress = 0)
        scope.launch {
            val res = PulsoUpdater.downloadApk(ctx, httpClient, info) { pct ->
                _screenState.value = _screenState.value.copy(updateProgress = pct)
            }
            res.onSuccess { file ->
                _screenState.value = _screenState.value.copy(isDownloadingUpdate = false, availableUpdate = null)
                PulsoUpdater.launchInstaller(ctx, file)
            }.onFailure { err ->
                _screenState.value = _screenState.value.copy(isDownloadingUpdate = false)
                showToast("下载更新失败：${err.message ?: "请稍后重试"}")
            }
        }
    }
    fun triggerLogUploadOrQr(ctx: Context, httpClient: OkHttpClient) {
        val report = PulsoDiagnostics.buildReport(ctx)
        val logsUrl = lanCookieServer.start(scope)?.let { lanCookieServer.buildLogsUrl() }
        _screenState.value = _screenState.value.copy(logsUrl = logsUrl, showLogsQr = true)
        scope.launch {
            val res = PulsoDiagnostics.uploadGithubIssue(httpClient, "", report)
            res.onSuccess { showToast("日志已上传：$it") }
                .onFailure { showToast("已开启局域网扫码导出日志（手机扫码可一键提交 Issue）") }
        }
    }

    fun handleBackPress(): Boolean {
        val s = _screenState.value
        if (s.infoDialogTitle != null) { dismissInfoDialog(); return true }
        if (s.availableUpdate != null) { dismissUpdateDialog(); return true }
        if (s.showQrLogin) { closeQrLogin(); return true }
        if (s.showExitDialog) { _screenState.value = s.copy(showExitDialog = false); return true }
        if (s.drawerOpen) { closeDrawer(); return true }
        if (s.seekBarActive) { _screenState.value = s.copy(seekBarActive = false); return true }
        if (s.activeSubFeedTitle != null) { return exitSubFeedIfActive() }
        _screenState.value = s.copy(showExitDialog = true)
        return true
    }

    fun dismissExitDialog() { _screenState.value = _screenState.value.copy(showExitDialog = false) }
    fun confirmExit() { _screenState.value = _screenState.value.copy(showExitDialog = false); onRequestExitApp() }
    fun switchChannel(ch: FeedChannel) { preferences.update { it.copy(activeChannel = ch) }; playerHost.pauseForBackground(); _screenState.value = _screenState.value.copy(items = emptyList(), currentIndex = 0, activeSubFeedTitle = null, playContext = PlayContext.FEED, feedError = null); closeDrawer(); showToast("已切换至「${ch.label}」"); loadMore(resetQueue = true) }
    fun manualRefreshPool() { dedupEngine.resetPoolForManualRefresh(preferences.settings.value.activeChannel); closeDrawer(); showToast("正在刷新推荐池..."); loadMore(resetQueue = true) }
    private var savedBaseSpeedBeforeTemp2x: Float = 1.0f

    fun toggleTempDoubleSpeed() {
        val st = _screenState.value
        if (st.isTempDoubleSpeed) {
            val restore = savedBaseSpeedBeforeTemp2x
            playerHost.applySpeed(restore)
            _screenState.value = st.copy(isTempDoubleSpeed = false)
            showToast("已恢复 ${if (restore == 1.0f) "1.0x" else "${restore}x"} 播放")
            PulsoDiagnostics.log("Action", "Temp2x OFF restore=$restore")
        } else {
            savedBaseSpeedBeforeTemp2x = preferences.settings.value.playbackSpeed
            playerHost.applySpeed(2.0f)
            _screenState.value = st.copy(isTempDoubleSpeed = true)
            showToast("已开启 2.0x 倍速（再次双击左键恢复）")
            PulsoDiagnostics.log("Action", "Temp2x ON base=$savedBaseSpeedBeforeTemp2x")
        }
    }

    fun resetTempDoubleSpeedIfActive() {
        if (_screenState.value.isTempDoubleSpeed) {
            playerHost.applySpeed(savedBaseSpeedBeforeTemp2x)
            _screenState.value = _screenState.value.copy(isTempDoubleSpeed = false)
        }
    }

    fun toggleLikeCurrentVideo(app: com.poixtig.pulso.PulsoApp) {
        val st = _screenState.value
        val cur = st.currentItem ?: return
        val targetLike = !cur.isLiked
        val newCount = (cur.likeCount + if (targetLike) 1L else -1L).coerceAtLeast(0L)
        val updatedItems = st.items.map {
            if (it.awemeId == cur.awemeId) it.copy(isLiked = targetLike, likeCount = newCount) else it
        }
        _screenState.value = st.copy(items = updatedItems)
        showToast(if (targetLike) "已点赞 ♥" else "已取消点赞")

        scope.launch {
            val res = com.poixtig.pulso.data.api.DouyinExploreApi.commitDigg(
                app.httpClient, app.webBridge, app.sessionManager, cur.awemeId, targetLike
            )
            if (!res.success) {
                // Rollback optimistic update
                val nowSt = _screenState.value
                val rolledBack = nowSt.items.map {
                    if (it.awemeId == cur.awemeId) it.copy(isLiked = cur.isLiked, likeCount = cur.likeCount) else it
                }
                _screenState.value = nowSt.copy(items = rolledBack)
                showToast(res.message.ifBlank { "点赞失败，已恢复原状态" })
            }
        }
    }

    fun stepLiquidGlassMode(delta: Int) {
        val all = com.poixtig.pulso.data.prefs.LiquidGlassMode.entries
        val curIdx = all.indexOf(preferences.settings.value.liquidGlassMode).coerceAtLeast(0)
        val next = all[(curIdx + delta + all.size) % all.size]
        preferences.update { it.copy(liquidGlassMode = next) }
        showToast("液态玻璃质感：${next.label}")
    }

    fun cyclePlaybackSpeed() {
        val list = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val cur = preferences.settings.value.playbackSpeed
        val next = list[(list.indexOfFirst { it == cur }.coerceAtLeast(0) + 1) % list.size]
        preferences.update { it.copy(playbackSpeed = next) }; playerHost.applySpeed(next); showToast("倍速：${next}x")
    }
    fun toggleAutoAdvance() { val n = !preferences.settings.value.autoAdvanceNext; preferences.update { it.copy(autoAdvanceNext = n) }; playerHost.applyAutoAdvance(n) }
    fun toggleShowPlayerStats() { val n = !preferences.settings.value.showPlayerStats; preferences.update { it.copy(showPlayerStats = n) }; showToast(if (n) "已开启极客播放信息浮窗" else "已关闭极客播放信息浮窗") }
    fun toggleSyncCloudHistory() { val n = !preferences.settings.value.syncCloudHistory; preferences.update { it.copy(syncCloudHistory = n) }; showToast(if (n) "已开启同步观看历史到抖音" else "已关闭同步观看历史") }
    fun togglePreloadEnabled() { val n = !preferences.settings.value.preloadEnabled; preferences.update { it.copy(preloadEnabled = n) }; if (!n) playerHost.prebufferManager.cancel() }
    fun togglePreloadCount() { preferences.update { it.copy(preloadCount = if (it.preloadCount == 1) 2 else 1) } }
    fun cycleQualityPref() { val list = VideoQualityPref.entries; val cur = preferences.settings.value.qualityPref; val next = list[(list.indexOf(cur) + 1) % list.size]; preferences.update { it.copy(qualityPref = next) }; showToast("画质偏好：${next.label}") }
    fun cycleCodecPref() { val list = VideoCodecPref.entries; val cur = preferences.settings.value.codecPref; val next = list[(list.indexOf(cur) + 1) % list.size]; preferences.update { it.copy(codecPref = next) }; showToast("视频编码：${next.label}") }
    fun toggleLandscapeOnly() { val next = !preferences.settings.value.landscapeOnly; preferences.update { it.copy(landscapeOnly = next) }; showToast(if (next) "已开启「仅看横屏视频」，将在下一批生效" else "已关闭竖屏屏蔽") }
    fun toggleMtkWorkaround() { preferences.update { it.copy(enableMtkSurfaceWorkaround = !it.enableMtkSurfaceWorkaround) } }
    fun toggleTextureViewFallback() { preferences.update { it.copy(useTextureViewFallback = !it.useTextureViewFallback) } }
    fun toggleMinimalTransitions() { preferences.update { it.copy(minimalTransitions = !it.minimalTransitions) } }
    fun toggleConfirmOnExit() { preferences.update { it.copy(confirmOnExit = !it.confirmOnExit) } }
    fun toggleRetentionDays() { preferences.update { it.copy(dedupRetentionDays = if (it.dedupRetentionDays == 30) 14 else 30) } }
    fun clearDedupHistory() { scope.launch(Dispatchers.IO) { val n = dedupEngine.clearAllHistory(); showToast("已清空 $n 条去重记录") } }
    fun cycleSleepTimer() {
        val opts = listOf(0, 30, 60, 90); val cur = preferences.settings.value.sleepTimerMinutes
        val next = opts[(opts.indexOf(cur).coerceAtLeast(0) + 1) % opts.size]
        preferences.update { it.copy(sleepTimerMinutes = next) }; sleepJob?.cancel()
        _screenState.value = _screenState.value.copy(sleepRemainingMinutes = next)
        if (next > 0) {
            showToast("定时关闭：$next 分钟")
            sleepJob = scope.launch {
                var rem = next
                while (rem > 0) { delay(60_000L); rem--; _screenState.value = _screenState.value.copy(sleepRemainingMinutes = rem) }
                playerHost.pauseForBackground(); onRequestExitApp()
            }
        } else showToast("已关闭定时休眠")
    }
    fun validateCookieNow() { scope.launch { showToast("登录态校验：${dedupEngine.refreshCookieHealth().label}") } }
    fun clearCookieToGuest() { preferences.update { it.copy(cookie = "", cachedNickname = "", cachedMaskedUid = "") }; scope.launch { dedupEngine.refreshCookieHealth(); showToast("已切访客态") } }
    fun importCookieFromLocalFile(ctx: Context) {
        scope.launch {
            lanCookieServer.importCookieFromLocalFile(ctx)
                .onSuccess { dedupEngine.refreshCookieHealth(); showToast("导入成功：${it.label}") }
                .onFailure { showToast(it.message ?: "导入失败") }
        }
    }
    fun onCookiePushedFromLan(h: CookieHealth) { scope.launch { dedupEngine.refreshCookieHealth(); showToast("收到局域网 Cookie：${h.label}") } }
    private fun revealHud() {
        _screenState.value = _screenState.value.copy(hudVisible = true); hudJob?.cancel()
        hudJob = scope.launch { delay(3_000L); if (!_screenState.value.drawerOpen && !_screenState.value.seekBarActive) _screenState.value = _screenState.value.copy(hudVisible = false) }
    }
    fun showToast(m: String) { _screenState.value = _screenState.value.copy(toastMessage = m); toastJob?.cancel(); toastJob = scope.launch { delay(2_600L); _screenState.value = _screenState.value.copy(toastMessage = null) } }
    private fun showSym(s: String) { _screenState.value = _screenState.value.copy(centerActionSymbol = s); symJob?.cancel(); symJob = scope.launch { delay(550L); _screenState.value = _screenState.value.copy(centerActionSymbol = null) } }
    private var wasPlayingBeforeStop = false
    private var historySyncJob: Job? = null
    private val syncedHistoryIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private var historySyncConsecutiveErrors = 0
    private var lastSyncedAwemeId = ""
    private var lastSyncedSeen95 = false

    fun scheduleCloudHistorySync(item: ShortVideoItem, feedApi: com.poixtig.pulso.data.api.DouyinFeedApi) {
        historySyncJob?.cancel()
        if (!preferences.settings.value.syncCloudHistory) return
        if (_screenState.value.dlnaCastActive) return
        if (historySyncConsecutiveErrors >= 5) return
        if (syncedHistoryIds.contains(item.awemeId)) return
        val preId = lastSyncedAwemeId
        val preSeen = lastSyncedSeen95
        historySyncJob = scope.launch(Dispatchers.IO) {
            delay(5_000L)
            val curId = _screenState.value.currentItem?.awemeId
            if (curId != item.awemeId || !playerHost.uiState.value.isPlaying || _screenState.value.dlnaCastActive) return@launch
            if (!syncedHistoryIds.add(item.awemeId)) return@launch
            val res = feedApi.reportWatchHistory(item.awemeId, item.authorUid, preId, preSeen)
            if (res.isSuccess) {
                historySyncConsecutiveErrors = 0
                lastSyncedAwemeId = item.awemeId
                val d = playerHost.uiState.value.durationMs.coerceAtLeast(1L)
                lastSyncedSeen95 = (playerHost.positionMs.value * 100L / d) >= 95L
            } else {
                historySyncConsecutiveErrors++
                if (historySyncConsecutiveErrors >= 5) {
                    PulsoDiagnostics.log("HistorySync", "Paused for session after 3 consecutive errors")
                }
            }
        }
    }

    fun onStart() {
        if (preferences.settings.value.dlnaCastEnabled) {
            dlnaReceiver.start()
            scope.launch { delay(300L); _screenState.value = _screenState.value.copy(dlnaStatusText = dlnaReceiver.statusSummary()) }
        } else {
            _screenState.value = _screenState.value.copy(dlnaStatusText = "已关闭")
        }
    }
    fun onResume() {
        val st = _screenState.value
        val shouldPlay = !st.isUserPaused && !st.drawerOpen && !st.searchScreenOpen && !st.showQrLogin
        wasPlayingBeforeStop = false
        scope.launch {
            delay(80L)
            playerHost.resumeForeground(shouldResumePlay = shouldPlay)
        }
    }
    fun onPause() {
        historySyncJob?.cancel()
        if (playerHost.uiState.value.isPlaying) wasPlayingBeforeStop = true
        playerHost.setScrubbingMode(false)
        playerHost.pauseForBackground()
    }
    fun onStop() {
        historySyncJob?.cancel()
        if (playerHost.uiState.value.isPlaying) wasPlayingBeforeStop = true
        playerHost.setScrubbingMode(false)
        playerHost.pauseForBackground()
        lanCookieServer.stop()
        dlnaReceiver.stop()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FeedPlayerScreen(viewModel: FeedViewModel, playerHost: SinglePlayerHost) {
    val screenState by viewModel.screenState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val diagnostic by viewModel.diagnostic.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val focusReq = remember { FocusRequester() }
    androidx.compose.runtime.CompositionLocalProvider(
        com.poixtig.pulso.ui.theme.LocalPulsoGlassMode provides settings.liquidGlassMode
    ) {
    BackHandler(enabled = true) {
        when {
            screenState.dlnaCastActive -> viewModel.exitDlnaCast()
            screenState.searchScreenOpen -> viewModel.closeSearchScreen()
            screenState.jingxuanOpen -> viewModel.closeJingxuanScreen()
            screenState.commentDrawerOpen -> viewModel.closeCommentDrawer()
            screenState.exploreTitle != null -> viewModel.dismissExploreDrawer()
            screenState.isUserPaused -> viewModel.togglePlayPause()
            else -> viewModel.handleBackPress()
        }
    }
        var cleanScreenMode by remember { mutableStateOf(false) }
    var shareDialogItem by remember { mutableStateOf<ShortVideoItem?>(null) }
    var fullDescDialogItem by remember { mutableStateOf<ShortVideoItem?>(null) }
    val curItemForSlides = screenState.currentItem
    var imageSlideIndex by remember(curItemForSlides?.awemeId) { mutableStateOf(0) }
    var imageSlideNonce by remember(curItemForSlides?.awemeId) { mutableStateOf(0) }
    val hasModalOverlay = (shareDialogItem != null) || (fullDescDialogItem != null) || screenState.drawerOpen || screenState.showExitDialog || screenState.showQrLogin || screenState.availableUpdate != null || screenState.infoDialogTitle != null || screenState.exploreTitle != null || screenState.commentDrawerOpen || screenState.searchScreenOpen || screenState.jingxuanOpen
    var menuQuickBarVisible by remember { mutableStateOf(false) }
    val jingxuanState = remember { PulsoJingxuanState() }
    LaunchedEffect(hasModalOverlay) {
        if (hasModalOverlay) menuQuickBarVisible = false
    }
    var menuQuickBarTouchNonce by remember { mutableStateOf(0) }
    var lastModalCloseMs by remember { mutableStateOf(0L) }
    LaunchedEffect(hasModalOverlay) {
        if (!hasModalOverlay) lastModalCloseMs = System.currentTimeMillis()
    }
    LaunchedEffect(screenState.currentItem?.awemeId) {
        menuQuickBarVisible = false
    }
    LaunchedEffect(menuQuickBarVisible, screenState.isUserPaused, menuQuickBarTouchNonce) {
        if (menuQuickBarVisible && !screenState.isUserPaused) {
            delay(6_000L)
            if (menuQuickBarVisible && !screenState.isUserPaused) {
                menuQuickBarVisible = false
                runCatching { focusReq.requestFocus() }
            }
        }
    }
    val isPausedQuickBar = !hasModalOverlay && (screenState.isUserPaused || menuQuickBarVisible) && playerState.errorMessage == null && screenState.feedError == null
    LaunchedEffect(hasModalOverlay, isPausedQuickBar) {
        if (!hasModalOverlay && !isPausedQuickBar) {
            runCatching { focusReq.requestFocus() }
        }
    }

    val cur = screenState.currentItem
    LaunchedEffect(cur?.awemeId, playerState.firstFrameRendered, playerState.isPlaying, settings.syncCloudHistory) {
        if (cur != null && playerState.firstFrameRendered && playerState.isPlaying && settings.syncCloudHistory && !screenState.dlnaCastActive) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            viewModel.scheduleCloudHistorySync(cur, app.feedApi)
        }
    }
    val tint = remember(cur?.awemeId) { AmbientColorExtractor.sideTintFor(cur?.awemeId.orEmpty()) }
    val keyScope = rememberCoroutineScope()
    val searchBtnFocus = remember { FocusRequester() }
    val resumeBtnFocus = remember { FocusRequester() }
    val topChannelFocus = remember { FocusRequester() }
    DisposableEffect(playerState.isPlaying) {
        val win = (ctx as? android.app.Activity)?.window
        if (playerState.isPlaying) win?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else win?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { win?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    var centerDownAt by remember { mutableStateOf(0L) }
    var centerLongFired by remember { mutableStateOf(false) }
    var centerHoldJob by remember { mutableStateOf<Job?>(null) }
    var lastLeftTapMs by remember { mutableStateOf(0L) }
    var leftHoldJob by remember { mutableStateOf<Job?>(null) }
    var leftSeeking by remember { mutableStateOf(false) }
    var lastRightTapMs by remember { mutableStateOf(0L) }
    var rightHoldJob by remember { mutableStateOf<Job?>(null) }
    var rightSeeking by remember { mutableStateOf(false) }
    var lastVertRepeatMs by remember { mutableStateOf(0L) }
    Box(
        Modifier.fillMaxSize()
            .background(Brush.horizontalGradient(listOf(tint, PulsoColors.Obsidian, PulsoColors.Obsidian, tint)))
            .onPreviewKeyEvent { ev ->
                val code = ev.nativeKeyEvent.keyCode
                if (ev.type == KeyEventType.KeyUp) {
                    if (!hasModalOverlay && !isPausedQuickBar && (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)) {
                        centerHoldJob?.cancel()
                        centerHoldJob = null
                        val fired = centerLongFired
                        centerLongFired = false
                        val heldMs = if (centerDownAt > 0L) System.currentTimeMillis() - centerDownAt else 0L
                        centerDownAt = 0L
                        if (!fired && heldMs in 1L..399L) {
                            viewModel.togglePlayPause()
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (!hasModalOverlay && !isPausedQuickBar && curItemForSlides?.isImagePost == true && code == KeyEvent.KEYCODE_DPAD_LEFT) {
                        val sz = curItemForSlides.imageUrls.size
                        if (sz > 1) {
                            imageSlideIndex = (imageSlideIndex - 1 + sz) % sz
                            imageSlideNonce++
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (!hasModalOverlay && !isPausedQuickBar && curItemForSlides?.isImagePost == true && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        val sz = curItemForSlides.imageUrls.size
                        if (sz > 1) {
                            imageSlideIndex = (imageSlideIndex + 1) % sz
                            imageSlideNonce++
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (!hasModalOverlay && !isPausedQuickBar && code == KeyEvent.KEYCODE_DPAD_LEFT) {
                        leftHoldJob?.cancel()
                        leftHoldJob = null
                        if (!leftSeeking) {
                            viewModel.seekStep(false, 0)
                        }
                        leftSeeking = false
                        return@onPreviewKeyEvent true
                    }
                    if (!hasModalOverlay && !isPausedQuickBar && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        rightHoldJob?.cancel()
                        rightHoldJob = null
                        if (!rightSeeking) {
                            viewModel.seekStep(true, 0)
                        }
                        rightSeeking = false
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (code == KeyEvent.KEYCODE_BACK) {
                    if (fullDescDialogItem != null) { fullDescDialogItem = null; return@onPreviewKeyEvent true }
                    if (shareDialogItem != null) { shareDialogItem = null; return@onPreviewKeyEvent true }
                    if (screenState.searchScreenOpen || screenState.commentDrawerOpen || screenState.jingxuanOpen) {
                        return@onPreviewKeyEvent false
                    }
                    if (screenState.exploreTitle != null) { viewModel.dismissExploreDrawer(); return@onPreviewKeyEvent true }
                    if (screenState.dlnaCastActive) { viewModel.exitDlnaCast(); return@onPreviewKeyEvent true }
                    if (isPausedQuickBar) {
                        if (menuQuickBarVisible && !screenState.isUserPaused) {
                            menuQuickBarVisible = false
                            runCatching { focusReq.requestFocus() }
                        } else {
                            menuQuickBarVisible = false
                            viewModel.togglePlayPause()
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (System.currentTimeMillis() - lastModalCloseMs < 250L) return@onPreviewKeyEvent true
                    return@onPreviewKeyEvent viewModel.handleBackPress()
                }
                if (code == KeyEvent.KEYCODE_MENU) {
                    if (screenState.exploreTitle != null || screenState.commentDrawerOpen || screenState.searchScreenOpen || screenState.jingxuanOpen || screenState.dlnaCastActive) return@onPreviewKeyEvent false
                    if (screenState.drawerOpen) {
                        viewModel.closeDrawer()
                        runCatching { focusReq.requestFocus() }
                        return@onPreviewKeyEvent true
                    }
                    if (isPausedQuickBar) {
                        menuQuickBarVisible = false
                        if (screenState.isUserPaused) viewModel.togglePlayPause()
                        runCatching { focusReq.requestFocus() }
                    } else {
                        menuQuickBarVisible = true
                        menuQuickBarTouchNonce++
                    }
                    return@onPreviewKeyEvent true
                }
                if (hasModalOverlay) return@onPreviewKeyEvent false
                if (isPausedQuickBar) {
                    if (menuQuickBarVisible && !screenState.isUserPaused) menuQuickBarTouchNonce++
                    // Let all D-Pad & OK keys flow natively to QuickPauseActionBar so every button is 100% focusable & clickable!
                    return@onPreviewKeyEvent false
                }
                when (code) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) viewModel.togglePlayPause()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (screenState.dlnaCastActive) return@onPreviewKeyEvent true
                        val rep = ev.nativeKeyEvent.repeatCount
                        val now = System.currentTimeMillis()
                        if (rep == 0 || now - lastVertRepeatMs >= 480L) { lastVertRepeatMs = now; viewModel.nextVideo() }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (screenState.dlnaCastActive) return@onPreviewKeyEvent true
                        val rep = ev.nativeKeyEvent.repeatCount
                        val now = System.currentTimeMillis()
                        if (rep == 0 || now - lastVertRepeatMs >= 480L) { lastVertRepeatMs = now; viewModel.previousVideo() }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            centerDownAt = System.currentTimeMillis()
                            centerLongFired = false
                            centerHoldJob?.cancel()
                            // Pure OK = Play/Pause (no accidental long-press comment trigger)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (curItemForSlides?.isImagePost == true) return@onPreviewKeyEvent true
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            rightSeeking = false
                            rightHoldJob?.cancel()
                            rightHoldJob = keyScope.launch {
                                delay(220L)
                                rightSeeking = true
                                var tick = 0
                                while (true) {
                                    viewModel.seekStep(true, tick)
                                    tick++
                                    delay(110L)
                                }
                            }
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (curItemForSlides?.isImagePost == true) return@onPreviewKeyEvent true
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            leftSeeking = false
                            leftHoldJob?.cancel()
                            leftHoldJob = keyScope.launch {
                                delay(220L)
                                leftSeeking = true
                                var tick = 0
                                while (true) {
                                    viewModel.seekStep(false, tick)
                                    tick++
                                    delay(110L)
                                }
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        val ratio = (if (playerState.videoHeight > 0) playerState.videoWidth.toFloat() / playerState.videoHeight else 9f / 16f).coerceIn(0.42f, 2.4f)
        val isPortraitVideo = ratio < 1.15f
        val rawCommentShift by animateDpAsState(
            targetValue = if (screenState.commentDrawerOpen) 380.dp else 0.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 340f),
            label = "tvos_comment_shift"
        )
        val commentRightShift = rawCommentShift.coerceAtLeast(0.dp)
        val pauseVideoScale by animateFloatAsState(
            targetValue = if (isPausedQuickBar) 0.985f else 1.0f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 320f),
            label = "tvos_pause_scale"
        )
        var showIntroHud by remember(cur?.awemeId) { mutableStateOf(true) }
        LaunchedEffect(cur?.awemeId) {
            showIntroHud = true
            delay(4_200L)
            showIntroHud = false
        }

        // Pure Douyin Default Dark Backdrop (#161823) — ZERO stretched cover background!
        val bgCoverUrl = cur?.coverUrl.orEmpty()
        Box(Modifier.fillMaxSize().background(Color(0xFF161823)))

        LaunchedEffect(cur?.awemeId, imageSlideIndex, imageSlideNonce, screenState.isUserPaused, hasModalOverlay) {
            val item = cur ?: return@LaunchedEffect
            if (!item.isImagePost || item.imageUrls.size <= 1) return@LaunchedEffect
            val nextImg = item.imageUrls[(imageSlideIndex + 1) % item.imageUrls.size]
            ctx.imageLoader.enqueue(
                ImageRequest.Builder(ctx).data(nextImg).size(1920, 1080)
                    .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build()
            )
            if (screenState.isUserPaused || hasModalOverlay) return@LaunchedEffect
            delay(3800L)
            imageSlideIndex = (imageSlideIndex + 1) % item.imageUrls.size
        }

        Box(Modifier.fillMaxSize().padding(end = commentRightShift).graphicsLayer(scaleX = pauseVideoScale, scaleY = pauseVideoScale)) {
            val surfaceMod = if (ratio < 16f / 9f) Modifier.align(Alignment.Center).fillMaxHeight().aspectRatio(ratio)
                else Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(ratio)
            Box(surfaceMod.focusRequester(focusReq).focusable()) {
                if (settings.useTextureViewFallback) {
                    AndroidView(factory = { ctx -> TextureView(ctx).also { playerHost.exoPlayer.setVideoTextureView(it) } },
                        onRelease = { playerHost.exoPlayer.clearVideoTextureView(it) }, modifier = Modifier.fillMaxSize())
                } else {
                    AndroidView(factory = { ctx -> SurfaceView(ctx).also { playerHost.exoPlayer.setVideoSurfaceView(it) } },
                        onRelease = { playerHost.exoPlayer.clearVideoSurfaceView(it) }, modifier = Modifier.fillMaxSize())
                }
                // Image-post full-screen carousel overlay (low-memory Coil RGB_565 1080p cap + fallback)
                if (cur?.isImagePost == true && cur.imageUrls.isNotEmpty()) {
                    val safeIdx = imageSlideIndex.coerceIn(0, cur.imageUrls.lastIndex)
                    val slideUrl = cur.imageUrls[safeIdx]
                    var useFallbackCover by remember(slideUrl) { mutableStateOf(false) }
                    val activeImgUrl = if (useFallbackCover && cur.coverUrl.isNotBlank()) cur.coverUrl else slideUrl
                    val slideReq = remember(activeImgUrl) {
                        ImageRequest.Builder(ctx).data(activeImgUrl).size(1920, 1080)
                            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(160).build()
                    }
                    Box(Modifier.fillMaxSize().background(Color(0xFF161823)), contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = slideReq,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            onError = { if (!useFallbackCover) useFallbackCover = true },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (cur.imageUrls.size > 1) {
                            Box(
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp)
                                    .background(Color(0xB80E1013), RoundedCornerShape(999.dp))
                                    .border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 14.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    "${safeIdx + 1} / ${cur.imageUrls.size} · 左右键翻页",
                                    color = Color(0xE6FFFFFF),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                // Instant-snap cover curtain (0ms entry, silky 180ms melt into live first frame!)
                AnimatedVisibility(
                    visible = cur?.isImagePost != true && !playerState.firstFrameRendered && bgCoverUrl.isNotBlank(),
                    enter = EnterTransition.None,
                    exit = fadeOut(tween(180)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val coverReq = remember(bgCoverUrl) {
                        ImageRequest.Builder(ctx).data(bgCoverUrl).size(540, 960).bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                    }
                    AsyncImage(model = coverReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }

        // Danmaku layer strictly above Video SurfaceView, shifting in lockstep with commentRightShift!
        Box(Modifier.fillMaxSize().padding(end = commentRightShift)) {
        cur?.let { item ->
            PulsoDanmakuOverlay(
                awemeId = item.awemeId,
                durationMs = if (playerState.durationMs > 0L) playerState.durationMs else item.durationMs,
                firstFrameRendered = playerState.firstFrameRendered,
                exoPlayer = playerHost.exoPlayer,
                enabled = settings.danmakuEnabled && !cleanScreenMode && !screenState.dlnaCastActive,
                isPlaying = playerState.isPlaying,
                opacity = settings.danmakuOpacity,
                areaRatio = settings.danmakuAreaRatio,
                fontSizeSp = settings.danmakuFontSizeSp,
                speedLevel = settings.danmakuSpeedLevel,
                dedupEnabled = settings.danmakuDedupEnabled,
                mergeCount = settings.danmakuMergeCount,
                offsetMs = settings.danmakuOffsetMs
            )
        }
        LaunchedEffect(cur?.awemeId) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            viewModel.scheduleSmartPrefetch(app, cur)
            // Pre-warm next 2 video covers into Coil memory cache for truly instant zero-black-flash transitions
            val curI = screenState.currentIndex
            val loader = ctx.imageLoader
            for (off in 1..3) {
                val cUrl = screenState.items.getOrNull(curI + off)?.coverUrl.orEmpty()
                if (cUrl.isNotBlank()) {
                    loader.enqueue(
                        ImageRequest.Builder(ctx).data(cUrl).size(540, 960)
                            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build()
                    )
                }
            }
        }
        }

        val isBlockingFeedLoad = screenState.isLoadingFeed && (screenState.items.isEmpty() || !playerState.firstFrameRendered)
        val isSceneASwitching = !(playerState.isPlaying && !playerState.isBuffering && playerState.firstFrameRendered) && (isBlockingFeedLoad || (!playerState.firstFrameRendered && playerState.isBuffering))
        val isSceneBPlayingBuffer = !isSceneASwitching && playerState.firstFrameRendered && playerState.isBuffering
        var showDelayedSwitchLoader by remember { mutableStateOf(false) }
        LaunchedEffect(isSceneASwitching) {
            if (isSceneASwitching) { delay(450L); showDelayedSwitchLoader = true } else showDelayedSwitchLoader = false
        }
        var showDelayedBufLoader by remember { mutableStateOf(false) }
        LaunchedEffect(isSceneBPlayingBuffer, screenState.seekBarActive) {
                  if (isSceneBPlayingBuffer && !screenState.seekBarActive) { delay(450L); showDelayedBufLoader = true } else showDelayedBufLoader = false
        }
        var liveBufBytesPerSec by remember { mutableStateOf(0L) }
        LaunchedEffect(showDelayedBufLoader, showDelayedSwitchLoader) {
            if (showDelayedBufLoader || showDelayedSwitchLoader) {
                while (true) {
                    liveBufBytesPerSec = playerHost.sampleRealtimeSpeed()
                    delay(600L)
                }
            } else {
                liveBufBytesPerSec = 0L
            }
        }
        val bufSpeedText = when {
            liveBufBytesPerSec >= 1_048_576L -> " · %.1f MB/s".format(liveBufBytesPerSec / 1_048_576.0)
            liveBufBytesPerSec >= 1024L -> " · ${liveBufBytesPerSec / 1024L} KB/s"
            else -> ""
        }
        AnimatedVisibility(visible = showDelayedBufLoader && !screenState.seekCapsuleVisible && cur?.isImagePost != true, enter = fadeIn(tween(220)), exit = fadeOut(tween(180)), modifier = Modifier.align(Alignment.Center)) {
            Row(Modifier.background(Color(0xB80E1013), RoundedCornerShape(18.dp)).border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PulsoNetworkBufferLoader(size = 20.dp)
                Text("缓冲中$bufSpeedText", color = PulsoColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        } 
        AnimatedVisibility(visible = showDelayedSwitchLoader && cur?.isImagePost != true, enter = fadeIn(tween(220)), exit = fadeOut(tween(180)), modifier = Modifier.align(Alignment.Center)) {
            Box(Modifier.background(Color(0x9E0E1013), RoundedCornerShape(16.dp)).border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                PulsoMiniLoader(size = 34.dp)
            }
        }
        // Centered compact seek animation HUD (aligned with Brio, zero bottom-center yellow timestamp)
        AnimatedVisibility(
            visible = !isSceneASwitching && screenState.seekCapsuleVisible,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.90f, animationSpec = spring(0.84f, 480f)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.92f, animationSpec = tween(140)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val totalD = (if (playerState.durationMs > 0L) playerState.durationMs else (cur?.durationMs ?: 0L)).coerceAtLeast(1L)
            val dispPos = (if (screenState.seekPreviewMs >= 0L) screenState.seekPreviewMs else playerHost.positionMs.value).coerceIn(0L, totalD)
            val ratio = (dispPos.toFloat() / totalD.toFloat()).coerceIn(0f, 1f)
            Column(
                Modifier.background(Color(0xD810131A), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (screenState.seekForward) "▸▸ 快进" else "◂◂ 快退",
                        color = Color(0xFF7CE8FF),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(formatMs(dispPos), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("/ ${formatMs(totalD)}", color = Color(0x99FFFFFF), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Box(Modifier.width(220.dp).height(4.dp).clip(RoundedCornerShape(999.dp)).background(Color(0x38FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(ratio).background(Color(0xFF7CE8FF), RoundedCornerShape(999.dp)))
                }
            }
        }


        // Unified vector Play/Pause center indicator (zero Emoji)
        val showPausedBadge = false
        val showPlayPulse = false
        AnimatedVisibility(
            visible = showPausedBadge || showPlayPulse,
            enter = fadeIn() + scaleIn(initialScale = 0.86f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                Modifier.size(52.dp).background(Color(0xA60E1013), RoundedCornerShape(16.dp)).border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (showPlayPulse) PlayVectorIcon(PulsoColors.TextPrimary.copy(alpha = 0.94f), 24.dp)
                else PauseVectorIcon(PulsoColors.TextPrimary.copy(alpha = 0.88f), 24.dp)
            }
        }

        if (settings.showClockCapsule && !cleanScreenMode && settings.detailDisplayMode != com.poixtig.pulso.data.prefs.DetailDisplayMode.CLEAN && !hasModalOverlay && !isPausedQuickBar) {
            PulsoClockCapsule(modifier = Modifier.align(Alignment.TopEnd).padding(end = 36.dp, top = 34.dp))
        }
        val showLandscapeLoadingOrSeek = !isPortraitVideo && (isSceneASwitching || isSceneBPlayingBuffer || screenState.seekBarActive)
        val allowDetailsByMode = when (settings.detailDisplayMode) {
            com.poixtig.pulso.data.prefs.DetailDisplayMode.CLEAN -> false
            com.poixtig.pulso.data.prefs.DetailDisplayMode.ALWAYS_SHOW -> true
            com.poixtig.pulso.data.prefs.DetailDisplayMode.AUTO_HIDE -> (showIntroHud || screenState.hudVisible || showLandscapeLoadingOrSeek)
        }
        AnimatedVisibility(visible = !cleanScreenMode && !screenState.commentDrawerOpen && !screenState.dlnaCastActive && allowDetailsByMode && !isPausedQuickBar && cur != null, enter = fadeIn(tween(260)), exit = fadeOut(tween(340)), modifier = Modifier.fillMaxSize()) {
            val v = cur ?: return@AnimatedVisibility
            Box(Modifier.fillMaxSize()) {
                if (!isPortraitVideo) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(176.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0E1013)))))
                }
                if (!isPausedQuickBar) {
                    Row(Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 36.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ObsidianCapsule(screenState.activeSubFeedTitle?.let { "$it · 返回键回推荐" } ?: settings.activeChannel.label, accentDot = true)
                        if (diagnostic.cookieHealth != CookieHealth.VALID) ObsidianCapsule(diagnostic.cookieHealth.label)
                        if (screenState.sleepRemainingMinutes > 0) ObsidianCapsule("定时 ${screenState.sleepRemainingMinutes}m")
                    }
                }
                val leftInfoMod = if (isPortraitVideo) {
                    Modifier.align(Alignment.BottomStart).width(292.dp).padding(start = 32.dp, bottom = 44.dp)
                } else {
                    Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 44.dp, end = 140.dp)
                }
                Column(leftInfoMod) {
                    if (isPausedQuickBar && screenState.activeSubFeedTitle != null) {
                        ObsidianCapsule("${screenState.activeSubFeedTitle} · 返回键回推荐", accentDot = true)
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("@${v.authorName}", color = PulsoColors.TextPrimary, fontSize = if (isPortraitVideo) 20.sp else 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        val pub = formatPublishTime(v.createTimeSec)
                        if (pub.isNotBlank()) Text("· $pub", color = PulsoColors.TextMuted, fontSize = 12.sp)
                    }
                    if (v.desc.isNotBlank()) {
                        Spacer(Modifier.height(5.dp))
                        Text(v.desc, color = PulsoColors.TextSecondary, fontSize = if (isPortraitVideo) 14.sp else 16.sp, lineHeight = if (isPortraitVideo) 19.sp else 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (v.desc.length > 48) {
                            Text("按确认键查看完整简介", color = Color(0x88FFFFFF), fontSize = 11.sp)
                        }
                    }
                    if (v.mixId.isNotBlank() || v.mixName.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        var mixFocused by remember { mutableStateOf(false) }
                        Row(
                            Modifier
                                .onFocusChanged { mixFocused = it.isFocused }
                                .focusable()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0 && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                        val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
                                        viewModel.openCurrentMixVideos(app); true
                                    } else false
                                }
                                .background(if (mixFocused) PulsoColors.ItemFocused else Color(0x18FFFFFF), RoundedCornerShape(8.dp))
                                .border(1.dp, if (mixFocused) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("合集", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(v.mixName.ifBlank { "查看剧集" }, color = PulsoColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("›", color = PulsoColors.TextMuted, fontSize = 13.sp)
                        }
                    }
                    if (settings.playbackSpeed != 1.0f) {
                        Spacer(Modifier.height(6.dp))
                        ObsidianCapsule("${settings.playbackSpeed}x")
                    }
                }
                // Unified right-side frameless Author Avatar + Interaction Stats (100% synced fade, safely above progress bar!)
                Column(
                    Modifier.align(Alignment.BottomEnd).padding(end = 34.dp, bottom = 104.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        Modifier.size(42.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC161823), CircleShape)
                            .border(1.5.dp, Color(0xCCFFFFFF), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (v.authorAvatarUrl.isNotBlank()) {
                            val avReq = remember(v.authorAvatarUrl) {
                                ImageRequest.Builder(ctx).data(v.authorAvatarUrl).size(96, 96)
                                    .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                            }
                            AsyncImage(model = avReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Text(v.authorName.take(1).ifBlank { "抖" }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    FramelessStatItem(label = formatCount(v.likeCount)) {
                        HeartVectorIcon(color = if (v.isLiked) Color(0xFFFE2C55) else Color(0xE8FFFFFF), filled = v.isLiked, size = 24.dp)
                    }
                    FramelessStatItem(label = formatCount(v.commentCount)) {
                        CommentVectorIcon(color = Color(0xE8FFFFFF), filled = false, size = 24.dp)
                    }
                    FramelessStatItem(label = formatCount(v.collectCount)) {
                        StarVectorIcon(color = if (v.isCollected) Color(0xFFFFD046) else Color(0xE8FFFFFF), filled = v.isCollected, size = 24.dp)
                    }
                    FramelessStatItem(label = formatCount(v.shareCount)) {
                        ShareVectorIcon(color = Color(0xE8FFFFFF), size = 24.dp)
                    }
                }
                if (false) Column(
                    Modifier.align(Alignment.BottomEnd).padding(end = 34.dp, bottom = 86.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    // Author real avatar (clickable -> Author Profile)
                    var avFocused by remember { mutableStateOf(false) }
                    Box(
                        Modifier.size(48.dp)
                            .graphicsLayer { val sc = if (avFocused) 1.12f else 1f; scaleX = sc; scaleY = sc }
                            .clip(CircleShape)
                            .background(Color(0xFF222533), CircleShape)
                            .border(if (avFocused) 2.2.dp else 1.5.dp, if (avFocused) Color.White else Color(0x55FFFFFF), CircleShape)
                            .onFocusChanged { avFocused = it.isFocused }
                            .focusable()
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0 && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
                                    viewModel.openCurrentAuthorVideos(app)
                                    true
                                } else false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (v.authorAvatarUrl.isNotBlank()) {
                            val avReq = remember(v.authorAvatarUrl) {
                                ImageRequest.Builder(ctx).data(v.authorAvatarUrl).size(96, 96)
                                    .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                            }
                            AsyncImage(model = avReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Text(v.authorName.take(1).ifBlank { "抖" }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    // Native Douyin solid white Like count (zero dark circle backdrop!)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            HeartVectorIcon(Color.White, filled = true, size = 28.dp)
                        }
                        Text(formatCount(v.likeCount), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    // Solid white Comment (focusable -> opens Comment Drawer)
                    RightRailActionItem(
                        label = if (v.commentCount > 0L) formatCount(v.commentCount) else "评论",
                        onClick = { val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.openCommentDrawer(app) }
                    ) { CommentVectorIcon(Color.White, filled = true, size = 28.dp) }
                    // Solid white Collect count (always shown, zero dark backdrop!)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            StarVectorIcon(Color.White, filled = true, size = 28.dp)
                        }
                        Text(if (v.collectCount > 0L) formatCount(v.collectCount) else "收藏", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    // Solid white Share count + QR Share dialog
                    RightRailActionItem(
                        label = if (v.shareCount > 0L) formatCount(v.shareCount) else "分享",
                        onClick = { shareDialogItem = v }
                    ) { ShareVectorIcon(Color.White, size = 26.dp) }
                    // Right rail kept strictly clean to native 5 items (Avatar, Like, Comment, Collect, Share)
                }
            }
        }

        val rawDur = if (playerState.durationMs > 0L) playerState.durationMs else (cur?.durationMs ?: 0L)
        val showBottomProgress = !isPausedQuickBar && !screenState.commentDrawerOpen && !screenState.seekCapsuleVisible && (screenState.hudVisible || isSceneBPlayingBuffer)
        if (cur != null) {
            ScopedBottomProgressBar(
                visible = showBottomProgress,
                positionFlow = playerHost.positionMs,
                seekPreviewMs = screenState.seekPreviewMs,
                rawDur = rawDur,
                seekBarActive = screenState.seekBarActive,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        val err = playerState.errorMessage ?: screenState.feedError
        if (err != null) {
            Box(Modifier.align(Alignment.Center).background(Color(0xE614171E), RoundedCornerShape(10.dp)).border(1.dp, PulsoColors.BorderHairline, RoundedCornerShape(10.dp)).padding(24.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(err, color = PulsoColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text("按确认键重试 · 暂停后点击右下角「设置」查看诊断", color = PulsoColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }
        val inSub = screenState.playContext != PlayContext.FEED
        val effUp = settings.autoplayMode == com.poixtig.pulso.data.prefs.AutoplayMode.UP && inSub
        val nextPreviewItem = if (effUp) screenState.items.getOrNull(screenState.currentIndex - 1) else screenState.items.getOrNull(screenState.currentIndex + 1)
        if (!hasModalOverlay && !screenState.dlnaCastActive && !isPausedQuickBar && !screenState.autoplayCancelledForCurrent && settings.autoplayMode != com.poixtig.pulso.data.prefs.AutoplayMode.OFF && playerState.isPlaying && nextPreviewItem != null && rawDur > 5_000L) {
            ScopedAutoplayPreviewPill(
                positionFlow = playerHost.positionMs,
                rawDur = rawDur,
                dirText = if (effUp) "即将向上连播" else "即将连播",
                nextTitle = nextPreviewItem.desc.take(16).ifBlank { "@${nextPreviewItem.authorName}" },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 112.dp, bottom = 46.dp)
            )
        }
        if (screenState.isTempDoubleSpeed && !isPausedQuickBar && !hasModalOverlay) {
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 26.dp)
                    .background(Color(0xCC12161E), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(6.dp).background(Color.White, CircleShape))
                Text("2.0x 倍速中 · 双击左键恢复", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        // Top-right standalone native magnifying glass Search icon
        if (screenState.dlnaCastActive) {
            Row(
                Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 34.dp)
                    .background(Color(0xCC12161E), RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.size(7.dp).background(Color(0xFF34D399), CircleShape))
                Text("原生投屏中 · ${screenState.dlnaCastTitle.take(24)} · 按返回退出", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Share QR Dialog (scan with phone to open/share original Douyin video)
        shareDialogItem?.let { sv ->
            val shareUrl = "https://www.douyin.com/video/${sv.awemeId}"
            val closeFocus = remember { FocusRequester() }
            LaunchedEffect(sv.awemeId) { runCatching { closeFocus.requestFocus() } }
            Box(Modifier.fillMaxSize().background(Color(0xB8000000)), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.width(360.dp)
                        .background(Color(0xF51B1C24), RoundedCornerShape(16.dp))
                        .border(1.dp, PulsoColors.BorderHairline, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("扫码分享 / 手机打开", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    com.poixtig.pulso.ui.drawer.QrCodeCanvas(content = shareUrl, size = 168.dp)
                    Text("@${sv.authorName} · ${sv.desc.take(28).ifBlank { "抖音视频" }}", color = PulsoColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(shareUrl, color = PulsoColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    var cf by remember { mutableStateOf(false) }
                    Box(
                        Modifier.focusRequester(closeFocus)
                            .background(if (cf) PulsoColors.ItemFocused else PulsoColors.ItemIdle, RoundedCornerShape(999.dp))
                            .border(1.5.dp, if (cf) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(999.dp))
                            .onFocusChanged { cf = it.isFocused }.focusable()
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK)) {
                                    shareDialogItem = null; true
                                } else false
                            }
                            .padding(horizontal = 28.dp, vertical = 8.dp)
                    ) { Text("关闭", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        // Apple tvOS Frameless Top Channel Bar (zero outer box cage!)
        AnimatedVisibility(
            visible = isPausedQuickBar && !screenState.dlnaCastActive && cur != null,
            enter = fadeIn(tween(220)) + slideInVertically(animationSpec = spring(0.86f, 360f)) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(animationSpec = tween(180)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
        ) {
            val downToBarMod = Modifier.onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    runCatching { resumeBtnFocus.requestFocus() }; true
                } else false
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xB8080A0E), Color.Transparent)))
                    .padding(start = 44.dp, end = 44.dp, top = 26.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChannelSquareTab("推荐", selected = (settings.activeChannel == FeedChannel.RECOMMEND), modifier = downToBarMod.then(if (settings.activeChannel == FeedChannel.RECOMMEND) Modifier.focusRequester(topChannelFocus) else Modifier)) { menuQuickBarVisible = false; viewModel.switchChannel(FeedChannel.RECOMMEND) }
                ChannelSquareTab("关注", selected = (settings.activeChannel == FeedChannel.FOLLOW), modifier = downToBarMod.then(if (settings.activeChannel == FeedChannel.FOLLOW) Modifier.focusRequester(topChannelFocus) else Modifier)) { menuQuickBarVisible = false; viewModel.switchChannel(FeedChannel.FOLLOW) }
                ChannelSquareTab("精选", selected = (settings.activeChannel == FeedChannel.FEATURED || screenState.jingxuanOpen), modifier = downToBarMod.then(if (settings.activeChannel == FeedChannel.FEATURED) Modifier.focusRequester(topChannelFocus) else Modifier)) { menuQuickBarVisible = false; jingxuanState.activeChannel = FeedChannel.FEATURED; viewModel.openJingxuanScreen() }
                Box(Modifier.width(1.dp).height(18.dp).background(Color(0x33FFFFFF)))
                ChannelSquareTab("搜索", selected = false, modifier = downToBarMod.focusRequester(searchBtnFocus)) { menuQuickBarVisible = false; viewModel.openSearchScreen() }
            }
        }
        // Apple tvOS Frameless Bottom Scrim Control Bar
        AnimatedVisibility(
            visible = isPausedQuickBar && !screenState.dlnaCastActive && cur != null,
            enter = fadeIn(tween(220)) + slideInVertically(animationSpec = spring(0.88f, 360f)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(animationSpec = tween(180)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            val activeCur = cur ?: return@AnimatedVisibility
            QuickPauseActionBar(
                item = activeCur,
                isPlayingNow = playerState.isPlaying,
                activeSubFeedTitle = screenState.activeSubFeedTitle,
                playbackSpeed = settings.playbackSpeed,
                positionFlow = playerHost.positionMs,
                seekPreviewMs = screenState.seekPreviewMs,
                rawDur = rawDur,
                activeChannel = settings.activeChannel,
                cleanScreenMode = cleanScreenMode,
                danmakuEnabled = settings.danmakuEnabled,
                isTempDoubleSpeed = screenState.isTempDoubleSpeed,
                onSwitchChannel = { ch ->
                    menuQuickBarVisible = false
                    if (ch == com.poixtig.pulso.data.api.FeedChannel.FEATURED) {
                        jingxuanState.activeChannel = ch
                        viewModel.openJingxuanScreen()
                    } else {
                        viewModel.switchChannel(ch)
                    }
                },
                onToggleCleanScreen = { cleanScreenMode = !cleanScreenMode; viewModel.showToast(if (cleanScreenMode) "已开启清屏模式（暂停可关闭）" else "已关闭清屏模式") },
                showAutoplayDirection = screenState.playContext != PlayContext.FEED,
                autoplayShortLabel = settings.autoplayMode.shortLabel,
                resumeFocus = resumeBtnFocus,
                searchBtnFocus = searchBtnFocus,
                onResume = { menuQuickBarVisible = false; viewModel.togglePlayPause() },
                onComment = { menuQuickBarVisible = false; val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.openCommentDrawer(app) },
                onFullDesc = { fullDescDialogItem = activeCur },
                onAuthor = { menuQuickBarVisible = false; val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.openCurrentAuthorVideos(app) },
                onMix = { menuQuickBarVisible = false; val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.openCurrentMixVideos(app) },
                onSearch = { menuQuickBarVisible = false; viewModel.openSearchScreen() },
                onSettings = { menuQuickBarVisible = false; viewModel.openDrawer() },
                onCancelTemp2x = { viewModel.toggleTempDoubleSpeed() },
                onToggleDanmaku = { viewModel.toggleDanmaku() },
                onCycleAutoplay = { viewModel.cyclePlaybackSpeed() },
                onFocusUpToChannels = { runCatching { topChannelFocus.requestFocus() } },
                modifier = Modifier.fillMaxWidth()
            )
        }
        // Auto-sync comment drawer when video changes (manual or autoplay next)
        LaunchedEffect(cur?.awemeId, screenState.commentDrawerOpen) {
            if (screenState.commentDrawerOpen && cur != null) {
                delay(280L)
                val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
                viewModel.syncCommentDrawerForCurrent(app)
            }
        }
        // Periodic cache quota enforcement every 15 videos
        LaunchedEffect(screenState.currentIndex) {
            if (screenState.currentIndex > 0 && screenState.currentIndex % 15 == 0) {
                viewModel.enforceCacheQuota(ctx)
            }
        }
        // Full scrollable work description modal (triggered from Pause Bar "完整简介")
        fullDescDialogItem?.let { dItem ->
            val dScroll = rememberScrollState()
            val dFocus = remember { FocusRequester() }
            val dScope = rememberCoroutineScope()
            LaunchedEffect(dItem.awemeId) { delay(40); runCatching { dFocus.requestFocus() } }
            BackHandler(enabled = true) { fullDescDialogItem = null }
            Box(
                Modifier.fillMaxSize().background(Color(0xD80A0C12))
                    .focusRequester(dFocus)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_DOWN -> { dScope.launch { dScroll.animateScrollBy(220f) }; true }
                            KeyEvent.KEYCODE_DPAD_UP -> { dScope.launch { dScroll.animateScrollBy(-220f) }; true }
                            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                fullDescDialogItem = null; true
                            }
                            else -> true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.fillMaxWidth(0.70f).heightIn(max = 460.dp)
                        .pulsoTvOsGlass(RoundedCornerShape(22.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("@${dItem.authorName}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("上下键滚动 · 返回/确认关闭", color = Color(0x99FFFFFF), fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ObsidianCapsule(dItem.resolutionLabel)
                        ObsidianCapsule(dItem.codecLabel)
                        val pub = formatPublishTime(dItem.createTimeSec)
                        if (pub.isNotBlank()) ObsidianCapsule(pub)
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(dScroll)) {
                        Text(dItem.desc.ifBlank { "该作品暂无简介" }, color = Color(0xF2FFFFFF), fontSize = 16.sp, lineHeight = 26.sp)
                    }
                }
            }
        }
        // Apple tvOS silky slide + fade transition for Comment Drawer
        AnimatedVisibility(
            visible = screenState.commentDrawerOpen,
            enter = fadeIn(tween(240)) + slideInHorizontally(animationSpec = spring(0.86f, 340f)) { it },
            exit = fadeOut(tween(180)) + slideOutHorizontally(animationSpec = tween(220)) { it },
            modifier = Modifier.fillMaxSize()
        ) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            com.poixtig.pulso.ui.drawer.PulsoCommentDrawer(
                totalCount = screenState.commentTotalCount,
                comments = screenState.commentItems,
                isLoading = screenState.isLoadingComments,
                isLoadingMore = screenState.isLoadingMoreComments,
                hasMore = screenState.commentHasMore,
                error = screenState.commentError,
                replyThreads = screenState.commentReplyThreads,
                onLoadMore = { viewModel.loadMoreComments(app) },
                onRetry = { viewModel.openCommentDrawer(app) },
                onToggleReplies = { c -> viewModel.toggleCommentReplies(app, c) },
                onLoadMoreReplies = { c -> viewModel.loadMoreCommentReplies(app, c) },
                onDismiss = { viewModel.closeCommentDrawer() }
            )
        }
        LaunchedEffect(playerState.isHttpStatusError, cur?.awemeId) {
            if (playerState.isHttpStatusError && !screenState.dlnaCastActive && cur != null) {
                val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
                viewModel.recoverExpiredCurrentVideo(app)
            }
        }
        if (screenState.searchScreenOpen || screenState.playContext == PlayContext.SEARCH) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            Box(if (screenState.searchScreenOpen) Modifier.fillMaxSize() else Modifier.size(0.dp)) {
                com.poixtig.pulso.ui.search.PulsoSearchScreen(
                    visible = screenState.searchScreenOpen,
                    qualityPref = settings.qualityPref,
                    codecPref = settings.codecPref,
                    onSelectVideo = { list, idx, title -> viewModel.playFromSearch(list, idx, title) },
                    onSelectAuthor = { secUid, nick -> viewModel.openAuthorById(app, secUid, nick) },
                    onDismiss = { viewModel.closeSearchScreen() }
                )
            }
        }
        if (screenState.jingxuanOpen) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            Box(Modifier.fillMaxSize().pulsoLiquidGlassBackdrop(active = screenState.searchScreenOpen || screenState.drawerOpen)) {
            PulsoJingxuanScreen(
                app = app,
                state = jingxuanState,
                qualityPref = settings.qualityPref,
                codecPref = settings.codecPref,
                onPlayQueue = { list, idx, title ->
                    viewModel.playFromJingxuan(list, idx, title)
                },
                onOpenSearch = { viewModel.openSearchScreen() },
                onOpenSettings = { viewModel.openDrawer() },
                onToast = { viewModel.showToast(it) },
                onDismiss = { viewModel.closeJingxuanScreen() }
            )
            }
        }
        AnimatedVisibility(
            visible = screenState.drawerOpen,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = spring(0.86f, 380f)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.96f, animationSpec = tween(160)),
            modifier = Modifier.fillMaxSize()
        ) { PulsoSettingsDrawer(viewModel, screenState, settings, diagnostic) }
        if (screenState.showQrLogin) DouyinQrLoginDialog(onLoginSuccess = { ck -> val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.onQrLoginSuccess(ck, app.webBridge) }, onDismiss = { viewModel.closeQrLogin() })
        LaunchedEffect(Unit) {
            delay(5_000L)
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            viewModel.checkForUpdates(app.httpClient, manual = false)
            // Lazy-load WebView bridge strictly on demand (zero cold-start lag!)
        }
        screenState.availableUpdate?.let { uInfo -> UpdateDialog(uInfo, screenState.isDownloadingUpdate, screenState.updateProgress, onDownloadAndInstall = { val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.startUpdateDownload(ctx, app.httpClient) }, onDismiss = { viewModel.dismissUpdateDialog() }) }
        AnimatedVisibility(
            visible = screenState.showExitDialog,
            enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.92f, animationSpec = spring(0.84f, 450f)),
            exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.94f, animationSpec = tween(130)),
            modifier = Modifier.fillMaxSize()
        ) { ExitConfirmDialog({ viewModel.dismissExitDialog() }, { viewModel.confirmExit() }) }
        var cachedExploreTitle by remember { mutableStateOf("") }
        if (screenState.exploreTitle != null) cachedExploreTitle = screenState.exploreTitle!!
        AnimatedVisibility(
            visible = screenState.exploreTitle != null,
            enter = fadeIn(tween(180)) + slideInHorizontally(animationSpec = spring(0.88f, 460f)) { it / 2 } + scaleIn(initialScale = 0.96f, animationSpec = spring(0.88f, 460f)),
            exit = fadeOut(tween(140)) + slideOutHorizontally(animationSpec = tween(150)) { it / 2 } + scaleOut(targetScale = 0.97f, animationSpec = tween(150)),
            modifier = Modifier.fillMaxSize()
        ) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            com.poixtig.pulso.ui.drawer.PulsoExploreDrawer(title = screenState.exploreTitle ?: cachedExploreTitle, authorProfile = screenState.exploreAuthorProfile, isMixMode = screenState.exploreIsMix, currentAwemeId = cur?.awemeId.orEmpty(), items = screenState.exploreItems, isLoading = screenState.isLoadingExplore, isLoadingMore = screenState.isLoadingMoreExplore, isAutoLoading = screenState.isAutoLoadingExplore, isAutoLoadCapped = screenState.exploreAutoLoadCapped, hasMore = screenState.exploreHasMore, error = screenState.exploreError, autoplayModeLabel = settings.autoplayMode.label, autoplayActive = settings.autoplayMode != com.poixtig.pulso.data.prefs.AutoplayMode.OFF, onCycleAutoplayMode = { viewModel.stepAutoplayMode(1) }, onSelect = { list, i -> viewModel.playFromExplore(list, i) }, onLoadMore = { viewModel.loadMoreExplore(app) }, onRetry = { if (screenState.exploreIsMix) viewModel.openCurrentMixVideos(app) else viewModel.openCurrentAuthorVideos(app) }, onDismiss = { viewModel.dismissExploreDrawer() })
        }
        if (screenState.infoDialogTitle != null) InfoResultDialog(screenState.infoDialogTitle!!, screenState.infoDialogBody.orEmpty()) { viewModel.dismissInfoDialog() }
        // SmartTube-style compact Stats-for-Nerds HUD (zero overhead when disabled)
        if (settings.showPlayerStats && !isPausedQuickBar && !hasModalOverlay && cur != null) {
            var statsLine by remember { mutableStateOf("") }
            LaunchedEffect(cur.awemeId, settings.showPlayerStats) {
                while (true) {
                    val bps = playerHost.sampleRealtimeSpeed()
                    val spd = when {
                        bps >= 1_048_576L -> "%.1f MB/s".format(bps / 1_048_576.0)
                        bps >= 1024L -> "${bps / 1024L} KB/s"
                        else -> "0 KB/s"
                    }
                    val host = playerHost.currentLoadedHost().ifBlank { "-" }
                    val buf = "%.1fs".format(playerHost.bufferedAheadSec())
                    statsLine = "${playerState.videoWidth}×${playerState.videoHeight} · ${cur.codecLabel} · ${settings.playbackSpeed}x\nCDN: $host\n网速: $spd · 缓冲: $buf"
                    delay(1_000L)
                }
            }
            if (statsLine.isNotBlank()) {
                Box(
                    Modifier.align(Alignment.TopStart)
                        .padding(start = 24.dp, top = 74.dp)
                        .background(Color(0xAA0B0E14), RoundedCornerShape(10.dp))
                        .border(0.8.dp, Color(0x28FFFFFF), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(statsLine, color = Color(0xDD7CE8FF), fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        screenState.toastMessage?.let { msg ->
            Box(Modifier.align(Alignment.TopCenter).padding(top = 24.dp).background(Color(0xF212151B), RoundedCornerShape(8.dp)).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(8.dp)).padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(msg, color = PulsoColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ObsidianCapsule(text: String, accentDot: Boolean = false) {
    Row(Modifier.background(PulsoColors.SurfaceCapsule, RoundedCornerShape(6.dp)).border(1.dp, PulsoColors.BorderHairline, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (accentDot) { Box(Modifier.size(5.dp).background(Color(0xCCFFFFFF), CircleShape)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = PulsoColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ExitConfirmDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(340.dp).background(Color(0xF514171E), RoundedCornerShape(12.dp)).border(1.dp, PulsoColors.BorderHairline, RoundedCornerShape(12.dp)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("确认退出 Pulso？", color = PulsoColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DialogBtn("取消", false, Modifier.weight(1f).focusRequester(cancelFocus), onCancel)
                DialogBtn("确认退出", true, Modifier.weight(1f), onConfirm)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DialogBtn(label: String, danger: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        modifier.background(if (f) PulsoColors.ItemFocused else PulsoColors.SurfaceElevated, RoundedCornerShape(8.dp))
            .border(1.dp, if (f) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(8.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }.padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = PulsoColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

private fun formatCount(n: Long) = if (n >= 10_000L) String.format("%.1fw", n / 10_000f) else n.toString()
private fun formatMs(ms: Long): String { val s = (ms / 1000L).coerceAtLeast(0L); return String.format("%02d:%02d", s / 60, s % 60) }

private fun formatPublishTime(epochSec: Long): String {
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InfoResultDialog(title: String, body: String, onDismiss: () -> Unit) {
    val okFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { okFocus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xCC06080B)).onPreviewKeyEvent { ev ->
        if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onDismiss(); true } else false
    }, contentAlignment = Alignment.Center) {
        Column(Modifier.width(460.dp).background(Color(0xF513161D), RoundedCornerShape(999.dp)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp)).padding(26.dp)) {
            Text(title, color = PulsoColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Text(body, color = PulsoColors.TextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(20.dp))
            DialogBtn("知道了", false, Modifier.fillMaxWidth().focusRequester(okFocus), onDismiss)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopLeftSearchCircleButton(modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val s by animateFloatAsState(
        targetValue = if (f) 1.1f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "search_btn_scale"
    )
    Box(
        modifier = modifier
            .scale(s)
            .size(46.dp)
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .shadow(if (f) 16.dp else 8.dp, CircleShape)
            .background(if (f) PulsoColors.ItemFocusedWhite else PulsoColors.GlassSurface, CircleShape)
            .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x38FFFFFF), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            val tint = if (f) PulsoColors.TextOnWhite else Color.White
            val r = size.minDimension * 0.34f
            val cx = size.width * 0.42f
            val cy = size.height * 0.42f
            drawCircle(color = tint, radius = r, center = androidx.compose.ui.geometry.Offset(cx, cy), style = stroke)
            drawLine(
                color = tint,
                start = androidx.compose.ui.geometry.Offset(cx + r * 0.72f, cy + r * 0.72f),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.88f, size.height * 0.88f),
                strokeWidth = 2.4.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickPauseActionBar(
    item: ShortVideoItem,
    isPlayingNow: Boolean = false,
    activeSubFeedTitle: String?,
    playbackSpeed: Float,
    positionFlow: StateFlow<Long>,
    seekPreviewMs: Long,
    rawDur: Long,
    activeChannel: FeedChannel,
    cleanScreenMode: Boolean,
    danmakuEnabled: Boolean,
    isTempDoubleSpeed: Boolean,
    onSwitchChannel: (FeedChannel) -> Unit,
    onToggleCleanScreen: () -> Unit,
    showAutoplayDirection: Boolean,
    autoplayShortLabel: String,
    resumeFocus: FocusRequester,
    searchBtnFocus: FocusRequester,
    onResume: () -> Unit,
    onComment: () -> Unit,
    onFullDesc: () -> Unit = {},
    onAuthor: () -> Unit,
    onMix: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onCancelTemp2x: () -> Unit,
    onToggleDanmaku: () -> Unit,
    onCycleAutoplay: () -> Unit,
    onFocusUpToChannels: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val posMs by positionFlow.collectAsState()
    val livePosMs = if (seekPreviewMs >= 0L) seekPreviewMs else posMs
    val frac = (livePosMs.toFloat() / rawDur.coerceAtLeast(1L)).coerceIn(0f, 1f)
    LaunchedEffect(Unit) { delay(50); runCatching { resumeFocus.requestFocus() } }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0x8A0A0B0F), Color(0xE80A0B0F))
                )
            )
            .padding(start = 44.dp, end = 44.dp, top = 46.dp, bottom = 28.dp)
    ) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Brio-style Work Details Header (Avatar + Author + Time + Tags + Description)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC161823), CircleShape)
                        .border(1.5.dp, Color(0x44FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.authorAvatarUrl.isNotBlank()) {
                        val avReq = remember(item.authorAvatarUrl) {
                            ImageRequest.Builder(ctx).data(item.authorAvatarUrl).size(96, 96)
                                .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                        }
                        AsyncImage(model = avReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Text(item.authorName.take(1).ifBlank { "抖" }, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    "@${item.authorName}",
                    color = PulsoColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val pub = formatPublishTime(item.createTimeSec)
                if (pub.isNotBlank()) {
                    Text("· $pub", color = PulsoColors.TextMuted, fontSize = 12.sp)
                }
                Spacer(Modifier.width(4.dp))
                if (activeSubFeedTitle != null) {
                    ObsidianCapsule("$activeSubFeedTitle · 返回回推荐", accentDot = true)
                }
                if (item.mixName.isNotBlank()) {
                    ObsidianCapsule("合集 · ${item.mixName}", accentDot = true)
                }
                Text(
                    "${item.resolutionLabel} · ${item.codecLabel}${if (playbackSpeed != 1.0f) " · ${playbackSpeed}x" else ""}",
                    color = Color(0x88FFFFFF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (item.desc.isNotBlank()) {
                Text(
                    item.desc,
                    color = Color(0xF0FFFFFF),
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. Slim Playback Progress Bar + Timestamp
        if (rawDur > 0L) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.weight(1f).height(3.dp).background(PulsoColors.ProgressTrack, RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(frac).height(3.dp).background(PulsoColors.ProgressFill, RoundedCornerShape(2.dp)))
                }
                Text(
                    "${formatMs(livePosMs)} / ${formatMs(rawDur)}",
                    color = PulsoColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 3. Unified Single-Row Control Chips (DPAD_UP jumps deterministically to top-left channels!)
        Row(
            Modifier.fillMaxWidth().onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    onFocusUpToChannels(); true
                } else false
            },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                QuickBarChip(if (isPlayingNow) "暂停播放" else "继续播放", primary = true, modifier = Modifier.focusRequester(resumeFocus), onClick = onResume)
                Box(Modifier.width(1.dp).height(18.dp).background(Color(0x2EFFFFFF)))
                QuickBarChip(if (item.commentCount > 0L) "评论 ${formatCount(item.commentCount)}" else "评论", primary = false, modifier = Modifier, onClick = onComment)
                if (item.desc.isNotBlank()) QuickBarChip("完整简介", primary = false, modifier = Modifier, onClick = onFullDesc)
                if (item.authorId.isNotBlank()) QuickBarChip("作者主页", primary = false, modifier = Modifier, onClick = onAuthor)
                if (item.mixId.isNotBlank()) QuickBarChip("合集", primary = false, modifier = Modifier, onClick = onMix)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (isTempDoubleSpeed) QuickBarChip("恢复 1.0x", primary = false, modifier = Modifier, onClick = onCancelTemp2x)
                QuickBarChip("倍速 ${playbackSpeed}x", primary = false, modifier = Modifier, onClick = onCycleAutoplay)
                QuickBarChip("更多设置", primary = false, modifier = Modifier, onClick = onSettings)
            }
        }
    }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FramelessStatItem(label: String, icon: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        icon()
        if (label.isNotBlank()) {
            Text(label, color = Color(0xE8FFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ChannelSquareTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (f) 1.06f else 1f, spring(0.82f, 400f), label = "ch_sq_sc")
    val bg = when {
        f -> Color.White
        selected -> Color(0x28FFFFFF)
        else -> Color.Transparent
    }
    val fg = when {
        f -> Color(0xFF0E1015)
        selected -> Color.White
        else -> Color(0xB8FFFFFF)
    }
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(if (f) 10.dp else 0.dp, RoundedCornerShape(999.dp))
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .background(bg, RoundedCornerShape(999.dp))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (selected && !f) {
            Box(Modifier.size(5.dp).background(Color(0xFFFE2C55), CircleShape))
        }
        Text(label, color = fg, fontSize = 15.sp, fontWeight = if (f || selected) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickBarChip(label: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (f) 1.06f else 1.0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "qbar_chip_scale"
    )
    val bg = when {
        f -> Color.White
        primary -> Color(0x2BFFFFFF)
        else -> Color(0x18FFFFFF)
    }
    val fg = if (f) Color(0xFF0E1015) else Color(0xF0FFFFFF)
    Box(
        modifier = modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (f) 12.dp else 0.dp, RoundedCornerShape(999.dp))
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .background(bg, RoundedCornerShape(999.dp))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 15.sp, fontWeight = if (f) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ScopedBottomProgressBar(
    visible: Boolean,
    positionFlow: StateFlow<Long>,
    seekPreviewMs: Long,
    rawDur: Long,
    seekBarActive: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(120)), exit = fadeOut(tween(180)), modifier = modifier) {
        val posMs by positionFlow.collectAsState()
        val livePosMs = if (seekPreviewMs >= 0L) seekPreviewMs else posMs
        val frac = (livePosMs.toFloat() / rawDur.coerceAtLeast(1L)).coerceIn(0f, 1f)
        Column(Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 18.dp)) {
            if (rawDur > 0L) {
                Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), horizontalArrangement = Arrangement.End) {
                    Text("${formatMs(livePosMs)} / ${formatMs(rawDur)}", color = PulsoColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            val barH = if (seekBarActive) 6.dp else 2.5.dp
            Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth().height(barH).background(PulsoColors.ProgressTrack, RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth(frac).height(barH).background(PulsoColors.ProgressFill, RoundedCornerShape(3.dp)))
                }
                if (seekBarActive) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (frac > 0.005f) Spacer(Modifier.weight(frac.coerceIn(0.005f, 0.995f)))
                        Box(Modifier.size(12.dp).background(Color.White, CircleShape))
                        if (frac < 0.995f) Spacer(Modifier.weight((1f - frac).coerceIn(0.005f, 0.995f)))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ScopedAutoplayPreviewPill(
    positionFlow: StateFlow<Long>,
    rawDur: Long,
    dirText: String,
    nextTitle: String,
    modifier: Modifier = Modifier
) {
    val showPill by remember(positionFlow, rawDur) {
        positionFlow.map { pos -> pos > 0L && (rawDur - pos) in 200L..4_000L }.distinctUntilChanged()
    }.collectAsState(initial = false)
    AnimatedVisibility(visible = showPill, enter = fadeIn(tween(180)), exit = fadeOut(tween(180)), modifier = modifier) {
        Row(Modifier.background(Color(0xD812151C), RoundedCornerShape(12.dp)).border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(5.dp).background(Color.White, CircleShape))
            Text("$dirText：《$nextTitle》", color = PulsoColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RightRailActionItem(
    label: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.12f else 1f, spring(0.75f, Spring.StiffnessMediumLow), label = "rr_sc")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier.size(42.dp)
                .graphicsLayer { scaleX = sc; scaleY = sc }
                .background(if (f) PulsoColors.ItemFocused else Color.Transparent, CircleShape)
                .border(if (f) 1.5.dp else 0.dp, if (f) PulsoColors.BorderFocused else Color.Transparent, CircleShape)
                .onFocusChanged { f = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                        onClick(); true
                    } else false
                },
            contentAlignment = Alignment.Center
        ) { icon() }
        Text(label, color = if (f) Color.White else Color(0xDDFFFFFF), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
