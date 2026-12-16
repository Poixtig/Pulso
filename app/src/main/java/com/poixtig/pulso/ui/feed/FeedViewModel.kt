package com.poixtig.pulso.ui.feed

import com.poixtig.pulso.data.api.FeedApiError
import com.poixtig.pulso.data.api.FeedFetchDiagnostic
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.dedup.ThreeLayerDedupEngine
import com.poixtig.pulso.data.pairing.LanCookieServer
import com.poixtig.pulso.data.prefs.PulsoPreferences
import com.poixtig.pulso.data.prefs.PulsoSettings
import com.poixtig.pulso.diag.PulsoDiagnostics
import com.poixtig.pulso.player.PlayerUiState
import com.poixtig.pulso.player.SinglePlayerHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.launch

class FeedViewModel(
    internal val dedupEngine: ThreeLayerDedupEngine,
    internal val recentWatchedDao: com.poixtig.pulso.data.db.RecentWatchedDao,
    internal val playerHost: SinglePlayerHost,
    internal val preferences: PulsoPreferences,
    internal val lanCookieServer: LanCookieServer,
    internal val dlnaReceiver: com.poixtig.pulso.cast.PulsoDlnaCastReceiver,
    internal val scope: CoroutineScope,
    private val restoredAwemeId: String = "",
    private val restoredPositionMs: Long = 0L,
    private val restoredJingxuanOpen: Boolean = false,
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
    internal var recentRecordJob: Job? = null
    internal var authorAutoLoadJob: Job? = null
    internal var updateDownloadJob: Job? = null
    internal var needSyncMainPlayerAfterSearch: Boolean = false
    internal var needSyncMainPlayerAfterJingxuan: Boolean = false
    internal var lastReplyToggleMs: Long = 0L
    internal var lastReplyToggleCid: String = ""
    internal val recover403Attempts = ConcurrentHashMap<String, Int>()
    @Volatile internal var recover403InFlightId: String? = null
    internal var savedBaseSpeedBeforeTemp2x: Float = 1.0f
    internal val recentWatchedAtMap = ConcurrentHashMap<String, Long>()
    internal var pendingAdvanceAfterLoad = false
    internal var autoHealTriggered = false
    internal var lastSeekKeyMs = 0L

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
                scheduleRecentRecord(item)
                val st = preferences.settings.value
                if (st.preloadEnabled) {
                    scope.launch {
                        delay(800L)
                        if (playerHost.bufferedAheadSec() >= 3.0f && playerHost.uiState.value.isPlaying) {
                            val curI = _screenState.value.currentIndex
                            val nextUrls = (1..st.preloadCount.coerceIn(1, 2)).mapNotNull { off ->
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
        scope.launch { dedupEngine.observeWatchedCount().collect { c -> _screenState.update { it.copy(watchedRecordCount = c) } } }
        scope.launch(Dispatchers.IO) { delay(4_000L); dedupEngine.purgeExpiredHistory(); dedupEngine.refreshCookieHealth() }
        scope.launch {
            if (restoredAwemeId.isNotBlank() && restoredPositionMs > 1_500L) {
                putVideoPos(restoredAwemeId, restoredPositionMs)
            }
            val ch = preferences.settings.value.activeChannel
            val cached = dedupEngine.loadColdStartCache(ch)
            if (cached.isNotEmpty()) {
                val restoreIdx = if (restoredAwemeId.isNotBlank()) {
                    cached.indexOfFirst { it.awemeId == restoredAwemeId }.takeIf { it >= 0 } ?: 0
                } else 0
                _screenState.update {
                    it.copy(
                        items = cached,
                        currentIndex = restoreIdx,
                        jingxuanOpen = restoredJingxuanOpen
                    )
                }
                if (!restoredJingxuanOpen) {
                    playAt(restoreIdx, cached[restoreIdx])
                }
                delay(2_500L)
                loadMore(resetQueue = false)
            } else {
                if (restoredJingxuanOpen) {
                    _screenState.update { it.copy(jingxuanOpen = true) }
                }
                loadMore(resetQueue = true)
            }
        }
    }

    fun loadMore(resetQueue: Boolean = false, advanceOnReady: Boolean = false) {
        if (advanceOnReady) pendingAdvanceAfterLoad = true
        if (_screenState.value.isLoadingFeed) return
        val ch = preferences.settings.value.activeChannel
        _screenState.update { it.copy(isLoadingFeed = true, feedError = null) }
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
                    _screenState.update { it.copy(items = merged, feedError = reason) }
                } else {
                    val curIdx = if (resetQueue) 0 else (_screenState.value.currentIndex - trimShift).coerceAtLeast(0)
                    val shouldAdvance = pendingAdvanceAfterLoad && !resetQueue && (curIdx + 1) < merged.size
                    val targetIdx = if (shouldAdvance) curIdx + 1 else curIdx
                    pendingAdvanceAfterLoad = false
                    _screenState.update { it.copy(items = merged, currentIndex = targetIdx, feedError = null) }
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
                _screenState.update { it.copy(feedError = e.message ?: "接口请求受限，按确认键重试") }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                pendingAdvanceAfterLoad = false
                PulsoDiagnostics.log("Feed", "Exception: ${e.message}")
                _screenState.update { it.copy(feedError = "加载异常：${e.message ?: "请稍后重试"}") }
            } finally {
                _screenState.update { it.copy(isLoadingFeed = false) }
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
    internal fun getVideoPos(awemeId: String): Long = synchronized(videoPosMemory) { videoPosMemory[awemeId] ?: 0L }
    internal fun putVideoPos(awemeId: String, posMs: Long) { synchronized(videoPosMemory) { videoPosMemory[awemeId] = posMs } }
    internal fun putVideoPosIfAbsent(awemeId: String, posMs: Long) { synchronized(videoPosMemory) { if (!videoPosMemory.containsKey(awemeId)) videoPosMemory[awemeId] = posMs } }
    internal fun removeVideoPos(awemeId: String) { synchronized(videoPosMemory) { videoPosMemory.remove(awemeId) } }

    internal fun scheduleRecentRecord(item: ShortVideoItem) {
        recentRecordJob?.cancel()
        if (item.awemeId.isBlank()) return
        recentRecordJob = scope.launch(Dispatchers.IO) {
            delay(1_500L)
            if (_screenState.value.currentItem?.awemeId != item.awemeId) return@launch
            val now = System.currentTimeMillis()
            val posMs = getVideoPos(item.awemeId)
            runCatching {
                recentWatchedDao.upsert(com.poixtig.pulso.data.db.RecentWatchedEntity.fromDomain(item, now, posMs))
                recentWatchedDao.trimToLimit(100)
                recentWatchedAtMap[item.awemeId] = now
            }
        }
    }

    internal fun saveOutgoingPosition() {
        val outgoing = _screenState.value.currentItem ?: return
        val pos = playerHost.exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = playerHost.exoPlayer.duration.coerceAtLeast(0L)
        val persistPos = if (pos > 1_500L && (dur <= 0L || pos < dur - 3_000L)) {
            putVideoPos(outgoing.awemeId, pos)
            pos
        } else {
            if (dur > 0L && pos >= dur - 3_000L) removeVideoPos(outgoing.awemeId)
            0L
        }
        if (pos > 1_500L) {
            val now = System.currentTimeMillis()
            scope.launch(Dispatchers.IO) {
                runCatching { recentWatchedDao.updatePlayPosition(outgoing.awemeId, persistPos, now) }
            }
        }
    }

    internal fun playAt(index: Int, item: ShortVideoItem) {
        if (_screenState.value.currentItem?.awemeId != item.awemeId) saveOutgoingPosition()
        recentRecordJob?.cancel()
        hudJob?.cancel()
        pendingSeekTargetMs = -1L; seekCommitJob?.cancel(); seekJob?.cancel(); playerHost.setScrubbingMode(false)
        _screenState.update { stNow ->
            val trimmedItems = if (stNow.playContext == PlayContext.FEED && stNow.items.size > 120 && index > 80) stNow.items.drop(40) else stNow.items
            val trimmedIdx = if (trimmedItems !== stNow.items) (index - 40).coerceAtLeast(0) else index
            stNow.copy(items = trimmedItems, currentIndex = trimmedIdx, seekBarActive = false, seekCapsuleVisible = false, seekPreviewMs = -1L, hudVisible = false, isUserPaused = false, autoplayCancelledForCurrent = false)
        }
        val resumeMs = getVideoPos(item.awemeId)
        playerHost.playItem(item, startPositionMs = resumeMs)
        if (item.isImagePost) scheduleRecentRecord(item)
        if (resumeMs > 1_500L) showToast("已从 ${formatMs(resumeMs)} 续播")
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
            _screenState.update { it.copy(isUserPaused = !playing) }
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
            _screenState.update { it.copy(seekBarActive = false, seekCapsuleVisible = false, seekPreviewMs = -1L, hudVisible = false, isUserPaused = false) }
            showSym("play")
        } else {
            symJob?.cancel()
            _screenState.update { it.copy(seekBarActive = false, seekCapsuleVisible = false, seekPreviewMs = -1L, hudVisible = true, isUserPaused = true, centerActionSymbol = null) }
        }
    }

    internal var pendingSeekTargetMs: Long = -1L
    internal var lastSeekCommitMs: Long = 0L
    internal var seekCommitJob: Job? = null

    internal var lastSeekDirection: Boolean? = null
    internal var exploreNextCursor: Long = 0L
    internal var exploreHasMore: Boolean = false
    internal var exploreTargetId: String = ""
    internal var savedMainItems: List<ShortVideoItem> = emptyList()
    internal var savedMainIndex: Int = 0
    internal var commentJob: Job? = null
    internal var commentTargetAwemeId: String = ""
    internal var commentNextCursor: Int = 0
    internal var historySyncJob: Job? = null

    /** Instant 1-second precision tap (never triggers acceleration multiplier). */
    fun seekTap(forward: Boolean) {
        val rawDurMs = playerHost.uiState.value.durationMs.takeIf { it > 0L } ?: (_screenState.value.currentItem?.durationMs ?: 60_000L)
        val durSec = (rawDurMs / 1000f).coerceAtLeast(5f)
        val tapSec = when {
            durSec <= 60f -> 3f
            durSec <= 300f -> 5f
            durSec <= 900f -> 10f
            durSec <= 2400f -> 15f
            else -> 30f
        }
        val tapMs = (tapSec * 1000f).toLong()
        val maxTargetMs = (rawDurMs - 1_000L).coerceAtLeast(0L)
        val now = System.currentTimeMillis()
        lastSeekKeyMs = now
        lastSeekDirection = forward
        val baseMs = if (pendingSeekTargetMs >= 0L) pendingSeekTargetMs else playerHost.exoPlayer.currentPosition.coerceAtLeast(0L)
        val targetMs = (baseMs + if (forward) tapMs else -tapMs).coerceIn(0L, maxTargetMs)
        pendingSeekTargetMs = targetMs
        hudJob?.cancel()
        _screenState.update { it.copy(
            seekBarActive = true, seekCapsuleVisible = true, seekForward = forward,
            seekSpeedLevel = 1, seekStepSec = tapSec, seekPreviewMs = targetMs, hudVisible = false
        ) }
        playerHost.setScrubbingMode(false)
        lastSeekCommitMs = now
        playerHost.exoPlayer.seekTo(targetMs)
        scheduleSeekHudAutoHide()
    }

    /** Scientific quadratic ease-in hold scrubbing (50ms tick), duration-tiered cap so any video scrubs cleanly in ~12-18s. */
    fun seekHoldTick(forward: Boolean, heldMs: Long) {
        val rawDurMs = playerHost.uiState.value.durationMs.takeIf { it > 0L } ?: (_screenState.value.currentItem?.durationMs ?: 60_000L)
        val durSec = (rawDurMs / 1000f).coerceAtLeast(5f)
        val maxTargetMs = (rawDurMs - 1_000L).coerceAtLeast(0L)
        val (minRate, maxRate) = when {
            durSec <= 60f -> 4.0f to 12.0f
            durSec <= 180f -> 6.0f to 22.0f
            durSec <= 600f -> 10.0f to (durSec / 8f).coerceIn(30.0f, 75.0f)
            durSec <= 1800f -> 15.0f to (durSec / 9f).coerceIn(75.0f, 200.0f)
            else -> 25.0f to (durSec / 10f).coerceIn(200.0f, 480.0f)
        }
        val ramp = (heldMs / 2200f).coerceIn(0f, 1f)
        val eased = Math.pow(ramp.toDouble(), 1.6).toFloat()
        val rateSecPerSec = minRate + (maxRate - minRate) * eased
        // Tick interval is 50ms
        val stepMs = (rateSecPerSec * 50f).toLong().coerceAtLeast(100L)
        val lvl = when {
            ramp >= 0.65f -> 3
            ramp >= 0.28f -> 2
            else -> 1
        }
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
        _screenState.update { it.copy(
            seekBarActive = true, seekCapsuleVisible = true, seekForward = forward,
            seekSpeedLevel = lvl, seekStepSec = rateSecPerSec, seekPreviewMs = targetMs, hudVisible = false
        ) }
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
                _screenState.update { it.copy(seekCapsuleVisible = false, seekPreviewMs = -1L) }
                delay(900L)
                if (System.currentTimeMillis() - lastSeekKeyMs >= 900L && !_screenState.value.seekCapsuleVisible) {
                    _screenState.update { it.copy(seekBarActive = false, seekPreviewMs = -1L) }
                }
            }
        }
        seekJob?.cancel()
    }

    fun cancelUpcomingAutoplay() {
        _screenState.update { it.copy(autoplayCancelledForCurrent = true) }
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
    internal var smartPrefetchJob: Job? = null
    internal fun revealHud() {
        _screenState.update { it.copy(hudVisible = true) }; hudJob?.cancel()
        hudJob = scope.launch { delay(3_000L); if (!_screenState.value.drawerOpen && !_screenState.value.seekBarActive) _screenState.update { it.copy(hudVisible = false) } }
    }
    fun showToast(m: String) { _screenState.update { it.copy(toastMessage = m) }; toastJob?.cancel(); toastJob = scope.launch { delay(2_600L); _screenState.update { it.copy(toastMessage = null) } } }
    internal fun showSym(s: String) { _screenState.update { it.copy(centerActionSymbol = s) }; symJob?.cancel(); symJob = scope.launch { delay(550L); _screenState.update { it.copy(centerActionSymbol = null) } } }

    internal val syncedHistoryIds = java.util.Collections.synchronizedSet(HashSet<String>())
    internal var historySyncConsecutiveErrors = 0
    internal var lastSyncedAwemeId = ""
    internal var lastSyncedSeen95 = false

    fun onStart() {
        if (preferences.settings.value.dlnaCastEnabled) {
            dlnaReceiver.start()
            scope.launch { delay(300L); _screenState.update { it.copy(dlnaStatusText = dlnaReceiver.statusSummary()) } }
        } else {
            _screenState.update { it.copy(dlnaStatusText = "已关闭") }
        }
    }
    fun onResume() {
        val st = _screenState.value
        val shouldPlay = !st.isUserPaused && !st.drawerOpen && !st.searchScreenOpen && !st.showQrLogin
        scope.launch {
            delay(80L)
            playerHost.resumeForeground(shouldResumePlay = shouldPlay)
        }
    }
    fun onPause() {
        historySyncJob?.cancel()
        playerHost.setScrubbingMode(false)
        playerHost.pauseForBackground()
    }
    fun onStop() {
        historySyncJob?.cancel()
        playerHost.setScrubbingMode(false)
        playerHost.pauseForBackground()
        lanCookieServer.stop()
        dlnaReceiver.stop()
    }
    fun onDestroy() {
        hudJob?.cancel(); seekJob?.cancel(); seekCommitJob?.cancel(); toastJob?.cancel()
        symJob?.cancel(); sleepJob?.cancel(); recentRecordJob?.cancel()
        authorAutoLoadJob?.cancel(); updateDownloadJob?.cancel()
        commentJob?.cancel(); historySyncJob?.cancel(); smartPrefetchJob?.cancel()
        lanCookieServer.stop()
        dlnaReceiver.stop()
    }
}

