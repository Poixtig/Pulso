package com.poixtig.rilo.ui.drawer

import android.view.KeyEvent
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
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
import com.poixtig.rilo.BuildConfig
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.data.api.FeedChannel
import com.poixtig.rilo.data.api.FeedFetchDiagnostic
import com.poixtig.rilo.data.prefs.RiloSettings
import com.poixtig.rilo.ui.feed.FeedScreenState
import com.poixtig.rilo.ui.feed.FeedViewModel
import com.poixtig.rilo.ui.icons.CategoryVectorIcon
import com.poixtig.rilo.ui.icons.ChevronRightVectorIcon
import com.poixtig.rilo.ui.theme.RiloColors

enum class DrawerCategory(val id: String, val title: String) {
    ACCOUNT("account", "账号与登录"),
    PLAYBACK("playback", "播放与画质"),
    DISPLAY("display", "界面与交互"),
    STORAGE("storage", "缓存与去重"),
    DIAGNOSTICS("diag", "诊断与关于")
}

@Composable
fun QrCodeCanvas(content: String, size: Dp = 104.dp, modifier: Modifier = Modifier) {
    val matrix = remember(content) {
        runCatching { QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1)) }.getOrNull()
    }
    Canvas(modifier.size(size).background(Color.White, RoundedCornerShape(8.dp)).padding(6.dp)) {
        val m = matrix ?: return@Canvas
        val cw = this.size.width / m.width; val ch = this.size.height / m.height
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m.get(x, y)) drawRect(Color(0xFF0E1013), Offset(x * cw, y * ch), Size(cw + 0.5f, ch + 0.5f))
        }
    }
}

/**
 * Tier-2 Category Rail + Tier-3 Detail Subpage Overlay:
 * - Left column (250dp): Channel selector + 5 clean categories (Tier 2).
 * - Right column (410dp): Focused detail subpage (Tier 3).
 * - D-Pad Right / OK enters Tier 3; D-Pad Left / Back returns cleanly to Tier 2, then Tier 1.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloSettingsDrawer(
    viewModel: FeedViewModel, screenState: FeedScreenState,
    settings: RiloSettings, diagnostic: FeedFetchDiagnostic, modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeCategory by remember { mutableStateOf(DrawerCategory.ACCOUNT) }
    var inSubpage by remember { mutableStateOf(false) }

    val catFocusRequesters = remember { DrawerCategory.entries.associateWith { FocusRequester() } }
    val subpageFirstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        catFocusRequesters[activeCategory]?.requestFocus()
    }
    LaunchedEffect(inSubpage, activeCategory) {
        if (inSubpage) {
            runCatching { subpageFirstFocus.requestFocus() }
        } else {
            runCatching { catFocusRequesters[activeCategory]?.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0x9906080B))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (inSubpage) {
                        inSubpage = false
                        true
                    } else {
                        viewModel.closeDrawer()
                        true
                    }
                } else false
            }
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(660.dp)
                .background(Color(0xF50E1013))
                .border(1.dp, RiloColors.BorderHairline)
        ) {
            // TIER 2: Category Navigation Rail
            Column(
                modifier = Modifier
                    .width(250.dp)
                    .fillMaxHeight()
                    .background(Color(0xFF12151C))
                    .padding(horizontal = 18.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Rilo 菜单", color = RiloColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(diagnostic.cookieHealth.label, color = RiloColors.TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))

                // Quick Channel Switcher Row
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FeedChannel.entries.forEach { ch ->
                        ChannelPill(
                            label = ch.label,
                            selected = settings.activeChannel == ch,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.switchChannel(ch) }
                        )
                    }
                }
                DrawerRow("刷新推荐池", "#${diagnostic.refreshIndex}") { viewModel.manualRefreshPool() }

                Spacer(Modifier.height(8.dp))
                DrawerCategory.entries.forEach { cat ->
                    val subtitle = when (cat) {
                        DrawerCategory.ACCOUNT -> if (settings.cachedNickname.isNotBlank()) "@${settings.cachedNickname}" else if (settings.hasUserCookie) "待校验" else "访客态"
                        DrawerCategory.PLAYBACK -> "${settings.playbackSpeed}x · 预载${if (settings.preloadEnabled) settings.preloadCount else 0}"
                        DrawerCategory.DISPLAY -> if (settings.confirmOnExit) "退出确认" else "双击退出"
                        DrawerCategory.STORAGE -> "已看 ${screenState.watchedRecordCount} 条"
                        DrawerCategory.DIAGNOSTICS -> "v${BuildConfig.VERSION_NAME}"
                    }
                    CategoryNavItem(
                        category = cat,
                        subtitle = subtitle,
                        selected = activeCategory == cat,
                        modifier = Modifier
                            .focusRequester(catFocusRequesters[cat]!!)
                            .onFocusChanged { if (it.isFocused) { activeCategory = cat; inSubpage = false } }
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown &&
                                    (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ||
                                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                                ) {
                                    activeCategory = cat
                                    inSubpage = true
                                    true
                                } else false
                            }
                    )
                }
            }

            // Vertical Hairline Divider
            Box(Modifier.width(1.dp).fillMaxHeight().background(RiloColors.BorderHairline))

            // TIER 3: Detail Subpage Panel
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            inSubpage = false
                            true
                        } else false
                    },
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(activeCategory.title, color = RiloColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("按左键或返回键回到左侧分类", color = RiloColors.TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))

                when (activeCategory) {
                    DrawerCategory.ACCOUNT -> {
                        DrawerRow(
                            title = "抖音 App 扫码登录",
                            value = if (settings.hasUserCookie) "重新扫码" else "推荐",
                            highlighted = !settings.hasUserCookie,
                            modifier = Modifier.focusRequester(subpageFirstFocus)
                        ) { viewModel.openQrLogin() }
                        DrawerRow("校验当前登录态（显示真实昵称）", if (screenState.isCheckingAuth) "校验中..." else if (settings.cachedNickname.isNotBlank()) "@${settings.cachedNickname}" else diagnostic.cookieHealth.label) { val app = context.applicationContext as RiloApp; viewModel.verifyRealAccountNow(app.webBridge) }
                        DrawerRow("退出登录 / 清除登录数据", if (settings.hasUserCookie) "彻底清空" else "未登录") { val app = context.applicationContext as RiloApp; viewModel.logoutAndClearAll(app.webBridge) }
                        SubSectionTitle("备用：局域网扫码推送 Cookie")
                        Row(
                            Modifier.fillMaxWidth().background(RiloColors.SurfaceElevated, RoundedCornerShape(8.dp))
                                .border(1.dp, RiloColors.BorderHairline, RoundedCornerShape(8.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val url = screenState.pairingUrl
                            if (url != null) {
                                QrCodeCanvas(url, 96.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("手机浏览器打开：", color = RiloColors.TextSecondary, fontSize = 12.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(url, color = RiloColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            } else {
                                Text("未检测到有效局域网 IPv4", color = RiloColors.TextSecondary, fontSize = 12.sp)
                            }
                        }
                        DrawerRow("从本地 cookie.txt 导入", "Download/rilo_cookie.txt") { viewModel.importCookieFromLocalFile(context) }
                    }

                    DrawerCategory.PLAYBACK -> {
                        DrawerRow("播放倍速", "${settings.playbackSpeed}x", modifier = Modifier.focusRequester(subpageFirstFocus)) { viewModel.cyclePlaybackSpeed() }
                        DrawerRow("播完自动连播", if (settings.autoAdvanceNext) "开启（切下一条）" else "单条循环") { viewModel.toggleAutoAdvance() }
                        DrawerRow("提前加载后续视频", if (settings.preloadEnabled) "开启" else "关闭") { viewModel.togglePreloadEnabled() }
                        if (settings.preloadEnabled) {
                            DrawerRow("预加载数量", "${settings.preloadCount} 条（磁盘缓存）") { viewModel.togglePreloadCount() }
                        }
                        SubSectionTitle("小米电视 MT9653 解码兼容")
                        DrawerRow("画质偏好（已解锁 4K）", settings.qualityPref.label) { viewModel.cycleQualityPref() }
                        DrawerRow("视频编码偏好", settings.codecPref.label) { viewModel.cycleCodecPref() }
                        DrawerRow("仅看横屏视频（屏蔽竖屏）", if (settings.landscapeOnly) "已开启" else "关闭") { viewModel.toggleLandscapeOnly() }
                        DrawerRow("MTK Surface 绿带修复", if (settings.enableMtkSurfaceWorkaround) "开启" else "关闭") { viewModel.toggleMtkWorkaround() }
                        DrawerRow("渲染视图模式", if (settings.useTextureViewFallback) "TextureView" else "SurfaceView") { viewModel.toggleTextureViewFallback() }
                    }

                    DrawerCategory.DISPLAY -> {
                        DrawerRow("退出防误触模式", if (settings.confirmOnExit) "弹窗二次确认" else "双击返回退出", modifier = Modifier.focusRequester(subpageFirstFocus)) { viewModel.toggleConfirmOnExit() }
                        DrawerRow("定时休眠关闭", if (settings.sleepTimerMinutes == 0) "关闭" else "${settings.sleepTimerMinutes} 分钟") { viewModel.cycleSleepTimer() }
                        DrawerRow("极简无过渡动画", if (settings.minimalTransitions) "开启" else "关闭") { viewModel.toggleMinimalTransitions() }
                    DrawerRow("切视频前 3 秒显示详情", if (settings.showDetailsOnSwitch) "开启" else "关闭") { viewModel.toggleShowDetailsOnSwitch() }
                    SubSectionTitle("轻量化弹幕（Canvas 60fps）")
                    DrawerRow("视频弹幕开关", if (settings.danmakuEnabled) "已开启" else "关闭") { viewModel.toggleDanmaku() }
                    if (settings.danmakuEnabled) {
                        DrawerRow("弹幕透明度", "${(settings.danmakuOpacity * 100).toInt()}%") { viewModel.cycleDanmakuOpacity() }
                        DrawerRow("弹幕显示区域", if (settings.danmakuAreaRatio <= 0.3f) "顶部 25%" else "上半屏 50%") { viewModel.toggleDanmakuArea() }
                    }
                    SubSectionTitle("作者与合集连播")
                    val curItem = screenState.items.getOrNull(screenState.currentIndex)
                    DrawerRow("查看当前作者作品", curItem?.authorName?.let { "@$it" } ?: "暂无") { val app = context.applicationContext as RiloApp; viewModel.openCurrentAuthorVideos(app) }
                    DrawerRow("查看当前合集剧集", if (!curItem?.mixName.isNullOrBlank()) curItem!!.mixName else "当前视频无合集") { val app = context.applicationContext as RiloApp; viewModel.openCurrentMixVideos(app) }
                    }

                    DrawerCategory.STORAGE -> {
                        DrawerRow("本地去重保留周期", "${settings.dedupRetentionDays} 天", modifier = Modifier.focusRequester(subpageFirstFocus)) { viewModel.toggleRetentionDays() }
                        DrawerRow("清空本地去重记录", "当前 ${screenState.watchedRecordCount} 条") { viewModel.clearDedupHistory() }
                        SubSectionTitle("最近一次拉流去重统计")
                        Text(
                            text = "${diagnostic.statusMessage}\n上次重复率：${diagnostic.lastDuplicateRatePercent}% · 磁盘缓存上限：${settings.diskCacheMb} MB",
                            color = RiloColors.TextSecondary, fontSize = 12.sp, lineHeight = 18.sp
                        )
                    }

                    DrawerCategory.DIAGNOSTICS -> {
                        DrawerRow("检查应用更新（国内镜像加速）", if (screenState.isCheckingUpdate) "检查中..." else "v${BuildConfig.VERSION_NAME}", modifier = Modifier.focusRequester(subpageFirstFocus)) { val app = context.applicationContext as RiloApp; viewModel.checkForUpdates(app.httpClient, manual = true) }
                                  DrawerRow("上报日志 / 扫码导出日志", if (screenState.showLogsQr) "已展开" else "点击获取") {
                            val app = context.applicationContext as RiloApp
                            viewModel.triggerLogUploadOrQr(context, app.httpClient)
                        }
                        if (screenState.showLogsQr) {
                            Row(
                                Modifier.fillMaxWidth().background(RiloColors.SurfaceElevated, RoundedCornerShape(8.dp))
                                    .border(1.dp, RiloColors.BorderHairline, RoundedCornerShape(8.dp)).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val lUrl = screenState.logsUrl
                                if (lUrl != null) {
                                    QrCodeCanvas(lUrl, 96.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("手机扫码获取运行与崩溃日志：", color = RiloColors.TextSecondary, fontSize = 12.sp)
                                        Spacer(Modifier.height(4.dp))
                                        Text(lUrl, color = RiloColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    Text("未检测到局域网 IPv4", color = RiloColors.TextSecondary, fontSize = 12.sp)
                                }
                            }
                        }
                        SubSectionTitle("关于 Rilo")
                        Text(
                            text = "Rilo v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})\n包名：com.poixtig.rilo · 32 位 armeabi-v7a 专版\n固定签名支持后续版本直接覆盖升级并保留全部数据。",
                            color = RiloColors.TextMuted, fontSize = 12.sp, lineHeight = 18.sp
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubSectionTitle(text: String) {
    Spacer(Modifier.height(6.dp))
    Text(text, color = RiloColors.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .background(if (focused) Color(0xFF282E3B) else if (selected) Color(0xFF1F2430) else RiloColors.SurfaceElevated, RoundedCornerShape(7.dp))
            .border(if (focused) 1.5.dp else 1.dp, if (focused) RiloColors.BorderFocused else if (selected) RiloColors.CinemaRed else RiloColors.BorderHairline, RoundedCornerShape(7.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }.padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = RiloColors.TextPrimary, fontSize = 12.sp, fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal) }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CategoryNavItem(category: DrawerCategory, subtitle: String, selected: Boolean, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth()
            .graphicsLayer(scaleX = if (focused) 1.02f else 1f, scaleY = if (focused) 1.02f else 1f)
            .background(if (focused) Color(0xFF222836) else if (selected) Color(0xFF1A1E28) else Color.Transparent, RoundedCornerShape(9.dp))
            .border(if (focused) 1.5.dp else if (selected) 1.dp else 0.dp, if (focused) RiloColors.BorderFocused else if (selected) Color(0x44FFFFFF) else Color.Transparent, RoundedCornerShape(9.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Box(Modifier.size(5.dp).background(RiloColors.CinemaRed, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        CategoryVectorIcon(category.id, if (focused || selected) RiloColors.TextPrimary else RiloColors.TextSecondary, 18.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(category.title, color = RiloColors.TextPrimary, fontSize = 14.sp, fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Normal)
            Text(subtitle, color = RiloColors.TextMuted, fontSize = 11.sp)
        }
        ChevronRightVectorIcon(if (focused) RiloColors.TextPrimary else RiloColors.TextMuted, 14.dp)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DrawerRow(title: String, value: String, highlighted: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale = if (focused) 1.02f else 1.0f
    val border = when { focused -> RiloColors.BorderFocused; highlighted -> RiloColors.CinemaRed; else -> RiloColors.BorderHairline }
    Row(
        modifier = modifier.fillMaxWidth().graphicsLayer(scaleX = scale, scaleY = scale)
            .background(if (focused) Color(0xFF222836) else RiloColors.SurfaceElevated, RoundedCornerShape(8.dp))
            .border(if (focused) 1.5.dp else 1.dp, border, RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }.padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = RiloColors.TextPrimary, fontSize = 13.sp, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal)
        if (value.isNotBlank()) Text(value, color = if (focused) RiloColors.TextPrimary else RiloColors.TextSecondary, fontSize = 12.sp)
    }
}
