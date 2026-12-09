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


fun FeedViewModel.dismissExploreDrawer() {
    authorAutoLoadJob?.cancel()
    authorAutoLoadJob = null
    exploreTargetId = ""
    _screenState.value = _screenState.value.copy(
        exploreTitle = null, exploreAuthorProfile = null, exploreItems = emptyList(),
        isLoadingExplore = false, isLoadingMoreExplore = false, isAutoLoadingExplore = false,
        exploreAutoLoadCapped = false, exploreHasMore = false, exploreError = null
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
fun FeedViewModel.playFromExplore(orderedList: List<ShortVideoItem>, idx: Int) {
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
    val ctx = if (s.exploreIsMix) PlayContext.MIX else PlayContext.AUTHOR
    PulsoDiagnostics.log("Player", "Enter subfeed play_context=${ctx.key} size=${list.size} idx=$idx")
    _screenState.value = s.copy(
        items = list, currentIndex = idx, drawerOpen = false,
        exploreTitle = null, exploreAuthorProfile = null, exploreItems = emptyList(),
        exploreHasMore = false, isLoadingMoreExplore = false, isAutoLoadingExplore = false,
        exploreAutoLoadCapped = false, activeSubFeedTitle = label, playContext = ctx, feedError = null
    )
    playAt(idx, target)
}

internal fun FeedViewModel.startAuthorAutoFullLoad(app: com.poixtig.pulso.PulsoApp, targetId: String) {
    authorAutoLoadJob?.cancel()
    val curState = _screenState.value
    if (!curState.exploreHasMore || curState.exploreIsMix || exploreTargetId != targetId) return
    _screenState.value = curState.copy(isAutoLoadingExplore = true)
    authorAutoLoadJob = scope.launch(Dispatchers.IO) {
        val s = preferences.settings.value
        var pages = 0
        val maxItems = 400
        while (pages < 20 && exploreTargetId == targetId && _screenState.value.exploreTitle != null) {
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
        exploreTitle = "@${cur.authorName} 的主页", exploreAuthorProfile = cachedProf, exploreIsMix = false,
        exploreItems = cachedList?.items ?: emptyList(), isLoadingExplore = cachedList == null,
        isLoadingMoreExplore = false, isAutoLoadingExplore = false,
        exploreAutoLoadCapped = (cachedList != null && cachedList.hasMore && cachedList.items.size >= 240),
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
        if (!cachedList.isFullyLoaded && cachedList.items.size < 240) {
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
        exploreTitle = "合集：${cur.mixName.ifBlank { "剧集列表" }}", exploreAuthorProfile = null, exploreIsMix = true,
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
        exploreTitle = "@${nickname.ifBlank { "作者" }} 的主页", exploreAuthorProfile = cachedProf, exploreIsMix = false,
        exploreItems = cachedList?.items ?: emptyList(), isLoadingExplore = cachedList == null,
        isLoadingMoreExplore = false, isAutoLoadingExplore = false,
        exploreAutoLoadCapped = (cachedList != null && cachedList.hasMore && cachedList.items.size >= 240),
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
        if (!cachedList.isFullyLoaded && cachedList.items.size < 240) startAuthorAutoFullLoad(app, secUid)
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
