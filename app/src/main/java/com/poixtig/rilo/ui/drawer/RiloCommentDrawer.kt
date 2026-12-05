package com.poixtig.rilo.ui.drawer

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import com.poixtig.rilo.data.api.CommentItem
import com.poixtig.rilo.ui.feed.DanmakuCleaner
import com.poixtig.rilo.ui.theme.LocalRiloPalette
import kotlinx.coroutines.delay

data class ReplyThreadState(
    val replies: List<CommentItem> = emptyList(),
    val expanded: Boolean = false,
    val isLoading: Boolean = false,
    val nextCursor: Int = 0,
    val hasMore: Boolean = false
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloCommentDrawer(
    totalCount: Long,
    comments: List<CommentItem>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    replyThreads: Map<String, ReplyThreadState>,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onToggleReplies: (CommentItem) -> Unit,
    onLoadMoreReplies: (CommentItem) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalRiloPalette.current
    val firstFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    var previewImageUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(comments.isNotEmpty(), error) {
        delay(60)
        if (comments.isNotEmpty()) runCatching { firstFocus.requestFocus() }
        else if (!error.isNullOrBlank()) runCatching { retryFocus.requestFocus() }
    }

    val nearBottom by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(nearBottom, comments.size) {
        if (nearBottom && hasMore && !isLoading && !isLoadingMore) onLoadMore()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val code = ev.nativeKeyEvent.keyCode
                if (previewImageUrl != null) {
                    if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_DPAD_LEFT) {
                        previewImageUrl = null
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent true
                }
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    onDismiss()
                    return@onPreviewKeyEvent true
                }
                false
            }
    ) {
        // Authentic Douyin PC / Tablet right-side comment sheet (42% width, adapts to Dark & Light theme)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.42f)
                .background(p.panelBg)
                .border(1.dp, p.border)
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).background(p.douyinRed, CircleShape))
                    Text(
                        text = if (totalCount > 0L) "全部评论 (${formatCommentNum(totalCount)})" else "全部评论",
                        color = p.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (isLoading || isLoadingMore) {
                        Text("加载中...", color = p.textMuted, fontSize = 12.sp)
                    }
                }
                Text("左键 / 返回关闭", color = p.textMuted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.divider))
            Spacer(Modifier.height(10.dp))

            when {
                isLoading && comments.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("正在加载热门评论...", color = p.textSecondary, fontSize = 14.sp)
                    }
                }
                !error.isNullOrBlank() && comments.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(error, color = p.textSecondary, fontSize = 13.sp)
                            var rf by remember { mutableStateOf(false) }
                            Box(
                                Modifier
                                    .focusRequester(retryFocus)
                                    .onFocusChanged { rf = it.isFocused }
                                    .focusable()
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                            onRetry(); true
                                        } else false
                                    }
                                    .background(if (rf) p.focusFill else p.chipBg, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 20.dp, vertical = 8.dp)
                            ) {
                                Text("重试", color = if (rf) p.focusText else p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                comments.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无公开评论，快来抢沙发~", color = p.textSecondary, fontSize = 14.sp)
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        itemsIndexed(comments, key = { idx, c -> "${c.cid}_$idx" }, contentType = { _, _ -> "comment" }) { idx, c ->
                            val thread = replyThreads[c.cid]
                            CommentCardItem(
                                comment = c,
                                thread = thread,
                                modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                onToggleReplies = { onToggleReplies(c) },
                                onLoadMoreReplies = { onLoadMoreReplies(c) },
                                onOpenImage = { url -> previewImageUrl = url }
                            )
                        }
                        if (isLoadingMore) {
                            item(key = "loading_more") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    Text("加载更多评论...", color = p.textMuted, fontSize = 12.sp)
                                }
                            }
                        } else if (!hasMore && comments.isNotEmpty()) {
                            item(key = "end_footer") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    Text("暂时没有更多了 · 共 ${comments.size} 条", color = p.textMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Fullscreen comment image preview lightbox
        previewImageUrl?.let { imgUrl ->
            val ctx = LocalContext.current
            Box(Modifier.fillMaxSize().background(Color(0xE80A0B0F)), contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx).data(imgUrl).crossfade(false).bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build(),
                    contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(0.78f).clip(RoundedCornerShape(14.dp))
                )
                Text("按确认键或返回键关闭图片", color = Color(0xCCFFFFFF), fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CommentCardItem(
    comment: CommentItem,
    thread: ReplyThreadState?,
    modifier: Modifier,
    onToggleReplies: () -> Unit,
    onLoadMoreReplies: () -> Unit,
    onOpenImage: (String) -> Unit
) {
    val p = LocalRiloPalette.current
    val ctx = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val displayText = remember(comment.text) {
        DanmakuCleaner.replaceDouyinEmoticons(comment.text).ifBlank { comment.text }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (focused) p.cardFocusedBg else p.cardBg, RoundedCornerShape(12.dp))
            .border(if (focused) 1.5.dp else 1.dp, if (focused) p.douyinRed else p.border, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                        if (comment.imageFullUrl.isNotBlank() && comment.replyTotal <= 0) {
                            onOpenImage(comment.imageFullUrl); true
                        } else if (comment.replyTotal > 0) {
                            onToggleReplies(); true
                        } else false
                    } else false
                },
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (comment.avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx).data(comment.avatarUrl).size(64, 64).crossfade(false).bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build(),
                    contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(p.chipBg).border(1.dp, p.border, CircleShape)
                )
            } else {
                Box(Modifier.size(30.dp).clip(CircleShape).background(p.chipBg))
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = comment.userNickname.ifBlank { "抖音用户" },
                        color = p.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (comment.isTop) CommentBadge("置顶", p.douyinRed)
                    if (comment.isAuthor) CommentBadge("作者", p.douyinRed)
                    if (comment.isAuthorDigged) CommentBadge("作者赞过", if (p.isDark) Color(0xFF2B3544) else Color(0xFFE4E6EE), textColor = if (p.isDark) Color.White else p.textSecondary)
                }

                if (displayText.isNotBlank()) {
                    Text(text = displayText, color = p.textPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                }

                if (comment.imageThumbUrl.isNotBlank()) {
                    var imgF by remember { mutableStateOf(false) }
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(comment.imageThumbUrl).size(160, 160).crossfade(false).bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build(),
                        contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(top = 4.dp).size(72.dp).clip(RoundedCornerShape(8.dp))
                            .border(if (imgF) 2.dp else 1.dp, if (imgF) p.douyinRed else p.border, RoundedCornerShape(8.dp))
                            .onFocusChanged { imgF = it.isFocused }.focusable()
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    onOpenImage(comment.imageFullUrl.ifBlank { comment.imageThumbUrl }); true
                                } else false
                            }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val timeIp = buildString {
                        append(formatRelativeTime(comment.createTimeSec))
                        if (comment.ipLabel.isNotBlank()) append(" · ${comment.ipLabel}")
                    }
                    Text(timeIp, color = p.textMuted, fontSize = 11.sp)
                    // Neutral hollow heart matching native Douyin unliked state
                    Text("♡ ${formatCommentNum(comment.diggCount)}", color = p.textMuted, fontSize = 11.sp)
                }
            }
        }

        // Authentic Douyin nested sub-replies (楼中楼)
        if (comment.replyTotal > 0) {
            Spacer(Modifier.height(6.dp))
            if (thread?.expanded == true) {
                Row(Modifier.fillMaxWidth().padding(start = 34.dp)) {
                    Box(Modifier.width(2.dp).height(24.dp).background(p.douyinRed.copy(alpha = 0.45f), RoundedCornerShape(1.dp)))
                    Spacer(Modifier.width(8.dp))
                    Column(
                        modifier = Modifier.weight(1f).background(p.replyBg, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        thread.replies.forEach { rep ->
                            val repText = remember(rep.text) { DanmakuCleaner.replaceDouyinEmoticons(rep.text).ifBlank { rep.text } }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(rep.userNickname.ifBlank { "用户" }, color = p.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    if (rep.isAuthor) CommentBadge("作者", p.douyinRed)
                                    Text("♡ ${formatCommentNum(rep.diggCount)}", color = p.textMuted, fontSize = 10.sp)
                                }
                                Text(repText, color = p.textPrimary, fontSize = 13.sp, lineHeight = 18.sp)
                            }
                        }
                        if (thread.isLoading) {
                            Text("加载回复中...", color = p.textMuted, fontSize = 11.sp)
                        } else if (thread.replies.isEmpty()) {
                            Text("暂未获取到回复，可点击收起后重试", color = p.textMuted, fontSize = 11.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (thread.hasMore && !thread.isLoading) ReplyActionChip("展开更多回复", onClick = onLoadMoreReplies)
                            ReplyActionChip("收起", onClick = onToggleReplies)
                        }
                    }
                }
            } else {
                Box(Modifier.padding(start = 38.dp)) {
                    ReplyActionChip(
                        label = if (thread?.isLoading == true) "正在展开回复..." else "—— 展开 ${comment.replyTotal} 条回复 ▾",
                        onClick = onToggleReplies
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CommentBadge(text: String, bg: Color, textColor: Color = Color.White) {
    Box(Modifier.background(bg, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text(text, color = textColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ReplyActionChip(label: String, onClick: () -> Unit) {
    val p = LocalRiloPalette.current
    var f by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .background(if (f) p.focusFill else p.chipBg, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(label, color = if (f) p.focusText else p.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

private fun formatCommentNum(n: Long): String = when {
    n >= 100_000_000L -> String.format("%.1f亿", n / 100_000_000.0)
    n >= 10_000L -> String.format("%.1f万", n / 10_000.0)
    else -> n.toString()
}

private fun formatRelativeTime(sec: Long): String {
    if (sec <= 0L) return ""
    val diff = (System.currentTimeMillis() / 1000L) - sec
    return when {
        diff < 60L -> "刚刚"
        diff < 3600L -> "${diff / 60}分钟前"
        diff < 86400L -> "${diff / 3600}小时前"
        diff < 172800L -> "昨天"
        diff < 2592000L -> "${diff / 86400}天前"
        else -> {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = sec * 1000L }
            "${cal.get(java.util.Calendar.YEAR)}-${cal.get(java.util.Calendar.MONTH) + 1}-${cal.get(java.util.Calendar.DAY_OF_MONTH)}"
        }
    }
}
