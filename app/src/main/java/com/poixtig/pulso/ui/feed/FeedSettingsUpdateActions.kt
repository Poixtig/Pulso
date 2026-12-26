package com.poixtig.pulso.ui.feed

import android.content.Context
import coil3.imageLoader
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.data.api.CookieHealth
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.diag.PulsoDiagnostics
import com.poixtig.pulso.update.PulsoUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

fun FeedViewModel.openQrLogin() { _screenState.update { it.copy(drawerOpen = false, showQrLogin = true) } }
fun FeedViewModel.closeQrLogin() { _screenState.update { it.copy(showQrLogin = false) } }
fun FeedViewModel.onQrLoginSuccess(cookie: String, webBridge: com.poixtig.pulso.data.api.DouyinWebBridge) {
    preferences.update { it.copy(cookie = cookie, cachedNickname = "", cachedMaskedUid = "") }
    webBridge.resetBridgeForAccountChange()
    _screenState.update { it.copy(showQrLogin = false) }
    scope.launch {
        dedupEngine.clearUnseenCache()
        verifyRealAccountNow(webBridge)
        loadMore(resetQueue = true)
    }
}
fun FeedViewModel.stepDetailDisplayMode(delta: Int = 1) {
    val all = com.poixtig.pulso.data.prefs.DetailDisplayMode.entries
    val cur = preferences.settings.value.detailDisplayMode
    val next = all[(all.indexOf(cur) + delta + all.size) % all.size]
    preferences.update { it.copy(detailDisplayMode = next) }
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
fun FeedViewModel.refreshCacheSize(context: Context) {
    scope.launch(Dispatchers.IO) {
        val videoBytes = playerHost.getVideoCacheSizeBytes()
        val imgDir = java.io.File(context.applicationContext.cacheDir, PulsoApp.IMG_CACHE_DIR)
        val imgBytes = runCatching {
            if (imgDir.exists()) imgDir.walkTopDown().filter { it.isFile && !it.name.startsWith("journal") }.sumOf { it.length() } else 0L
        }.getOrDefault(0L)
        val totalMb = (videoBytes + imgBytes) / (1024.0 * 1024.0)
        _screenState.update { it.copy(cacheSizeText = String.format("%.1f MB", totalMb)) }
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
fun FeedViewModel.enforceCacheQuota(context: Context) {
    scope.launch(Dispatchers.IO) {
        val app = context.applicationContext as PulsoApp
        val cap = preferences.settings.value.cacheLimitTier.effectiveCapBytes(app.cacheDir)
        playerHost.enforceVideoCacheQuota((cap * 75L) / 100L)
        app.trimImageCacheDir(java.io.File(app.cacheDir, PulsoApp.IMG_CACHE_DIR), (cap * 25L) / 100L)
        refreshCacheSize(context)
    }
}
fun FeedViewModel.clearAllMediaCache(context: Context) {
    if (_screenState.value.isClearingCache) return
    _screenState.update { it.copy(isClearingCache = true) }
    scope.launch(Dispatchers.IO) {
        val freedVideo = playerHost.clearVideoCache()
        var freedImg = 0L
        runCatching {
            val imgDir = java.io.File(context.applicationContext.cacheDir, PulsoApp.IMG_CACHE_DIR)
            if (imgDir.exists()) {
                freedImg = imgDir.walkTopDown().filter { it.isFile && !it.name.startsWith("journal") }.sumOf { it.length() }
            }
            context.imageLoader.memoryCache?.clear()
            context.imageLoader.diskCache?.clear()
        }
        val freedMb = (freedVideo + freedImg) / (1024.0 * 1024.0)
        val remVideo = playerHost.getVideoCacheSizeBytes()
        val remMb = remVideo / (1024.0 * 1024.0)
        _screenState.update { it.copy(
            isClearingCache = false,
            cacheSizeText = String.format("%.1f MB", remMb)
        ) }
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
        scope.launch { delay(300L); _screenState.update { it.copy(dlnaStatusText = dlnaReceiver.statusSummary()) } }
        showToast("已开启原生投屏接收（设备名：Pulso）")
    } else {
        dlnaReceiver.stop()
        _screenState.update { it.copy(dlnaStatusText = "已关闭") }
        showToast("已关闭原生投屏接收")
    }
}

fun FeedViewModel.onDlnaSetMediaUri(url: String, title: String) {
    scope.launch(Dispatchers.Main) {
        _screenState.update { it.copy(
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
        ) }
        playerHost.playExternalUrl(url)
        showToast("原生投屏已连接：${title.take(20).ifBlank { "正在播放" }}")
    }
}

fun FeedViewModel.onDlnaPlay() {
    scope.launch(Dispatchers.Main) {
        if (_screenState.value.dlnaCastActive) {
            playerHost.setPlaying(true)
            _screenState.update { it.copy(isUserPaused = false) }
        }
    }
}

fun FeedViewModel.onDlnaPause() {
    scope.launch(Dispatchers.Main) {
        if (_screenState.value.dlnaCastActive) {
            playerHost.setPlaying(false)
            _screenState.update { it.copy(isUserPaused = true) }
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
    _screenState.update { it.copy(dlnaCastActive = false, dlnaCastTitle = "", dlnaCastUrl = "", isUserPaused = false) }
    val cur = st.currentItem
    if (cur != null) playAt(st.currentIndex, cur)
    showToast("已退出原生投屏")
}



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
        _screenState.update { it.copy(infoDialogTitle = "已退出登录", infoDialogBody = "已彻底清空登录态并自动重建访客环境，现在可以顺畅刷推荐或重新扫码登录。") }
    }
}

fun FeedViewModel.openDrawer() {
    val u = lanCookieServer.start(scope)
    _screenState.update { it.copy(drawerOpen = true, pairingUrl = u, logsUrl = lanCookieServer.buildLogsUrl(), dlnaStatusText = dlnaReceiver.statusSummary(), hudVisible = true) }
    hudJob?.cancel()
}

fun FeedViewModel.closeDrawer() {
    lanCookieServer.stop()
    _screenState.update { it.copy(drawerOpen = false) }
    revealHud()
}

fun FeedViewModel.checkForUpdates(httpClient: OkHttpClient, manual: Boolean = false) {
    if (!manual && !PulsoUpdater.claimAutoCheckOnce()) return
    if (_screenState.value.isCheckingUpdate) return
    _screenState.update { it.copy(isCheckingUpdate = true) }
    if (manual) showToast("正在通过国内加速线路检查更新...")
    scope.launch {
        try {
            val res = PulsoUpdater.checkLatestRelease(httpClient, preferences.settings.value.updateChannel)
            res.onSuccess { outcome ->
                if (outcome.latest != null) {
                    _screenState.update { it.copy(drawerOpen = false, availableUpdate = outcome.latest) }
                } else if (manual) {
                    _screenState.update { it.copy(
                        infoDialogTitle = "已是最新版本",
                        infoDialogBody = "当前版本：v${com.poixtig.pulso.BuildConfig.VERSION_NAME}\n线上最新：v${outcome.remoteVersion}\n检测线路：${outcome.sourceUsed}"
                    ) }
                }
            }.onFailure { err ->
                if (manual) {
                    _screenState.update { it.copy(
                        infoDialogTitle = "检查更新失败",
                        infoDialogBody = "无法获取最新版本信息，请检查电视网络连接：\n${err.message ?: "未知网络异常"}"
                    ) }
                }
            }
        } finally {
            _screenState.update { it.copy(isCheckingUpdate = false) }
        }
    }
}
fun FeedViewModel.dismissInfoDialog() { _screenState.update { it.copy(infoDialogTitle = null, infoDialogBody = null) } }
fun FeedViewModel.verifyRealAccountNow(webBridge: com.poixtig.pulso.data.api.DouyinWebBridge) {
    if (_screenState.value.isCheckingAuth) return
    _screenState.update { it.copy(isCheckingAuth = true) }
    showToast("正在向抖音验证真实账号信息...")
    scope.launch {
        try {
            val res = dedupEngine.verifyRealAccount(webBridge)
            val title = if (res.health == CookieHealth.VALID) "登录态有效：@${res.nickname}" else "登录态校验：${res.health.label}"
            _screenState.update { it.copy(infoDialogTitle = title, infoDialogBody = res.detailMessage) }
        } finally {
            _screenState.update { it.copy(isCheckingAuth = false) }
        }
    }
}
fun FeedViewModel.dismissUpdateDialog() {
    updateDownloadJob?.cancel()
    updateDownloadJob = null
    _screenState.update { it.copy(availableUpdate = null, isDownloadingUpdate = false, updateProgress = 0) }
}
fun FeedViewModel.startUpdateDownload(ctx: Context, httpClient: OkHttpClient) {
    val info = _screenState.value.availableUpdate ?: return
    if (_screenState.value.isDownloadingUpdate) return
    _screenState.update { it.copy(isDownloadingUpdate = true, updateProgress = 0) }
    updateDownloadJob?.cancel()
    updateDownloadJob = scope.launch {
        val res = PulsoUpdater.downloadApk(ctx, httpClient, info) { pct ->
            _screenState.update { it.copy(updateProgress = pct) }
        }
        res.onSuccess { file ->
            when (PulsoUpdater.launchInstaller(ctx, file)) {
                com.poixtig.pulso.update.InstallLaunchResult.LAUNCHED -> {
                    _screenState.update { it.copy(isDownloadingUpdate = false, availableUpdate = null) }
                }
                com.poixtig.pulso.update.InstallLaunchResult.NEED_PERMISSION -> {
                    _screenState.update { it.copy(isDownloadingUpdate = false) }
                    showToast("请先在系统设置允许「安装未知应用」，授权后再次点击更新安装")
                }
                com.poixtig.pulso.update.InstallLaunchResult.FAILED -> {
                    _screenState.update { it.copy(isDownloadingUpdate = false) }
                    showToast("唤起系统安装器失败，请检查权限或稍后重试")
                }
            }
        }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) return@launch
            _screenState.update { it.copy(isDownloadingUpdate = false) }
            showToast("下载更新失败：${err.message ?: "请稍后重试"}")
        }
    }
}
fun FeedViewModel.triggerLogUploadOrQr(ctx: Context, httpClient: OkHttpClient) {
    val report = PulsoDiagnostics.buildReport(ctx)
    val logsUrl = lanCookieServer.start(scope)?.let { lanCookieServer.buildLogsUrl() }
    _screenState.update { it.copy(logsUrl = logsUrl, showLogsQr = true) }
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
    if (s.showLogsQr) { _screenState.update { it.copy(showLogsQr = false) }; return true }
    if (s.showQrLogin) { closeQrLogin(); return true }
    if (s.showExitDialog) { _screenState.update { it.copy(showExitDialog = false) }; return true }
    if (s.drawerOpen) { closeDrawer(); return true }
    if (s.dlnaCastActive) { exitDlnaCast(); return true }
    if (s.seekBarActive) {
        pendingSeekTargetMs = -1L; seekCommitJob?.cancel(); playerHost.setScrubbingMode(false)
        _screenState.update { it.copy(seekBarActive = false, seekCapsuleVisible = false, seekPreviewMs = -1L) }
        return true
    }
    if (s.activeSubFeedTitle != null) { return exitSubFeedIfActive() }
    if (preferences.settings.value.confirmOnExit) {
        _screenState.update { it.copy(showExitDialog = true) }
    } else {
        onRequestExitApp()
    }
    return true
}

fun FeedViewModel.dismissExitDialog() { _screenState.update { it.copy(showExitDialog = false) } }
fun FeedViewModel.confirmExit() { _screenState.update { it.copy(showExitDialog = false) }; onRequestExitApp() }
fun FeedViewModel.switchChannel(ch: FeedChannel) { preferences.update { it.copy(activeChannel = ch) }; savedMainItems = emptyList(); playerHost.stopForChannelSwitch(); _screenState.update { it.copy(items = emptyList(), currentIndex = 0, activeSubFeedTitle = null, playContext = PlayContext.FEED, feedError = null) }; closeDrawer(); showToast("已切换至「${ch.label}」"); loadMore(resetQueue = true) }
fun FeedViewModel.manualRefreshPool() { dedupEngine.resetPoolForManualRefresh(preferences.settings.value.activeChannel); closeDrawer(); showToast("正在刷新推荐池..."); loadMore(resetQueue = true) }

fun FeedViewModel.toggleTempDoubleSpeed() {
    val st = _screenState.value
    if (st.isTempDoubleSpeed) {
        val restore = savedBaseSpeedBeforeTemp2x
        playerHost.applySpeed(restore)
        _screenState.update { it.copy(isTempDoubleSpeed = false) }
        showToast("已恢复 ${if (restore == 1.0f) "1.0x" else "${restore}x"} 播放")
        PulsoDiagnostics.log("Action", "Temp2x OFF restore=$restore")
    } else {
        savedBaseSpeedBeforeTemp2x = preferences.settings.value.playbackSpeed
        playerHost.applySpeed(2.0f)
        _screenState.update { it.copy(isTempDoubleSpeed = true) }
        showToast("已开启 2.0x 倍速（再次双击左键恢复）")
        PulsoDiagnostics.log("Action", "Temp2x ON base=$savedBaseSpeedBeforeTemp2x")
    }
}

fun FeedViewModel.resetTempDoubleSpeedIfActive() {
    if (_screenState.value.isTempDoubleSpeed) {
        playerHost.applySpeed(savedBaseSpeedBeforeTemp2x)
        _screenState.update { it.copy(isTempDoubleSpeed = false) }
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
fun FeedViewModel.toggleShowPlayerStats() { val n = !preferences.settings.value.showPlayerStats; preferences.update { it.copy(showPlayerStats = n) }; showToast(if (n) "已开启极客播放信息浮窗" else "已关闭极客播放信息浮窗") }
fun FeedViewModel.toggleSyncCloudHistory() { val n = !preferences.settings.value.syncCloudHistory; preferences.update { it.copy(syncCloudHistory = n) }; showToast(if (n) "已开启同步观看历史到抖音" else "已关闭同步观看历史") }
fun FeedViewModel.togglePreloadEnabled() { val n = !preferences.settings.value.preloadEnabled; preferences.update { it.copy(preloadEnabled = n) }; if (!n) playerHost.prebufferManager.cancel() }
fun FeedViewModel.togglePreloadCount() { preferences.update { it.copy(preloadCount = if (it.preloadCount == 1) 2 else 1) } }
fun FeedViewModel.cycleQualityPref() { val list = VideoQualityPref.entries; val cur = preferences.settings.value.qualityPref; val next = list[(list.indexOf(cur) + 1) % list.size]; preferences.update { it.copy(qualityPref = next) }; showToast("画质偏好：${next.label}") }
fun FeedViewModel.cycleCodecPref() { val list = VideoCodecPref.entries; val cur = preferences.settings.value.codecPref; val next = list[(list.indexOf(cur) + 1) % list.size]; preferences.update { it.copy(codecPref = next) }; showToast("视频编码：${next.label}") }
fun FeedViewModel.toggleLandscapeOnly() { val next = !preferences.settings.value.landscapeOnly; preferences.update { it.copy(landscapeOnly = next) }; showToast(if (next) "已开启「仅看横屏视频」，将在下一批生效" else "已关闭竖屏屏蔽") }
fun FeedViewModel.toggleMtkWorkaround() { preferences.update { it.copy(enableMtkSurfaceWorkaround = !it.enableMtkSurfaceWorkaround) } }
fun FeedViewModel.toggleTextureViewFallback() { preferences.update { it.copy(useTextureViewFallback = !it.useTextureViewFallback) } }
fun FeedViewModel.toggleConfirmOnExit() { preferences.update { it.copy(confirmOnExit = !it.confirmOnExit) } }
fun FeedViewModel.toggleMinimalTransitions() { val n = !preferences.settings.value.minimalTransitions; preferences.update { it.copy(minimalTransitions = n) }; showToast(if (n) "已开启减弱动态效果" else "已恢复标准动效") }
fun FeedViewModel.toggleRetentionDays() { preferences.update { it.copy(dedupRetentionDays = if (it.dedupRetentionDays == 30) 14 else 30) } }
fun FeedViewModel.clearDedupHistory() { scope.launch(Dispatchers.IO) { val n = dedupEngine.clearAllHistory(); showToast("已清空 $n 条去重记录") } }
fun FeedViewModel.cycleSleepTimer() {
    val opts = listOf(0, 30, 60, 90); val cur = preferences.settings.value.sleepTimerMinutes
    val next = opts[(opts.indexOf(cur).coerceAtLeast(0) + 1) % opts.size]
    preferences.update { it.copy(sleepTimerMinutes = next) }; sleepJob?.cancel()
    _screenState.update { it.copy(sleepRemainingMinutes = next) }
    if (next > 0) {
        showToast("定时关闭：$next 分钟")
        sleepJob = scope.launch {
            var rem = next
            while (rem > 0) { delay(60_000L); rem--; _screenState.update { it.copy(sleepRemainingMinutes = rem) } }
            playerHost.pauseForBackground(); onRequestExitApp()
        }
    } else showToast("已关闭定时休眠")
}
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
