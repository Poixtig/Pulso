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


fun FeedViewModel.openQrLogin() { _screenState.value = _screenState.value.copy(drawerOpen = false, showQrLogin = true) }
fun FeedViewModel.closeQrLogin() { _screenState.value = _screenState.value.copy(showQrLogin = false) }
fun FeedViewModel.onQrLoginSuccess(cookie: String, webBridge: com.poixtig.pulso.data.api.DouyinWebBridge) {
    preferences.update { it.copy(cookie = cookie, cachedNickname = "", cachedMaskedUid = "") }
    webBridge.resetBridgeForAccountChange()
    _screenState.value = _screenState.value.copy(showQrLogin = false)
    scope.launch {
        dedupEngine.clearUnseenCache()
        verifyRealAccountNow(webBridge)
        loadMore(resetQueue = true)
    }
}
fun FeedViewModel.toggleShowDetailsOnSwitch() { preferences.update { it.copy(showDetailsOnSwitch = !it.showDetailsOnSwitch) } }
fun FeedViewModel.stepDetailDisplayMode(delta: Int = 1) {
    val all = com.poixtig.pulso.data.prefs.DetailDisplayMode.entries
    val cur = preferences.settings.value.detailDisplayMode
    val next = all[(all.indexOf(cur) + delta + all.size) % all.size]
    preferences.update { it.copy(detailDisplayMode = next, showDetailsOnSwitch = next != com.poixtig.pulso.data.prefs.DetailDisplayMode.CLEAN) }
    showToast("播放详情：${next.label}")
}
fun FeedViewModel.toggleResetDecoderOnSwitch() {
    val next = !preferences.settings.value.resetDecoderOnSwitch
    preferences.update { it.copy(resetDecoderOnSwitch = next) }
    showToast(if (next) "已开启切集重置解码器（兼容模式）" else "已关闭切集重置解码器")
}
fun FeedViewModel.toggleShowClockCapsule() {
    val next = !preferences.settings.value.showClockCapsule
    preferences.update { it.copy(showClockCapsule = next) }
}
fun FeedViewModel.refreshCacheSize(context: android.content.Context) {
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
fun FeedViewModel.stepCacheLimitTier(delta: Int, context: android.content.Context) {
    val all = com.poixtig.pulso.data.prefs.CacheLimitTier.entries
    val cur = preferences.settings.value.cacheLimitTier
    val next = all[(all.indexOf(cur) + delta + all.size) % all.size]
    preferences.update { it.copy(cacheLimitTier = next) }
    showToast("缓存上限：${next.label}")
    enforceCacheQuota(context)
}
fun FeedViewModel.enforceCacheQuota(context: android.content.Context) {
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
fun FeedViewModel.clearAllMediaCache(context: android.content.Context) {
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
fun FeedViewModel.cycleThemeMode() {
    val all = com.poixtig.pulso.ui.theme.PulsoThemeMode.entries
    val cur = preferences.settings.value.themeMode
    val next = all[(all.indexOf(cur) + 1) % all.size]
    preferences.update { it.copy(themeMode = next) }
    showToast("已切换至 ${next.label}")
}
fun FeedViewModel.toggleDanmaku() { preferences.update { it.copy(danmakuEnabled = !it.danmakuEnabled) } }
fun FeedViewModel.toggleDanmakuDedup() { preferences.update { it.copy(danmakuDedupEnabled = !it.danmakuDedupEnabled) } }
fun FeedViewModel.toggleDanmakuMergeCount() { preferences.update { it.copy(danmakuMergeCount = !it.danmakuMergeCount) } }
fun FeedViewModel.stepDanmakuFontSize(delta: Int = 1) {
    val tiers = listOf(14, 16, 19, 22, 26)
    val idx = tiers.indexOfFirst { it >= preferences.settings.value.danmakuFontSizeSp }.takeIf { it >= 0 } ?: 2
    val next = tiers[(idx + delta + tiers.size) % tiers.size]
    preferences.update { it.copy(danmakuFontSizeSp = next) }
}
fun FeedViewModel.stepDanmakuArea(delta: Int = 1) {
    val tiers = listOf(0.25f, 0.50f, 0.75f, 1.0f)
    val cur = preferences.settings.value.danmakuAreaRatio
    val idx = tiers.indices.minByOrNull { kotlin.math.abs(tiers[it] - cur) } ?: 1
    val next = tiers[(idx + delta + tiers.size) % tiers.size]
    preferences.update { it.copy(danmakuAreaRatio = next) }
}
fun FeedViewModel.stepDanmakuOpacity(delta: Int = 1) {
    val tiers = listOf(0.4f, 0.6f, 0.8f, 1.0f)
    val cur = preferences.settings.value.danmakuOpacity
    val idx = tiers.indices.minByOrNull { kotlin.math.abs(tiers[it] - cur) } ?: 2
    val next = tiers[(idx + delta + tiers.size) % tiers.size]
    preferences.update { it.copy(danmakuOpacity = next) }
}
fun FeedViewModel.stepDanmakuSpeed(delta: Int = 1) {
    val cur = preferences.settings.value.danmakuSpeedLevel.coerceIn(0, 2)
    val next = (cur + delta + 3) % 3
    preferences.update { it.copy(danmakuSpeedLevel = next) }
}
fun FeedViewModel.stepDanmakuOffset(deltaMs: Int) {
    val cur = preferences.settings.value.danmakuOffsetMs
    val next = (cur + deltaMs).coerceIn(-3000, 3000)
    preferences.update { it.copy(danmakuOffsetMs = next) }
}
fun FeedViewModel.stepAutoplayMode(delta: Int = 1) {
    val list = com.poixtig.pulso.data.prefs.AutoplayMode.entries
    val cur = preferences.settings.value.autoplayMode
    val next = list[(list.indexOf(cur) + delta + list.size) % list.size]
    preferences.update { it.copy(autoplayMode = next, autoAdvanceNext = next != com.poixtig.pulso.data.prefs.AutoplayMode.OFF) }
    playerHost.applyAutoAdvance(next != com.poixtig.pulso.data.prefs.AutoplayMode.OFF)
    PulsoDiagnostics.log("Player", "autoplay_dir=${next.name}")
    showToast("连播模式：${next.label}")
}

fun FeedViewModel.toggleDlnaCast() {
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

fun FeedViewModel.onDlnaSetMediaUri(url: String, title: String) {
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

fun FeedViewModel.onDlnaPlay() {
    scope.launch(Dispatchers.Main) {
        if (_screenState.value.dlnaCastActive) {
            playerHost.setPlaying(true)
            _screenState.value = _screenState.value.copy(isUserPaused = false)
        }
    }
}

fun FeedViewModel.onDlnaPause() {
    scope.launch(Dispatchers.Main) {
        if (_screenState.value.dlnaCastActive) {
            playerHost.setPlaying(false)
            _screenState.value = _screenState.value.copy(isUserPaused = true)
        }
    }
}

fun FeedViewModel.onDlnaStop() {
    scope.launch(Dispatchers.Main) {
        if (_screenState.value.dlnaCastActive) exitDlnaCast()
    }
}

fun FeedViewModel.onDlnaSeek(positionMs: Long) {
    scope.launch(Dispatchers.Main) {
        if (_screenState.value.dlnaCastActive) playerHost.seekToMs(positionMs)
    }
}

fun FeedViewModel.getDlnaSnapshot(): com.poixtig.pulso.cast.DlnaPlaybackSnapshot {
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

fun FeedViewModel.exitDlnaCast() {
    val st = _screenState.value
    if (!st.dlnaCastActive) return
    _screenState.value = st.copy(dlnaCastActive = false, dlnaCastTitle = "", dlnaCastUrl = "", isUserPaused = false)
    val cur = st.currentItem
    if (cur != null) playAt(st.currentIndex, cur)
    showToast("已退出原生投屏")
}

internal val recover403Attempts = mutableMapOf<String, Int>()
internal var recover403InFlightId: String? = null


fun FeedViewModel.logoutAndClearAll(webBridge: com.poixtig.pulso.data.api.DouyinWebBridge) {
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

fun FeedViewModel.openDrawer() {
    val u = lanCookieServer.start(scope)
    _screenState.value = _screenState.value.copy(drawerOpen = true, pairingUrl = u, logsUrl = lanCookieServer.buildLogsUrl(), dlnaStatusText = dlnaReceiver.statusSummary(), hudVisible = true)
    hudJob?.cancel()
}

fun FeedViewModel.closeDrawer() {
    lanCookieServer.stop()
    _screenState.value = _screenState.value.copy(drawerOpen = false)
    revealHud()
}

fun FeedViewModel.checkForUpdates(httpClient: OkHttpClient, manual: Boolean = false) {
    if (!manual && !PulsoUpdater.claimAutoCheckOnce()) return
    if (_screenState.value.isCheckingUpdate) return
    _screenState.value = _screenState.value.copy(isCheckingUpdate = true)
    if (manual) showToast("正在通过国内加速线路检查更新...")
    scope.launch {
        try {
            val res = PulsoUpdater.checkLatestRelease(httpClient, preferences.settings.value.updateChannel)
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
fun FeedViewModel.dismissInfoDialog() { _screenState.value = _screenState.value.copy(infoDialogTitle = null, infoDialogBody = null) }
fun FeedViewModel.verifyRealAccountNow(webBridge: com.poixtig.pulso.data.api.DouyinWebBridge) {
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
fun FeedViewModel.dismissUpdateDialog() { _screenState.value = _screenState.value.copy(availableUpdate = null, isDownloadingUpdate = false, updateProgress = 0) }
fun FeedViewModel.startUpdateDownload(ctx: Context, httpClient: OkHttpClient) {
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
fun FeedViewModel.triggerLogUploadOrQr(ctx: Context, httpClient: OkHttpClient) {
    val report = PulsoDiagnostics.buildReport(ctx)
    val logsUrl = lanCookieServer.start(scope)?.let { lanCookieServer.buildLogsUrl() }
    _screenState.value = _screenState.value.copy(logsUrl = logsUrl, showLogsQr = true)
    scope.launch {
        val res = PulsoDiagnostics.uploadGithubIssue(httpClient, "", report)
        res.onSuccess { showToast("日志已上传：$it") }
            .onFailure { showToast("已开启局域网扫码导出日志（手机扫码可一键提交 Issue）") }
    }
}

fun FeedViewModel.handleBackPress(): Boolean {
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

fun FeedViewModel.dismissExitDialog() { _screenState.value = _screenState.value.copy(showExitDialog = false) }
fun FeedViewModel.confirmExit() { _screenState.value = _screenState.value.copy(showExitDialog = false); onRequestExitApp() }
fun FeedViewModel.switchChannel(ch: FeedChannel) { preferences.update { it.copy(activeChannel = ch) }; savedMainItems = emptyList(); playerHost.stopForChannelSwitch(); _screenState.value = _screenState.value.copy(items = emptyList(), currentIndex = 0, activeSubFeedTitle = null, playContext = PlayContext.FEED, feedError = null); closeDrawer(); showToast("已切换至「${ch.label}」"); loadMore(resetQueue = true) }
fun FeedViewModel.manualRefreshPool() { dedupEngine.resetPoolForManualRefresh(preferences.settings.value.activeChannel); closeDrawer(); showToast("正在刷新推荐池..."); loadMore(resetQueue = true) }
private var savedBaseSpeedBeforeTemp2x: Float = 1.0f

fun FeedViewModel.toggleTempDoubleSpeed() {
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

fun FeedViewModel.resetTempDoubleSpeedIfActive() {
    if (_screenState.value.isTempDoubleSpeed) {
        playerHost.applySpeed(savedBaseSpeedBeforeTemp2x)
        _screenState.value = _screenState.value.copy(isTempDoubleSpeed = false)
    }
}


fun FeedViewModel.stepLiquidGlassMode(delta: Int) {
    val all = com.poixtig.pulso.data.prefs.LiquidGlassMode.entries
    val curIdx = all.indexOf(preferences.settings.value.liquidGlassMode).coerceAtLeast(0)
    val next = all[(curIdx + delta + all.size) % all.size]
    preferences.update { it.copy(liquidGlassMode = next) }
    showToast("液态玻璃质感：${next.label}")
}

fun FeedViewModel.cyclePlaybackSpeed() {
    val list = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val cur = preferences.settings.value.playbackSpeed
    val next = list[(list.indexOfFirst { it == cur }.coerceAtLeast(0) + 1) % list.size]
    preferences.update { it.copy(playbackSpeed = next) }; playerHost.applySpeed(next); showToast("倍速：${next}x")
}
fun FeedViewModel.toggleAutoAdvance() { val n = !preferences.settings.value.autoAdvanceNext; preferences.update { it.copy(autoAdvanceNext = n) }; playerHost.applyAutoAdvance(n) }
fun FeedViewModel.toggleShowPlayerStats() { val n = !preferences.settings.value.showPlayerStats; preferences.update { it.copy(showPlayerStats = n) }; showToast(if (n) "已开启极客播放信息浮窗" else "已关闭极客播放信息浮窗") }
fun FeedViewModel.toggleSyncCloudHistory() { val n = !preferences.settings.value.syncCloudHistory; preferences.update { it.copy(syncCloudHistory = n) }; showToast(if (n) "已开启同步观看历史到抖音" else "已关闭同步观看历史") }
fun FeedViewModel.togglePreloadEnabled() { val n = !preferences.settings.value.preloadEnabled; preferences.update { it.copy(preloadEnabled = n) }; if (!n) playerHost.prebufferManager.cancel() }
fun FeedViewModel.togglePreloadCount() { preferences.update { it.copy(preloadCount = if (it.preloadCount == 1) 2 else 1) } }
fun FeedViewModel.cycleQualityPref() { val list = VideoQualityPref.entries; val cur = preferences.settings.value.qualityPref; val next = list[(list.indexOf(cur) + 1) % list.size]; preferences.update { it.copy(qualityPref = next) }; showToast("画质偏好：${next.label}") }
fun FeedViewModel.cycleCodecPref() { val list = VideoCodecPref.entries; val cur = preferences.settings.value.codecPref; val next = list[(list.indexOf(cur) + 1) % list.size]; preferences.update { it.copy(codecPref = next) }; showToast("视频编码：${next.label}") }
fun FeedViewModel.toggleLandscapeOnly() { val next = !preferences.settings.value.landscapeOnly; preferences.update { it.copy(landscapeOnly = next) }; showToast(if (next) "已开启「仅看横屏视频」，将在下一批生效" else "已关闭竖屏屏蔽") }
fun FeedViewModel.toggleMtkWorkaround() { preferences.update { it.copy(enableMtkSurfaceWorkaround = !it.enableMtkSurfaceWorkaround) } }
fun FeedViewModel.toggleTextureViewFallback() { preferences.update { it.copy(useTextureViewFallback = !it.useTextureViewFallback) } }
fun FeedViewModel.toggleMinimalTransitions() { preferences.update { it.copy(minimalTransitions = !it.minimalTransitions) } }
fun FeedViewModel.toggleConfirmOnExit() { preferences.update { it.copy(confirmOnExit = !it.confirmOnExit) } }
fun FeedViewModel.toggleRetentionDays() { preferences.update { it.copy(dedupRetentionDays = if (it.dedupRetentionDays == 30) 14 else 30) } }
fun FeedViewModel.clearDedupHistory() { scope.launch(Dispatchers.IO) { val n = dedupEngine.clearAllHistory(); showToast("已清空 $n 条去重记录") } }
fun FeedViewModel.cycleSleepTimer() {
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
fun FeedViewModel.validateCookieNow() { scope.launch { showToast("登录态校验：${dedupEngine.refreshCookieHealth().label}") } }
fun FeedViewModel.clearCookieToGuest() { preferences.update { it.copy(cookie = "", cachedNickname = "", cachedMaskedUid = "") }; scope.launch { dedupEngine.refreshCookieHealth(); showToast("已切访客态") } }
fun FeedViewModel.importCookieFromLocalFile(ctx: Context) {
    scope.launch {
        lanCookieServer.importCookieFromLocalFile(ctx)
            .onSuccess { dedupEngine.refreshCookieHealth(); showToast("导入成功：${it.label}") }
            .onFailure { showToast(it.message ?: "导入失败") }
    }
}
fun FeedViewModel.onCookiePushedFromLan(h: CookieHealth) { scope.launch { dedupEngine.refreshCookieHealth(); showToast("收到局域网 Cookie：${h.label}") } }

fun FeedViewModel.toggleUpdateChannel() {
    val next = if (preferences.settings.value.updateChannel == com.poixtig.pulso.data.prefs.UpdateChannel.STABLE) {
        com.poixtig.pulso.data.prefs.UpdateChannel.BETA
    } else {
        com.poixtig.pulso.data.prefs.UpdateChannel.STABLE
    }
    preferences.update { it.copy(updateChannel = next) }
    showToast("更新通道已切换为：${next.label}")
}
