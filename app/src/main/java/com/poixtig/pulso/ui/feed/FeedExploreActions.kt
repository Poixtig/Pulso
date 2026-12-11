package com.poixtig.pulso.ui.feed

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


fun FeedViewModel.dismissExploreDrawer() {
    authorAutoLoadJob?.cancel()
    authorAutoLoadJob = null
    exploreTargetId = ""
    _screenState.value = _screenState.value.copy(
        exploreTitle = null, exploreAuthorProfile = null, exploreIsMix = false, exploreIsRecent = false, exploreIsRecent = false,
        exploreItems = emptyList(), isLoadingExplore = false, isLoadingMoreExplore = false,
        isAutoLoadingExplore = false, exploreAutoLoadCapped = false, exploreHasMore = false, exploreError = null
    )
}
private var needSyncMainPlayerAfterSearch = false

private var needSyncMainPlayerAfterJingxuan = false

fun FeedViewModel.exitSubFeedIfActive(): Boolean {
    val wasSearch = (_screenState.value.playContext == PlayContext.SEARCH)
    val wasJingxuan = (_screenState.value.playContext == PlayContext.JINGXUAN)
    val saved = savedMainItems.takeIf { it.isNotEmpty() } ?: run {
        if (_screenState.value.activeSubFeedTitle == null && _screenState.value.playContext == PlayContext.FEED) return false
        savedMainItems = emptyList()
        _screenState.value = _screenState.value.copy(
            activeSubFeedTitle = null, playContext = PlayContext.FEED,
            searchScreenOpen = wasSearch, jingxuanOpen = wasJingxuan, feedError = null
        )
        if (!wasSearch && !wasJingxuan) {
            loadMore(resetQueue = true)
            showToast("已返回推荐流")
        }
        return true
    }
    val idx = savedMainIndex.coerceIn(0, (saved.size - 1).coerceAtLeast(0))
    savedMainItems = emptyList()
    if (wasSearch) {
        needSyncMainPlayerAfterSearch = true
        if (playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
        _screenState.value = _screenState.value.copy(
            items = saved, currentIndex = idx, activeSubFeedTitle = null,
            playContext = PlayContext.FEED, feedError = null, searchScreenOpen = true
        )
        return true
    }
    if (wasJingxuan) {
        needSyncMainPlayerAfterJingxuan = true
        if (playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
        _screenState.value = _screenState.value.copy(
            items = saved, currentIndex = idx, activeSubFeedTitle = null,
            playContext = PlayContext.FEED, feedError = null, jingxuanOpen = true
        )
        return true
    }
    _screenState.value = _screenState.value.copy(items = saved, currentIndex = idx, activeSubFeedTitle = null, playContext = PlayContext.FEED, feedError = null)
    saved.getOrNull(idx)?.let { playAt(idx, it) }
    showToast("已返回推荐流")
    return true
}
fun FeedViewModel.openRecentWatched(app: com.poixtig.pulso.PulsoApp) {
    authorAutoLoadJob?.cancel()
    smartPrefetchJob?.cancel()
    exploreTargetId = "__recent__"
    exploreNextCursor = 0L
    _screenState.value = _screenState.value.copy(
        drawerOpen = false, isUserPaused = false, hudVisible = false, commentDrawerOpen = false,
        exploreTitle = "最近观看", exploreAuthorProfile = null, exploreIsMix = false, exploreIsRecent = false, exploreIsRecent = true,
        exploreItems = emptyList(), isLoadingExplore = true, isLoadingMoreExplore = false,
        isAutoLoadingExplore = false, exploreAutoLoadCapped = false, exploreHasMore = false, exploreError = null
    )
    scope.launch(Dispatchers.IO) {
        val rows = runCatching { recentWatchedDao.getRecent(100) }.getOrDefault(emptyList())
        rows.forEach { r ->
            recentWatchedAtMap[r.awemeId] = r.watchedAt
            if (r.playMs > 1_500L && !videoPosMemory.containsKey(r.awemeId)) {
                videoPosMemory[r.awemeId] = r.playMs
            }
        }
        val items = rows.map { it.toDomain() }
        if (exploreTargetId == "__recent__" && _screenState.value.exploreTitle != null) {
            _screenState.value = _screenState.value.copy(
                exploreItems = items, isLoadingExplore = false, exploreHasMore = false, exploreError = null
            )
            PulsoDiagnostics.log("Explore", "RecentOpen count=${items.size}")
        }
    }
}

fun FeedViewModel.clearRecentWatched() {
    scope.launch(Dispatchers.IO) {
        runCatching { recentWatchedDao.clearAll() }
        recentWatchedAtMap.clear()
        if (_screenState.value.exploreIsRecent) {
            _screenState.value = _screenState.value.copy(exploreItems = emptyList())
        }
        showToast("已清空最近观看记录")
    }
}

fun FeedViewModel.playFromExplore(app: com.poixtig.pulso.PulsoApp, orderedList: List<ShortVideoItem>, idx: Int) {
    authorAutoLoadJob?.cancel()
    authorAutoLoadJob = null
    val s = _screenState.value
    val profAvatar = s.exploreAuthorProfile?.avatarUrl.orEmpty()
    val profLiveId = s.exploreAuthorProfile?.liveRoomId.orEmpty()
    val list = if (profAvatar.isNotBlank() || profLiveId.isNotBlank()) {
        orderedList.map { it.copy(
            authorAvatarUrl = it.authorAvatarUrl.ifBlank { profAvatar },
            liveRoomId = it.liveRoomId.ifBlank { profLiveId }
        ) }
    } else orderedList
    val target = list.getOrNull(idx) ?: return
    if (savedMainItems.isEmpty() && s.items.isNotEmpty()) {
        savedMainItems = s.items
        savedMainIndex = s.currentIndex
    }
    val label = s.exploreTitle
    val ctx = when {
        s.exploreIsRecent -> PlayContext.RECENT
        s.exploreIsMix -> PlayContext.MIX
        else -> PlayContext.AUTHOR
    }
    PulsoDiagnostics.log("Player", "Enter subfeed play_context=${ctx.key} size=${list.size} idx=$idx")
    _screenState.value = s.copy(
        items = list, currentIndex = idx, drawerOpen = false,
        exploreTitle = null, exploreAuthorProfile = null, exploreIsMix = false, exploreIsRecent = false, exploreIsRecent = false,
        exploreItems = emptyList(), exploreHasMore = false, isLoadingMoreExplore = false,
        isAutoLoadingExplore = false, exploreAutoLoadCapped = false,
        activeSubFeedTitle = label, playContext = ctx, feedError = null
    )
    val watchedAt = recentWatchedAtMap[target.awemeId] ?: 0L
    val needFreshUrl = (ctx == PlayContext.RECENT) && (
        target.videoUrl.isBlank() || (watchedAt > 0L && (System.currentTimeMillis() - watchedAt) > 30L * 60_000L)
    )
    if (needFreshUrl) {
        showToast("正在刷新播放地址...")
        scope.launch(Dispatchers.IO) {
            val pref = preferences.settings.value
            val fresh = runCatching {
                com.poixtig.pulso.data.api.DouyinExploreApi.fetchSingleVideoDetail(
                    app.httpClient, app.webBridge, app.sessionManager, target.awemeId, pref.qualityPref, pref.codecPref
                )
            }.getOrNull()
            val curSt = _screenState.value
            if (curSt.playContext != PlayContext.RECENT || curSt.items.getOrNull(curSt.currentIndex)?.awemeId != target.awemeId) return@launch
            if (fresh != null && fresh.videoUrl.isNotBlank()) {
                val now = System.currentTimeMillis()
                val updatedList = curSt.items.toMutableList().also { if (curSt.currentIndex in it.indices) it[curSt.currentIndex] = fresh }
                _screenState.value = curSt.copy(items = updatedList)
                recentWatchedAtMap[fresh.awemeId] = now
                runCatching {
                    recentWatchedDao.upsert(com.poixtig.pulso.data.db.RecentWatchedEntity.fromDomain(fresh, now, videoPosMemory[fresh.awemeId] ?: 0L))
                }
                launch(Dispatchers.Main.immediate) { playAt(curSt.currentIndex, fresh) }
            } else {
                launch(Dispatchers.Main.immediate) { playAt(curSt.currentIndex, target) }
            }
        }
    } else {
        playAt(idx, target)
    }
}

internal fun FeedViewModel.startAuthorAutoFullLoad(app: com.poixtig.pulso.PulsoApp, targetId: String) {
    authorAutoLoadJob?.cancel()
    val curState = _screenState.value
    if (!curState.exploreHasMore || curState.exploreIsMix || exploreTargetId != targetId) return
    _screenState.value = curState.copy(isAutoLoadingExplore = true)
    authorAutoLoadJob = scope.launch(Dispatchers.IO) {
        val s = preferences.settings.value
        var pages = 0
        val maxItems = 36
        while (pages < 1 && exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
            val stNow = _screenState.value
            if (!stNow.exploreHasMore || stNow.exploreItems.size >= maxItems) break
            delay(320L)
            if (exploreTargetId != targetId || _screenState.value.exploreTitle == null) break
            val page = runCatching {
                com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorVideos(
                    app.httpClient, app.webBridge, app.sessionManager, targetId, exploreNextCursor, s.qualityPref, s.codecPref
                )
            }.getOrNull() ?: break
            if (exploreTargetId != targetId || _screenState.value.exploreTitle == null) break
            if (page.items.isEmpty()) {
                com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, _screenState.value.exploreItems, exploreNextCursor, false)
                _screenState.value = _screenState.value.copy(exploreHasMore = false)
                break
            }
            exploreNextCursor = page.nextCursor
            val existingIds = _screenState.value.exploreItems.map { it.awemeId }.toHashSet()
            val fresh = page.items.filter { it.awemeId !in existingIds }
            if (fresh.isEmpty()) {
                com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, _screenState.value.exploreItems, exploreNextCursor, false)
                _screenState.value = _screenState.value.copy(exploreHasMore = false)
                break
            }
            val merged = _screenState.value.exploreItems + fresh
            val capped = page.hasMore && merged.size >= maxItems
            com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, merged, exploreNextCursor, page.hasMore)
            _screenState.value = _screenState.value.copy(
                exploreItems = merged,
                exploreHasMore = page.hasMore,
                exploreAutoLoadCapped = capped
            )
            pages++
        }
        if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
            val stEnd = _screenState.value
            val total = stEnd.exploreAuthorProfile?.awemeCount ?: stEnd.exploreItems.size
            _screenState.value = stEnd.copy(isAutoLoadingExplore = false)
            PulsoDiagnostics.log("Explore", "author_auto_load(${stEnd.exploreItems.size}/$total, capped=${stEnd.exploreAutoLoadCapped}, pages=$pages)")
        }
    }
}

fun FeedViewModel.openCurrentAuthorVideos(app: com.poixtig.pulso.PulsoApp) {
    val cur = _screenState.value.items.getOrNull(_screenState.value.currentIndex) ?: return
    if (cur.authorId.isBlank()) { showToast("当前视频缺少作者 ID"); return }
    authorAutoLoadJob?.cancel()
    smartPrefetchJob?.cancel()
    exploreTargetId = cur.authorId
    exploreNextCursor = 0L
    val cachedProf = com.poixtig.pulso.data.api.PulsoExploreCache.getProfile(cur.authorId)
    val cachedList = com.poixtig.pulso.data.api.PulsoExploreCache.getAuthorList(cur.authorId)
    PulsoDiagnostics.log("Explore", "AuthorOpen author_cache_hit=${cachedList != null} full=${cachedList?.isFullyLoaded ?: false} cachedCount=${cachedList?.items?.size ?: 0} profile_hit=${cachedProf != null}")
    if (cachedList != null) exploreNextCursor = cachedList.nextCursor
    _screenState.value = _screenState.value.copy(
        drawerOpen = false, isUserPaused = false, hudVisible = false,
        exploreTitle = "@${cur.authorName} 的主页", exploreAuthorProfile = cachedProf, exploreIsMix = false, exploreIsRecent = false,
        exploreItems = cachedList?.items ?: emptyList(), isLoadingExplore = cachedList == null,
        isLoadingMoreExplore = false, isAutoLoadingExplore = false,
        exploreAutoLoadCapped = (cachedList != null && cachedList.hasMore && cachedList.items.size >= 36),
        exploreHasMore = cachedList?.hasMore ?: false, exploreError = null
    )
    val targetId = cur.authorId
    val s = preferences.settings.value
    // Launch Profile & Page-0 strictly concurrently on Dispatchers.IO
    if (cachedProf == null) {
        scope.launch(Dispatchers.IO) {
            val prof = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorProfile(app.httpClient, app.webBridge, app.sessionManager, targetId) }.getOrNull()
            if (prof != null) {
                com.poixtig.pulso.data.api.PulsoExploreCache.putProfile(targetId, prof)
                if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
                    _screenState.value = _screenState.value.copy(exploreAuthorProfile = prof)
                }
            }
        }
    }
    if (cachedList != null) {
        if (!cachedList.isFullyLoaded && cachedList.items.size < 36) {
            startAuthorAutoFullLoad(app, targetId)
        }
        return
    }
    scope.launch(Dispatchers.IO) {
        val page = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, 0L, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList(), errorHint = "获取作者作品失败") }
        if (page.items.isNotEmpty()) {
            com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, page.items, page.nextCursor, page.hasMore)
        }
        if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
            exploreNextCursor = page.nextCursor
            _screenState.value = _screenState.value.copy(
                exploreItems = page.items, isLoadingExplore = false,
                exploreHasMore = page.hasMore, exploreError = page.errorHint
            )
            if (page.hasMore && page.items.isNotEmpty()) {
                startAuthorAutoFullLoad(app, targetId)
            } else if (page.items.isNotEmpty()) {
                val total = _screenState.value.exploreAuthorProfile?.awemeCount ?: page.items.size
                PulsoDiagnostics.log("Explore", "author_auto_load(${page.items.size}/$total, capped=false, pages=0)")
            }
        }
    }
}

fun FeedViewModel.openCurrentMixVideos(app: com.poixtig.pulso.PulsoApp) {
    val cur = _screenState.value.items.getOrNull(_screenState.value.currentIndex) ?: return
    if (cur.mixId.isBlank()) { showToast("当前视频不属于任何合集"); return }
    authorAutoLoadJob?.cancel()
    exploreTargetId = cur.mixId
    exploreNextCursor = 0L
    val cachedList = com.poixtig.pulso.data.api.PulsoExploreCache.getMixList(cur.mixId)
    PulsoDiagnostics.log("Explore", "MixOpen mix_cache_hit=${cachedList != null} full=${cachedList?.isFullyLoaded ?: false} cachedCount=${cachedList?.items?.size ?: 0}")
    if (cachedList != null) exploreNextCursor = cachedList.nextCursor
    _screenState.value = _screenState.value.copy(
        drawerOpen = false, isUserPaused = false, hudVisible = false,
        exploreTitle = "合集：${cur.mixName.ifBlank { "剧集列表" }}", exploreAuthorProfile = null, exploreIsMix = true, exploreIsRecent = false,
        exploreItems = cachedList?.items ?: emptyList(), isLoadingExplore = cachedList == null,
        isLoadingMoreExplore = false, isAutoLoadingExplore = false, exploreAutoLoadCapped = false,
        exploreHasMore = cachedList?.hasMore ?: false, exploreError = null
    )
    val targetId = cur.mixId
    if (cachedList != null) {
        if (!cachedList.isFullyLoaded && cachedList.items.size < 160) startMixAutoFullLoad(app, targetId)
        return
    }
    scope.launch(Dispatchers.IO) {
        val s = preferences.settings.value
        val page = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchMixVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, 0L, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList(), errorHint = "获取合集列表失败") }
        if (page.items.isNotEmpty()) {
            com.poixtig.pulso.data.api.PulsoExploreCache.putMixList(targetId, page.items, page.nextCursor, page.hasMore)
        }
        if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
            exploreNextCursor = page.nextCursor
            _screenState.value = _screenState.value.copy(
                exploreItems = page.items, isLoadingExplore = false,
                exploreHasMore = page.hasMore, exploreError = page.errorHint
            )
            if (page.hasMore && page.items.isNotEmpty()) startMixAutoFullLoad(app, targetId)
        }
    }
}

internal fun FeedViewModel.startMixAutoFullLoad(app: com.poixtig.pulso.PulsoApp, targetId: String) {
    authorAutoLoadJob?.cancel()
    val curState = _screenState.value
    if (!curState.exploreHasMore || !curState.exploreIsMix || exploreTargetId != targetId) return
    _screenState.value = curState.copy(isAutoLoadingExplore = true)
    authorAutoLoadJob = scope.launch(Dispatchers.IO) {
        val s = preferences.settings.value
        var pages = 0
        while (pages < 8 && exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
            val stNow = _screenState.value
            if (!stNow.exploreHasMore || stNow.exploreItems.size >= 160) break
            delay(160L)
            if (exploreTargetId != targetId || _screenState.value.exploreTitle == null) break
            val page = runCatching {
                com.poixtig.pulso.data.api.DouyinExploreApi.fetchMixVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, exploreNextCursor, s.qualityPref, s.codecPref)
            }.getOrNull() ?: break
            if (exploreTargetId != targetId || _screenState.value.exploreTitle == null) break
            if (page.items.isEmpty()) {
                com.poixtig.pulso.data.api.PulsoExploreCache.putMixList(targetId, _screenState.value.exploreItems, exploreNextCursor, false)
                _screenState.value = _screenState.value.copy(exploreHasMore = false)
                break
            }
            exploreNextCursor = page.nextCursor
            val existingIds = _screenState.value.exploreItems.map { it.awemeId }.toHashSet()
            val merged = _screenState.value.exploreItems + page.items.filter { it.awemeId !in existingIds }
            com.poixtig.pulso.data.api.PulsoExploreCache.putMixList(targetId, merged, exploreNextCursor, page.hasMore)
            _screenState.value = _screenState.value.copy(exploreItems = merged, exploreHasMore = page.hasMore)
            pages++
        }
        if (exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
            _screenState.value = _screenState.value.copy(isAutoLoadingExplore = false)
            PulsoDiagnostics.log("Explore", "MixAutoLoad done pages=$pages total=${_screenState.value.exploreItems.size}")
        }
    }
}

fun FeedViewModel.openAuthorById(app: com.poixtig.pulso.PulsoApp, secUid: String, nickname: String) {
    if (secUid.isBlank()) return
    _screenState.value = _screenState.value.copy(searchScreenOpen = false)
    authorAutoLoadJob?.cancel()
    smartPrefetchJob?.cancel()
    exploreTargetId = secUid
    exploreNextCursor = 0L
    val cachedProf = com.poixtig.pulso.data.api.PulsoExploreCache.getProfile(secUid)
    val cachedList = com.poixtig.pulso.data.api.PulsoExploreCache.getAuthorList(secUid)
    if (cachedList != null) exploreNextCursor = cachedList.nextCursor
    _screenState.value = _screenState.value.copy(
        drawerOpen = false, isUserPaused = false, hudVisible = false, commentDrawerOpen = false,
        exploreTitle = "@${nickname.ifBlank { "作者" }} 的主页", exploreAuthorProfile = cachedProf, exploreIsMix = false, exploreIsRecent = false,
        exploreItems = cachedList?.items ?: emptyList(), isLoadingExplore = cachedList == null,
        isLoadingMoreExplore = false, isAutoLoadingExplore = false,
        exploreAutoLoadCapped = (cachedList != null && cachedList.hasMore && cachedList.items.size >= 36),
        exploreHasMore = cachedList?.hasMore ?: false, exploreError = null
    )
    val s = preferences.settings.value
    if (cachedProf == null) {
        scope.launch(Dispatchers.IO) {
            val prof = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorProfile(app.httpClient, app.webBridge, app.sessionManager, secUid) }.getOrNull()
            if (prof != null) {
                com.poixtig.pulso.data.api.PulsoExploreCache.putProfile(secUid, prof)
                if (exploreTargetId == secUid && _screenState.value.exploreTitle != null) {
                    _screenState.value = _screenState.value.copy(exploreAuthorProfile = prof)
                }
            }
        }
    }
    if (cachedList != null) {
        if (!cachedList.isFullyLoaded && cachedList.items.size < 36) startAuthorAutoFullLoad(app, secUid)
        return
    }
    scope.launch(Dispatchers.IO) {
        val page = runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorVideos(app.httpClient, app.webBridge, app.sessionManager, secUid, 0L, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList(), errorHint = "获取作者作品失败") }
        if (page.items.isNotEmpty()) com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(secUid, page.items, page.nextCursor, page.hasMore)
        if (exploreTargetId == secUid && _screenState.value.exploreTitle != null) {
            exploreNextCursor = page.nextCursor
            _screenState.value = _screenState.value.copy(exploreItems = page.items, isLoadingExplore = false, exploreHasMore = page.hasMore, exploreError = page.errorHint)
            if (page.hasMore && page.items.isNotEmpty()) startAuthorAutoFullLoad(app, secUid)
        }
    }
}


fun FeedViewModel.openJingxuanScreen() {
    if (playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
    _screenState.value = _screenState.value.copy(isUserPaused = false, hudVisible = false, drawerOpen = false, commentDrawerOpen = false, searchScreenOpen = false, jingxuanOpen = true)
}

fun FeedViewModel.closeJingxuanScreen() {
    val st = _screenState.value
    _screenState.value = st.copy(jingxuanOpen = false)
    val cur = st.items.getOrNull(st.currentIndex)
    if (needSyncMainPlayerAfterJingxuan && cur != null) {
        needSyncMainPlayerAfterJingxuan = false
        playAt(st.currentIndex, cur)
    } else if (!playerHost.uiState.value.isPlaying) {
        playerHost.togglePlayPause()
    }
}

fun FeedViewModel.playFromJingxuan(list: List<ShortVideoItem>, index: Int, title: String) {
    if (list.isEmpty()) return
    val st = _screenState.value
    if (savedMainItems.isEmpty() && st.items.isNotEmpty()) {
        savedMainItems = st.items
        savedMainIndex = st.currentIndex
    }
    val safeIdx = index.coerceIn(0, list.lastIndex)
    _screenState.value = st.copy(
        jingxuanOpen = false, isUserPaused = false, hudVisible = true,
        items = list, currentIndex = safeIdx,
        activeSubFeedTitle = title, playContext = PlayContext.JINGXUAN
    )
    playAt(safeIdx, list[safeIdx])
}

fun FeedViewModel.openSearchScreen() {
    if (playerHost.uiState.value.isPlaying) playerHost.togglePlayPause()
    _screenState.value = _screenState.value.copy(isUserPaused = false, hudVisible = false, drawerOpen = false, commentDrawerOpen = false, jingxuanOpen = false, searchScreenOpen = true)
}

fun FeedViewModel.closeSearchScreen() {
    val st = _screenState.value
    _screenState.value = st.copy(searchScreenOpen = false)
    val cur = st.items.getOrNull(st.currentIndex)
    if (needSyncMainPlayerAfterSearch && cur != null) {
        needSyncMainPlayerAfterSearch = false
        playAt(st.currentIndex, cur)
    } else if (!playerHost.uiState.value.isPlaying) {
        playerHost.togglePlayPause()
    }
}


fun FeedViewModel.playFromSearch(list: List<ShortVideoItem>, index: Int, title: String) {
    if (list.isEmpty()) return
    val st = _screenState.value
    if (savedMainItems.isEmpty() && st.items.isNotEmpty()) {
        savedMainItems = st.items
        savedMainIndex = st.currentIndex
    }
    val safeIdx = index.coerceIn(0, list.lastIndex)
    _screenState.value = st.copy(
        searchScreenOpen = false, isUserPaused = false, hudVisible = true,
        items = list, currentIndex = safeIdx,
        activeSubFeedTitle = title, playContext = PlayContext.SEARCH
    )
    playAt(safeIdx, list[safeIdx])
}

fun FeedViewModel.loadMoreExplore(app: com.poixtig.pulso.PulsoApp) {
    val st = _screenState.value
    if (st.isLoadingMoreExplore || st.isAutoLoadingExplore || !st.exploreHasMore || exploreTargetId.isBlank()) return
    _screenState.value = st.copy(isLoadingMoreExplore = true)
    val targetId = exploreTargetId
    scope.launch(Dispatchers.IO) {
        val s = preferences.settings.value
        val page = if (st.exploreIsMix) {
            runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchMixVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, exploreNextCursor, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList()) }
        } else {
            runCatching { com.poixtig.pulso.data.api.DouyinExploreApi.fetchAuthorVideos(app.httpClient, app.webBridge, app.sessionManager, targetId, exploreNextCursor, s.qualityPref, s.codecPref) }.getOrElse { com.poixtig.pulso.data.api.ExplorePageResult(emptyList()) }
        }
        if (exploreTargetId != targetId) return@launch
        exploreNextCursor = page.nextCursor
        val existingIds = _screenState.value.exploreItems.map { it.awemeId }.toHashSet()
        val merged = _screenState.value.exploreItems + page.items.filter { it.awemeId !in existingIds }
        if (st.exploreIsMix) {
            com.poixtig.pulso.data.api.PulsoExploreCache.putMixList(targetId, merged, exploreNextCursor, page.hasMore)
        } else {
            com.poixtig.pulso.data.api.PulsoExploreCache.putAuthorList(targetId, merged, exploreNextCursor, page.hasMore)
        }
        _screenState.value = _screenState.value.copy(
            exploreItems = merged, isLoadingMoreExplore = false, exploreHasMore = page.hasMore
        )
        if (page.items.isEmpty() && !page.errorHint.isNullOrBlank()) showToast(page.errorHint)
    }
}
