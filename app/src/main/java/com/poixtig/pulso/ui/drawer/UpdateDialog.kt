package com.poixtig.pulso.ui.drawer

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.ui.theme.PulsoColors
import com.poixtig.pulso.update.UpdateReleaseInfo

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun UpdateDialog(
    info: UpdateReleaseInfo,
    isDownloading: Boolean,
    progress: Int,
    onDownloadAndInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val primaryFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { primaryFocus.requestFocus() } }

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xCC06080B))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK && !isDownloading) {
                    onDismiss(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.width(460.dp)
                .background(Color(0xF513161D), RoundedCornerShape(14.dp))
                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(14.dp))
                .padding(26.dp)
        ) {
            Text("发现新版本 ${info.tagName}", color = PulsoColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text("检测线路：${info.sourceUsed} · 覆盖安装不丢失数据", color = PulsoColors.TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            Text(info.releaseNotes.take(400), color = PulsoColors.TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(18.dp))

            if (isDownloading) {
                Text("正在下载更新包... $progress%", color = PulsoColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0x33FFFFFF), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth((progress / 100f).coerceIn(0f, 1f)).height(4.dp).background(PulsoColors.CinemaRed, RoundedCornerShape(2.dp)))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    UpdateBtn("立即更新", true, Modifier.weight(1f).focusRequester(primaryFocus), onDownloadAndInstall)
                    UpdateBtn("稍后再说", false, Modifier.weight(1f), onDismiss)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UpdateBtn(label: String, accent: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        modifier.background(if (f && accent) PulsoColors.CinemaRed else if (f) Color(0xFF282E3B) else PulsoColors.SurfaceElevated, RoundedCornerShape(8.dp))
            .border(1.dp, if (f) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(8.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }.padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = PulsoColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}
