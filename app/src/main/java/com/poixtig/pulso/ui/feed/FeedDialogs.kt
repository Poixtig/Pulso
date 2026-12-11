package com.poixtig.pulso.ui.feed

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
import com.poixtig.pulso.ui.theme.LocalPulsoPalette
import kotlinx.coroutines.delay

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ExitConfirmDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    val p = LocalPulsoPalette.current
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(40); runCatching { cancelFocus.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Color(0xB805060A))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onCancel(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.width(400.dp)
                .background(p.panelBg, RoundedCornerShape(22.dp))
                .border(1.dp, p.border, RoundedCornerShape(22.dp))
                .padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("确认退出 Pulso？", color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("按「取消」返回继续观看，或确认退出应用", color = p.textSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DialogBtn("取消", false, Modifier.weight(1f).focusRequester(cancelFocus), onCancel)
                DialogBtn("确认退出", true, Modifier.weight(1f), onConfirm)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DialogBtn(label: String, accent: Boolean, modifier: Modifier, onClick: () -> Unit) {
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun InfoResultDialog(title: String, body: String, onDismiss: () -> Unit) {
    val p = LocalPulsoPalette.current
    val okFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(40); runCatching { okFocus.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Color(0xB805060A)).onPreviewKeyEvent { ev ->
            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                onDismiss(); true
            } else false
        },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.width(460.dp)
                .background(p.panelBg, RoundedCornerShape(22.dp))
                .border(1.dp, p.border, RoundedCornerShape(22.dp))
                .padding(26.dp)
        ) {
            Text(title, color = p.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(body, color = p.textSecondary, fontSize = 13.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(20.dp))
            DialogBtn("知道了", true, Modifier.fillMaxWidth().focusRequester(okFocus), onDismiss)
        }
    }
}
