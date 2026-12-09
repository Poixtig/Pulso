package com.poixtig.pulso.ui.feed

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.brand.PulsoMiniLoader
import com.poixtig.pulso.brand.PulsoNetworkBufferLoader
import com.poixtig.pulso.brand.PulsoTimelineLoader
import com.poixtig.pulso.data.api.CookieHealth
import com.poixtig.pulso.data.api.FeedApiError
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.api.FeedFetchDiagnostic
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.dedup.ThreeLayerDedupEngine
import com.poixtig.pulso.data.pairing.LanCookieServer
import com.poixtig.pulso.data.prefs.PulsoPreferences
import com.poixtig.pulso.data.prefs.PulsoSettings
import com.poixtig.pulso.diag.PulsoDiagnostics
import com.poixtig.pulso.player.PlayerUiState
import com.poixtig.pulso.player.SinglePlayerHost
import com.poixtig.pulso.ui.drawer.DouyinQrLoginDialog
import com.poixtig.pulso.ui.drawer.UpdateDialog
import com.poixtig.pulso.update.PulsoUpdater
import com.poixtig.pulso.update.UpdateReleaseInfo
import com.poixtig.pulso.ui.drawer.PulsoSettingsDrawer
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.poixtig.pulso.ui.icons.CommentVectorIcon
import com.poixtig.pulso.ui.icons.StarVectorIcon
import com.poixtig.pulso.ui.icons.HeartVectorIcon
import com.poixtig.pulso.ui.icons.MenuVectorIcon
import com.poixtig.pulso.ui.icons.SearchVectorIcon
import com.poixtig.pulso.ui.icons.ShareVectorIcon
import com.poixtig.pulso.ui.icons.PauseVectorIcon
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.ui.icons.PlayVectorIcon
import com.poixtig.pulso.ui.icons.SeekDirectionVectorIcon
import com.poixtig.pulso.ui.theme.PulsoColors
import com.poixtig.pulso.ui.theme.pulsoLiquidGlassBackdrop
import com.poixtig.pulso.ui.theme.pulsoTvOsGlass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.math.abs


fun FeedViewModel.scheduleSmartPrefetch(app: com.poixtig.pulso.PulsoApp, item: ShortVideoItem?) {
    // Keep heavy AuthorPost/MixAweme prefetch disabled, and only prewarm lightweight page-0 comments after playback settles.
    smartPrefetchJob?.cancel()
    if (item == null || item.awemeId.isBlank() || item.commentCount <= 0L) return
    val awemeId = item.awemeId
    if (com.poixtig.pulso.data.api.PulsoExploreCache.getCommentsPage0(awemeId) != null) return
    smartPrefetchJob = scope.launch(Dispatchers.IO) {
        delay(1200L)
        if (_screenState.value.currentItem?.awemeId != awemeId) return@launch
        if (com.poixtig.pulso.data.api.PulsoExploreCache.getCommentsPage0(awemeId) != null) return@launch
        val page = runCatching {
            com.poixtig.pulso.data.api.DouyinExploreApi.fetchRichComments(
                app.httpClient, app.webBridge, app.sessionManager, awemeId, 0, 15
            )
        }.getOrNull() ?: return@launch
        if (page.statusCode == 0 && page.comments.isNotEmpty()) {
            com.poixtig.pulso.data.api.PulsoExploreCache.putCommentsPage0(awemeId, page)
        }
    }
}

internal var authorAutoLoadJob: Job? = null



fun FeedViewModel.openCommentDrawer(app: com.poixtig.pulso.PulsoApp) {
    val cur = _screenState.value.currentItem ?: return
    // Preserve user pause state: OK->Comment stays paused; Menu->Comment stays playing!
    val cached = com.poixtig.pulso.data.api.PulsoExploreCache.getCommentsPage0(cur.awemeId)
    commentJob?.cancel()
    commentTargetAwemeId = cur.awemeId
    commentNextCursor = cached?.nextCursor ?: 0
    _screenState.value = _screenState.value.copy(
        hudVisible = false, drawerOpen = false,
        commentDrawerOpen = true,
        commentTotalCount = maxOf(cur.commentCount, cached?.total ?: 0L),
        commentItems = cached?.comments ?: emptyList(),
        isLoadingComments = cached == null,
        isLoadingMoreComments = false,
        commentHasMore = cached?.hasMore ?: false,
        commentError = null,
        commentReplyThreads = emptyMap()
    )
    if (cached != null) return
    commentJob = scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchRichComments(app.httpClient, app.webBridge, app.sessionManager, cur.awemeId, 0, 20)
        if (page.statusCode == 0 && page.comments.isNotEmpty()) {
            com.poixtig.pulso.data.api.PulsoExploreCache.putCommentsPage0(cur.awemeId, page)
        }
        if (commentTargetAwemeId != cur.awemeId || !_screenState.value.commentDrawerOpen) return@launch
        commentNextCursor = page.nextCursor
        _screenState.value = _screenState.value.copy(
            commentTotalCount = maxOf(_screenState.value.commentTotalCount, page.total),
            commentItems = page.comments,
            isLoadingComments = false,
            commentHasMore = page.hasMore && page.comments.isNotEmpty(),
            commentError = if (page.statusCode != 0 && page.comments.isEmpty()) "评论加载失败，请重试" else null
        )
    }
}

fun FeedViewModel.loadMoreComments(app: com.poixtig.pulso.PulsoApp) {
    val st = _screenState.value
    if (!st.commentDrawerOpen || st.isLoadingComments || st.isLoadingMoreComments || !st.commentHasMore) return
    val awemeId = commentTargetAwemeId
    if (awemeId.isBlank()) return
    _screenState.value = st.copy(isLoadingMoreComments = true)
    scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchRichComments(app.httpClient, app.webBridge, app.sessionManager, awemeId, commentNextCursor, 20)
        if (commentTargetAwemeId != awemeId || !_screenState.value.commentDrawerOpen) return@launch
        commentNextCursor = page.nextCursor
        val seen = _screenState.value.commentItems.map { it.cid }.toHashSet()
        val merged = _screenState.value.commentItems + page.comments.filter { it.cid !in seen }
        _screenState.value = _screenState.value.copy(
            commentItems = merged,
            isLoadingMoreComments = false,
            commentHasMore = page.hasMore && page.comments.isNotEmpty()
        )
    }
}

private var lastReplyToggleMs = 0L
private var lastReplyToggleCid = ""

fun FeedViewModel.toggleCommentReplies(app: com.poixtig.pulso.PulsoApp, comment: com.poixtig.pulso.data.api.CommentItem) {
    val now = System.currentTimeMillis()
    if (comment.cid == lastReplyToggleCid && now - lastReplyToggleMs < 350L) return
    val st = _screenState.value
    val curThread = st.commentReplyThreads[comment.cid]
    if (curThread?.isLoading == true) return
    lastReplyToggleMs = now
    lastReplyToggleCid = comment.cid
    if (curThread != null && curThread.expanded) {
        _screenState.value = st.copy(commentReplyThreads = st.commentReplyThreads + (comment.cid to curThread.copy(expanded = false)))
        return
    }
    if (curThread != null && curThread.replies.isNotEmpty()) {
        _screenState.value = st.copy(commentReplyThreads = st.commentReplyThreads + (comment.cid to curThread.copy(expanded = true)))
        return
    }
    val awemeId = commentTargetAwemeId
    if (awemeId.isBlank()) return
    val loading = com.poixtig.pulso.ui.drawer.ReplyThreadState(expanded = true, isLoading = true)
    _screenState.value = st.copy(commentReplyThreads = st.commentReplyThreads + (comment.cid to loading))
    scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchCommentReplies(app.httpClient, app.webBridge, app.sessionManager, awemeId, comment.cid, 0, 10)
        if (commentTargetAwemeId != awemeId) return@launch
        val updated = com.poixtig.pulso.ui.drawer.ReplyThreadState(
            replies = page.comments,
            expanded = true,
            isLoading = false,
            nextCursor = page.nextCursor,
            hasMore = page.hasMore && page.comments.isNotEmpty()
        )
        _screenState.value = _screenState.value.copy(commentReplyThreads = _screenState.value.commentReplyThreads + (comment.cid to updated))
    }
}

fun FeedViewModel.loadMoreCommentReplies(app: com.poixtig.pulso.PulsoApp, comment: com.poixtig.pulso.data.api.CommentItem) {
    val st = _screenState.value
    val curThread = st.commentReplyThreads[comment.cid] ?: return
    if (curThread.isLoading || !curThread.hasMore) return
    val awemeId = commentTargetAwemeId
    _screenState.value = st.copy(commentReplyThreads = st.commentReplyThreads + (comment.cid to curThread.copy(isLoading = true)))
    scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchCommentReplies(app.httpClient, app.webBridge, app.sessionManager, awemeId, comment.cid, curThread.nextCursor, 10)
        if (commentTargetAwemeId != awemeId) return@launch
        val seen = curThread.replies.map { it.cid }.toHashSet()
        val merged = curThread.replies + page.comments.filter { it.cid !in seen }
        val updated = curThread.copy(replies = merged, isLoading = false, nextCursor = page.nextCursor, hasMore = page.hasMore && page.comments.isNotEmpty())
        _screenState.value = _screenState.value.copy(commentReplyThreads = _screenState.value.commentReplyThreads + (comment.cid to updated))
    }
}

fun FeedViewModel.syncCommentDrawerForCurrent(app: com.poixtig.pulso.PulsoApp) {
    val st = _screenState.value
    val cur = st.currentItem ?: return
    if (!st.commentDrawerOpen || commentTargetAwemeId == cur.awemeId) return
    openCommentDrawer(app)
}
fun FeedViewModel.closeCommentDrawer() {
    commentJob?.cancel()
    _screenState.value = _screenState.value.copy(commentDrawerOpen = false)
}


fun FeedViewModel.recoverExpiredCurrentVideo(app: com.poixtig.pulso.PulsoApp) {
    val st = _screenState.value
    val cur = st.currentItem ?: return
    if (recover403InFlightId == cur.awemeId) return
    val used = recover403Attempts[cur.awemeId] ?: 0
    if (used >= 2) return
    if (recover403Attempts.size > 100) recover403Attempts.clear()
    recover403Attempts[cur.awemeId] = used + 1
    recover403InFlightId = cur.awemeId
    val resumePos = playerHost.positionMs.value.coerceAtLeast(0L)
    scope.launch(Dispatchers.IO) {
        try {
            val s = preferences.settings.value
            val fresh = com.poixtig.pulso.data.api.DouyinExploreApi.fetchSingleVideoDetail(
                app.httpClient, app.webBridge, app.sessionManager, cur.awemeId, s.qualityPref, s.codecPref
            )
            if (fresh != null && _screenState.value.currentItem?.awemeId == cur.awemeId) {
                val idx = _screenState.value.currentIndex
                val mergedItem = cur.copy(
                    videoUrl = fresh.videoUrl,
                    backupUrls = fresh.backupUrls,
                    h264FallbackUrl = fresh.h264FallbackUrl.ifBlank { cur.h264FallbackUrl },
                    authorAvatarUrl = fresh.authorAvatarUrl.ifBlank { cur.authorAvatarUrl },
                    commentCount = maxOf(cur.commentCount, fresh.commentCount),
                    shareCount = maxOf(cur.shareCount, fresh.shareCount)
                )
                val newList = _screenState.value.items.toMutableList()
                if (idx in newList.indices) {
                    newList[idx] = mergedItem
                    _screenState.value = _screenState.value.copy(items = newList, feedError = null)
                    playerHost.playItem(mergedItem, startPositionMs = resumePos)
                }
            }
        } finally {
            if (recover403InFlightId == cur.awemeId) recover403InFlightId = null
        }
    }
}


fun FeedViewModel.toggleLikeCurrentVideo(app: com.poixtig.pulso.PulsoApp) {
    val st = _screenState.value
    val cur = st.currentItem ?: return
    val targetLike = !cur.isLiked
    val newCount = (cur.likeCount + if (targetLike) 1L else -1L).coerceAtLeast(0L)
    val updatedItems = st.items.map {
        if (it.awemeId == cur.awemeId) it.copy(isLiked = targetLike, likeCount = newCount) else it
    }
    _screenState.value = st.copy(items = updatedItems)
    showToast(if (targetLike) "已点赞 ♥" else "已取消点赞")

    scope.launch {
        val res = com.poixtig.pulso.data.api.DouyinExploreApi.commitDigg(
            app.httpClient, app.webBridge, app.sessionManager, cur.awemeId, targetLike
        )
        if (!res.success) {
            // Rollback optimistic update
            val nowSt = _screenState.value
            val rolledBack = nowSt.items.map {
                if (it.awemeId == cur.awemeId) it.copy(isLiked = cur.isLiked, likeCount = cur.likeCount) else it
            }
            _screenState.value = nowSt.copy(items = rolledBack)
            showToast(res.message.ifBlank { "点赞失败，已恢复原状态" })
        }
    }
}


fun FeedViewModel.scheduleCloudHistorySync(item: ShortVideoItem, feedApi: com.poixtig.pulso.data.api.DouyinFeedApi) {
    historySyncJob?.cancel()
    if (!preferences.settings.value.syncCloudHistory) return
    if (_screenState.value.dlnaCastActive) return
    if (historySyncConsecutiveErrors >= 5) return
    if (syncedHistoryIds.contains(item.awemeId)) return
    val preId = lastSyncedAwemeId
    val preSeen = lastSyncedSeen95
    historySyncJob = scope.launch(Dispatchers.IO) {
        delay(5_000L)
        val curId = _screenState.value.currentItem?.awemeId
        if (curId != item.awemeId || !playerHost.uiState.value.isPlaying || _screenState.value.dlnaCastActive) return@launch
        if (!syncedHistoryIds.add(item.awemeId)) return@launch
        val res = feedApi.reportWatchHistory(item.awemeId, item.authorUid, preId, preSeen)
        if (res.isSuccess) {
            historySyncConsecutiveErrors = 0
            lastSyncedAwemeId = item.awemeId
            val d = playerHost.uiState.value.durationMs.coerceAtLeast(1L)
            lastSyncedSeen95 = (playerHost.positionMs.value * 100L / d) >= 95L
        } else {
            historySyncConsecutiveErrors++
            if (historySyncConsecutiveErrors >= 5) {
                PulsoDiagnostics.log("HistorySync", "Paused for session after 3 consecutive errors")
            }
        }
    }
}
