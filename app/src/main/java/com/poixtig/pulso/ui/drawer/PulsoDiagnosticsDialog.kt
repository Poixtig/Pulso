package com.poixtig.pulso.ui.drawer

import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.brand.PulsoMiniLoader
import com.poixtig.pulso.diag.PulsoDiagnostics
import com.poixtig.pulso.ui.feed.FeedScreenState
import com.poixtig.pulso.ui.feed.FeedViewModel
import com.poixtig.pulso.ui.feed.triggerLogUploadOrQr
import com.poixtig.pulso.ui.theme.LocalPulsoPalette
import kotlinx.coroutines.delay

/**
 * Unified Pulso Diagnostics Log Search & QR Export Screen (Pure monochrome black/white/gray).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PulsoDiagnosticsDialog(
    context: Context,
    viewModel: FeedViewModel,
    screenState: FeedScreenState,
    onDismiss: () -> Unit
) {
    val p = LocalPulsoPalette.current
    var filterMode by remember { mutableIntStateOf(0) } // 0=全部, 1=告警/错误, 2=播放与网络, 3=崩溃记录
    var refreshTick by remember { mutableIntStateOf(0) }
    var showExportModal by remember { mutableStateOf(false) }

    val allLines = remember(refreshTick) { PulsoDiagnostics.recentLines().reversed() }
    val filteredLines = remember(allLines, filterMode) {
        when (filterMode) {
            1 -> allLines.filter {
                it.contains("err", true) || it.contains("fail", true) || it.contains("403") || it.contains("timeout", true) || it.contains("crash", true)
            }
            2 -> allLines.filter {
                it.contains("[Player]") || it.contains("[FeedApi]") || it.contains("[Api]") || it.contains("[Explore]") || it.contains("firstFrame=")
            }
            3 -> {
                val c = PulsoDiagnostics.lastCrashSummary
                if (c.isNotBlank()) listOf(c) else emptyList()
            }
            else -> allLines
        }
    }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); runCatching { firstFocus.requestFocus() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            Modifier.fillMaxSize().background(p.background)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK && !showExportModal) {
                        onDismiss(); true
                    } else false
                }
        ) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("诊断日志中心", color = p.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "共 ${allLines.size} 条运行记录 · ${PulsoDiagnostics.computeQoeSummary(allLines)}",
                            color = p.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DiagPill("生成 / 扫码导出", accent = true, modifier = Modifier.focusRequester(firstFocus)) {
                            val app = context.applicationContext as PulsoApp
                            viewModel.triggerLogUploadOrQr(context, app.httpClient)
                            showExportModal = true
                        }
                        DiagPill("刷新", accent = false) { refreshTick++ }
                        DiagPill("清空", accent = false) { PulsoDiagnostics.clearLogs(); refreshTick++ }
                        DiagPill("返回", accent = false, onClick = onDismiss)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DiagPill("全部 (${allLines.size})", accent = filterMode == 0) { filterMode = 0 }
                    DiagPill("告警与错误", accent = filterMode == 1) { filterMode = 1 }
                    DiagPill("播放与网络", accent = filterMode == 2) { filterMode = 2 }
                    DiagPill("崩溃记录", accent = filterMode == 3) { filterMode = 3 }
                }

                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .background(p.panelBg, RoundedCornerShape(18.dp))
                        .border(1.dp, p.border, RoundedCornerShape(18.dp))
                        .padding(14.dp)
                ) {
                    if (filteredLines.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (filterMode == 3) "当前版本暂无崩溃记录" else "暂无匹配的日志记录",
                                color = p.textSecondary,
                                fontSize = 15.sp
                            )
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(filteredLines) { _, line ->
                                val isWarn = line.contains("err", true) || line.contains("fail", true) || line.contains("403") || line.startsWith("Crash")
                                var focused by remember { mutableStateOf(false) }
                                Box(
                                    Modifier.fillMaxWidth()
                                        .onFocusChanged { focused = it.isFocused }
                                        .focusable()
                                        .background(if (focused) p.cardFocusedBg else p.cardBg, RoundedCornerShape(10.dp))
                                        .border(1.dp, if (focused) p.focusBorder else Color.Transparent, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = if (isWarn) "[WARN] $line" else line,
                                        color = if (isWarn) p.textPrimary else p.textSecondary,
                                        fontWeight = if (isWarn) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 17.sp,
                                        maxLines = if (focused) 12 else 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showExportModal) {
                val closeFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { delay(60); runCatching { closeFocus.requestFocus() } }
                Box(
                    Modifier.fillMaxSize().background(Color(0xB805060A))
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                                showExportModal = false; true
                            } else false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        Modifier.width(480.dp)
                            .background(p.panelBg, RoundedCornerShape(22.dp))
                            .border(1.dp, p.border, RoundedCornerShape(22.dp))
                            .padding(26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("生成并导出诊断日志", color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("使用同一局域网下的手机扫码即可获取完整诊断报告", color = p.textSecondary, fontSize = 13.sp)
                        Box(
                            Modifier.size(210.dp)
                                .background(Color(0xFFE8EDF2), RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val lUrl = screenState.logsUrl
                            if (!lUrl.isNullOrBlank()) {
                                QrCodeCanvas(lUrl, 186.dp)
                            } else {
                                PulsoMiniLoader(size = 32.dp)
                            }
                        }
                        if (!screenState.logsUrl.isNullOrBlank()) {
                            Text(screenState.logsUrl!!, color = p.textPrimary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                        } else {
                            Text("正在生成局域网导出服务或未检测到 IPv4...", color = p.textSecondary, fontSize = 12.sp)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DiagPill("重新生成", accent = false, modifier = Modifier.weight(1f)) {
                                val app = context.applicationContext as PulsoApp
                                viewModel.triggerLogUploadOrQr(context, app.httpClient)
                            }
                            DiagPill("关闭", accent = true, modifier = Modifier.weight(1f).focusRequester(closeFocus)) {
                                showExportModal = false
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiagPill(label: String, accent: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPulsoPalette.current
    var f by remember { mutableStateOf(false) }
    val bg = when {
        f && accent -> p.douyinCyan
        f -> p.focusFill
        accent -> p.douyinCyan.copy(alpha = if (p.isDark) 0.18f else 0.15f)
        else -> p.chipBg
    }
    val fg = when {
        f && accent -> if (p.isDark) Color(0xFF10131A) else Color(0xFFF2F4F8)
        f -> p.focusText
        accent -> p.textPrimary
        else -> p.textSecondary
    }
    Box(
        modifier.background(bg, RoundedCornerShape(999.dp))
            .border(1.dp, if (f) p.focusBorder else if (accent) p.douyinCyan.copy(alpha = 0.45f) else p.border, RoundedCornerShape(999.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }.padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 13.sp, fontWeight = if (f || accent) FontWeight.SemiBold else FontWeight.Medium)
    }
}
