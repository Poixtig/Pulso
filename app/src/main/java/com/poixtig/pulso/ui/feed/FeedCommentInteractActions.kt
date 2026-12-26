package com.poixtig.pulso.ui.feed

import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch


fun FeedViewModel.scheduleSmartPrefetch(app: com.poixtig.pulso.PulsoApp, item: ShortVideoItem?) {
    // Keep heavy AuthorPost/MixAweme prefetch disabled, and only prewarm lightweight page-0 comments after playback settles.
    smartPrefetchJob?.cancel()
    if (item == null || item.awemeId.isBlank() || item.commentCount <= 0L) return
    val awemeId = item.awemeId
    if (com.poixtig.pulso.data.api.PulsoExploreCache.getCommentsPage0(awemeId) != null) return
    smartPrefetchJob = scope.launch(Dispatchers.IO) {
        delay(2600L)
        if (_screenState.value.currentItem?.awemeId != awemeId) return@launch
        if (!playerHost.uiState.value.firstFrameRendered && !item.isImagePost) return@launch
        if (com.poixtig.pulso.data.api.PulsoExploreCache.getCommentsPage0(awemeId) != null) return@launch
        if (!app.webBridge.isReady() && com.poixtig.pulso.data.api.DouyinInteractApi.isNativeCommentBypassed()) return@launch
        val page = runCatching {
            com.poixtig.pulso.data.api.DouyinInteractApi.fetchRichComments(
                app.httpClient, app.webBridge, app.sessionManager, awemeId, 0, 15, allowColdWebView = false
            )
        }.getOrNull() ?: return@launch
        if (page.statusCode == 0 && page.comments.isNotEmpty()) {
            com.poixtig.pulso.data.api.PulsoExploreCache.putCommentsPage0(awemeId, page)
        }
    }
}




fun FeedViewModel.openCommentDrawer(app: com.poixtig.pulso.PulsoApp) {
    val cur = _screenState.value.currentItem ?: return
    // Preserve user pause state: OK->Comment stays paused; Menu->Comment stays playing!
    val cached = com.poixtig.pulso.data.api.PulsoExploreCache.getCommentsPage0(cur.awemeId)
    commentJob?.cancel()
    commentTargetAwemeId = cur.awemeId
    commentNextCursor = cached?.nextCursor ?: 0
    _screenState.update { it.copy(
        hudVisible = false, drawerOpen = false,
        commentDrawerOpen = true,
        commentTotalCount = maxOf(cur.commentCount, cached?.total ?: 0L),
        commentItems = cached?.comments ?: emptyList(),
        isLoadingComments = cached == null,
        isLoadingMoreComments = false,
        commentHasMore = cached?.hasMore ?: false,
        commentError = null,
        commentReplyThreads = emptyMap()
    ) }
    if (cached != null) return
    commentJob = scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchRichComments(app.httpClient, app.webBridge, app.sessionManager, cur.awemeId, 0, 20)
        if (page.statusCode == 0 && page.comments.isNotEmpty()) {
            com.poixtig.pulso.data.api.PulsoExploreCache.putCommentsPage0(cur.awemeId, page)
        }
        if (commentTargetAwemeId != cur.awemeId || !_screenState.value.commentDrawerOpen) return@launch
        commentNextCursor = page.nextCursor
        _screenState.update { it.copy(
            commentTotalCount = maxOf(it.commentTotalCount, page.total),
            commentItems = page.comments,
            isLoadingComments = false,
            commentHasMore = page.hasMore && page.comments.isNotEmpty(),
            commentError = if (page.statusCode != 0 && page.comments.isEmpty()) "评论加载失败，请重试" else null
        ) }
    }
}

fun FeedViewModel.loadMoreComments(app: com.poixtig.pulso.PulsoApp) {
    val st = _screenState.value
    if (!st.commentDrawerOpen || st.isLoadingComments || st.isLoadingMoreComments || !st.commentHasMore) return
    val awemeId = commentTargetAwemeId
    if (awemeId.isBlank()) return
    _screenState.update { it.copy(isLoadingMoreComments = true) }
    scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchRichComments(app.httpClient, app.webBridge, app.sessionManager, awemeId, commentNextCursor, 20)
        if (commentTargetAwemeId != awemeId || !_screenState.value.commentDrawerOpen) return@launch
        commentNextCursor = page.nextCursor
        _screenState.update { cur ->
            val seen = cur.commentItems.map { it.cid }.toHashSet()
            val merged = cur.commentItems + page.comments.filter { it.cid !in seen }
            cur.copy(
                commentItems = merged,
                isLoadingMoreComments = false,
                commentHasMore = page.hasMore && page.comments.isNotEmpty()
            )
        }
    }
}


fun FeedViewModel.toggleCommentReplies(app: com.poixtig.pulso.PulsoApp, comment: com.poixtig.pulso.data.api.CommentItem) {
    val now = System.currentTimeMillis()
    if (comment.cid == lastReplyToggleCid && now - lastReplyToggleMs < 350L) return
    val st = _screenState.value
    val curThread = st.commentReplyThreads[comment.cid]
    if (curThread?.isLoading == true) return
    lastReplyToggleMs = now
    lastReplyToggleCid = comment.cid
    if (curThread != null && curThread.expanded) {
        _screenState.update { cur -> cur.copy(commentReplyThreads = cur.commentReplyThreads + (comment.cid to curThread.copy(expanded = false))) }
        return
    }
    if (curThread != null && curThread.replies.isNotEmpty()) {
        _screenState.update { cur -> cur.copy(commentReplyThreads = cur.commentReplyThreads + (comment.cid to curThread.copy(expanded = true))) }
        return
    }
    val awemeId = commentTargetAwemeId
    if (awemeId.isBlank()) return
    val loading = com.poixtig.pulso.ui.drawer.ReplyThreadState(expanded = true, isLoading = true)
    _screenState.update { cur -> cur.copy(commentReplyThreads = cur.commentReplyThreads + (comment.cid to loading)) }
    scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchCommentReplies(app.httpClient, app.webBridge, app.sessionManager, awemeId, comment.cid, 0, 10)
        if (commentTargetAwemeId != awemeId) return@launch
        val updated = com.poixtig.pulso.ui.drawer.ReplyThreadState(
            replies = page.comments,
            pageOffsets = if (page.comments.isNotEmpty()) listOf(0) else emptyList(),
            pageCache = if (page.comments.isNotEmpty()) mapOf(1 to page.comments) else emptyMap(),
            expanded = true,
            isLoading = false,
            nextCursor = page.nextCursor,
            hasMore = page.hasMore && page.comments.isNotEmpty()
        )
        _screenState.update { cur -> cur.copy(commentReplyThreads = cur.commentReplyThreads + (comment.cid to updated)) }
    }
}

fun FeedViewModel.loadMoreCommentReplies(app: com.poixtig.pulso.PulsoApp, comment: com.poixtig.pulso.data.api.CommentItem) {
    val st = _screenState.value
    val curThread = st.commentReplyThreads[comment.cid] ?: return
    if (curThread.isLoading || !curThread.hasMore) return
    val awemeId = commentTargetAwemeId
    _screenState.update { cur -> cur.copy(commentReplyThreads = cur.commentReplyThreads + (comment.cid to curThread.copy(isLoading = true))) }
    scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchCommentReplies(app.httpClient, app.webBridge, app.sessionManager, awemeId, comment.cid, curThread.nextCursor, 10)
        if (commentTargetAwemeId != awemeId) return@launch
        _screenState.update { cur ->
            val latest = cur.commentReplyThreads[comment.cid] ?: curThread
            val seen = latest.replies.map { it.cid }.toHashSet()
            val added = page.comments.filter { it.cid !in seen }
            val merged = latest.replies + added
            val newOffsets = if (added.isNotEmpty()) {
                (latest.pageOffsets.ifEmpty { listOf(0) }) + latest.replies.size
            } else {
                latest.pageOffsets
            }
            val nextPageNum = (latest.pageCache.keys.maxOrNull() ?: 1) + 1
            val newCache = if (added.isNotEmpty()) latest.pageCache + (nextPageNum to added) else latest.pageCache
            val updated = latest.copy(
                replies = merged,
                pageOffsets = newOffsets,
                pageCache = newCache,
                isLoading = false,
                nextCursor = page.nextCursor,
                hasMore = page.hasMore && added.isNotEmpty()
            )
            cur.copy(commentReplyThreads = cur.commentReplyThreads + (comment.cid to updated))
        }
    }
}

fun FeedViewModel.loadCommentReplyPage(
    app: com.poixtig.pulso.PulsoApp,
    comment: com.poixtig.pulso.data.api.CommentItem,
    targetPage: Int
) {
    val safePage = targetPage.coerceAtLeast(1)
    val st = _screenState.value
    val curThread = st.commentReplyThreads[comment.cid] ?: return
    if (curThread.isLoading) return
    if (curThread.pageCache.containsKey(safePage)) return
    val awemeId = commentTargetAwemeId
    if (awemeId.isBlank()) return
    val maxLoaded = curThread.pageCache.keys.maxOrNull() ?: 1
    val reqCursor = if (safePage == maxLoaded + 1 && curThread.nextCursor > 0) {
        curThread.nextCursor
    } else {
        (safePage - 1) * 10
    }
    _screenState.update { cur -> cur.copy(commentReplyThreads = cur.commentReplyThreads + (comment.cid to curThread.copy(isLoading = true))) }
    scope.launch(Dispatchers.IO) {
        val page = com.poixtig.pulso.data.api.DouyinExploreApi.fetchCommentReplies(
            app.httpClient, app.webBridge, app.sessionManager, awemeId, comment.cid, reqCursor, 10
        )
        if (commentTargetAwemeId != awemeId) return@launch
        val freshList = page.comments
        _screenState.update { cur ->
            val latest = cur.commentReplyThreads[comment.cid] ?: curThread
            val newCache = if (freshList.isNotEmpty()) latest.pageCache + (safePage to freshList) else latest.pageCache
            val newNextCursor = if (safePage >= maxLoaded && page.nextCursor > 0) page.nextCursor else latest.nextCursor
            val newHasMore = if (safePage >= maxLoaded) (page.hasMore && freshList.isNotEmpty()) else latest.hasMore
            val updated = latest.copy(
                pageCache = newCache,
                isLoading = false,
                nextCursor = newNextCursor,
                hasMore = newHasMore
            )
            cur.copy(commentReplyThreads = cur.commentReplyThreads + (comment.cid to updated))
        }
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
    _screenState.update { it.copy(commentDrawerOpen = false) }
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
                val mergedItem = cur.copy(
                    videoUrl = fresh.videoUrl,
                    backupUrls = fresh.backupUrls,
                    h264FallbackUrl = fresh.h264FallbackUrl.ifBlank { cur.h264FallbackUrl },
                    authorAvatarUrl = fresh.authorAvatarUrl.ifBlank { cur.authorAvatarUrl },
                    commentCount = maxOf(cur.commentCount, fresh.commentCount),
                    shareCount = maxOf(cur.shareCount, fresh.shareCount)
                )
                var applied = false
                _screenState.update { curSt ->
                    val idx = curSt.currentIndex
                    if (idx in curSt.items.indices && curSt.items[idx].awemeId == cur.awemeId) {
                        val newList = curSt.items.toMutableList().also { it[idx] = mergedItem }
                        applied = true
                        curSt.copy(items = newList, feedError = null)
                    } else curSt
                }
                if (applied) {
                    playerHost.playItem(mergedItem, startPositionMs = resumePos)
                }
            }
        } finally {
            if (recover403InFlightId == cur.awemeId) recover403InFlightId = null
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
