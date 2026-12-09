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

