package com.poixtig.rilo.ui.drawer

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
import com.poixtig.rilo.data.api.FeedChannel
import com.poixtig.rilo.data.api.FeedFetchDiagnostic
import com.poixtig.rilo.data.prefs.RiloSettings
import com.poixtig.rilo.ui.feed.FeedScreenState
import com.poixtig.rilo.ui.feed.FeedViewModel
import com.poixtig.rilo.ui.theme.RiloColors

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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloSettingsDrawer(
    viewModel: FeedViewModel, screenState: FeedScreenState,
    settings: RiloSettings, diagnostic: FeedFetchDiagnostic, modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocus() }

    Box(modifier.fillMaxSize().background(Color(0x88000000))) {
        Column(
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(460.dp)
                .background(Color(0xF20E1013)).border(1.dp, RiloColors.BorderHairline)
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Rilo 控制面板", color = RiloColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("${diagnostic.cookieHealth.label} · ${diagnostic.statusMessage}", color = RiloColors.TextSecondary, fontSize = 12.sp)

            DrawerLabel("频道与推荐池")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeedChannel.entries.forEachIndexed { idx, ch ->
                    DrawerRow(ch.label, if (settings.activeChannel == ch) "当前" else "", settings.activeChannel == ch,
                        Modifier.weight(1f).then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)) { viewModel.switchChannel(ch) }
                }
            }
            DrawerRow("立即刷新推荐池", "页码 #${diagnostic.refreshIndex}") { viewModel.manualRefreshPool() }

            DrawerLabel("账号登录（推荐扫码）")
            DrawerRow("抖音 App 扫码登录", if (settings.hasUserCookie) "已登录 · 重新扫码" else "打开登录二维码", highlighted = !settings.hasUserCookie) { viewModel.openQrLogin() }
            DrawerLabel("备用：局域网推送 Cookie")
            Row(
                Modifier.fillMaxWidth().background(RiloColors.SurfaceElevated, RoundedCornerShape(8.dp))
                    .border(1.dp, RiloColors.BorderHairline, RoundedCornerShape(8.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val url = screenState.pairingUrl
                if (url != null) {
                    QrCodeCanvas(url, 100.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("手机/电脑同局域网打开：", color = RiloColors.TextSecondary, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(url, color = RiloColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text("粘贴抖音 Cookie 后实时校验登录态", color = RiloColors.TextMuted, fontSize = 11.sp)
                    }
                } else {
                    Text("未检测到有效局域网 IPv4", color = RiloColors.TextSecondary, fontSize = 12.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DrawerRow("校验登录态", diagnostic.cookieHealth.label, modifier = Modifier.weight(1f)) { viewModel.validateCookieNow() }
                DrawerRow("切访客态", if (settings.hasUserCookie) "清除" else "当前", modifier = Modifier.weight(1f)) { viewModel.clearCookieToGuest() }
            }
            DrawerRow("从本地 cookie.txt 导入", "Download/rilo_cookie.txt") { viewModel.importCookieFromLocalFile(context) }

            DrawerLabel("本地持久化去重池")
            DrawerRow("去重保留周期", "${settings.dedupRetentionDays} 天 · 已记录 ${screenState.watchedRecordCount} 条") { viewModel.toggleRetentionDays() }
            DrawerRow("清空去重记录", "上次重复率 ${diagnostic.lastDuplicateRatePercent}%") { viewModel.clearDedupHistory() }

            DrawerLabel("播放与 MT9653 兼容调优")
            DrawerRow("提前加载后续视频", if (settings.preloadEnabled) "开启（预加载 ${settings.preloadCount} 条）" else "关闭") { viewModel.togglePreloadEnabled() }
            if (settings.preloadEnabled) DrawerRow("预加载视频数量", "${settings.preloadCount} 条（磁盘缓存）") { viewModel.togglePreloadCount() }
            DrawerRow("播放倍速", "${settings.playbackSpeed}x") { viewModel.cyclePlaybackSpeed() }
            DrawerRow("播完自动连播", if (settings.autoAdvanceNext) "自动切下一条" else "单条循环") { viewModel.toggleAutoAdvance() }
            DrawerRow("1080P 画质上限", if (settings.prefer1080pCap) "开启" else "关闭") { viewModel.togglePrefer1080pCap() }
            DrawerRow("优先 H.264 编码", if (settings.preferH264) "开启" else "自动") { viewModel.togglePreferH264() }
            DrawerRow("MTK Surface 绿带修复", if (settings.enableMtkSurfaceWorkaround) "开启" else "关闭") { viewModel.toggleMtkWorkaround() }
            DrawerRow("渲染视图模式", if (settings.useTextureViewFallback) "TextureView" else "SurfaceView") { viewModel.toggleTextureViewFallback() }
            DrawerRow("退出防误触确认", if (settings.confirmOnExit) "弹窗确认" else "双击返回") { viewModel.toggleConfirmOnExit() }
            DrawerRow("定时休眠关闭", if (settings.sleepTimerMinutes == 0) "关闭" else "${settings.sleepTimerMinutes} 分钟") { viewModel.cycleSleepTimer() }

                                  DrawerLabel("运行诊断与日志上报")
            DrawerRow("上报日志 / 扫码获取崩溃与运行日志", if (screenState.showLogsQr) "二维码已展开" else "点击获取") {
                val app = context.applicationContext as com.poixtig.rilo.RiloApp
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
                        QrCodeCanvas(lUrl, 100.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("手机扫码获取运行/崩溃日志：", color = RiloColors.TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(lUrl, color = RiloColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text("支持一键复制、下载 .txt 或带日志直达 GitHub Issue", color = RiloColors.TextMuted, fontSize = 11.sp)
                        }
                    } else {
                        Text("未检测到局域网 IPv4，无法生成日志二维码", color = RiloColors.TextSecondary, fontSize = 12.sp)
                    }
                }
            }

            DrawerLabel("关于")
            Text("Rilo v${BuildConfig.VERSION_NAME} (com.poixtig.rilo) · 32位 armeabi-v7a 专版", color = RiloColors.TextMuted, fontSize = 11.sp)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DrawerLabel(text: String) {
    Spacer(Modifier.height(4.dp))
    Text(text, color = RiloColors.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DrawerRow(title: String, value: String, highlighted: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale = if (focused) 1.03f else 1.0f
    val border = when { focused -> RiloColors.BorderFocused; highlighted -> RiloColors.CinemaRed; else -> RiloColors.BorderHairline }
    Row(
        modifier = modifier.fillMaxWidth().graphicsLayer(scaleX = scale, scaleY = scale)
            .background(if (focused) Color(0xFF202530) else RiloColors.SurfaceElevated, RoundedCornerShape(8.dp))
            .border(if (focused) 1.5.dp else 1.dp, border, RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }.padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = RiloColors.TextPrimary, fontSize = 13.sp, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal)
        if (value.isNotBlank()) Text(value, color = if (focused) RiloColors.TextPrimary else RiloColors.TextSecondary, fontSize = 12.sp)
    }
}
