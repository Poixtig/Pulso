package com.poixtig.pulso.ui.feed

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.brand.PulsoMiniLoader
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.ui.theme.pulsoTvOsGlass
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val JINGXUAN_CHANNELS = listOf(
    FeedChannel.FEATURED,
    FeedChannel.KNOWLEDGE,
    FeedChannel.MOVIE,
    FeedChannel.GAME,
    FeedChannel.FOOD,
    FeedChannel.ANIME,
    FeedChannel.MUSIC
)

@Stable
class PulsoJingxuanState {
    var activeChannel by mutableStateOf(FeedChannel.FEATURED)
    var refreshNonce by mutableIntStateOf(1)
    var items by mutableStateOf<List<ShortVideoItem>>(emptyList())
    var loading by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var hasMore by mutableStateOf(true)
    var errorMsg by mutableStateOf<String?>(null)
    var refreshIdx by mutableIntStateOf(1)
    var lastClickedIndex by mutableIntStateOf(-1)
    val channelCache: LinkedHashMap<FeedChannel, Pair<List<ShortVideoItem>, Int>> =
        object : LinkedHashMap<FeedChannel, Pair<List<ShortVideoItem>, Int>>(4, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FeedChannel, Pair<List<ShortVideoItem>, Int>>?): Boolean = size > 3
        }
    val gridState = LazyGridState()

    fun putChannelCache(ch: FeedChannel, list: List<ShortVideoItem>, idx: Int) {
        val bounded = if (list.size > 120) list.takeLast(120) else list
        channelCache[ch] = bounded to idx
    }

    fun trimInactiveChannels() {
        val keep = activeChannel
        val it = channelCache.entries.iterator()
        while (it.hasNext()) {
            if (it.next().key != keep) it.remove()
        }
    }
}

object PulsoJingxuanCacheRegistry {
    @Volatile
    private var activeStateRef: java.lang.ref.WeakReference<PulsoJingxuanState>? = null
    fun register(state: PulsoJingxuanState) { activeStateRef = java.lang.ref.WeakReference(state) }
    fun trimMemory() { activeStateRef?.get()?.trimInactiveChannels() }
}

private suspend fun LazyGridState.pulsoSmoothScrollToTop() {
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) return
    val rowH = layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height?.toFloat()?.coerceAtLeast(150f) ?: 220f
    if (firstVisibleItemIndex > 12) {
        scrollToItem(8, 0)
        animateScrollBy(-(rowH * 2.4f), tween(270, easing = FastOutSlowInEasing))
        if (firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0) scrollToItem(0, 0)
    } else {
        val approxRows = (firstVisibleItemIndex / 4f).coerceAtLeast(0.5f)
        val dist = (approxRows * rowH + firstVisibleItemScrollOffset).coerceIn(180f, rowH * 3.5f)
        animateScrollBy(-dist, tween(230, easing = FastOutSlowInEasing))
        if (firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0) scrollToItem(0, 0)
    }
}

private fun formatPulsoCount(n: Long): String = when {
    n >= 100_000_000L -> "%.1f亿".format(n / 100_000_000f)
    n >= 10_000L -> "%.1f万".format(n / 10_000f)
    n > 0L -> "$n"
    else -> ""
}

private val PULSO_MMDD_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd")

private fun formatPulsoDate(sec: Long): String {
    if (sec <= 0L) return ""
    return runCatching {
        Instant.ofEpochSecond(sec).atZone(ZoneId.systemDefault()).format(PULSO_MMDD_FMT)
    }.getOrDefault("")
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoJingxuanScreen(
    app: PulsoApp,
    state: PulsoJingxuanState,
    qualityPref: VideoQualityPref,
    codecPref: VideoCodecPref,
    onPlayQueue: (List<ShortVideoItem>, Int, String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tabRequesters = remember { JINGXUAN_CHANNELS.map { FocusRequester() } }
    val cardRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    var jumpJob by remember { mutableStateOf<Job?>(null) }
    var fetchJob by remember { mutableStateOf<Job?>(null) }
    var requestSeq by remember { mutableIntStateOf(0) }
    val retryFocus = remember { FocusRequester() }
    val navPulse = remember { Animatable(0f) }
    LaunchedEffect(state) { PulsoJingxuanCacheRegistry.register(state) }

    fun jumpToTopBar() {
        jumpJob?.cancel()
        jumpJob = scope.launch {
            runCatching { state.gridState.pulsoSmoothScrollToTop() }
            val idx = JINGXUAN_CHANNELS.indexOf(state.activeChannel).coerceAtLeast(0)
            runCatching { tabRequesters[idx].requestFocus() }
            launch {
                navPulse.snapTo(0f)
                navPulse.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
                navPulse.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
            }
        }
    }

    BackHandler(enabled = true) {
        if (state.gridState.firstVisibleItemIndex > 0) jumpToTopBar() else onDismiss()
    }

    fun fetchChannel(ch: FeedChannel, nextIdx: Int, isMore: Boolean) {
        if (isMore && (state.loadingMore || state.loading)) return
        if (!isMore) fetchJob?.cancel()
        val token = ++requestSeq
        val job = scope.launch {
            if (isMore) state.loadingMore = true else { state.loading = true; state.errorMsg = null }
            try {
                val page = runCatching {
                    app.feedApi.fetchFeedPage(ch, nextIdx, cursor = 0L, count = 20, qualityPref = qualityPref, codecPref = codecPref)
                }.getOrNull()
                val fetched = page?.items.orEmpty()
                if (state.activeChannel != ch || (!isMore && token != requestSeq)) return@launch
                if (isMore) {
                    val seen = state.items.map { it.awemeId }.toHashSet()
                    val fresh = fetched.filter { it.awemeId.isNotBlank() && it.awemeId !in seen }
                    if (fresh.isNotEmpty()) {
                        val merged = state.items + fresh
                        state.items = if (merged.size > 120) merged.takeLast(120) else merged
                        state.refreshIdx = nextIdx
                        state.putChannelCache(ch, state.items, nextIdx)
                    } else {
                        state.hasMore = false
                    }
                } else {
                    state.items = fetched
                    state.refreshIdx = nextIdx
                    state.hasMore = fetched.size >= 6
                    if (fetched.isNotEmpty()) {
                        state.putChannelCache(ch, fetched, nextIdx)
                    } else {
                        state.errorMsg = "暂无精选内容，可再按一次「${ch.label}」刷新"
                    }
                }
            } finally {
                if (state.activeChannel == ch && (isMore || token == requestSeq)) {
                    state.loading = false
                    state.loadingMore = false
                }
            }
        }
        if (!isMore) fetchJob = job
    }

    LaunchedEffect(state.activeChannel, state.refreshNonce) {
        val cached = state.channelCache[state.activeChannel]
        if (cached != null && cached.first.isNotEmpty()) {
            state.items = cached.first
            state.refreshIdx = cached.second
            state.loading = false
            state.errorMsg = null
            state.hasMore = true
        } else {
            state.items = emptyList()
            state.lastClickedIndex = -1
            fetchChannel(state.activeChannel, 1, isMore = false)
        }
    }

    LaunchedEffect(Unit) {
        delay(80)
        val idx = state.lastClickedIndex
        if (idx in state.items.indices) {
            runCatching { cardRequesters[idx]?.requestFocus() }
        } else {
            val tIdx = JINGXUAN_CHANNELS.indexOf(state.activeChannel).coerceAtLeast(0)
            runCatching { tabRequesters[tIdx].requestFocus() }
        }
    }

    var lastPagedIdx by remember(state.activeChannel, state.refreshNonce) { mutableIntStateOf(-1) }
    val curLastVisible by remember {
        derivedStateOf { state.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
    }
    val nearBottom by remember {
        derivedStateOf {
            val total = state.gridState.layoutInfo.totalItemsCount
            total > 0 && curLastVisible >= total - 8
        }
    }
    LaunchedEffect(nearBottom, curLastVisible, state.loading, state.loadingMore, state.hasMore) {
        if (nearBottom && curLastVisible > lastPagedIdx && state.items.size < 200 && state.hasMore && !state.loading && !state.loadingMore) {
            lastPagedIdx = curLastVisible
            delay(250L)
            fetchChannel(state.activeChannel, state.refreshIdx + 1, isMore = true)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF14171F))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_MENU) {
                    jumpToTopBar(); true
                } else false
            }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Floating Apple tvOS Frosted Glass Top Capsule Bar
        val pVal = navPulse.value
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val s = 1f + 0.018f * pVal
                    scaleX = s; scaleY = s
                }
                .pulsoTvOsGlass(RoundedCornerShape(999.dp), focused = pVal > 0.15f)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            JingxuanPill("← 刷推荐", active = false) { onDismiss() }

            LazyRow(
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(JINGXUAN_CHANNELS.size) { i ->
                    val ch = JINGXUAN_CHANNELS[i]
                    val act = (state.activeChannel == ch)
                    JingxuanPill(ch.label, active = act, modifier = Modifier.focusRequester(tabRequesters[i])) {
                        if (act) {
                            state.channelCache.remove(ch)
                            state.refreshNonce++
                            onToast("正在刷新${ch.label}...")
                        } else {
                            state.activeChannel = ch
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                JingxuanPill("搜索", active = false) { onOpenSearch() }
                JingxuanPill("设置", active = false) { onOpenSettings() }
            }
        }

        // Main 4-Column Curated Video Grid (Onda-Aligned Card Layout)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.loading && state.items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PulsoMiniLoader(size = 32.dp)
                            Text("正在加载抖音${state.activeChannel.label}...", color = Color(0xAAFFFFFF), fontSize = 14.sp)
                        }
                    }
                }
                state.errorMsg != null && state.items.isEmpty() -> {
                    LaunchedEffect(state.errorMsg) {
                        delay(50)
                        runCatching { retryFocus.requestFocus() }
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(state.errorMsg!!, color = Color(0xCCFFFFFF), fontSize = 14.sp)
                            JingxuanPill("重新加载", active = true, modifier = Modifier.focusRequester(retryFocus)) {
                                state.channelCache.remove(state.activeChannel)
                                state.refreshNonce++
                            }
                        }
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        state = state.gridState,
                        columns = GridCells.Fixed(4),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(state.items, key = { i, item -> "${item.awemeId}_$i" }) { idx, item ->
                            val req = cardRequesters.getOrPut(idx) { FocusRequester() }
                            val imgReq = remember(item.coverUrl) {
                                ImageRequest.Builder(ctx).data(item.coverUrl).size(384, 216).bitmapConfig(Bitmap.Config.RGB_565).crossfade(false).build()
                            }
                            Surface(
                                onClick = {
                                    state.lastClickedIndex = idx
                                    onPlayQueue(state.items, idx, "抖音${state.activeChannel.label}")
                                },
                                modifier = Modifier.fillMaxWidth().focusRequester(req),
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = Color(0xFF151821),
                                    focusedContainerColor = Color(0xFF232836),
                                    pressedContainerColor = Color(0xFF2A2F40),
                                    contentColor = Color(0xFFE4E7EE),
                                    focusedContentColor = Color(0xFFE4E7EE)
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, Color(0x1EFFFFFF)), shape = RoundedCornerShape(12.dp)),
                                    focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, Color(0xE6FFFFFF)), shape = RoundedCornerShape(12.dp))
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.045f)
                            ) {
                            Column(
                                Modifier.fillMaxWidth().padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C202B))) {
                                    AsyncImage(model = imgReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(34.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xBB000000)))))
                                    Row(
                                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val lk = formatPulsoCount(item.likeCount)
                                        Text(if (lk.isNotBlank()) "♡ $lk" else "", color = Color(0xEEFFFFFF), fontSize = 13.sp)
                                        val durSec = item.durationMs / 1000L
                                        if (durSec > 0L) {
                                            Text("%02d:%02d".format(durSec / 60L, durSec % 60L), color = Color(0xFFE4E7EE), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                                Text(
                                    item.desc.ifBlank { "${item.authorName} 的作品" },
                                    color = Color(0xFFF5F6FA),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.height(34.dp)
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.authorName, color = Color(0xFF9AA3B5), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    val dt = formatPulsoDate(item.createTimeSec)
                                    if (dt.isNotBlank()) Text(dt, color = Color(0xFF828B9E), fontSize = 13.sp)
                                }
                            }
                            }
                        }
                        if (state.loadingMore) {
                            item(span = { GridItemSpan(4) }) {
                                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                    Text("正在加载更多精选...", color = Color(0x99FFFFFF), fontSize = 13.sp)
                                }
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
private fun JingxuanPill(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) Color(0x3DFFFFFF) else Color(0x18FFFFFF),
            focusedContainerColor = Color(0xFFD8DDE6),
            contentColor = Color(0xFFE4E7EE),
            focusedContentColor = Color(0xFF12141A)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}
