package com.poixtig.rilo.ui.drawer

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.rilo.brand.RiloTimelineLoader
import com.poixtig.rilo.data.api.ShortVideoItem
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloExploreDrawer(
    title: String,
    items: List<ShortVideoItem>,
    isLoading: Boolean,
    error: String?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = true) { onDismiss() }
    val firstFocus = remember { FocusRequester() }
    val emptyFocus = remember { FocusRequester() }
    LaunchedEffect(items.size, isLoading, error) {
        delay(60)
        if (!isLoading && items.isNotEmpty()) runCatching { firstFocus.requestFocus() }
        else runCatching { emptyFocus.requestFocus() }
    }
    Box(
        modifier = Modifier.fillMaxSize().focusRequester(emptyFocus).focusable().background(Color(0x990A0C0F))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onDismiss(); true
                } else false
            }
    ) {
        Column(
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(420.dp)
                .background(Color(0xF212151C))
                .border(1.dp, Color(0x26FFFFFF))
                .padding(24.dp)
        ) {
            Text(title, color = RiloColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text("按确认键立即连播（按返回键关闭）", color = RiloColors.TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            if (isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { RiloTimelineLoader(width = 56.dp, height = 24.dp) }
            } else if (!error.isNullOrBlank()) {
                Text(error, color = Color(0xFFFF6B60), fontSize = 13.sp)
            } else if (items.isEmpty()) {
                Text("暂无可播放视频（可能受限或无更多内容）", color = RiloColors.TextSecondary, fontSize = 13.sp)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(items) { idx, item ->
                        var focused by remember { mutableStateOf(false) }
                        val mod = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier
                        Row(
                            modifier = mod.fillMaxWidth()
                                .onFocusChanged { focused = it.isFocused }
                                .focusable()
                                .background(if (focused) Color(0xFF262C3A) else Color(0xFF191D26), RoundedCornerShape(10.dp))
                                .border(1.2.dp, if (focused) RiloColors.BorderFocused else Color(0x1FFFFFFF), RoundedCornerShape(10.dp))
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                        onSelect(idx); true
                                    } else false
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${idx + 1}. ", color = if (focused) Color(0xFFFF3B30) else RiloColors.TextMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Column(Modifier.weight(1f)) {
                                Text(item.desc.ifBlank { "@${item.authorName} 的作品" }, color = RiloColors.TextPrimary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(3.dp))
                                Text("${item.resolutionLabel} · ${item.codecLabel}", color = RiloColors.TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
