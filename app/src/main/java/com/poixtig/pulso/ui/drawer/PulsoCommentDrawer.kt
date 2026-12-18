package com.poixtig.pulso.ui.drawer
import com.poixtig.pulso.ui.theme.pulsoTvOsGlass

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.input.key.onKeyEvent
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
import com.poixtig.pulso.brand.PulsoCommentSkeletonList
import com.poixtig.pulso.brand.PulsoPaginationLoader
import com.poixtig.pulso.data.api.CommentItem
import com.poixtig.pulso.ui.feed.DanmakuCleaner
import com.poixtig.pulso.ui.icons.HeartVectorIcon
import com.poixtig.pulso.ui.theme.LocalPulsoPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class ReplyThreadState(
    val replies: List<CommentItem> = emptyList(),
    val pageOffsets: List<Int> = emptyList(),
    val pageCache: Map<Int, List<CommentItem>> = emptyMap(),
    val expanded: Boolean = false,
    val isLoading: Boolean = false,
    val nextCursor: Int = 0,
    val hasMore: Boolean = false
)

private sealed interface PulsoCommentRow {
    val rowKey: String
    data class Root(val comment: CommentItem, val thread: ReplyThreadState?, val index: Int) : PulsoCommentRow {
        override val rowKey: String = "root_${comment.cid}_$index"
    }
    data class SubReply(val parent: CommentItem, val reply: CommentItem, val subIdx: Int) : PulsoCommentRow {
        override val rowKey: String = "sub_${parent.cid}_${reply.cid}_$subIdx"
    }
    data class ReplyFooter(
        val parent: CommentItem,
        val thread: ReplyThreadState,
        val currentPage: Int,
        val totalPages: Int
    ) : PulsoCommentRow {
        override val rowKey: String = "foot_${parent.cid}"
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoCommentDrawer(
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
    onLoadReplyPage: (CommentItem, Int) -> Unit = { c, _ -> onLoadMoreReplies(c) },
    onDismiss: () -> Unit
) {
    val p = LocalPulsoPalette.current
    val firstFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val rootFocusMap = remember { mutableMapOf<String, FocusRequester>() }
    val subReplyFocusMap = remember { mutableMapOf<String, FocusRequester>() }
    val pageTriggerFocusMap = remember { mutableMapOf<String, FocusRequester>() }
    LaunchedEffect(comments, replyThreads) {
        val activeRoots = comments.mapTo(HashSet()) { it.cid }
        rootFocusMap.keys.retainAll(activeRoots)
        pageTriggerFocusMap.keys.retainAll(activeRoots)
        val activeReplies = HashSet<String>()
        replyThreads.values.forEach { st -> st.replies.forEach { activeReplies.add(it.cid) } }
        subReplyFocusMap.keys.retainAll(activeReplies)
    }
    val pagePickerActiveFocus = remember { FocusRequester() }
    var pendingExpandParentCid by remember { mutableStateOf<String?>(null) }
    var pendingTargetPage by remember { mutableStateOf(1) }
    var pendingFocusCid by remember { mutableStateOf<String?>(null) }
    var pendingPickerReturnCid by remember { mutableStateOf<String?>(null) }
    var pagePickerParentCid by remember { mutableStateOf<String?>(null) }
    var previewImageUrl by remember { mutableStateOf<String?>(null) }
    var previewSourceCid by remember { mutableStateOf<String?>(null) }
    var readingComment by remember { mutableStateOf<CommentItem?>(null) }
    var readingReturnCid by remember { mutableStateOf<String?>(null) }
    var lastNavKeyMs by remember { mutableStateOf(0L) }
    var replyPageMap by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    BackHandler(enabled = true) {
        when {
            pagePickerParentCid != null -> {
                val ret = pagePickerParentCid
                pagePickerParentCid = null
                pendingPickerReturnCid = ret
            }
            readingComment != null -> {
                readingComment = null
                pendingFocusCid = readingReturnCid
            }
            previewImageUrl != null -> {
                previewImageUrl = null
                pendingFocusCid = previewSourceCid
            }
            else -> onDismiss()
        }
    }
    LaunchedEffect(pendingPickerReturnCid, pagePickerParentCid) {
        val cid = pendingPickerReturnCid ?: return@LaunchedEffect
        if (pagePickerParentCid == null) {
            delay(50)
            runCatching { pageTriggerFocusMap[cid]?.requestFocus() }
            pendingPickerReturnCid = null
        }
    }

    LaunchedEffect(comments.isNotEmpty(), error) {
        delay(60)
        if (comments.isNotEmpty()) runCatching { firstFocus.requestFocus() }
        else if (!error.isNullOrBlank()) runCatching { retryFocus.requestFocus() }
    }

    // Flatten root comments + real API-batch paged sub-replies into 1-by-1 focusable LazyColumn rows
    val flatRows by remember(comments, replyThreads, replyPageMap) {
        derivedStateOf {
            val out = ArrayList<PulsoCommentRow>(comments.size + 16)
            comments.forEachIndexed { idx, c ->
                val th = replyThreads[c.cid]
                out.add(PulsoCommentRow.Root(c, th, idx))
                if (c.replyTotal > 0 && th?.expanded == true) {
                    val maxCachedPage = th.pageCache.keys.maxOrNull() ?: 1
                    val estTotalPages = ((maxOf(c.replyTotal, th.replies.size) + 9) / 10).coerceAtLeast(1)
                    val totalPages = maxOf(estTotalPages, maxCachedPage, if (th.hasMore) maxCachedPage + 1 else maxCachedPage)
                    val curPage = (replyPageMap[c.cid] ?: 1).coerceIn(1, totalPages)
                    val pageItems = th.pageCache[curPage] ?: if (curPage == 1) th.replies.take(10) else emptyList()
                    pageItems.forEachIndexed { idxInPage, rep ->
                        out.add(PulsoCommentRow.SubReply(c, rep, (curPage - 1) * 10 + idxInPage))
                    }
                    out.add(PulsoCommentRow.ReplyFooter(c, th, curPage, totalPages))
                }
            }
            out
        }
    }

    LaunchedEffect(pendingExpandParentCid, pendingTargetPage, replyThreads, replyPageMap, flatRows.size) {
        val parentCid = pendingExpandParentCid ?: return@LaunchedEffect
        val th = replyThreads[parentCid] ?: return@LaunchedEffect
        if (th.expanded && !th.isLoading) {
            val targetP = pendingTargetPage.coerceAtLeast(1)
            val targetItems = th.pageCache[targetP] ?: if (targetP == 1) th.replies.take(10) else emptyList()
            if (targetItems.isEmpty()) {
                if (!th.hasMore && th.pageCache.isEmpty() && th.replies.isEmpty()) pendingFocusCid = parentCid
                pendingExpandParentCid = null
                return@LaunchedEffect
            }
            if ((replyPageMap[parentCid] ?: 1) != targetP) {
                replyPageMap = replyPageMap + (parentCid to targetP)
                return@LaunchedEffect
            }
            val targetReply = targetItems.first()
            val rowIdx = flatRows.indexOfFirst { it is PulsoCommentRow.SubReply && it.reply.cid == targetReply.cid }
            if (rowIdx >= 0) {
                val alreadyVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == rowIdx }
                if (!alreadyVisible) runCatching { listState.animateScrollToItem((rowIdx - 1).coerceAtLeast(0)) }
                delay(50)
                val ok = runCatching { subReplyFocusMap[targetReply.cid]?.requestFocus() }.isSuccess && subReplyFocusMap[targetReply.cid] != null
                if (!ok) {
                    delay(70)
                    runCatching { subReplyFocusMap[targetReply.cid]?.requestFocus() }
                }
            }
            pendingExpandParentCid = null
        }
    }

    val nearBottom by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && last >= total - 5
        }
    }
    LaunchedEffect(nearBottom, flatRows.size) {
        if (nearBottom && hasMore && !isLoading && !isLoadingMore) onLoadMore()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val code = ev.nativeKeyEvent.keyCode
                if (readingComment != null) {
                    if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_MENU) {
                        readingComment = null
                        pendingFocusCid = readingReturnCid
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (pagePickerParentCid != null) {
                    if (code == KeyEvent.KEYCODE_BACK) {
                        val ret = pagePickerParentCid
                        pagePickerParentCid = null
                        pendingPickerReturnCid = ret
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (previewImageUrl != null) {
                    if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MENU) {
                        previewImageUrl = null
                        pendingFocusCid = previewSourceCid
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent true
                }
                if (code == KeyEvent.KEYCODE_BACK) {
                    onDismiss()
                    return@onPreviewKeyEvent true
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastNavKeyMs < 160L) return@onPreviewKeyEvent true
                    lastNavKeyMs = now
                }
                false
            }
            .onKeyEvent { ev ->
                // Only dismiss on DPAD_LEFT if no child (e.g. horizontal reply pagination bar) consumed it!
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && pagePickerParentCid == null && readingComment == null && previewImageUrl == null) {
                    onDismiss()
                    true
                } else false
            }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.42f)
                .padding(top = 10.dp, bottom = 10.dp, end = 10.dp)
                .pulsoTvOsGlass(RoundedCornerShape(24.dp))
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(6.dp).background(p.textSecondary, CircleShape))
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
                Text("上下逐条浏览 · 左键关闭", color = p.textMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.divider))
            Spacer(Modifier.height(8.dp))

            LaunchedEffect(pendingFocusCid, flatRows.size) {
                val targetCid = pendingFocusCid ?: return@LaunchedEffect
                val targetIdx = flatRows.indexOfFirst {
                    (it is PulsoCommentRow.Root && it.comment.cid == targetCid) ||
                        (it is PulsoCommentRow.SubReply && it.reply.cid == targetCid)
                }
                if (targetIdx >= 0) {
                    val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
                    if (!visible) runCatching { listState.scrollToItem(targetIdx) }
                    kotlinx.coroutines.delay(50L)
                    val req = rootFocusMap[targetCid] ?: subReplyFocusMap[targetCid]
                    val ok = req != null && runCatching { req.requestFocus(); true }.getOrDefault(false)
                    if (!ok) runCatching { firstFocus.requestFocus() }
                } else {
                    runCatching { firstFocus.requestFocus() }
                }
                pendingFocusCid = null
            }

            when {
                isLoading && comments.isEmpty() -> {
                    PulsoCommentSkeletonList(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
                        rowCount = 5
                    )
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
                                        if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0 && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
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
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        itemsIndexed(
                            items = flatRows,
                            key = { _, row -> row.rowKey },
                            contentType = { _, row ->
                                when (row) {
                                    is PulsoCommentRow.Root -> "root"
                                    is PulsoCommentRow.SubReply -> "sub"
                                    is PulsoCommentRow.ReplyFooter -> "foot"
                                }
                            }
                        ) { idx, row ->
                            when (row) {
                                is PulsoCommentRow.Root -> {
                                    val cidFocus = remember(row.comment.cid) {
                                        rootFocusMap.getOrPut(row.comment.cid) { FocusRequester() }
                                    }
                                    val itemAnimMod = Modifier.animateItem(
                                        fadeInSpec = tween(180),
                                        fadeOutSpec = tween(140),
                                        placementSpec = spring(stiffness = 460f, dampingRatio = 0.86f)
                                    )
                                    val rootMod = if (idx == 0) {
                                        itemAnimMod.focusRequester(firstFocus).focusRequester(cidFocus)
                                    } else {
                                        itemAnimMod.focusRequester(cidFocus)
                                    }
                                    RootCommentRow(
                                        comment = row.comment,
                                        thread = row.thread,
                                        modifier = rootMod,
                                        onToggleReplies = {
                                            if (row.thread?.expanded == true) {
                                                replyPageMap = replyPageMap - row.comment.cid
                                                pendingFocusCid = row.comment.cid
                                            } else {
                                                replyPageMap = replyPageMap + (row.comment.cid to 1)
                                                pendingExpandParentCid = row.comment.cid
                                                pendingTargetPage = 1
                                            }
                                            onToggleReplies(row.comment)
                                        },
                                        onOpenImage = { url -> previewSourceCid = row.comment.cid; previewImageUrl = url },
                                        onReadFull = { readingReturnCid = row.comment.cid; readingComment = row.comment }
                                    )
                                }
                                is PulsoCommentRow.SubReply -> {
                                    val subFocus = remember(row.reply.cid) {
                                        subReplyFocusMap.getOrPut(row.reply.cid) { FocusRequester() }
                                    }
                                    SubReplyRow(
                                        reply = row.reply,
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = tween(180),
                                            fadeOutSpec = tween(140),
                                            placementSpec = spring(stiffness = 460f, dampingRatio = 0.86f)
                                        ).focusRequester(subFocus),
                                        onReadFull = { readingReturnCid = row.reply.cid; readingComment = row.reply },
                                        onPreviewImage = { u -> previewSourceCid = row.reply.cid; previewImageUrl = u }
                                    )
                                }
                                is PulsoCommentRow.ReplyFooter -> {
                                    val triggerReq = remember(row.parent.cid) { pageTriggerFocusMap.getOrPut(row.parent.cid) { FocusRequester() } }
                                    ReplyFooterRow(
                                        thread = row.thread,
                                        currentPage = row.currentPage,
                                        totalPages = row.totalPages,
                                        hasNextPage = row.currentPage < row.totalPages,
                                        pagePickerFocus = triggerReq,
                                        onOpenPagePicker = { pagePickerParentCid = row.parent.cid },
                                        onPrevPage = {
                                            val prevP = (row.currentPage - 1).coerceAtLeast(1)
                                            pendingExpandParentCid = row.parent.cid
                                            pendingTargetPage = prevP
                                            if (row.thread.pageCache.containsKey(prevP)) {
                                                replyPageMap = replyPageMap + (row.parent.cid to prevP)
                                            } else {
                                                onLoadReplyPage(row.parent, prevP)
                                            }
                                        },
                                        onNextPage = {
                                            val nextP = (row.currentPage + 1).coerceAtMost(row.totalPages)
                                            pendingExpandParentCid = row.parent.cid
                                            pendingTargetPage = nextP
                                            if (row.thread.pageCache.containsKey(nextP)) {
                                                replyPageMap = replyPageMap + (row.parent.cid to nextP)
                                            } else if (!row.thread.isLoading) {
                                                onLoadReplyPage(row.parent, nextP)
                                            }
                                        },
                                        onCollapse = {
                                            replyPageMap = replyPageMap - row.parent.cid
                                            pendingFocusCid = row.parent.cid
                                            onToggleReplies(row.parent)
                                        }
                                    )
                                }
                            }
                        }
                        if (isLoadingMore) {
                            item(key = "loading_more", contentType = "footer") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                    PulsoPaginationLoader(
                                        text = if (totalCount > 0) "正在加载更多 (${comments.size}/${formatCommentNum(totalCount)})" else "正在加载更多 (${comments.size})",
                                        textColor = p.textMuted
                                    )
                                }
                            }
                        } else if (!hasMore && comments.isNotEmpty()) {
                            item(key = "end_footer", contentType = "footer") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    Text("暂时没有更多了 · 共 ${comments.size} 条", color = p.textMuted, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Onda-style Frosted-Glass Sub-Reply Page Picker Modal
        pagePickerParentCid?.let { targetCid ->
            val parentComment = comments.firstOrNull { it.cid == targetCid }
            val th = replyThreads[targetCid]
            if (parentComment != null && th != null) {
                val maxCached = th.pageCache.keys.maxOrNull() ?: 1
                val estTotal = ((maxOf(parentComment.replyTotal, th.replies.size) + 9) / 10).coerceAtLeast(1)
                val totalPages = maxOf(estTotal, maxCached, if (th.hasMore) maxCached + 1 else maxCached)
                val curPage = (replyPageMap[targetCid] ?: 1).coerceIn(1, totalPages)
                LaunchedEffect(targetCid) {
                    delay(50)
                    runCatching { pagePickerActiveFocus.requestFocus() }
                }
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .fillMaxWidth(0.42f)
                        .padding(top = 10.dp, bottom = 10.dp, end = 10.dp)
                        .background(Color(0x78000000), RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth(0.88f)
                            .heightIn(max = 420.dp)
                            .pulsoTvOsGlass(RoundedCornerShape(22.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("选择二级评论页码 (共 $totalPages 页)", color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("返回取消", color = p.textMuted, fontSize = 12.sp)
                        }
                        var windowAnchor by remember(targetCid, curPage) { mutableIntStateOf(curPage) }
                        val winStart = (windowAnchor - 4).coerceIn(1, (totalPages - 9).coerceAtLeast(1))
                        val winEnd = (winStart + 9).coerceAtMost(totalPages)
                        val pageRows = remember(winStart, winEnd) { (winStart..winEnd).chunked(5) }
                        val jumpTo: (Int) -> Unit = { pg ->
                            val safeP = pg.coerceIn(1, totalPages)
                            pagePickerParentCid = null
                            pendingExpandParentCid = targetCid
                            pendingTargetPage = safeP
                            if (th.pageCache.containsKey(safeP)) {
                                replyPageMap = replyPageMap + (targetCid to safeP)
                            } else {
                                onLoadReplyPage(parentComment, safeP)
                            }
                        }
                        if (totalPages > 10) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ReplyActionChip("首页", modifier = Modifier.weight(1f), centerText = true) { jumpTo(1) }
                                ReplyActionChip("-5页", modifier = Modifier.weight(1f), centerText = true) { windowAnchor = (windowAnchor - 5).coerceAtLeast(1) }
                                ReplyActionChip("+5页", modifier = Modifier.weight(1f), centerText = true) { windowAnchor = (windowAnchor + 5).coerceAtMost(totalPages) }
                                ReplyActionChip("末页", modifier = Modifier.weight(1f), centerText = true) { jumpTo(totalPages) }
                            }
                        }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            pageRows.forEach { rowPages ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowPages.forEach { pg ->
                                        val isCur = (pg == curPage)
                                        val isFocusTarget = isCur || (curPage !in winStart..winEnd && pg == winStart)
                                        ReplyActionChip(
                                            label = "$pg",
                                            active = isCur,
                                            centerText = true,
                                            modifier = Modifier.weight(1f).then(if (isFocusTarget) Modifier.focusRequester(pagePickerActiveFocus) else Modifier),
                                            onClick = { jumpTo(pg) }
                                        )
                                    }
                                    repeat(5 - rowPages.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Onda-style scrollable long-comment reader modal
        readingComment?.let { rc ->
            val readerScroll = rememberScrollState()
            val readerFocus = remember { FocusRequester() }
            val readerScope = rememberCoroutineScope()
            LaunchedEffect(rc.cid) { delay(40); runCatching { readerFocus.requestFocus() } }
            val fullText = remember(rc.text) { DanmakuCleaner.replaceDouyinEmoticons(rc.text).ifBlank { rc.text }.trim() }
            Box(
                Modifier.fillMaxSize().background(Color(0xD80A0C12))
                    .focusRequester(readerFocus)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_DOWN -> { readerScope.launch { readerScroll.animateScrollBy(220f) }; true }
                            KeyEvent.KEYCODE_DPAD_UP -> { readerScope.launch { readerScroll.animateScrollBy(-220f) }; true }
                            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                readingComment = null
                                pendingFocusCid = readingReturnCid
                                true
                            }
                            else -> true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.fillMaxWidth(0.76f).heightIn(max = 460.dp)
                        .background(Color(0xF0181C26), RoundedCornerShape(18.dp))
                        .border(1.2.dp, Color(0x44FFFFFF), RoundedCornerShape(18.dp))
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(rc.userNickname.ifBlank { "用户" }, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (rc.replyToUserName.isNotBlank()) {
                                    Text("▸ ${rc.replyToUserName}", color = Color(0xBBFFFFFF), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            val rcMeta = buildString {
                                val rt = formatRelativeTime(rc.createTimeSec)
                                if (rt.isNotBlank()) append(rt)
                                if (rc.ipLabel.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(rc.ipLabel)
                                }
                            }
                            if (rcMeta.isNotBlank()) {
                                Text(rcMeta, color = Color(0x99FFFFFF), fontSize = 12.sp)
                            }
                        }
                        Text("上下键滚动 · 确认/返回关闭", color = Color(0x99FFFFFF), fontSize = 12.sp)
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(readerScroll)) {
                        Text(fullText, color = Color(0xF2FFFFFF), fontSize = 16.sp, lineHeight = 25.sp)
                    }
                }
            }
        }
        // Fullscreen comment image preview lightbox (self-focused, closes ONLY lightbox!)
        previewImageUrl?.let { imgUrl ->
            val ctx = LocalContext.current
            val lbFocus = remember { FocusRequester() }
            LaunchedEffect(imgUrl) { delay(30); runCatching { lbFocus.requestFocus() } }
            val req = remember(imgUrl) {
                ImageRequest.Builder(ctx).data(imgUrl).size(1280, 1280).crossfade(false).bitmapConfig(Bitmap.Config.RGB_565).build()
            }
            Box(
                Modifier.fillMaxSize().padding(top = 12.dp, bottom = 12.dp, end = 12.dp).pulsoTvOsGlass(RoundedCornerShape(24.dp))
                    .focusRequester(lbFocus).focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0) {
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MENU -> {
                                    previewImageUrl = null
                                    pendingFocusCid = previewSourceCid
                                    true
                                }
                                else -> true
                            }
                        } else true
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = req,
                    contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(0.84f).clip(RoundedCornerShape(14.dp))
                )
                Text("按确认键或返回键关闭图片", color = Color(0xCCFFFFFF), fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RootCommentRow(
    comment: CommentItem,
    thread: ReplyThreadState?,
    modifier: Modifier,
    onToggleReplies: () -> Unit,
    onOpenImage: (String) -> Unit,
    onReadFull: () -> Unit = {}
) {
    val p = LocalPulsoPalette.current
    val ctx = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val bgAnim by animateColorAsState(if (focused) p.cardFocusedBg else p.cardBg, tween(150), label = "rootBg")
    val bdAnim by animateColorAsState(if (focused) p.focusBorder else p.border, tween(150), label = "rootBd")
    val scAnim by animateFloatAsState(if (focused) 1.015f else 1f, spring(dampingRatio = 0.82f, stiffness = 520f), label = "rootSc")
    val displayText = remember(comment.text) {
        DanmakuCleaner.replaceDouyinEmoticons(comment.text).ifBlank { comment.text }.trim()
    }
    val avatarReq = remember(comment.avatarUrl) {
        if (comment.avatarUrl.isNotBlank()) ImageRequest.Builder(ctx).data(comment.avatarUrl).size(60, 60).crossfade(false).bitmapConfig(Bitmap.Config.RGB_565).build() else null
    }

    val imgTarget = comment.imageFullUrl.ifBlank { comment.imageThumbUrl }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0) {
                    when (ev.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_MENU -> {
                            if (imgTarget.isNotBlank()) {
                                onOpenImage(imgTarget); true
                            } else true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            if (comment.replyTotal > 0) {
                                onToggleReplies(); true
                            } else if (imgTarget.isNotBlank()) {
                                onOpenImage(imgTarget); true
                            } else if (comment.text.length > 68) {
                                onReadFull(); true
                            } else false
                        }
                        else -> false
                    }
                } else false
            }
            .graphicsLayer { scaleX = scAnim; scaleY = scAnim }
            .background(bgAnim, RoundedCornerShape(12.dp))
            .border(if (focused) 1.8.dp else 1.dp, bdAnim, RoundedCornerShape(12.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (avatarReq != null) {
                AsyncImage(
                    model = avatarReq,
                    contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(28.dp).clip(CircleShape).background(p.chipBg).border(1.dp, p.border, CircleShape)
                )
            } else {
                Box(Modifier.size(28.dp).clip(CircleShape).background(p.chipBg))
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                    if (comment.isTop) CommentBadge("置顶", p.chipBg, textColor = p.textPrimary)
                    if (comment.isAuthor) CommentBadge("作者", p.chipBg, textColor = p.textPrimary)
                    if (comment.isAuthorDigged) CommentBadge("作者赞过", if (p.isDark) Color(0xFF2B3544) else Color(0xFFE4E6EE), textColor = if (p.isDark) Color.White else p.textSecondary)
                }

                if (displayText.isNotBlank()) {
                    Text(text = displayText, color = p.textPrimary, fontSize = 13.5.sp, lineHeight = 19.sp)
                }

                if (comment.stickerUrl.isNotBlank()) {
                    val stickerReq = remember(comment.stickerUrl) {
                        ImageRequest.Builder(ctx).data(comment.stickerUrl).size(256, 256).crossfade(false).bitmapConfig(Bitmap.Config.RGB_565).build()
                    }
                    Spacer(Modifier.height(6.dp))
                    AsyncImage(
                        model = stickerReq,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.height(68.dp).clip(RoundedCornerShape(10.dp))
                    )
                }
                if (comment.imageThumbUrl.isNotBlank()) {
                    val thumbReq = remember(comment.imageThumbUrl) {
                        ImageRequest.Builder(ctx).data(comment.imageThumbUrl).size(360, 360).crossfade(false).bitmapConfig(Bitmap.Config.RGB_565).build()
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        AsyncImage(
                            model = thumbReq,
                            contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.padding(top = 4.dp).size(136.dp).clip(RoundedCornerShape(10.dp))
                                .background(p.chipBg)
                                .border(1.dp, p.border, RoundedCornerShape(10.dp))
                        )
                        Text(
                            if (comment.replyTotal > 0) "按菜单键查看大图" else "按确认键或菜单键查看大图",
                            color = p.textMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val timeIp = remember(comment.createTimeSec, comment.ipLabel) {
                        buildString {
                            append(formatRelativeTime(comment.createTimeSec))
                            if (comment.ipLabel.isNotBlank()) append(" · ${comment.ipLabel}")
                        }
                    }
                    Text(timeIp, color = p.textMuted, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        HeartVectorIcon(color = p.textMuted, filled = false, size = 11.dp)
                        Text(formatCommentNum(comment.diggCount), color = p.textMuted, fontSize = 12.sp)
                    }

                }
            }
        }

        if (comment.replyTotal > 0) {
            val hint = when {
                thread?.isLoading == true && thread.expanded != true -> "正在展开回复..."
                thread?.expanded == true -> "按确认键收起回复 ▲"
                else -> "按确认键展开 ${comment.replyTotal} 条回复 ▾"
            }
            Text(hint, color = if (focused) p.focusText else p.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 38.dp))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubReplyRow(
    reply: CommentItem,
    modifier: Modifier = Modifier,
    onReadFull: () -> Unit = {},
    onPreviewImage: (String) -> Unit = {}
) {
    val p = LocalPulsoPalette.current
    val ctx = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val bgAnim by animateColorAsState(if (focused) p.cardFocusedBg else p.replyBg, tween(150), label = "subBg")
    val bdAnim by animateColorAsState(if (focused) p.focusBorder else p.border, tween(150), label = "subBd")
    val scAnim by animateFloatAsState(if (focused) 1.015f else 1f, spring(dampingRatio = 0.82f, stiffness = 520f), label = "subSc")
    val repText = remember(reply.text) {
        DanmakuCleaner.replaceDouyinEmoticons(reply.text).ifBlank { reply.text }.trim()
    }
    val subAvatarReq = remember(reply.avatarUrl) {
        if (reply.avatarUrl.isNotBlank()) ImageRequest.Builder(ctx).data(reply.avatarUrl).size(44, 44).crossfade(false).bitmapConfig(Bitmap.Config.RGB_565).build() else null
    }
    val subTimeIp = remember(reply.createTimeSec, reply.ipLabel) {
        buildString {
            val rt = formatRelativeTime(reply.createTimeSec)
            if (rt.isNotBlank()) append(rt)
            if (reply.ipLabel.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(reply.ipLabel)
            }
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier.padding(top = 6.dp)
                .width(2.dp)
                .height(34.dp)
                .background(if (focused) p.focusBorder else p.border, RoundedCornerShape(1.dp))
        )
        Row(
            modifier.weight(1f)
                .onFocusChanged { focused = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown || ev.nativeKeyEvent.repeatCount != 0) return@onPreviewKeyEvent false
                    val kc = ev.nativeKeyEvent.keyCode
                    if (kc == KeyEvent.KEYCODE_MENU && reply.imageFullUrl.isNotBlank()) {
                        onPreviewImage(reply.imageFullUrl); true
                    } else if (kc == KeyEvent.KEYCODE_DPAD_CENTER || kc == KeyEvent.KEYCODE_ENTER || kc == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        when {
                            repText.length > 68 -> { onReadFull(); true }
                            reply.imageFullUrl.isNotBlank() && kc != KeyEvent.KEYCODE_DPAD_RIGHT -> { onPreviewImage(reply.imageFullUrl); true }
                            else -> false
                        }
                    } else false
                }
                .graphicsLayer { scaleX = scAnim; scaleY = scAnim }
                .background(bgAnim, RoundedCornerShape(10.dp))
                .border(if (focused) 1.8.dp else 0.8.dp, bdAnim, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (subAvatarReq != null) {
                AsyncImage(
                    model = subAvatarReq,
                    contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(22.dp).clip(CircleShape).background(p.chipBg)
                )
            } else {
                Box(Modifier.size(22.dp).clip(CircleShape).background(p.chipBg))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        reply.userNickname.ifBlank { "用户" },
                        color = p.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (reply.isAuthor) CommentBadge("作者", p.chipBg, textColor = p.textPrimary)
                    if (reply.replyToUserName.isNotBlank()) {
                        Text("▸", color = p.textMuted, fontSize = 12.sp)
                        Text(
                            reply.replyToUserName,
                            color = p.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                if (repText.isNotBlank()) {
                    Text(repText, color = p.textPrimary, fontSize = 12.5.sp, lineHeight = 17.5.sp)
                }
                if (reply.stickerUrl.isNotBlank()) {
                    val stReq = remember(reply.stickerUrl) {
                        ImageRequest.Builder(ctx).data(reply.stickerUrl).size(160, 160).crossfade(false).bitmapConfig(Bitmap.Config.RGB_565).build()
                    }
                    AsyncImage(
                        model = stReq,
                        contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.padding(top = 2.dp).size(64.dp).clip(RoundedCornerShape(8.dp)).background(p.chipBg)
                    )
                }
                if (reply.imageThumbUrl.isNotBlank()) {
                    val imgReq = remember(reply.imageThumbUrl) {
                        ImageRequest.Builder(ctx).data(reply.imageThumbUrl).size(300, 300).crossfade(false).bitmapConfig(Bitmap.Config.RGB_565).build()
                    }
                    AsyncImage(
                        model = imgReq,
                        contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(top = 2.dp).size(104.dp).clip(RoundedCornerShape(8.dp))
                            .background(p.chipBg).border(1.dp, p.border, RoundedCornerShape(8.dp))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(subTimeIp, color = p.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        HeartVectorIcon(color = p.textMuted, filled = false, size = 10.dp)
                        Text(formatCommentNum(reply.diggCount), color = p.textMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ReplyFooterRow(
    thread: ReplyThreadState,
    currentPage: Int,
    totalPages: Int,
    hasNextPage: Boolean,
    pagePickerFocus: FocusRequester,
    onOpenPagePicker: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onCollapse: () -> Unit
) {
    val p = LocalPulsoPalette.current
    val prevFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    val collapseFocus = remember { FocusRequester() }
    val hasPrev = currentPage > 1
    val showPickerChip = totalPages >= 3
    var wasLoadingMore by remember { mutableStateOf(false) }
    LaunchedEffect(thread.isLoading, hasNextPage) {
        if (thread.isLoading) {
            wasLoadingMore = true
        } else if (wasLoadingMore) {
            wasLoadingMore = false
            if (!hasNextPage) {
                delay(40)
                runCatching { collapseFocus.requestFocus() }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 34.dp, top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (thread.isLoading) {
            Text("正在翻页加载...", color = p.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        } else {
            if (hasPrev) {
                ReplyActionChip(
                    label = "‹ 上页",
                    modifier = Modifier.focusRequester(prevFocus),
                    leftTarget = null,
                    rightTarget = when {
                        showPickerChip -> pagePickerFocus
                        hasNextPage -> nextFocus
                        else -> collapseFocus
                    },
                    onClick = onPrevPage
                )
            }
            if (showPickerChip) {
                ReplyActionChip(
                    label = "$currentPage/$totalPages ▾",
                    active = true,
                    modifier = Modifier.focusRequester(pagePickerFocus),
                    leftTarget = if (hasPrev) prevFocus else null,
                    rightTarget = if (hasNextPage) nextFocus else collapseFocus,
                    onClick = onOpenPagePicker
                )
            } else if (totalPages == 2) {
                Text(
                    "第 $currentPage/2 页",
                    color = p.textMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            if (hasNextPage) {
                ReplyActionChip(
                    label = "下页 ›",
                    modifier = Modifier.focusRequester(nextFocus),
                    leftTarget = when {
                        showPickerChip -> pagePickerFocus
                        hasPrev -> prevFocus
                        else -> null
                    },
                    rightTarget = collapseFocus,
                    onClick = onNextPage
                )
            }
            ReplyActionChip(
                label = "收起 ▲",
                modifier = Modifier.focusRequester(collapseFocus),
                leftTarget = when {
                    hasNextPage -> nextFocus
                    showPickerChip -> pagePickerFocus
                    hasPrev -> prevFocus
                    else -> null
                },
                rightTarget = null,
                onClick = onCollapse
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CommentBadge(text: String, bg: Color, textColor: Color = Color.White) {
    Box(Modifier.background(bg, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text(text, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ReplyActionChip(
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    centerText: Boolean = false,
    leftTarget: FocusRequester? = null,
    rightTarget: FocusRequester? = null,
    onClick: () -> Unit
) {
    val p = LocalPulsoPalette.current
    var f by remember { mutableStateOf(false) }
    val bg = when {
        f -> p.focusFill
        active -> p.cardFocusedBg
        else -> p.chipBg
    }
    val fg = when {
        f -> p.focusText
        active -> p.textPrimary
        else -> p.textSecondary
    }
    Box(
        modifier = modifier
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) onClick()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (leftTarget != null) {
                            runCatching { leftTarget.requestFocus() }
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (rightTarget != null) {
                            runCatching { rightTarget.requestFocus() }
                            true
                        } else false
                    }
                    else -> false
                }
            }
            .background(bg, RoundedCornerShape(999.dp))
            .then(if (active && !f) Modifier.border(1.dp, p.border, RoundedCornerShape(999.dp)) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = if (centerText) Alignment.Center else Alignment.CenterStart
    ) {
        Text(label, color = fg, fontSize = 12.sp, fontWeight = if (f || active) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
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
