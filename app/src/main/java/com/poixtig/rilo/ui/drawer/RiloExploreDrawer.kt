package com.poixtig.rilo.ui.drawer

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
    var focusedIdx by remember(title) { mutableIntStateOf(0) }
    val cardFocusMap = remember(title) { mutableMapOf<Int, FocusRequester>() }
    val emptyFocus = remember { FocusRequester() }

    LaunchedEffect(items.isEmpty(), isLoading, error) {
        delay(70)
        if (!isLoading && items.isNotEmpty()) {
            val target = focusedIdx.coerceIn(0, items.lastIndex)
            runCatching { cardFocusMap[target]?.requestFocus() }
        } else {
            runCatching { emptyFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .focusRequester(emptyFocus).focusable(enabled = isLoading || items.isEmpty())
            .background(Brush.verticalGradient(listOf(Color(0x660B0D12), Color(0xEA0B0D12))))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onDismiss(); true
                } else false
            }
    ) {
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 48.dp, vertical = 32.dp)
                .background(RiloColors.GlassPanel, RoundedCornerShape(24.dp))
                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(24.dp))
                .padding(top = 24.dp, bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 24.dp)) {
                    Text(title, color = RiloColors.TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (authorProfile != null) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("粉丝 ${fmtStat(authorProfile.followerCount)}", color = RiloColors.TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text("获赞 ${fmtStat(authorProfile.totalFavorited)}", color = RiloColors.TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            if (authorProfile.awemeCount > 0) Text("作品 ${authorProfile.awemeCount}", color = RiloColors.TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        }
                        if (authorProfile.signature.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(authorProfile.signature, color = RiloColors.TextMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Text("左右浏览 · 确认连播 · 返回退出", color = RiloColors.TextMuted, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(20.dp))
            if (isLoading) {
                Box(Modifier.fillMaxWidth().height(216.dp), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RiloNetworkBufferLoader(size = 26.dp)
                        Text("正在加载作品列表...", color = RiloColors.TextSecondary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    }
                }
            } else if (!error.isNullOrBlank() && items.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(180.dp).padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
                    Text(error, color = Color(0xFFFF7A70), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }
            } else if (items.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Text("暂无可播放视频", color = RiloColors.TextSecondary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(items) { idx, item ->
                        var focused by remember { mutableStateOf(false) }
                        val scale by animateFloatAsState(
                            targetValue = if (focused) 1.07f else 1.0f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                            label = "shelf_card_scale"
                        )
                        val isCur = item.awemeId == currentAwemeId
                        val badge = if (isMixMode) "第 ${if (item.mixCurrentEpisode > 0) item.mixCurrentEpisode else idx + 1} 集" else "#${idx + 1}"
                        val cardBg = if (focused) RiloColors.ItemFocusedWhite else if (isCur) Color(0xFF1E2330) else Color(0xFF171B24)
                        val titleColor = if (focused) RiloColors.TextOnWhite else RiloColors.TextPrimary
                        val metaColor = if (focused) Color(0xFF454C59) else RiloColors.TextSecondary
                        Column(
                            modifier = Modifier
                                .width(150.dp).height(200.dp)
                                .graphicsLayer(scaleX = scale, scaleY = scale)
                                .shadow(if (focused) 14.dp else 0.dp, RoundedCornerShape(16.dp))
                                .background(cardBg, RoundedCornerShape(16.dp))
                                .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else if (isCur) RiloColors.CinemaRed else Color(0x22FFFFFF), RoundedCornerShape(16.dp))
                                .focusRequester(cardFocusMap.getOrPut(idx) { FocusRequester() })
                                .onFocusChanged { focused = it.isFocused; if (it.isFocused) focusedIdx = idx }
                                .focusable()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                        onSelect(idx); true
                                    } else false
                                }
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(badge, color = if (focused || isCur) RiloColors.CinemaRed else RiloColors.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                if (item.durationMs > 0L) Text(fmtDur(item.durationMs), color = metaColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                            Text(
                                text = item.desc.ifBlank { "@${item.authorName} 的作品" },
                                color = titleColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                lineHeight = 22.sp, maxLines = 4, overflow = TextOverflow.Ellipsis
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(if (item.likeCount > 0L) "${fmtStat(item.likeCount)} 赞" else item.resolutionLabel, color = metaColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                if (isCur) Text("播放中", color = RiloColors.CinemaRed, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (hasMore) {
                        item {
                            var moreFocused by remember { mutableStateOf(false) }
                            val mScale by animateFloatAsState(
                                targetValue = if (moreFocused) 1.07f else 1.0f,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                label = "shelf_more_scale"
                            )
                            Box(
                                modifier = Modifier.width(138.dp).height(200.dp)
                                    .graphicsLayer(scaleX = mScale, scaleY = mScale)
                                    .background(if (moreFocused) RiloColors.CinemaRed else Color(0xFF1D222E), RoundedCornerShape(16.dp))
                                    .border(if (moreFocused) 2.dp else 1.dp, if (moreFocused) Color.White else Color(0x28FFFFFF), RoundedCornerShape(16.dp))
                                    .onFocusChanged { moreFocused = it.isFocused }.focusable()
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                            if (!isLoadingMore) onLoadMore(); true
                                        } else false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(if (isLoadingMore) "加载中..." else "加载更多", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
