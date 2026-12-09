package com.poixtig.pulso.ui.drawer

import android.view.KeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.poixtig.pulso.ui.icons.CategoryVectorIcon
import com.poixtig.pulso.ui.icons.ChevronRightVectorIcon
import com.poixtig.pulso.ui.theme.LocalPulsoPalette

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
internal fun SubSectionTitle(text: String) {
    Spacer(Modifier.height(4.dp))
    Text(text, color = LocalPulsoPalette.current.textMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ChannelPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium), label = "ch_scale")
    Box(
        modifier = modifier.graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 8.dp else 0.dp, RoundedCornerShape(10.dp))
            .background(when { focused -> Color.White; selected -> Color(0x28FFFFFF); else -> Color(0x10FFFFFF) }, RoundedCornerShape(10.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }.padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (focused) Color(0xFF0E1015) else if (selected) Color.White else Color(0xAAFFFFFF),
            fontSize = 14.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CategoryNavItem(category: DrawerCategory, subtitle: String, selected: Boolean, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.02f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "cat_scale")
    val fg = if (focused) Color(0xFF0E1015) else if (selected) Color.White else Color(0xCCFFFFFF)
    val subFg = if (focused) Color(0xFF4A5060) else Color(0x78FFFFFF)
    Row(
        modifier = modifier.fillMaxWidth().graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 10.dp else 0.dp, RoundedCornerShape(12.dp))
            .background(if (focused) Color.White else if (selected) Color(0x18FFFFFF) else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Box(Modifier.size(5.dp).background(if (focused) Color(0xFF0E1015) else LocalPulsoPalette.current.textPrimary, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        CategoryVectorIcon(category.id, if (focused) Color(0xFF0E1015) else if (selected) LocalPulsoPalette.current.textPrimary else LocalPulsoPalette.current.textSecondary, 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(category.title, color = fg, fontSize = 15.5.sp, fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium)
            Text(subtitle, color = subFg, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ChevronRightVectorIcon(if (focused) Color(0xFF0E1015) else LocalPulsoPalette.current.textMuted, 16.dp)
    }
}

/**
 * Decoupled Apple tvOS setting row.
 * Note: DPAD_LEFT is intentionally NEVER intercepted here so pressing Left from ANY right-pane row
 * always returns focus cleanly to the left category sidebar! Use OK/CENTER or DPAD_RIGHT to step values.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DrawerRow(
    title: String,
    value: String,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
    onStepRight: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.02f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "row_scale")
    val bg = when { focused -> Color.White; highlighted -> Color(0x1CFFFFFF); else -> Color(0x0DFFFFFF) }
    val fg = if (focused) Color(0xFF0E1015) else Color(0xF2FFFFFF)
    val valFg = if (focused) Color(0xFF2B303C) else Color(0x9EFFFFFF)
    Row(
        modifier = modifier.fillMaxWidth().graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 10.dp else 0.dp, RoundedCornerShape(12.dp))
            .background(bg, RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) when (ev.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { onClick(); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (onStepRight != null) { onStepRight(); true } else true
                    else -> false
                } else false
            }.padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = fg, fontSize = 15.5.sp, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (value.isNotBlank()) {
            Text(value, color = valFg, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
