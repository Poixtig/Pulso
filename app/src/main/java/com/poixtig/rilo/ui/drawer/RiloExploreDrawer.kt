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
import com.poixtig.rilo.brand.RiloNetworkBufferLoader
import com.poixtig.rilo.data.api.AuthorProfileInfo
import com.poixtig.rilo.data.api.ShortVideoItem
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.delay

private fun fmtStat(n: Long): String = when {
    n >= 100_000_000L -> String.format("%.1f亿", n / 100_000_000f)
    n >= 10_000L -> String.format("%.1fw", n / 10_000f)
    else -> n.toString()
}

private fun fmtDur(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return String.format("%02d:%02d", s / 60, s % 60)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloExploreDrawer(
    title: String,
    authorProfile: AuthorProfileInfo? = null,
    isMixMode: Boolean = false,
    currentAwemeId: String = "",
    items: List<ShortVideoItem>,
    isLoading: Boolean,
    isLoadingMore: Boolean = false,
    hasMore: Boolean = false,
    error: String?,
    onSelect: (Int) -> Unit,
    onLoadMore: () -> Unit = {},
    onDismiss: () -> Unit
) {
    BackHandler(enabled = true) { onDismiss() }
    val firstFocus = remember { FocusRequester() }
    val emptyFocus = remember { FocusRequester() }
    LaunchedEffect(items.isEmpty(), isLoading, error) {
        delay(60)
        if (!isLoading && items.isNotEmpty()) runCatching { firstFocus.requestFocus() }
        else runCatching { emptyFocus.requestFocus() }
    }
    Box(
        modifier = Modifier.fillMaxSize()
            .focusRequester(emptyFocus).focusable()
            .background(Color(0x990A0C0F))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onDismiss(); true
                } else false
            }
    ) {
        Column(
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(460.dp)
                .background(Color(0xF511141B))
                .border(1.dp, Color(0x28FFFFFF))
                .padding(horizontal = 24.dp, vertical = 22.dp)
        ) {
            Text(title, color = RiloColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (authorProfile != null) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("粉丝 ${fmtStat(authorProfile.followerCount)}", color = RiloColors.TextSecondary, fontSize = 12.sp)
                    Text("获赞 ${fmtStat(authorProfile.totalFavorited)}", color = RiloColors.TextSecondary, fontSize = 12.sp)
                    if (authorProfile.awemeCount > 0) Text("作品 ${authorProfile.awemeCount}", color = RiloColors.TextSecondary, fontSize = 12.sp)
                }
                if (authorProfile.signature.isNotBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text(authorProfile.signature, color = RiloColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("按确认键立即进入连播 · 返回键随时退出", color = RiloColors.TextMuted, fontSize = 11.sp)
            Spacer(Modifier.height(14.dp))
            if (isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RiloNetworkBufferLoader(size = 24.dp)
                        Text("正在加载列表...", color = RiloColors.TextSecondary, fontSize = 13.sp)
                    }
                }
            } else if (!error.isNullOrBlank() && items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(error, color = Color(0xFFFF7A70), fontSize = 13.sp)
                }
            } else if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无可播放视频", color = RiloColors.TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(items) { idx, item ->
                        var focused by remember { mutableStateOf(false) }
                        val isCur = item.awemeId == currentAwemeId
                        val mod = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier
                        Row(
                            modifier = mod.fillMaxWidth()
                                .onFocusChanged { focused = it.isFocused }
                                .focusable()
                                .background(if (focused) Color(0xFF262C3A) else if (isCur) Color(0xFF1E222E) else Color(0xFF171B24), RoundedCornerShape(10.dp))
                                .border(1.2.dp, if (focused) Color.White else if (isCur) RiloColors.CinemaRed.copy(alpha = 0.7f) else Color(0x1EFFFFFF), RoundedCornerShape(10.dp))
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                        onSelect(idx); true
                                    } else false
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val badge = if (isMixMode) "第${if (item.mixCurrentEpisode > 0) item.mixCurrentEpisode else idx + 1}集" else "${idx + 1}."
                            Text(badge, color = if (focused || isCur) RiloColors.CinemaRed else RiloColors.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.desc.ifBlank { "@${item.authorName} 的作品" }, color = RiloColors.TextPrimary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (item.durationMs > 0L) Text(fmtDur(item.durationMs), color = RiloColors.TextMuted, fontSize = 11.sp)
                                    if (item.likeCount > 0L) Text("${fmtStat(item.likeCount)} 赞", color = RiloColors.TextMuted, fontSize = 11.sp)
                                    if (isCur) Text("当前播放", color = RiloColors.CinemaRed, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    if (hasMore) {
                        item {
                            var moreFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier.fillMaxWidth()
                                    .onFocusChanged { moreFocused = it.isFocused }
                                    .focusable()
                                    .background(if (moreFocused) RiloColors.CinemaRed else Color(0xFF1F2430), RoundedCornerShape(10.dp))
                                    .border(1.2.dp, if (moreFocused) Color.White else Color(0x26FFFFFF), RoundedCornerShape(10.dp))
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                            if (!isLoadingMore) onLoadMore(); true
                                        } else false
                                    }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(if (isLoadingMore) "正在加载更多..." else "加载更多", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}
