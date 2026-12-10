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
import com.poixtig.pulso.ui.theme.PulsoColors

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ExitConfirmDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(340.dp).background(Color(0xF514171E), RoundedCornerShape(12.dp)).border(1.dp, PulsoColors.BorderHairline, RoundedCornerShape(12.dp)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("确认退出 Pulso？", color = PulsoColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DialogBtn("取消", false, Modifier.weight(1f).focusRequester(cancelFocus), onCancel)
                DialogBtn("确认退出", true, Modifier.weight(1f), onConfirm)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DialogBtn(label: String, danger: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        modifier.background(if (f) PulsoColors.ItemFocused else PulsoColors.SurfaceElevated, RoundedCornerShape(8.dp))
            .border(1.dp, if (f) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(8.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }.padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = PulsoColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun InfoResultDialog(title: String, body: String, onDismiss: () -> Unit) {
    val okFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { okFocus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xCC06080B)).onPreviewKeyEvent { ev ->
        if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onDismiss(); true } else false
    }, contentAlignment = Alignment.Center) {
        Column(Modifier.width(460.dp).background(Color(0xF513161D), RoundedCornerShape(999.dp)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp)).padding(26.dp)) {
            Text(title, color = PulsoColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Text(body, color = PulsoColors.TextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(20.dp))
            DialogBtn("知道了", false, Modifier.fillMaxWidth().focusRequester(okFocus), onDismiss)
        }
    }
}

