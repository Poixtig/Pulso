package com.poixtig.pulso.ui.drawer

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.BuildConfig
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.data.api.FeedFetchDiagnostic
import com.poixtig.pulso.data.prefs.PulsoSettings
import com.poixtig.pulso.ui.feed.FeedScreenState
import com.poixtig.pulso.ui.feed.FeedViewModel
import com.poixtig.pulso.ui.feed.*
import com.poixtig.pulso.ui.theme.LocalPulsoPalette

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun AccountSettingsPanel(
    context: Context,
    viewModel: FeedViewModel,
    screenState: FeedScreenState,
    settings: PulsoSettings,
    diagnostic: FeedFetchDiagnostic,
    firstFocus: FocusRequester
) {
    DrawerRow(
        "抖音 App 扫码登录",
        if (settings.hasUserCookie) "重新扫码" else "推荐",
        highlighted = !settings.hasUserCookie,
        modifier = Modifier.focusRequester(firstFocus).focusProperties { up = FocusRequester.Cancel }
    ) { viewModel.openQrLogin() }
    DrawerRow(
        "校验当前登录态",
        if (screenState.isCheckingAuth) "校验中..." else if (settings.cachedNickname.isNotBlank()) "@${settings.cachedNickname}" else diagnostic.cookieHealth.label
    ) { val app = context.applicationContext as PulsoApp; viewModel.verifyRealAccountNow(app.webBridge) }
    DrawerRow(
        "退出登录 / 清除数据",
        if (settings.hasUserCookie) "彻底清空" else "未登录"
    ) { val app = context.applicationContext as PulsoApp; viewModel.logoutAndClearAll(app.webBridge) }
    SubSectionTitle("备用：局域网扫码推送 Cookie")
    Row(
        Modifier.fillMaxWidth()
            .background(LocalPulsoPalette.current.chipBg, RoundedCornerShape(14.dp))
            .border(1.dp, LocalPulsoPalette.current.border, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val url = screenState.pairingUrl
        if (url != null) {
            QrCodeCanvas(url, 92.dp); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("手机浏览器打开：", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(url, color = LocalPulsoPalette.current.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            Text("未检测到有效局域网 IPv4", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp)
        }
    }
    DrawerRow(
        "从本地 cookie.txt 导入",
        "Download/pulso_cookie.txt",
        modifier = Modifier.focusProperties { down = FocusRequester.Cancel }
    ) { viewModel.importCookieFromLocalFile(context) }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PlaybackSettingsPanel(
    viewModel: FeedViewModel,
    screenState: FeedScreenState,
    settings: PulsoSettings,
    firstFocus: FocusRequester
) {
    DrawerRow(
        "播放倍速", "${settings.playbackSpeed}x",
        modifier = Modifier.focusRequester(firstFocus).focusProperties { up = FocusRequester.Cancel },
        onStepRight = { viewModel.cyclePlaybackSpeed() }
    ) { viewModel.cyclePlaybackSpeed() }
    DrawerRow(
        "播完自动连播", "${settings.autoplayMode.label} ›",
        onStepRight = { viewModel.stepAutoplayMode(1) }
    ) { viewModel.stepAutoplayMode(1) }
    DrawerRow("提前加载后续视频", if (settings.preloadEnabled) "开启" else "关闭", onStepRight = { viewModel.togglePreloadEnabled() }) { viewModel.togglePreloadEnabled() }
    DrawerRow("同步观看历史到抖音", if (settings.syncCloudHistory) "开启" else "关闭", onStepRight = { viewModel.toggleSyncCloudHistory() }) { viewModel.toggleSyncCloudHistory() }
    DrawerRow("极客播放信息浮窗", if (settings.showPlayerStats) "开启" else "关闭", onStepRight = { viewModel.toggleShowPlayerStats() }) { viewModel.toggleShowPlayerStats() }
    if (settings.preloadEnabled) {
        DrawerRow("预加载数量", "${settings.preloadCount} 条（磁盘缓存）", onStepRight = { viewModel.togglePreloadCount() }) { viewModel.togglePreloadCount() }
    }
    SubSectionTitle("硬件解码与画面兼容")
    DrawerRow("画质偏好", "${settings.qualityPref.label} ›", onStepRight = { viewModel.cycleQualityPref() }) { viewModel.cycleQualityPref() }
    DrawerRow("视频编码偏好", "${settings.codecPref.label} ›", onStepRight = { viewModel.cycleCodecPref() }) { viewModel.cycleCodecPref() }
    DrawerRow("仅看横屏视频", if (settings.landscapeOnly) "已开启" else "关闭", onStepRight = { viewModel.toggleLandscapeOnly() }) { viewModel.toggleLandscapeOnly() }
    DrawerRow("Surface 绿带兼容修复", if (settings.enableMtkSurfaceWorkaround) "开启" else "关闭", onStepRight = { viewModel.toggleMtkWorkaround() }) { viewModel.toggleMtkWorkaround() }
    DrawerRow("切集重置解码器（防卡死）", if (settings.resetDecoderOnSwitch) "开启" else "关闭", onStepRight = { viewModel.toggleResetDecoderOnSwitch() }) { viewModel.toggleResetDecoderOnSwitch() }
    DrawerRow("渲染视图模式", if (settings.useTextureViewFallback) "TextureView" else "SurfaceView", onStepRight = { viewModel.toggleTextureViewFallback() }) { viewModel.toggleTextureViewFallback() }
    SubSectionTitle("多屏互动")
    DrawerRow(
        "原生投屏接收 (DLNA)",
        if (settings.dlnaCastEnabled) screenState.dlnaStatusText.ifBlank { "已开启" } else "已关闭",
        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
        onStepRight = { viewModel.toggleDlnaCast() }
    ) { viewModel.toggleDlnaCast() }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DisplaySettingsPanel(
    context: Context,
    viewModel: FeedViewModel,
    screenState: FeedScreenState,
    settings: PulsoSettings,
    firstFocus: FocusRequester
) {
    SubSectionTitle("iOS 27 液态玻璃质感（实时生效）")
    DrawerRow(
        "液态玻璃通透度", "${settings.liquidGlassMode.label} ›",
        modifier = Modifier.focusRequester(firstFocus).focusProperties { up = FocusRequester.Cancel },
        onStepRight = { viewModel.stepLiquidGlassMode(1) }
    ) { viewModel.stepLiquidGlassMode(1) }
    SubSectionTitle("弹幕设置")
    DrawerRow("视频弹幕开关", if (settings.danmakuEnabled) "已开启" else "关闭", onStepRight = { viewModel.toggleDanmaku() }) { viewModel.toggleDanmaku() }
    DrawerRow("过滤重复弹幕", if (settings.danmakuDedupEnabled) "开启" else "关闭", onStepRight = { viewModel.toggleDanmakuDedup() }) { viewModel.toggleDanmakuDedup() }
    if (settings.danmakuDedupEnabled) {
        DrawerRow("合并重复弹幕计数", if (settings.danmakuMergeCount) "开启（显示 ×N）" else "关闭（仅留首条）", onStepRight = { viewModel.toggleDanmakuMergeCount() }) { viewModel.toggleDanmakuMergeCount() }
    }
    val fontLabel = when (settings.danmakuFontSizeSp) {
        14 -> "极小 (14sp)"; 16 -> "小 (16sp)"; 22 -> "大 (22sp)"; 26 -> "特大 (26sp)"; else -> "标准 (19sp)"
    }
    val areaLabel = when {
        settings.danmakuAreaRatio <= 0.30f -> "顶部 25%"
        settings.danmakuAreaRatio <= 0.55f -> "半屏 50%"
        settings.danmakuAreaRatio <= 0.80f -> "3/4 屏 75%"
        else -> "全屏 100%"
    }
    val speedLabel = when (settings.danmakuSpeedLevel) { 0 -> "慢速"; 2 -> "快速"; else -> "标准" }
    val offSec = settings.danmakuOffsetMs / 1000f
    val offLabel = if (settings.danmakuOffsetMs == 0) "0.0s（默认）" else String.format("%+.1fs", offSec)

    DrawerRow("弹幕文字大小", "$fontLabel ›", onStepRight = { viewModel.stepDanmakuFontSize(1) }) { viewModel.stepDanmakuFontSize(1) }
    DrawerRow("弹幕显示区域", "$areaLabel ›", onStepRight = { viewModel.stepDanmakuArea(1) }) { viewModel.stepDanmakuArea(1) }
    DrawerRow("弹幕透明度", "${(settings.danmakuOpacity * 100).toInt()}% ›", onStepRight = { viewModel.stepDanmakuOpacity(1) }) { viewModel.stepDanmakuOpacity(1) }
    DrawerRow("弹幕滚动速度", "$speedLabel ›", onStepRight = { viewModel.stepDanmakuSpeed(1) }) { viewModel.stepDanmakuSpeed(1) }
    DrawerRow("弹幕时间偏移校准", "$offLabel ›", onStepRight = { viewModel.stepDanmakuOffset(500) }) { viewModel.stepDanmakuOffset(500) }
    SubSectionTitle("外观与交互")
    DrawerRow("外观主题（浅色/深色）", "${settings.themeMode.label} ›", onStepRight = { viewModel.cycleThemeMode() }) { viewModel.cycleThemeMode() }
    DrawerRow("减弱动态效果", if (settings.minimalTransitions) "已开启" else "关闭", onStepRight = { viewModel.toggleMinimalTransitions() }) { viewModel.toggleMinimalTransitions() }
    DrawerRow("播放详情显示模式", "${settings.detailDisplayMode.label} ›", onStepRight = { viewModel.stepDetailDisplayMode(1) }) { viewModel.stepDetailDisplayMode(1) }
    DrawerRow("右上角实时时钟", if (settings.showClockCapsule) "开启" else "关闭", onStepRight = { viewModel.toggleShowClockCapsule() }) { viewModel.toggleShowClockCapsule() }
    DrawerRow("退出防误触模式", if (settings.confirmOnExit) "弹窗二次确认" else "双击返回退出", onStepRight = { viewModel.toggleConfirmOnExit() }) { viewModel.toggleConfirmOnExit() }
    DrawerRow("定时休眠关闭", if (settings.sleepTimerMinutes == 0) "关闭" else "${settings.sleepTimerMinutes} 分钟", onStepRight = { viewModel.cycleSleepTimer() }) { viewModel.cycleSleepTimer() }
    SubSectionTitle("作者与合集连播")
    val curItem = screenState.items.getOrNull(screenState.currentIndex)
    val hasMix = !curItem?.mixId.isNullOrBlank()
    DrawerRow(
        "查看当前作者主页",
        curItem?.authorName?.let { "@$it" } ?: "暂无",
        modifier = if (!hasMix) Modifier.focusProperties { down = FocusRequester.Cancel } else Modifier
    ) { val app = context.applicationContext as PulsoApp; viewModel.openCurrentAuthorVideos(app) }
    if (hasMix) {
        DrawerRow(
            "查看当前合集剧集",
            curItem!!.mixName.ifBlank { "剧集列表" },
            modifier = Modifier.focusProperties { down = FocusRequester.Cancel }
        ) { val app = context.applicationContext as PulsoApp; viewModel.openCurrentMixVideos(app) }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun StorageSettingsPanel(
    context: Context,
    viewModel: FeedViewModel,
    screenState: FeedScreenState,
    settings: PulsoSettings,
    diagnostic: FeedFetchDiagnostic,
    firstFocus: FocusRequester
) {
    LaunchedEffect(settings.cacheLimitTier) { viewModel.refreshCacheSize(context) }
    val limitLabel = "${settings.cacheLimitTier.limitMb} MB"
    DrawerRow(
        "缓存上限（自动清理）", "${settings.cacheLimitTier.label} ›",
        modifier = Modifier.focusRequester(firstFocus).focusProperties { up = FocusRequester.Cancel },
        onStepRight = { viewModel.stepCacheLimitTier(1, context) }
    ) { viewModel.stepCacheLimitTier(1, context) }
    DrawerRow("当前缓存占用", if (screenState.isClearingCache) "清理中..." else "${screenState.cacheSizeText} / $limitLabel · 点击清理") { viewModel.clearAllMediaCache(context) }
    DrawerRow("本地去重保留周期", "${settings.dedupRetentionDays} 天", onStepRight = { viewModel.toggleRetentionDays() }) { viewModel.toggleRetentionDays() }
    DrawerRow(
        "清空本地去重记录", "当前 ${screenState.watchedRecordCount} 条",
        modifier = Modifier.focusProperties { down = FocusRequester.Cancel }
    ) { viewModel.clearDedupHistory() }
    SubSectionTitle("最近一次拉流去重统计")
    Text(
        "${diagnostic.statusMessage}\n上次重复率：${diagnostic.lastDuplicateRatePercent}% · 缓存配额：$limitLabel",
        color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp, lineHeight = 20.sp
    )
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun DiagnosticsSettingsPanel(
    context: Context,
    viewModel: FeedViewModel,
    screenState: FeedScreenState,
    firstFocus: FocusRequester
) {
    val curSettings by viewModel.settings.collectAsState()
    DrawerRow(
        "更新通道",
        "${curSettings.updateChannel.label} ›",
        modifier = Modifier.focusRequester(firstFocus).focusProperties { up = FocusRequester.Cancel },
        onStepRight = { viewModel.toggleUpdateChannel() }
    ) { viewModel.toggleUpdateChannel() }
    DrawerRow(
        "检查应用更新",
        if (screenState.isCheckingUpdate) "检查中..." else "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    ) { val app = context.applicationContext as PulsoApp; viewModel.checkForUpdates(app.httpClient, manual = true) }
    DrawerRow(
        "导出诊断日志",
        if (screenState.showLogsQr) "已展开" else "点击获取",
        modifier = Modifier.focusProperties { down = FocusRequester.Cancel }
    ) { val app = context.applicationContext as PulsoApp; viewModel.triggerLogUploadOrQr(context, app.httpClient) }
    if (screenState.showLogsQr) {
        Row(
            Modifier.fillMaxWidth()
                .background(LocalPulsoPalette.current.chipBg, RoundedCornerShape(14.dp))
                .border(1.dp, LocalPulsoPalette.current.border, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val lUrl = screenState.logsUrl
            if (lUrl != null) {
                QrCodeCanvas(lUrl, 92.dp); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("手机扫码获取运行日志：", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(lUrl, color = LocalPulsoPalette.current.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Text("未检测到有效局域网 IPv4", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp)
            }
        }
    }
    SubSectionTitle("关于 Pulso")
    Text(
        "Pulso v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})\nAndroid TV 原生短视频客户端 · 固定签名覆盖升级",
        color = LocalPulsoPalette.current.textMuted, fontSize = 14.sp, lineHeight = 20.sp
    )
}
