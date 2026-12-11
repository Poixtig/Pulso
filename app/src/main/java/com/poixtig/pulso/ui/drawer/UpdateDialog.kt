package com.poixtig.pulso.ui.drawer

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.ui.theme.LocalPulsoPalette
import com.poixtig.pulso.update.UpdateReleaseInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun UpdateDialog(
    info: UpdateReleaseInfo,
    isDownloading: Boolean,
    progress: Int,
    onDownloadAndInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPulsoPalette.current
    val scope = rememberCoroutineScope()
    val primaryFocus = remember { FocusRequester() }
    val notesFocus = remember { FocusRequester() }
    val notesScroll = rememberScrollState()
    var notesFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { delay(40); runCatching { primaryFocus.requestFocus() } }

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xB805060A))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK && !isDownloading) {
                    onDismiss(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.width(540.dp)
                .background(p.panelBg, RoundedCornerShape(22.dp))
                .border(1.dp, p.border, RoundedCornerShape(22.dp))
                .padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("发现新版本 ${info.tagName}", color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("检测线路：${info.sourceUsed} · 覆盖安装不丢失数据（上下键可滚动说明）", color = p.textMuted, fontSize = 12.sp)
            }

            Box(
                Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 210.dp)
                    .background(p.cardBg, RoundedCornerShape(14.dp))
                    .border(if (notesFocused) 1.5.dp else 1.dp, if (notesFocused) p.douyinCyan else p.border, RoundedCornerShape(14.dp))
                    .focusRequester(notesFocus)
                    .onFocusChanged { notesFocused = it.isFocused }
                    .focusProperties {
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                        up = FocusRequester.Cancel
                    }
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown) {
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    if (notesScroll.value > 0) {
                                        scope.launch { notesScroll.animateScrollTo((notesScroll.value - 130).coerceAtLeast(0)) }
                                    }
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    if (notesScroll.value < notesScroll.maxValue) {
                                        scope.launch { notesScroll.animateScrollTo((notesScroll.value + 130).coerceAtMost(notesScroll.maxValue)) }
                                    } else {
                                        runCatching { primaryFocus.requestFocus() }
                                    }
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
                    .padding(14.dp)
            ) {
                Column(Modifier.fillMaxWidth().verticalScroll(notesScroll)) {
                    Text(
                        info.releaseNotes.ifBlank { "包含体验与稳定性优化，建议立即更新。" },
                        color = p.textSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                }
            }

            if (isDownloading) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("正在下载更新包...", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("$progress%", color = p.douyinCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.chipBg)) {
                        Box(Modifier.fillMaxWidth((progress / 100f).coerceIn(0f, 1f)).fillMaxHeight().background(p.douyinCyan, RoundedCornerShape(3.dp)))
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    UpdateBtn("稍后再说", false, Modifier.weight(1f).focusProperties { up = notesFocus }, onDismiss)
                    UpdateBtn("立即更新", true, Modifier.weight(1f).focusRequester(primaryFocus).focusProperties { up = notesFocus }, onDownloadAndInstall)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UpdateBtn(label: String, accent: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPulsoPalette.current
    var f by remember { mutableStateOf(false) }
    val bg = when {
        f && accent -> p.douyinCyan
        f -> p.focusFill
        else -> p.chipBg
    }
    val fg = when {
        f && accent -> Color(0xFF10131A)
        f -> p.focusText
        else -> p.textPrimary
    }
    Box(
        modifier.background(bg, RoundedCornerShape(12.dp))
            .border(1.dp, if (f) p.focusBorder else p.border, RoundedCornerShape(12.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }.padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = fg, fontSize = 14.sp, fontWeight = if (f) FontWeight.Bold else FontWeight.Medium) }
}
