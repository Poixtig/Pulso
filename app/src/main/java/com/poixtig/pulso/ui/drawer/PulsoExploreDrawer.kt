package com.poixtig.pulso.ui.drawer

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.poixtig.pulso.brand.PulsoPaginationLoader
import com.poixtig.pulso.data.api.AuthorProfileInfo
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.ui.icons.HeartVectorIcon
import com.poixtig.pulso.ui.theme.PulsoColors
import com.poixtig.pulso.ui.theme.pulsoTvOsGlass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class AuthorSortMode(val label: String) {
    LATEST("最新"),
    HOTTEST("最热"),
    OLDEST("最早")
}

private fun fmtStat(n: Long): String = when {
    n >= 100_000_000L -> String.format("%.1f亿", n / 100_000_000f)
    n >= 10_000L -> String.format("%.1f万", n / 10_000f)
    else -> n.toString()
}

private fun fmtDur(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return String.format("%02d:%02d", s / 60, s % 60)
}

private fun fmtPubDate(epochSec: Long): String {
    if (epochSec <= 0L) return ""
    val diff = (System.currentTimeMillis() / 1000L) - epochSec
    return when {
        diff < 3600L -> "${(diff / 60L).coerceAtLeast(1L)}分钟前"
        diff < 86400L -> "${diff / 3600L}小时前"
        diff < 86400L * 7L -> "${diff / 86400L}天前"
        else -> java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(epochSec * 1000L))
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoExploreDrawer(
    title: String,
    authorProfile: AuthorProfileInfo? = null,
    isMixMode: Boolean = false,
    isRecentMode: Boolean = false,
    currentAwemeId: String = "",
    items: List<ShortVideoItem>,
    isLoading: Boolean,
    isLoadingMore: Boolean = false,
    isAutoLoading: Boolean = false,
    isAutoLoadCapped: Boolean = false,
    hasMore: Boolean = false,
    error: String?,
    autoplayModeLabel: String = "正序连播",
    autoplayActive: Boolean = true,
    onCycleAutoplayMode: () -> Unit = {},
    onSelect: (List<ShortVideoItem>, Int) -> Unit,
    onLoadMore: () -> Unit = {},
    onRetry: () -> Unit = {},
    onClearRecent: () -> Unit = {},
    onDismiss: () -> Unit
) {
    BackHandler(enabled = true) { onDismiss() }
    val context = LocalContext.current
    var mixAscending by remember(title, isMixMode) { mutableStateOf(true) }
    var authorSort by remember(title, isMixMode) { mutableStateOf(AuthorSortMode.LATEST) }

    val displayItems = remember(items, isMixMode, isRecentMode, mixAscending, authorSort) {
        when {
            isRecentMode -> items
            isMixMode -> {
                val sorted = items.sortedBy { if (it.mixCurrentEpisode > 0) it.mixCurrentEpisode else Int.MAX_VALUE }
                if (mixAscending) sorted else sorted.reversed()
            }
            else -> when (authorSort) {
                AuthorSortMode.LATEST -> items
                AuthorSortMode.HOTTEST -> items.sortedByDescending { it.likeCount }
                AuthorSortMode.OLDEST -> items.reversed()
            }
        }
    }

    val gridState = rememberLazyGridState()
    val drawerScope = rememberCoroutineScope()
    var focusedIdx by remember(title) { mutableIntStateOf(-1) }
    val cardFocusMap = remember(title) { mutableMapOf<Int, FocusRequester>() }
    val sortFocusRequester = remember { FocusRequester() }
    val emptyFocus = remember { FocusRequester() }

    LaunchedEffect(displayItems.isEmpty(), isLoading, error, title) {
        delay(60)
        if (!isLoading && displayItems.isNotEmpty()) {
            val target = if (focusedIdx in displayItems.indices) focusedIdx
            else displayItems.indexOfFirst { it.awemeId == currentAwemeId }.takeIf { it >= 0 } ?: 0
            focusedIdx = target
            runCatching { gridState.scrollToItem((target - 4).coerceAtLeast(0)) }
            delay(40)
            runCatching { cardFocusMap[target]?.requestFocus() }
        } else {
            runCatching { emptyFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .background(Color(0xE80A0C11))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_BACK -> { onDismiss(); true }
                        KeyEvent.KEYCODE_MENU -> {
                            drawerScope.launch {
                                runCatching { gridState.animateScrollToItem(0) }
                                delay(60)
                                runCatching { sortFocusRequester.requestFocus() }
                            }
                            true
                        }
                        else -> false
                    }
                } else false
            }
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(horizontal = 44.dp, vertical = 26.dp)
                .pulsoTvOsGlass(RoundedCornerShape(24.dp))
                .padding(top = 18.dp, bottom = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (!isMixMode && !isRecentMode) {
                        Box(
                            modifier = Modifier.size(52.dp).clip(CircleShape)
                                .background(Color(0xFF202532))
                                .border(1.5.dp, Color(0x44FFFFFF), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            val av = authorProfile?.avatarUrl.orEmpty()
                            if (av.isNotBlank()) {
                                val avReq = remember(av) {
                                    ImageRequest.Builder(context).data(av).size(Size(96, 96))
                                        .bitmapConfig(Bitmap.Config.RGB_565).crossfade(false).build()
                                }
                                AsyncImage(
                                    model = avReq,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(title.removePrefix("@").take(1), color = PulsoColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, color = PulsoColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        if (isRecentMode) {
                            Text(
                                if (displayItems.isNotEmpty()) "共 ${displayItems.size} 条 · 最多保留最近 100 条 · 点击即可续播" else "停留观看 1.5 秒以上自动记录",
                                color = PulsoColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        } else if (!isMixMode) {
                            val totalCnt = authorProfile?.awemeCount ?: 0
                            val loadStatus = when {
                                isAutoLoading && totalCnt > 0 -> "共 $totalCnt 个作品 · 已加载 ${items.size}/$totalCnt..."
                                isAutoLoading -> "已自动加载 ${items.size} 个作品..."
                                !hasMore && items.isNotEmpty() -> "共 ${maxOf(totalCnt, items.size)} 个作品 · 已全部加载"
                                totalCnt > items.size -> "共 $totalCnt 个作品 · 已加载 ${items.size}/$totalCnt"
                                items.isNotEmpty() -> "已加载 ${items.size} 个作品"
                                else -> "正在同步作者作品..."
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (authorProfile != null) {
                                    Text("粉丝 ${fmtStat(authorProfile.followerCount)}", color = PulsoColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text("获赞 ${fmtStat(authorProfile.totalFavorited)}", color = PulsoColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                }
                                Text(loadStatus, color = if (isAutoLoading) Color.White else PulsoColors.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (!authorProfile?.signature.isNullOrBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(authorProfile!!.signature.replace("\n", " "), color = PulsoColors.TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            val totalHint = displayItems.firstOrNull()?.mixTotalEpisodes?.takeIf { it > 0 } ?: displayItems.size
                            Text("已加载 ${displayItems.size} 集${if (totalHint > displayItems.size) " / 共约 $totalHint 集" else ""} · 播完自动连播", color = PulsoColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }

                if (isRecentMode && displayItems.isNotEmpty()) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        HeaderActionPill(
                            label = "清空记录",
                            selected = false,
                            modifier = Modifier.focusRequester(sortFocusRequester)
                        ) {
                            onClearRecent()
                        }
                        Text("按菜单键跳转清空", color = PulsoColors.TextMuted, fontSize = 12.sp)
                    }
                } else if (isMixMode && displayItems.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        HeaderActionPill("从第 1 集开始播", selected = true) {
                            val asc = items.sortedBy { if (it.mixCurrentEpisode > 0) it.mixCurrentEpisode else Int.MAX_VALUE }
                            onSelect(asc, 0)
                        }
                        HeaderActionPill(if (mixAscending) "顺序：正序 ↑" else "顺序：倒序 ↓", selected = false) {
                            mixAscending = !mixAscending
                        }
                    }
                } else if (!isMixMode && displayItems.isNotEmpty()) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            HeaderActionPill(
                                label = "连播：$autoplayModeLabel",
                                selected = autoplayActive
                            ) {
                                onCycleAutoplayMode()
                            }
                            AuthorSortMode.entries.forEachIndexed { idx, mode ->
                                HeaderActionPill(
                                    label = mode.label,
                                    selected = authorSort == mode,
                                    modifier = if (idx == 0) Modifier.focusRequester(sortFocusRequester) else Modifier
                                ) {
                                    authorSort = mode
                                    focusedIdx = 0
                                }
                            }
                        }
                        Text("按菜单键返回排序栏", color = PulsoColors.TextMuted, fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x1EFFFFFF)))

            if (isLoading && displayItems.isEmpty()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxSize().focusRequester(emptyFocus).focusable(),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(8) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF151922), RoundedCornerShape(14.dp))
                                .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(14.dp))
                        ) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(Color(0xFF1D2330)))
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.fillMaxWidth(0.85f).height(12.dp).background(Color(0xFF232A39), RoundedCornerShape(4.dp)))
                                Box(Modifier.fillMaxWidth(0.55f).height(12.dp).background(Color(0xFF1C2230), RoundedCornerShape(4.dp)))
                            }
                        }
                    }
                }
            } else if (!error.isNullOrBlank() && displayItems.isEmpty()) {
                Box(
                    Modifier.fillMaxSize().padding(horizontal = 32.dp)
                        .focusRequester(emptyFocus).focusable()
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                onRetry(); true
                            } else false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(error, color = Color(0xFFEBEFF5), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Text("按确认键立即重试 · 按返回键退出", color = PulsoColors.TextMuted, fontSize = 14.sp)
                    }
                }
            } else if (displayItems.isEmpty()) {
                Box(Modifier.fillMaxSize().focusRequester(emptyFocus).focusable(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (isRecentMode) "暂无最近观看记录" else "暂无可播放视频",
                            color = PulsoColors.TextSecondary, fontSize = 17.sp, fontWeight = FontWeight.Medium
                        )
                        if (isRecentMode) {
                            Text("完整观看视频 1.5 秒以上将自动保存在这里", color = PulsoColors.TextMuted, fontSize = 13.sp)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(displayItems, key = { idx, it -> "${it.awemeId}_$idx" }, contentType = { _, _ -> "explore_card" }) { idx, item ->
                        ExploreGridCard(
                            item = item,
                            index = idx,
                            isMixMode = isMixMode,
                            highlightLikes = !isMixMode && !isRecentMode && authorSort == AuthorSortMode.HOTTEST,
                            isCurrent = item.awemeId == currentAwemeId,
                            focusRequester = cardFocusMap.getOrPut(idx) { FocusRequester() },
                            onFocused = {
                                focusedIdx = idx
                                if (hasMore && !isLoadingMore && !isAutoLoading && idx >= displayItems.size - 8) {
                                    onLoadMore()
                                }
                            },
                            onClick = { onSelect(displayItems, idx) }
                        )
                    }
                    if (isLoadingMore || isAutoLoading) {
                        item(span = { GridItemSpan(4) }) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                PulsoPaginationLoader(
                                    text = "正在加载更多作品...",
                                    textColor = PulsoColors.TextMuted
                                )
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
private fun HeaderActionPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, spring(0.74f, Spring.StiffnessMedium), label = "hdr_pill")
    val bg = when {
        focused && selected -> PulsoColors.ItemFocused
        focused -> PulsoColors.ItemFocusedWhite
        selected -> PulsoColors.ItemSelected
        else -> PulsoColors.ItemIdle
    }
    val fg = if (focused && !selected) PulsoColors.TextOnWhite else Color.White
    Box(
        modifier = modifier.graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 10.dp else 0.dp, RoundedCornerShape(12.dp))
            .background(bg, RoundedCornerShape(12.dp))
            .border(if (focused) 1.8.dp else 1.dp, if (focused) Color.White else if (selected) Color(0x44FFFFFF) else Color(0x2EFFFFFF), RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ExploreGridCard(
    item: ShortVideoItem,
    index: Int,
    isMixMode: Boolean,
    highlightLikes: Boolean,
    isCurrent: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.05f else 1.0f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMedium),
        label = "grid_card_scale"
    )
    val cardBg = if (focused) PulsoColors.ItemFocusedWhite else if (isCurrent) Color(0xFF1F2534) else Color(0xFF151922)
    val titleColor = if (focused) PulsoColors.TextOnWhite else PulsoColors.TextPrimary
    val subColor = if (focused) Color(0xFF454C59) else PulsoColors.TextMuted
    val epNum = if (item.mixCurrentEpisode > 0) item.mixCurrentEpisode else index + 1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 14.dp else 0.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg, RoundedCornerShape(14.dp))
            .border(
                width = if (focused) 2.2.dp else if (isCurrent) 1.5.dp else 1.dp,
                color = if (focused) Color.White else if (isCurrent) Color(0x38FFFFFF) else Color(0x22FFFFFF),
                shape = RoundedCornerShape(14.dp)
            )
            .focusRequester(focusRequester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(Color(0xFF10131A))) {
            if (item.coverUrl.isNotBlank()) {
                val expCoverReq = remember(item.coverUrl) {
                    ImageRequest.Builder(context).data(item.coverUrl).size(Size(320, 200))
                        .bitmapConfig(Bitmap.Config.RGB_565).crossfade(false).build()
                }
                AsyncImage(
                    model = expCoverReq,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x44000000), Color.Transparent, Color(0xCC0A0C10)))
                )
            )
            Row(Modifier.align(Alignment.TopStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    isMixMode -> MiniBadge("第 $epNum 集", if (isCurrent) Color(0x38FFFFFF) else Color(0xCC121620))
                    item.isTop -> MiniBadge("置顶", Color(0x29FFFFFF))
                    item.mixId.isNotBlank() -> MiniBadge("合集", Color(0xCC2A2E38))
                }
                if (isCurrent) MiniBadge("播放中", Color(0x33FFFFFF))
            }
            if (item.durationMs > 0L) {
                Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    MiniBadge(fmtDur(item.durationMs), Color(0xAA0B0D12))
                }
            }
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = if (highlightLikes) Modifier.background(Color(0x29FFFFFF), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 2.dp) else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HeartVectorIcon(Color.White, filled = true, size = 11.dp)
                    Text(fmtStat(item.likeCount), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                val pub = fmtPubDate(item.createTimeSec)
                if (pub.isNotBlank()) Text(pub, color = Color(0xDDFFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = item.desc.ifBlank { if (isMixMode) "第 $epNum 集 · ${item.mixName}" else "@${item.authorName} 的作品" },
                color = titleColor,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.mixName.isNotBlank() && !isMixMode) {
                Spacer(Modifier.height(2.dp))
                Text("合集 · ${item.mixName}", color = subColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MiniBadge(text: String, bg: Color) {
    Box(
        modifier = Modifier.background(bg, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
