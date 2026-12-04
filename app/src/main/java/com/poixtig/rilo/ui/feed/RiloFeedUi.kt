package com.poixtig.rilo.ui.feed

import android.content.Context
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import com.poixtig.rilo.ui.icons.HeartVectorIcon
import com.poixtig.rilo.ui.icons.MenuVectorIcon
import com.poixtig.rilo.ui.icons.PauseVectorIcon
import com.poixtig.rilo.ui.icons.PlayVectorIcon
import com.poixtig.rilo.ui.icons.PlayerBufferingSpinner
import com.poixtig.rilo.ui.icons.SeekDirectionVectorIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.poixtig.rilo.brand.RiloMiniLoader
import com.poixtig.rilo.data.api.CookieHealth
import com.poixtig.rilo.data.api.FeedApiError
import com.poixtig.rilo.data.api.FeedChannel
import com.poixtig.rilo.data.api.FeedFetchDiagnostic
import com.poixtig.rilo.data.api.ShortVideoItem
import com.poixtig.rilo.data.dedup.ThreeLayerDedupEngine
import com.poixtig.rilo.data.pairing.LanCookieServer
import com.poixtig.rilo.data.prefs.RiloPreferences
import com.poixtig.rilo.data.prefs.RiloSettings
import com.poixtig.rilo.player.PlayerUiState
import com.poixtig.rilo.player.SinglePlayerHost
import com.poixtig.rilo.ui.drawer.RiloSettingsDrawer
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

object AmbientColorExtractor {
    private val tints = listOf(Color(0xFF141821), Color(0xFF19141B), Color(0xFF121A18), Color(0xFF1C1614), Color(0xFF13161E), Color(0xFF17181C))
    fun sideTintFor(key: String): Color = if (key.isBlank()) tints[0] else tints[abs(key.hashCode()) % tints.size]
}

data class FeedScreenState(
    val items: List<ShortVideoItem> = emptyList(), val currentIndex: Int = 0,
    val isLoadingFeed: Boolean = false, val feedError: String? = null,
    val hudVisible: Boolean = true, val seekBarActive: Boolean = false,
    val seekForward: Boolean = true,
    val drawerOpen: Boolean = false, val showExitDialog: Boolean = false,
    val toastMessage: String? = null, val centerActionSymbol: String? = null,
    val pairingUrl: String? = null, val logsUrl: String? = null, val showLogsQr: Boolean = false, val showQrLogin: Boolean = false, val watchedRecordCount: Int = 0, val sleepRemainingMinutes: Int = 0
) { val currentItem: ShortVideoItem? get() = items.getOrNull(currentIndex) }

class FeedViewModel(
    private val dedupEngine: ThreeLayerDedupEngine, private val playerHost: SinglePlayerHost,
    private val preferences: RiloPreferences, private val lanCookieServer: LanCookieServer,
    private val scope: CoroutineScope, private val onRequestExitApp: () -> Unit
) {
    private val _screenState = MutableStateFlow(FeedScreenState())
    val screenState: StateFlow<FeedScreenState> = _screenState.asStateFlow()
    val playerState: StateFlow<PlayerUiState> = playerHost.uiState
    val settings: StateFlow<RiloSettings> = preferences.settings
    val diagnostic: StateFlow<FeedFetchDiagnostic> = dedupEngine.diagnostic

    private var hudJob: Job? = null; private var seekJob: Job? = null
    private var toastJob: Job? = null; private var symJob: Job? = null; private var sleepJob: Job? = null
    private var lastBackMs = 0L
    private var pendingAdvanceAfterLoad = false

    init {
        playerHost.setCallbacks(
            onVideoEnded = { if (preferences.settings.value.autoAdvanceNext) nextVideo() },
            onFirstFrame = { item ->
                scope.launch(Dispatchers.IO) { dedupEngine.markWatched(item.awemeId, preferences.settings.value.activeChannel) }
                val st = preferences.settings.value; if (st.preloadEnabled) { val curI = _screenState.value.currentIndex; val nextUrls = (1..st.preloadCount).mapNotNull { off -> _screenState.value.items.getOrNull(curI + off)?.videoUrl }; playerHost.prebufferManager.prebufferQueue(nextUrls) }
            }
        )
        scope.launch { dedupEngine.observeWatchedCount().collect { c -> _screenState.value = _screenState.value.copy(watchedRecordCount = c) } }
        scope.launch(Dispatchers.IO) { dedupEngine.purgeExpiredHistory(); dedupEngine.refreshCookieHealth() }
        scope.launch {
            val ch = preferences.settings.value.activeChannel
            val cached = dedupEngine.loadColdStartCache(ch)
            if (cached.isNotEmpty()) {
                _screenState.value = _screenState.value.copy(items = cached, currentIndex = 0)
                playAt(0, cached.first())
                delay(2_500L)
                loadMore(false)
            } else {
                loadMore(true)
            }
        }
    }

    fun loadMore(resetQueue: Boolean = false, advanceOnReady: Boolean = false) {
        if (advanceOnReady) pendingAdvanceAfterLoad = true
        if (_screenState.value.isLoadingFeed) return
        val ch = preferences.settings.value.activeChannel
        _screenState.value = _screenState.value.copy(isLoadingFeed = true, feedError = null)
        com.poixtig.rilo.diag.RiloDiagnostics.log("Feed", "loadMore reset=$resetQueue advance=$advanceOnReady ch=${ch.key}")
        scope.launch {
            try {
                val batch = dedupEngine.fetchNextUniqueBatch(ch)
                val prevItems = if (resetQueue) emptyList() else _screenState.value.items
                val merged = prevItems + batch
                if (batch.isEmpty()) {
                    pendingAdvanceAfterLoad = false
                    val reason = dedupEngine.diagnostic.value.statusMessage.ifBlank { "未拉取到新的未看视频，按确认键重试或按菜单键切换精选/更新 Cookie" }
                    com.poixtig.rilo.diag.RiloDiagnostics.log("Feed", "Empty batch: $reason")
                    _screenState.value = _screenState.value.copy(items = merged, feedError = reason)
                } else {
                    val curIdx = if (resetQueue) 0 else _screenState.value.currentIndex
                    val shouldAdvance = pendingAdvanceAfterLoad && !resetQueue && (curIdx + 1) < merged.size
                    val targetIdx = if (shouldAdvance) curIdx + 1 else curIdx
                    pendingAdvanceAfterLoad = false
                    _screenState.value = _screenState.value.copy(items = merged, currentIndex = targetIdx, feedError = null)
                    if (resetQueue || shouldAdvance || prevItems.isEmpty()) {
                        merged.getOrNull(targetIdx)?.let { playAt(targetIdx, it) }
                    } else {
                        merged.getOrNull(targetIdx + 1)?.let { playerHost.prebufferManager.prebufferNext(it.videoUrl) }
                    }
                }
            } catch (e: FeedApiError) {
                pendingAdvanceAfterLoad = false
                com.poixtig.rilo.diag.RiloDiagnostics.log("Feed", "FeedApiError: ${e.message}")
                _screenState.value = _screenState.value.copy(feedError = e.message ?: "接口请求受限，按确认键重试")
            } catch (e: Exception) {
                pendingAdvanceAfterLoad = false
                com.poixtig.rilo.diag.RiloDiagnostics.log("Feed", "Exception: ${e.message}")
                _screenState.value = _screenState.value.copy(feedError = "加载异常：${e.message ?: "请稍后重试"}")
            } finally {
                _screenState.value = _screenState.value.copy(isLoadingFeed = false)
            }
        }
    }

fun nextVideo() {
        val s = _screenState.value
        if (s.items.isEmpty()) { loadMore(true); return }
        val n = s.currentIndex + 1
        if (n < s.items.size) { playAt(n, s.items[n]); if (s.items.size - n <= 3) loadMore(false) }
        else { showToast("正在拉取下一批未看视频..."); loadMore(resetQueue = false, advanceOnReady = true) }
    }
    fun previousVideo() {
        val s = _screenState.value; val p = s.currentIndex - 1
        if (p in s.items.indices) playAt(p, s.items[p]) else showToast("已经是第一条视频")
    }
    private fun playAt(index: Int, item: ShortVideoItem) {
        _screenState.value = _screenState.value.copy(currentIndex = index, seekBarActive = false)
        playerHost.playItem(item); revealHud()
    }
    fun togglePlayPause() { if (_screenState.value.feedError != null) { loadMore(resetQueue = _screenState.value.items.isEmpty(), advanceOnReady = _screenState.value.items.isNotEmpty()); return }; val p = playerHost.togglePlayPause(); if (p) showSym("play") else { symJob?.cancel(); _screenState.value = _screenState.value.copy(centerActionSymbol = null) }; revealHud() }
    fun seekStep(forward: Boolean, repeat: Int) {
        val step = when { repeat >= 8 -> 25_000L; repeat >= 3 -> 12_000L; else -> 5_000L }
        playerHost.seekBy(if (forward) step else -step)
        _screenState.value = _screenState.value.copy(seekBarActive = true, seekForward = forward, hudVisible = true)
        seekJob?.cancel(); seekJob = scope.launch { delay(3_000L); _screenState.value = _screenState.value.copy(seekBarActive = false) }
        revealHud()
    }
    fun openQrLogin() { _screenState.value = _screenState.value.copy(drawerOpen = false, showQrLogin = true) }
    fun closeQrLogin() { _screenState.value = _screenState.value.copy(showQrLogin = false) }
    fun onQrLoginSuccess(cookie: String) { preferences.update { it.copy(cookie = cookie) }; _screenState.value = _screenState.value.copy(showQrLogin = false); showToast("抖音扫码登录成功"); scope.launch { dedupEngine.refreshCookieHealth(); loadMore(resetQueue = true) } }
    fun togglePreloadEnabled() { val n = !preferences.settings.value.preloadEnabled; preferences.update { it.copy(preloadEnabled = n) }; if (!n) playerHost.prebufferManager.cancel() }
    fun togglePreloadCount() { preferences.update { it.copy(preloadCount = if (it.preloadCount == 1) 2 else 1) } }
    fun openDrawer() { val u = lanCookieServer.start(scope); _screenState.value = _screenState.value.copy(drawerOpen = true, pairingUrl = u, logsUrl = lanCookieServer.buildLogsUrl(), hudVisible = true); hudJob?.cancel() }
              fun triggerLogUploadOrQr(ctx: Context, httpClient: okhttp3.OkHttpClient) {
                  val report = com.poixtig.rilo.diag.RiloDiagnostics.buildReport(ctx)
                  val logsUrl = lanCookieServer.start(scope)?.let { lanCookieServer.buildLogsUrl() }
                  _screenState.value = _screenState.value.copy(logsUrl = logsUrl, showLogsQr = true)
                  scope.launch {
                      val res = com.poixtig.rilo.diag.RiloDiagnostics.uploadGithubIssue(httpClient, "", report)
                      res.onSuccess { showToast("日志已上传：$it") }
                          .onFailure { showToast("已开启局域网扫码导出日志（手机扫码可一键提交 Issue）") }
                  }
              }
    fun closeDrawer() { _screenState.value = _screenState.value.copy(drawerOpen = false); revealHud() }
    fun handleBackPress(): Boolean {
        val s = _screenState.value
        if (s.showQrLogin) { closeQrLogin(); return true }
        if (s.showExitDialog) { _screenState.value = s.copy(showExitDialog = false); return true }
        if (s.drawerOpen) { closeDrawer(); return true }
        if (s.seekBarActive) { _screenState.value = s.copy(seekBarActive = false); return true }
        if (preferences.settings.value.confirmOnExit) { _screenState.value = s.copy(showExitDialog = true); return true }
        val now = System.currentTimeMillis()
        return if (now - lastBackMs <= 2_000L) { onRequestExitApp(); true } else { lastBackMs = now; showToast("再按一次返回键退出 Rilo"); true }
    }
    fun dismissExitDialog() { _screenState.value = _screenState.value.copy(showExitDialog = false) }
    fun confirmExit() { _screenState.value = _screenState.value.copy(showExitDialog = false); onRequestExitApp() }
    fun switchChannel(ch: FeedChannel) { preferences.update { it.copy(activeChannel = ch) }; closeDrawer(); showToast("已切换至「${ch.label}」"); loadMore(true) }
    fun manualRefreshPool() { dedupEngine.resetPoolForManualRefresh(preferences.settings.value.activeChannel); closeDrawer(); showToast("正在刷新推荐池..."); loadMore(true) }
    fun cyclePlaybackSpeed() {
        val list = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f); val cur = preferences.settings.value.playbackSpeed
        val next = list[(list.indexOfFirst { it == cur }.coerceAtLeast(0) + 1) % list.size]
        preferences.update { it.copy(playbackSpeed = next) }; playerHost.applySpeed(next); showToast("倍速：${next}x")
    }
    fun toggleAutoAdvance() { val n = !preferences.settings.value.autoAdvanceNext; preferences.update { it.copy(autoAdvanceNext = n) }; playerHost.applyAutoAdvance(n) }
    fun togglePrefer1080pCap() { preferences.update { it.copy(prefer1080pCap = !it.prefer1080pCap) } }
    fun togglePreferH264() { preferences.update { it.copy(preferH264 = !it.preferH264) } }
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
                var rem = next; while (rem > 0) { delay(60_000L); rem--; _screenState.value = _screenState.value.copy(sleepRemainingMinutes = rem) }
                playerHost.pauseForBackground(); onRequestExitApp()
            }
        } else showToast("已关闭定时休眠")
    }
    fun validateCookieNow() { scope.launch { showToast("登录态校验：${dedupEngine.refreshCookieHealth().label}") } }
    fun clearCookieToGuest() { preferences.update { it.copy(cookie = "") }; scope.launch { dedupEngine.refreshCookieHealth(); showToast("已切访客态") } }
    fun importCookieFromLocalFile(ctx: Context) {
        scope.launch {
            lanCookieServer.importCookieFromLocalFile(ctx).onSuccess { dedupEngine.refreshCookieHealth(); showToast("导入成功：${it.label}") }
                .onFailure { showToast(it.message ?: "导入失败") }
        }
    }
    fun onCookiePushedFromLan(h: CookieHealth) { scope.launch { dedupEngine.refreshCookieHealth(); showToast("收到局域网 Cookie：${h.label}") } }
    private fun revealHud() {
        _screenState.value = _screenState.value.copy(hudVisible = true); hudJob?.cancel()
        hudJob = scope.launch { delay(3_000L); if (!_screenState.value.drawerOpen && !_screenState.value.seekBarActive) _screenState.value = _screenState.value.copy(hudVisible = false) }
    }
    private fun showToast(m: String) { _screenState.value = _screenState.value.copy(toastMessage = m); toastJob?.cancel(); toastJob = scope.launch { delay(2_600L); _screenState.value = _screenState.value.copy(toastMessage = null) } }
    private fun showSym(s: String) { _screenState.value = _screenState.value.copy(centerActionSymbol = s); symJob?.cancel(); symJob = scope.launch { delay(650L); _screenState.value = _screenState.value.copy(centerActionSymbol = null) } }
    fun onStop() { playerHost.pauseForBackground(); lanCookieServer.stop() }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FeedPlayerScreen(viewModel: FeedViewModel, playerHost: SinglePlayerHost) {
    val screenState by viewModel.screenState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val diagnostic by viewModel.diagnostic.collectAsState()
    val focusReq = remember { FocusRequester() }
    LaunchedEffect(screenState.drawerOpen, screenState.showExitDialog) { if (!screenState.drawerOpen && !screenState.showExitDialog) focusReq.requestFocus() }

    val cur = screenState.currentItem
    val tint = remember(cur?.awemeId) { AmbientColorExtractor.sideTintFor(cur?.awemeId.orEmpty()) }
    Box(
        Modifier.fillMaxSize()
            .background(Brush.horizontalGradient(listOf(tint, RiloColors.Obsidian, RiloColors.Obsidian, tint)))
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val code = ev.nativeKeyEvent.keyCode
                if (code == KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent viewModel.handleBackPress()
                if (code == KeyEvent.KEYCODE_MENU) { if (screenState.drawerOpen) viewModel.closeDrawer() else viewModel.openDrawer(); return@onPreviewKeyEvent true }
                if (screenState.drawerOpen || screenState.showExitDialog || screenState.showQrLogin) return@onPreviewKeyEvent false
                when (code) {
                    KeyEvent.KEYCODE_DPAD_DOWN -> { viewModel.nextVideo(); true }
                    KeyEvent.KEYCODE_DPAD_UP -> { viewModel.previousVideo(); true }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { viewModel.togglePlayPause(); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { viewModel.seekStep(true, ev.nativeKeyEvent.repeatCount); true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> { viewModel.seekStep(false, ev.nativeKeyEvent.repeatCount); true }
                    else -> false
                }
            }
    ) {
        val ratio = (if (playerState.videoHeight > 0) playerState.videoWidth.toFloat() / playerState.videoHeight else 9f / 16f).coerceIn(0.42f, 2.4f)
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
        }

         1) 视频流切换/拉取加载：原样保留 RiloMiniLoader
 (screenState.isLoadingFeed) {
  Box(Modifier.align(Alignment.Center)) { RiloMiniLoader(size = 42.dp) }

 2) 播放器内部快进/缓冲加载：独立拆分，使用纤细环形缓冲 Spinner + 矢量 >>/<< 与时间预览
l showPlayerBuffering = !screenState.isLoadingFeed && playerState.isBuffering
imatedVisibility(
  visible = showPlayerBuffering || screenState.seekBarActive,
  enter = fadeIn() + scaleIn(initialScale = 0.90f),
  exit = fadeOut() + scaleOut(targetScale = 0.94f),
  modifier = Modifier.align(Alignment.Center)
{
  if (screenState.seekBarActive) {
      Row(
          modifier = Modifier
              .background(Color(0xC20E1013), RoundedCornerShape(24.dp))
              .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(24.dp))
              .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
          if (showPlayerBuffering) {
              PlayerBufferingSpinner(color = RiloColors.TextPrimary.copy(alpha = 0.92f), size = 18.dp)
          } else {
              SeekDirectionVectorIcon(forward = screenState.seekForward, color = RiloColors.TextPrimary.copy(alpha = 0.94f), size = 18.dp)
          }
          Text(
              text = "${formatMs(playerState.positionMs)} / ${formatMs(playerState.durationMs)}",
              color = RiloColors.TextPrimary,
              fontSize = 13.sp,
              fontWeight = FontWeight.Medium
          )
      }
  } else if (showPlayerBuffering) {
      Box(
          Modifier.size(64.dp)
              .background(Color(0xA60E1013), CircleShape)
              .border(1.dp, Color(0x28FFFFFF), CircleShape),
          contentAlignment = Alignment.Center
      ) {
          PlayerBufferingSpinner(color = RiloColors.TextPrimary.copy(alpha = 0.90f), size = 30.dp)
      }
  }

        l showPausedBadge = !playerState.isPlaying && !playerState.isBuffering && !screenState.seekBarActive && playerState.firstFrameRendered && playerState.errorMessage == null && screenState.feedError == null
l showPlayPulse = screenState.centerActionSymbol == "play"
imatedVisibility(
  visible = showPausedBadge || showPlayPulse,
  enter = fadeIn() + scaleIn(initialScale = 0.86f),
  exit = fadeOut() + scaleOut(targetScale = 0.92f),
  modifier = Modifier.align(Alignment.Center)
{
  Box(
      Modifier.size(68.dp)
          .background(Color(0xB80E1013), CircleShape)
          .border(1.dp, Color(0x2EFFFFFF), CircleShape),
      contentAlignment = Alignment.Center
  ) {
      if (showPlayPulse) {
          PlayVectorIcon(RiloColors.TextPrimary.copy(alpha = 0.94f), 28.dp)
      } else {
          PauseVectorIcon(RiloColors.TextPrimary.copy(alpha = 0.86f), 28.dp)
      }
  }
        }

        AnimatedVisibility(visible = screenState.hudVisible && cur != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            val v = cur ?: return@AnimatedVisibility
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(176.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0E1013)))))
                Row(Modifier.align(Alignment.TopStart).padding(start = 36.dp, top = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianCapsule(settings.activeChannel.label, accentDot = true)
                    if (diagnostic.cookieHealth != CookieHealth.VALID) ObsidianCapsule(diagnostic.cookieHealth.label)
                    if (screenState.sleepRemainingMinutes > 0) ObsidianCapsule("定时 ${screenState.sleepRemainingMinutes}m")
                }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 36.dp, bottom = 32.dp, end = 220.dp)) {
                    Text("@${v.authorName}", color = RiloColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (v.desc.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(v.desc, color = RiloColors.TextSecondary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ObsidianCapsule(v.resolutionLabel); ObsidianCapsule(v.codecLabel)
                        if (settings.playbackSpeed != 1.0f) ObsidianCapsule("${settings.playbackSpeed}x")
                        ObsidianCapsule(if (settings.autoAdvanceNext) "自动连播" else "单条循环")
                    }
                }
                Column(Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = 36.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.background(RiloColors.SurfaceCapsule, RoundedCornerShape(6.dp)).border(1.dp, RiloColors.BorderHairline, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) { HeartVectorIcon(if (v.isLiked) RiloColors.CinemaRed else RiloColors.TextPrimary, filled = v.isLiked, size = 14.dp); Spacer(Modifier.width(6.dp)); Text(formatCount(v.likeCount), color = RiloColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    Row(verticalAlignment = Alignment.CenterVertically) { MenuVectorIcon(RiloColors.TextMuted, 13.dp); Spacer(Modifier.width(5.dp)); Text("菜单 · 分类设置", color = RiloColors.TextMuted, fontSize = 12.sp) }
                }
            }
        }

        val dur = playerState.durationMs.coerceAtLeast(1L)
        val frac = (playerState.positionMs.toFloat() / dur).coerceIn(0f, 1f)
        if (screenState.seekBarActive || screenState.hudVisible) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 36.dp, vertical = 10.dp)) {
                if (screenState.seekBarActive) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatMs(playerState.positionMs), color = RiloColors.TextPrimary, fontSize = 12.sp)
                        Text(formatMs(playerState.durationMs), color = RiloColors.TextSecondary, fontSize = 12.sp)
                    }
                }
                Box(Modifier.fillMaxWidth().height(if (screenState.seekBarActive) 4.dp else 2.dp).background(Color(0x33FFFFFF), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(frac).height(if (screenState.seekBarActive) 4.dp else 2.dp).background(RiloColors.CinemaRed, RoundedCornerShape(2.dp)))
                }
            }
        }

        val err = playerState.errorMessage ?: screenState.feedError
        if (err != null) {
            Box(Modifier.align(Alignment.Center).background(Color(0xE614171E), RoundedCornerShape(10.dp)).border(1.dp, RiloColors.BorderHairline, RoundedCornerShape(10.dp)).padding(24.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(err, color = RiloColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text("按确认键重试 · 按菜单键打开扫码配对与诊断面板", color = RiloColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }
        screenState.toastMessage?.let { msg ->
            Box(Modifier.align(Alignment.TopCenter).padding(top = 24.dp).background(Color(0xE612151B), RoundedCornerShape(8.dp)).border(1.dp, RiloColors.BorderHairline, RoundedCornerShape(8.dp)).padding(horizontal = 18.dp, vertical = 9.dp)) {
                Text(msg, color = RiloColors.TextPrimary, fontSize = 13.sp)
            }
        }
        if (screenState.drawerOpen) RiloSettingsDrawer(viewModel, screenState, settings, diagnostic)
        if (screenState.showQrLogin) com.poixtig.rilo.ui.drawer.DouyinQrLoginDialog(onLoginSuccess = { viewModel.onQrLoginSuccess(it) }, onDismiss = { viewModel.closeQrLogin() })
        if (screenState.showExitDialog) ExitConfirmDialog({ viewModel.dismissExitDialog() }, { viewModel.confirmExit() })
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ObsidianCapsule(text: String, accentDot: Boolean = false) {
    Row(Modifier.background(RiloColors.SurfaceCapsule, RoundedCornerShape(6.dp)).border(1.dp, RiloColors.BorderHairline, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (accentDot) { Box(Modifier.size(6.dp).background(RiloColors.CinemaRed, CircleShape)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = RiloColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ExitConfirmDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(340.dp).background(Color(0xF514171E), RoundedCornerShape(12.dp)).border(1.dp, RiloColors.BorderHairline, RoundedCornerShape(12.dp)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("确认退出 Rilo？", color = RiloColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DialogBtn("取消", false, Modifier.weight(1f).focusRequester(cancelFocus), onCancel)
                DialogBtn("退出", true, Modifier.weight(1f), onConfirm)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DialogBtn(label: String, danger: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        modifier.background(if (f && danger) RiloColors.CinemaRed else if (f) Color(0xFF282E3B) else RiloColors.SurfaceElevated, RoundedCornerShape(8.dp))
            .border(1.dp, if (f) RiloColors.BorderFocused else RiloColors.BorderHairline, RoundedCornerShape(8.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }.padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = RiloColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

private fun formatCount(n: Long) = if (n >= 10_000L) String.format("%.1fw", n / 10_000f) else n.toString()
private fun formatMs(ms: Long): String { val s = (ms / 1000L).coerceAtLeast(0L); return String.format("%02d:%02d", s / 60, s % 60) }
