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

class FeedViewModel(
    internal val dedupEngine: ThreeLayerDedupEngine,
    internal val playerHost: SinglePlayerHost,
    internal val preferences: PulsoPreferences,
    internal val lanCookieServer: LanCookieServer,
    internal val dlnaReceiver: com.poixtig.pulso.cast.PulsoDlnaCastReceiver,
    internal val scope: CoroutineScope,
    internal val onRequestExitApp: () -> Unit
) {
    internal val _screenState = MutableStateFlow(FeedScreenState())
    val screenState: StateFlow<FeedScreenState> = _screenState.asStateFlow()
    val playerState: StateFlow<PlayerUiState> = playerHost.uiState
    val settings: StateFlow<PulsoSettings> = preferences.settings
    val diagnostic: StateFlow<FeedFetchDiagnostic> = dedupEngine.diagnostic

    internal var hudJob: Job? = null
    internal var seekJob: Job? = null
    internal var toastJob: Job? = null
    internal var symJob: Job? = null
    internal var sleepJob: Job? = null
    internal var lastBackMs = 0L
    internal var pendingAdvanceAfterLoad = false
    internal var autoHealTriggered = false
    internal var lastSeekKeyMs = 0L
    internal var seekEnteredBuffering = false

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

    internal fun saveOutgoingPosition() {
        val outgoing = _screenState.value.currentItem ?: return
        val pos = playerHost.exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = playerHost.exoPlayer.duration.coerceAtLeast(0L)
        if (pos > 1_500L && (dur <= 0L || pos < dur - 3_000L)) {
            videoPosMemory[outgoing.awemeId] = pos
        } else if (dur > 0L && pos >= dur - 3_000L) {
            videoPosMemory.remove(outgoing.awemeId)
        }
    }

    internal fun playAt(index: Int, item: ShortVideoItem) {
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

    internal var pendingSeekTargetMs: Long = -1L
    internal var lastSeekCommitMs: Long = 0L
    internal var seekCommitJob: Job? = null

    internal var lastSeekDirection: Boolean? = null
    internal var exploreJob: Job? = null
    internal var exploreAutoLoadJob: Job? = null
    internal var exploreNextCursor: Long = 0L
    internal var exploreHasMore: Boolean = false
    internal var exploreMode: String = ""
    internal var exploreTargetId: String = ""
    internal var savedMainItems: List<ShortVideoItem> = emptyList()
    internal var savedMainIndex: Int = 0
    internal var savedMainPositionMs: Long = 0L
    internal var commentJob: Job? = null
    internal var commentTargetAwemeId: String = ""
    internal var commentNextCursor: Int = 0
    internal var historySyncJob: Job? = null
    internal var prefetchJob: Job? = null
    internal var tempDoubleSpeedActive: Boolean = false
    internal var speedBeforeTempDouble: Float = 1.0f
    internal var autoplayJob: Job? = null
    internal var recoveringAwemeId: String = ""

    /** Instant 1-second precision tap (never triggers acceleration multiplier). */
    fun seekTap(forward: Boolean) {
        val rawDurMs = playerHost.uiState.value.durationMs.takeIf { it > 0L } ?: (_screenState.value.currentItem?.durationMs ?: 60_000L)
        val maxTargetMs = (rawDurMs - 1_000L).coerceAtLeast(0L)
        val now = System.currentTimeMillis()
        lastSeekKeyMs = now
        lastSeekDirection = forward
        val baseMs = if (pendingSeekTargetMs >= 0L) pendingSeekTargetMs else playerHost.exoPlayer.currentPosition.coerceAtLeast(0L)
        val targetMs = (baseMs + if (forward) 1_000L else -1_000L).coerceIn(0L, maxTargetMs)
        pendingSeekTargetMs = targetMs
        hudJob?.cancel()
        _screenState.value = _screenState.value.copy(
            seekBarActive = true, seekCapsuleVisible = true, seekForward = forward,
            seekSpeedLevel = 1, seekStepSec = 1.0f, seekPreviewMs = targetMs, hudVisible = false
        )
        playerHost.setScrubbingMode(false)
        lastSeekCommitMs = now
        playerHost.exoPlayer.seekTo(targetMs)
        scheduleSeekHudAutoHide()
    }

    /** Smooth linear acceleration ONLY while held, with duration-tiered speed cap, [0, dur-1s] clamp, and reverse reset. */
    fun seekHoldTick(forward: Boolean, heldMs: Long) {
        val rawDurMs = playerHost.uiState.value.durationMs.takeIf { it > 0L } ?: (_screenState.value.currentItem?.durationMs ?: 60_000L)
        val durSec = (rawDurMs / 1000f).coerceAtLeast(5f)
        val maxTargetMs = (rawDurMs - 1_000L).coerceAtLeast(0L)
        // Lock 1: Duration-tiered speed cap (sec/sec)
        val maxRateSecPerSec = when {
            durSec <= 60f -> 4.0f
            durSec <= 900f -> (durSec / 8f).coerceIn(4.0f, 90.0f)
            else -> (durSec / 10f).coerceIn(90.0f, 300.0f)
        }
        // Smooth linear ramp from 1.0s/s to maxRateSecPerSec over 2.5s of holding
        val ramp = (heldMs / 2500f).coerceIn(0f, 1f)
        val rateSecPerSec = 1.0f + (maxRateSecPerSec - 1.0f) * ramp
        // Tick interval is 100ms
        val stepMs = (rateSecPerSec * 100f).toLong().coerceAtLeast(100L)
        val lvl = when { rateSecPerSec >= maxRateSecPerSec * 0.65f -> 3; rateSecPerSec >= 3.0f -> 2; else -> 1 }
        val now = System.currentTimeMillis()
        lastSeekKeyMs = now
        lastSeekDirection = forward
        val baseMs = if (pendingSeekTargetMs >= 0L) pendingSeekTargetMs else playerHost.exoPlayer.currentPosition.coerceAtLeast(0L)
        // Lock 2: Head/Tail 1s boundary clamp (never hits STATE_ENDED)
        val targetMs = (baseMs + if (forward) stepMs else -stepMs).coerceIn(0L, maxTargetMs)
        pendingSeekTargetMs = targetMs
        hudJob?.cancel()
        seekCommitJob?.cancel()
        playerHost.setScrubbingMode(true)
        _screenState.value = _screenState.value.copy(
            seekBarActive = true, seekCapsuleVisible = true, seekForward = forward,
            seekSpeedLevel = lvl, seekStepSec = rateSecPerSec, seekPreviewMs = targetMs, hudVisible = false
        )
    }

    /** Commit final preview position on key release and auto-hide seek HUD cleanly. */
    fun commitSeek() {
        playerHost.setScrubbingMode(false)
        val finalTarget = pendingSeekTargetMs
        if (finalTarget >= 0L) {
            lastSeekCommitMs = System.currentTimeMillis()
            playerHost.exoPlayer.seekTo(finalTarget)
        }
        scheduleSeekHudAutoHide()
    }

    /** Compatibility wrapper if anything still calls seekStep(forward, repeat). */
    fun seekStep(forward: Boolean, repeat: Int) {
        if (repeat <= 0) seekTap(forward) else seekHoldTick(forward, repeat * 100L)
    }

    private fun scheduleSeekHudAutoHide() {
        seekCommitJob?.cancel()
        seekCommitJob = scope.launch {
            delay(350L)
            val waitStart = System.currentTimeMillis()
            var stableTicks = 0
            while (System.currentTimeMillis() - waitStart < 3_000L) {
                delay(120L)
                if (System.currentTimeMillis() - lastSeekKeyMs < 200L) return@launch
                if (!playerHost.uiState.value.isBuffering) {
                    stableTicks++
                    if (stableTicks >= 2) break
                } else {
                    stableTicks = 0
                }
            }
            if (System.currentTimeMillis() - lastSeekKeyMs >= 200L) {
                pendingSeekTargetMs = -1L
                _screenState.value = _screenState.value.copy(seekCapsuleVisible = false, seekPreviewMs = -1L)
            }
        }
        seekJob?.cancel()
        seekJob = scope.launch {
            delay(1_800L)
            if (System.currentTimeMillis() - lastSeekKeyMs >= 1_600L && !_screenState.value.seekCapsuleVisible) {
                _screenState.value = _screenState.value.copy(seekBarActive = false, seekPreviewMs = -1L)
            }
        }
    }

    fun cancelUpcomingAutoplay() {
        _screenState.value = _screenState.value.copy(autoplayCancelledForCurrent = true)
        showToast("已取消本条自动连播")
    }
    internal fun handleVideoEnded() {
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
    internal fun revealHud() {
        _screenState.value = _screenState.value.copy(hudVisible = true); hudJob?.cancel()
        hudJob = scope.launch { delay(3_000L); if (!_screenState.value.drawerOpen && !_screenState.value.seekBarActive) _screenState.value = _screenState.value.copy(hudVisible = false) }
    }
    fun showToast(m: String) { _screenState.value = _screenState.value.copy(toastMessage = m); toastJob?.cancel(); toastJob = scope.launch { delay(2_600L); _screenState.value = _screenState.value.copy(toastMessage = null) } }
    internal fun showSym(s: String) { _screenState.value = _screenState.value.copy(centerActionSymbol = s); symJob?.cancel(); symJob = scope.launch { delay(550L); _screenState.value = _screenState.value.copy(centerActionSymbol = null) } }
    private var wasPlayingBeforeStop = false
    private var historySyncJob: Job? = null
    private val syncedHistoryIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private var historySyncConsecutiveErrors = 0
    private var lastSyncedAwemeId = ""
    private var lastSyncedSeen95 = false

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

