package com.poixtig.pulso.ui.drawer
import com.poixtig.pulso.ui.theme.pulsoTvOsGlass

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.poixtig.pulso.BuildConfig
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.api.FeedFetchDiagnostic
import com.poixtig.pulso.data.prefs.PulsoSettings
import com.poixtig.pulso.ui.feed.FeedScreenState
import com.poixtig.pulso.ui.feed.FeedViewModel
import com.poixtig.pulso.ui.icons.CategoryVectorIcon
import com.poixtig.pulso.ui.icons.ChevronRightVectorIcon
import com.poixtig.pulso.ui.icons.SearchVectorIcon
import com.poixtig.pulso.ui.theme.LocalPulsoPalette
import com.poixtig.pulso.ui.theme.PulsoColors

private var lastDrawerCategory: DrawerCategory = DrawerCategory.PLAYBACK

enum class DrawerCategory(val id: String, val title: String) {
    ACCOUNT("account", "账号与登录"),
    PLAYBACK("playback", "播放与画质"),
    DISPLAY("display", "液态玻璃与弹幕"),
    STORAGE("storage", "缓存与去重"),
    DIAGNOSTICS("diag", "更新与关于")
}

@Composable
fun QrCodeCanvas(content: String, size: Dp = 104.dp, modifier: Modifier = Modifier) {
    val matrix = remember(content) {
        runCatching { QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1)) }.getOrNull()
    }
    Canvas(modifier.size(size).background(Color.White, RoundedCornerShape(10.dp)).padding(6.dp)) {
        val m = matrix ?: return@Canvas
        val cw = this.size.width / m.width; val ch = this.size.height / m.height
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m.get(x, y)) drawRect(Color(0xFF0E1013), Offset(x * cw, y * ch), Size(cw + 0.5f, ch + 0.5f))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoSettingsDrawer(
    viewModel: FeedViewModel, screenState: FeedScreenState,
    settings: PulsoSettings, diagnostic: FeedFetchDiagnostic, modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pal = LocalPulsoPalette.current
    var activeCategory by remember { mutableStateOf(lastDrawerCategory) }
    val catFocusRequesters = remember { DrawerCategory.entries.associateWith { FocusRequester() } }
    val subpageFirstFocus = remember { FocusRequester() }

    BackHandler(enabled = true) { viewModel.closeDrawer() }

    LaunchedEffect(Unit) { runCatching { catFocusRequesters[activeCategory]?.requestFocus() } }

    Box(
        modifier = modifier.fillMaxSize().background(Color(0x8807090F))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_MENU)) {
                    viewModel.closeDrawer(); true
                } else false
            }
    ) {
        Row(
            modifier = Modifier.align(Alignment.CenterEnd)
                .fillMaxHeight().width(740.dp)
                .pulsoTvOsGlass(RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp))
        ) {
            Column(
                modifier = Modifier.width(260.dp).fillMaxHeight()
                    .background(Color(0x33080B12), RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Pulso", color = pal.textPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text(diagnostic.cookieHealth.label, color = pal.textMuted, fontSize = 11.sp)
                    }
                    var sf by remember { mutableStateOf(false) }
                    Box(
                        Modifier.size(36.dp)
                            .background(if (sf) pal.focusFill else pal.chipBg, CircleShape)
                            .border(if (sf) 1.8.dp else 1.dp, if (sf) pal.focusBorder else pal.border, CircleShape)
                            .onFocusChanged { sf = it.isFocused }.focusable()
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0 && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    viewModel.closeDrawer(); viewModel.openSearchScreen(); true
                                } else false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        SearchVectorIcon(if (sf) pal.focusText else pal.textPrimary, 17.dp)
                    }
                }
                // 3 Core Channels: 推荐 / 关注 / 精选
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChannelPill("推荐", settings.activeChannel == FeedChannel.RECOMMEND, Modifier.weight(1f)) { viewModel.switchChannel(FeedChannel.RECOMMEND) }
                    ChannelPill("关注", settings.activeChannel == FeedChannel.FOLLOW, Modifier.weight(1f)) { viewModel.switchChannel(FeedChannel.FOLLOW) }
                    ChannelPill("精选", settings.activeChannel == FeedChannel.FEATURED || screenState.jingxuanOpen, Modifier.weight(1f)) { viewModel.openJingxuanScreen() }
                }
                DrawerRow("刷新当前推荐流", "#${diagnostic.refreshIndex}") { viewModel.manualRefreshPool() }
                DrawerCategory.entries.forEach { cat ->
                    val subtitle = when (cat) {
                        DrawerCategory.ACCOUNT -> if (settings.cachedNickname.isNotBlank()) "@${settings.cachedNickname}" else if (settings.hasUserCookie) "待校验" else "访客态"
                        DrawerCategory.PLAYBACK -> "${settings.playbackSpeed}x · ${settings.qualityPref.label}"
                        DrawerCategory.DISPLAY -> "玻璃·${settings.liquidGlassMode.label} · ${if (settings.danmakuEnabled) "弹幕开" else "清屏"}"
                        DrawerCategory.STORAGE -> "已看 ${screenState.watchedRecordCount} 条"
                        DrawerCategory.DIAGNOSTICS -> "v${BuildConfig.VERSION_NAME}"
                    }
                    CategoryNavItem(
                        category = cat, subtitle = subtitle, selected = activeCategory == cat,
                        modifier = Modifier.focusRequester(catFocusRequesters[cat]!!)
                            .onFocusChanged { if (it.isFocused) { activeCategory = cat; lastDrawerCategory = cat } }
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    activeCategory = cat; lastDrawerCategory = cat
                                    runCatching { subpageFirstFocus.requestFocus() }
                                    true
                                } else false
                            }
                    )
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(pal.divider))
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 26.dp, vertical = 24.dp)
                    .onKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            runCatching { catFocusRequesters[activeCategory]?.requestFocus() }
                            true
                        } else false
                    },
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(activeCategory.title, color = pal.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("左右键调节选项 · 返回键或菜单键一键关闭", color = pal.textMuted, fontSize = 12.5.sp)
                Spacer(Modifier.height(2.dp))
                when (activeCategory) {
                    DrawerCategory.ACCOUNT -> {
                        DrawerRow("抖音 App 扫码登录", if (settings.hasUserCookie) "重新扫码" else "推荐", highlighted = !settings.hasUserCookie, modifier = Modifier.focusRequester(subpageFirstFocus)) { viewModel.openQrLogin() }
                        DrawerRow("校验当前登录态", if (screenState.isCheckingAuth) "校验中..." else if (settings.cachedNickname.isNotBlank()) "@${settings.cachedNickname}" else diagnostic.cookieHealth.label) { val app = context.applicationContext as PulsoApp; viewModel.verifyRealAccountNow(app.webBridge) }
                        DrawerRow("退出登录 / 清除数据", if (settings.hasUserCookie) "彻底清空" else "未登录") { val app = context.applicationContext as PulsoApp; viewModel.logoutAndClearAll(app.webBridge) }
                        SubSectionTitle("备用：局域网扫码推送 Cookie")
                        Row(Modifier.fillMaxWidth().background(LocalPulsoPalette.current.chipBg, RoundedCornerShape(14.dp)).border(1.dp, LocalPulsoPalette.current.border, RoundedCornerShape(14.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            val url = screenState.pairingUrl
                            if (url != null) {
                                QrCodeCanvas(url, 92.dp); Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("手机浏览器打开：", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(url, color = LocalPulsoPalette.current.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                }
                            } else Text("未检测到有效局域网 IPv4", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp)
                        }
                        DrawerRow("从本地 cookie.txt 导入", "Download/pulso_cookie.txt") { viewModel.importCookieFromLocalFile(context) }
                    }
                    DrawerCategory.PLAYBACK -> {
                        DrawerRow("播放倍速", "${settings.playbackSpeed}x", modifier = Modifier.focusRequester(subpageFirstFocus)) { viewModel.cyclePlaybackSpeed() }
                        DrawerRow("播完自动连播", "‹ ${settings.autoplayMode.label} ›", onStepLeft = { viewModel.stepAutoplayMode(-1) }, onStepRight = { viewModel.stepAutoplayMode(1) }) { viewModel.stepAutoplayMode(1) }
                        DrawerRow("提前加载后续视频", if (settings.preloadEnabled) "开启" else "关闭") { viewModel.togglePreloadEnabled() }
                        DrawerRow("同步观看历史到抖音", if (settings.syncCloudHistory) "开启" else "关闭") { viewModel.toggleSyncCloudHistory() }
                        DrawerRow("极客播放信息浮窗", if (settings.showPlayerStats) "开启" else "关闭") { viewModel.toggleShowPlayerStats() }
                        if (settings.preloadEnabled) DrawerRow("预加载数量", "${settings.preloadCount} 条（磁盘缓存）") { viewModel.togglePreloadCount() }
                        SubSectionTitle("硬件解码与画面兼容")
                        DrawerRow("画质偏好", settings.qualityPref.label) { viewModel.cycleQualityPref() }
                        DrawerRow("视频编码偏好", settings.codecPref.label) { viewModel.cycleCodecPref() }
                        DrawerRow("仅看横屏视频", if (settings.landscapeOnly) "已开启" else "关闭") { viewModel.toggleLandscapeOnly() }
                        DrawerRow("Surface 绿带兼容修复", if (settings.enableMtkSurfaceWorkaround) "开启" else "关闭") { viewModel.toggleMtkWorkaround() }
                        DrawerRow("切集重置解码器（防卡死）", if (settings.resetDecoderOnSwitch) "开启" else "关闭") { viewModel.toggleResetDecoderOnSwitch() }
                        DrawerRow("渲染视图模式", if (settings.useTextureViewFallback) "TextureView" else "SurfaceView") { viewModel.toggleTextureViewFallback() }
                        SubSectionTitle("多屏互动")
                        DrawerRow("原生投屏接收 (DLNA)", if (settings.dlnaCastEnabled) screenState.dlnaStatusText.ifBlank { "已开启" } else "已关闭") { viewModel.toggleDlnaCast() }
                    }
                    DrawerCategory.DISPLAY -> {
                        SubSectionTitle("iOS 27 液态玻璃质感（实时生效）")
                        DrawerRow("液态玻璃通透度", "‹ ${settings.liquidGlassMode.label} ›", modifier = Modifier.focusRequester(subpageFirstFocus), onStepLeft = { viewModel.stepLiquidGlassMode(-1) }, onStepRight = { viewModel.stepLiquidGlassMode(1) }) { viewModel.stepLiquidGlassMode(1) }
                        SubSectionTitle("弹幕设置（支持左右键快捷调节）")
                        DrawerRow("视频弹幕开关", if (settings.danmakuEnabled) "已开启" else "关闭", onStepLeft = { viewModel.toggleDanmaku() }, onStepRight = { viewModel.toggleDanmaku() }) { viewModel.toggleDanmaku() }
                        DrawerRow("过滤重复弹幕", if (settings.danmakuDedupEnabled) "开启" else "关闭", onStepLeft = { viewModel.toggleDanmakuDedup() }, onStepRight = { viewModel.toggleDanmakuDedup() }) { viewModel.toggleDanmakuDedup() }
                        if (settings.danmakuDedupEnabled) {
                            DrawerRow("合并重复弹幕计数", if (settings.danmakuMergeCount) "开启（显示 ×N）" else "关闭（仅留首条）", onStepLeft = { viewModel.toggleDanmakuMergeCount() }, onStepRight = { viewModel.toggleDanmakuMergeCount() }) { viewModel.toggleDanmakuMergeCount() }
                        }
                        val fontLabel = when (settings.danmakuFontSizeSp) {
                            14 -> "极小 (14sp)"
                            16 -> "小 (16sp)"
                            22 -> "大 (22sp)"
                            26 -> "特大 (26sp)"
                            else -> "标准 (19sp)"
                        }
                        val areaLabel = when {
                            settings.danmakuAreaRatio <= 0.30f -> "顶部 25%"
                            settings.danmakuAreaRatio <= 0.55f -> "半屏 50%"
                            settings.danmakuAreaRatio <= 0.80f -> "3/4 屏 75%"
                            else -> "全屏 100%"
                        }
                        val speedLabel = when (settings.danmakuSpeedLevel) {
                            0 -> "慢速"
                            2 -> "快速"
                            else -> "标准"
                        }
                        DrawerRow("弹幕文字大小", "‹ $fontLabel ›", onStepLeft = { viewModel.stepDanmakuFontSize(-1) }, onStepRight = { viewModel.stepDanmakuFontSize(1) }) { viewModel.stepDanmakuFontSize(1) }
                        DrawerRow("弹幕显示区域", "‹ $areaLabel ›", onStepLeft = { viewModel.stepDanmakuArea(-1) }, onStepRight = { viewModel.stepDanmakuArea(1) }) { viewModel.stepDanmakuArea(1) }
                        DrawerRow("弹幕透明度", "‹ ${(settings.danmakuOpacity * 100).toInt()}% ›", onStepLeft = { viewModel.stepDanmakuOpacity(-1) }, onStepRight = { viewModel.stepDanmakuOpacity(1) }) { viewModel.stepDanmakuOpacity(1) }
                        DrawerRow("弹幕滚动速度", "‹ $speedLabel ›", onStepLeft = { viewModel.stepDanmakuSpeed(-1) }, onStepRight = { viewModel.stepDanmakuSpeed(1) }) { viewModel.stepDanmakuSpeed(1) }
                        val offSec = settings.danmakuOffsetMs / 1000f
                        val offLabel = if (settings.danmakuOffsetMs == 0) "0.0s（默认）" else String.format("%+.1fs", offSec)
                        DrawerRow("弹幕时间偏移校准", "‹ $offLabel ›", onStepLeft = { viewModel.stepDanmakuOffset(-500) }, onStepRight = { viewModel.stepDanmakuOffset(500) }) { viewModel.stepDanmakuOffset(500) }
                        SubSectionTitle("外观与交互")
                        DrawerRow("外观主题（浅色/深色）", "‹ ${settings.themeMode.label} ›", onStepLeft = { viewModel.cycleThemeMode() }, onStepRight = { viewModel.cycleThemeMode() }) { viewModel.cycleThemeMode() }
                        DrawerRow("播放详情显示模式", "‹ ${settings.detailDisplayMode.label} ›", onStepLeft = { viewModel.stepDetailDisplayMode(-1) }, onStepRight = { viewModel.stepDetailDisplayMode(1) }) { viewModel.stepDetailDisplayMode(1) }
                        DrawerRow("右上角实时时钟", if (settings.showClockCapsule) "开启" else "关闭") { viewModel.toggleShowClockCapsule() }
                        DrawerRow("退出防误触模式", if (settings.confirmOnExit) "弹窗二次确认" else "双击返回退出") { viewModel.toggleConfirmOnExit() }
                        DrawerRow("定时休眠关闭", if (settings.sleepTimerMinutes == 0) "关闭" else "${settings.sleepTimerMinutes} 分钟") { viewModel.cycleSleepTimer() }
                        SubSectionTitle("作者与合集连播")
                        val curItem = screenState.items.getOrNull(screenState.currentIndex)
                        DrawerRow("查看当前作者主页", curItem?.authorName?.let { "@$it" } ?: "暂无") { val app = context.applicationContext as PulsoApp; viewModel.openCurrentAuthorVideos(app) }
                        if (!curItem?.mixId.isNullOrBlank()) DrawerRow("查看当前合集剧集", curItem!!.mixName.ifBlank { "剧集列表" }) { val app = context.applicationContext as PulsoApp; viewModel.openCurrentMixVideos(app) }
                    }
                    DrawerCategory.STORAGE -> {
                        LaunchedEffect(settings.cacheLimitTier) { viewModel.refreshCacheSize(context) }
                        val limitLabel = if (settings.cacheLimitTier.limitMb > 0) "${settings.cacheLimitTier.limitMb} MB" else "无限制"
                        DrawerRow("缓存上限（自动清理）", "‹ ${settings.cacheLimitTier.label} ›", modifier = Modifier.focusRequester(subpageFirstFocus), onStepLeft = { viewModel.stepCacheLimitTier(-1, context) }, onStepRight = { viewModel.stepCacheLimitTier(1, context) }) { viewModel.stepCacheLimitTier(1, context) }
                        DrawerRow("当前缓存占用", if (screenState.isClearingCache) "清理中..." else "${screenState.cacheSizeText} / $limitLabel · 点击清理") { viewModel.clearAllMediaCache(context) }
                        DrawerRow("本地去重保留周期", "${settings.dedupRetentionDays} 天") { viewModel.toggleRetentionDays() }
                        DrawerRow("清空本地去重记录", "当前 ${screenState.watchedRecordCount} 条") { viewModel.clearDedupHistory() }
                        SubSectionTitle("最近一次拉流去重统计")
                        Text("${diagnostic.statusMessage}\n上次重复率：${diagnostic.lastDuplicateRatePercent}% · 缓存配额：$limitLabel", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                    DrawerCategory.DIAGNOSTICS -> {
                        DrawerRow("检查应用更新", if (screenState.isCheckingUpdate) "检查中..." else "v${BuildConfig.VERSION_NAME}", modifier = Modifier.focusRequester(subpageFirstFocus)) { val app = context.applicationContext as PulsoApp; viewModel.checkForUpdates(app.httpClient, manual = true) }
                        DrawerRow("导出诊断日志", if (screenState.showLogsQr) "已展开" else "点击获取") { val app = context.applicationContext as PulsoApp; viewModel.triggerLogUploadOrQr(context, app.httpClient) }
                        if (screenState.showLogsQr) {
                            Row(Modifier.fillMaxWidth().background(LocalPulsoPalette.current.chipBg, RoundedCornerShape(14.dp)).border(1.dp, LocalPulsoPalette.current.border, RoundedCornerShape(14.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                val lUrl = screenState.logsUrl
                                if (lUrl != null) {
                                    QrCodeCanvas(lUrl, 92.dp); Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("手机扫码获取运行日志：", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp)
                                        Spacer(Modifier.height(4.dp))
                                        Text(lUrl, color = LocalPulsoPalette.current.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                } else Text("未检测到有效局域网 IPv4", color = LocalPulsoPalette.current.textSecondary, fontSize = 14.sp)
                            }
                        }
                        SubSectionTitle("关于 Pulso")
                        Text("Pulso v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})\nAndroid TV 原生短视频客户端 · 固定签名覆盖升级", color = LocalPulsoPalette.current.textMuted, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubSectionTitle(text: String) {
    Spacer(Modifier.height(4.dp))
    Text(text, color = LocalPulsoPalette.current.textMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, spring(0.72f, Spring.StiffnessMedium), label = "ch_scale")
    Box(
        modifier = modifier.graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 10.dp else 0.dp, RoundedCornerShape(12.dp))
            .background(when { focused -> LocalPulsoPalette.current.focusFill; selected -> LocalPulsoPalette.current.selectedBg; else -> LocalPulsoPalette.current.chipBg }, RoundedCornerShape(12.dp))
            .border(if (focused) 1.8.dp else 1.dp, if (focused) LocalPulsoPalette.current.focusBorder else if (selected) LocalPulsoPalette.current.textMuted else LocalPulsoPalette.current.border, RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }.padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = if (focused) LocalPulsoPalette.current.focusText else LocalPulsoPalette.current.textPrimary, fontSize = 14.sp, fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium) }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CategoryNavItem(category: DrawerCategory, subtitle: String, selected: Boolean, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, spring(0.72f, Spring.StiffnessMedium), label = "cat_scale")
    val fg = if (focused) LocalPulsoPalette.current.focusText else LocalPulsoPalette.current.textPrimary
    val subFg = if (focused) LocalPulsoPalette.current.textSecondary else LocalPulsoPalette.current.textMuted
    Row(
        modifier = modifier.fillMaxWidth().graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 12.dp else 0.dp, RoundedCornerShape(14.dp))
            .background(if (focused) LocalPulsoPalette.current.focusFill else if (selected) LocalPulsoPalette.current.selectedBg else Color.Transparent, RoundedCornerShape(14.dp))
            .border(if (focused) 1.8.dp else if (selected) 1.dp else 0.dp, if (focused) LocalPulsoPalette.current.focusBorder else if (selected) LocalPulsoPalette.current.border else Color.Transparent, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) { Box(Modifier.size(5.dp).background(LocalPulsoPalette.current.textPrimary, CircleShape)); Spacer(Modifier.width(8.dp)) }
        CategoryVectorIcon(category.id, if (focused) LocalPulsoPalette.current.focusText else if (selected) LocalPulsoPalette.current.textPrimary else LocalPulsoPalette.current.textSecondary, 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(category.title, color = fg, fontSize = 16.sp, fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium)
            Text(subtitle, color = subFg, fontSize = 12.sp)
        }
        ChevronRightVectorIcon(if (focused) LocalPulsoPalette.current.focusText else LocalPulsoPalette.current.textMuted, 16.dp)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DrawerRow(title: String, value: String, highlighted: Boolean = false, modifier: Modifier = Modifier, onStepLeft: (() -> Unit)? = null, onStepRight: (() -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, spring(0.72f, Spring.StiffnessMedium), label = "row_scale")
    val bg = when { focused -> LocalPulsoPalette.current.focusFill; highlighted -> LocalPulsoPalette.current.selectedBg; else -> LocalPulsoPalette.current.chipBg }
    val fg = if (focused) LocalPulsoPalette.current.focusText else LocalPulsoPalette.current.textPrimary
    val valFg = if (focused) LocalPulsoPalette.current.focusText else LocalPulsoPalette.current.textSecondary
    Row(
        modifier = modifier.fillMaxWidth().graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 12.dp else 0.dp, RoundedCornerShape(14.dp))
            .background(bg, RoundedCornerShape(14.dp))
            .border(if (focused) 1.8.dp else 1.dp, if (focused) LocalPulsoPalette.current.focusBorder else if (highlighted) LocalPulsoPalette.current.textMuted else LocalPulsoPalette.current.border, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) when (ev.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { onClick(); true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (onStepLeft != null) { onStepLeft(); true } else false
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (onStepRight != null) { onStepRight(); true } else false
                    else -> false
                } else false
            }.padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = fg, fontSize = 16.sp, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium)
        if (value.isNotBlank()) Text(value, color = valFg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
