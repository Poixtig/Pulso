package com.poixtig.pulso.ui.search

import android.content.Context
import android.graphics.Bitmap
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.brand.PulsoMiniLoader
import com.poixtig.pulso.data.api.DouyinExploreApi
import com.poixtig.pulso.data.api.SearchUserItem
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.ui.icons.HeartVectorIcon
import com.poixtig.pulso.ui.theme.PulsoColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SearchTab(val label: String, val key: String) {
    VIDEO("视频", "video"),
    GENERAL("综合", "general"),
    USER("用户", "user")
}

enum class SearchSortMode(val label: String, val code: Int) {
    DEFAULT("综合排序", 0),
    MOST_LIKED("最多点赞", 1),
    LATEST("最新发布", 2)
}

private const val SEARCH_HISTORY_PREF = "pulso_search_history_v1"
private const val SEARCH_HISTORY_KEY = "items"

private fun loadSearchHistory(ctx: Context): List<String> {
    val raw = ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).getString(SEARCH_HISTORY_KEY, "").orEmpty()
    return raw.split("\n").map { it.trim() }.filter { it.isNotBlank() }.take(10)
}

private fun saveSearchHistory(ctx: Context, kw: String): List<String> {
    val next = (listOf(kw) + loadSearchHistory(ctx).filter { it != kw }).take(12)
    ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).edit().putString(SEARCH_HISTORY_KEY, next.joinToString("\n")).apply()
    return next
}

private fun deleteSearchHistoryItem(ctx: Context, kw: String): List<String> {
    val next = loadSearchHistory(ctx).filter { it != kw }
    ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).edit().putString(SEARCH_HISTORY_KEY, next.joinToString("\n")).apply()
    return next
}

private fun clearSearchHistory(ctx: Context): List<String> {
    ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).edit().remove(SEARCH_HISTORY_KEY).apply()
    return emptyList()
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoSearchScreen(
    visible: Boolean = true,
    qualityPref: VideoQualityPref,
    codecPref: VideoCodecPref,
    onSelectVideo: (List<ShortVideoItem>, Int, String) -> Unit,
    onSelectAuthor: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    val app = remember(ctx) { ctx.applicationContext as PulsoApp }
    val scope = rememberCoroutineScope()

    val searchBtnFocus = remember { FocusRequester() }
    val inputBoxFocus = remember { FocusRequester() }
    val imeFocus = remember { FocusRequester() }
    val firstResultFocus = remember { FocusRequester() }
    val resultFocusMap = remember { mutableMapOf<Int, FocusRequester>() }
    var lastClickedVideoIdx by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()

    var query by remember { mutableStateOf("") }
    var showResults by remember { mutableStateOf(false) }
    var imeMode by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(SearchTab.VIDEO) }
    var activeSort by remember { mutableStateOf(SearchSortMode.DEFAULT) }
    var activeKw by remember { mutableStateOf("") }

    var history by remember { mutableStateOf(loadSearchHistory(ctx)) }
    var hotWords by remember { mutableStateOf<List<String>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    var videos by remember { mutableStateOf<List<ShortVideoItem>>(emptyList()) }
    var users by remember { mutableStateOf<List<SearchUserItem>>(emptyList()) }
    var nextOffset by remember { mutableIntStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val keys = remember {
        listOf("A","B","C","D","E","F","G","H","I","J","K","L","M","N","O","P","Q","R","S","T","U","V","W","X","Y","Z","1","2","3","4","5","6","7","8","9","0")
    }

    fun enterIme() {
        imeMode = true
        scope.launch {
            delay(40)
            runCatching { imeFocus.requestFocus() }
            keyboard?.show()
            runCatching {
                val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    fun exitIme() {
        imeMode = false
        keyboard?.hide()
        scope.launch { delay(40); runCatching { searchBtnFocus.requestFocus() } }
    }

    fun runSearch(kwOverride: String? = null, tabOverride: SearchTab? = null, sortOverride: SearchSortMode? = null) {
        val kw = (kwOverride ?: query).trim()
        val tab = tabOverride ?: activeTab
        val sort = sortOverride ?: activeSort
        if (kw.isBlank()) {
            com.poixtig.pulso.diag.PulsoDiagnostics.log("Search", "trigger skipped: empty query")
            errorMsg = "请先输入关键词，或点击右侧实时热搜词"
            runCatching { inputBoxFocus.requestFocus() }
            return
        }
        com.poixtig.pulso.diag.PulsoDiagnostics.log("Search", "trigger kw=$kw tab=${tab.key} sort=${sort.code}")
        query = kw; activeKw = kw; activeTab = tab; activeSort = sort
        imeMode = false; keyboard?.hide()
        showResults = true
        history = saveSearchHistory(ctx, kw)
        searchJob?.cancel()
        loading = true; loadingMore = false; errorMsg = null; nextOffset = 0; hasMore = false
        searchJob = scope.launch {
            try {
                if (tab == SearchTab.USER) {
                    val r = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                        DouyinExploreApi.searchUsers(app.httpClient, app.webBridge, app.sessionManager, kw, 0)
                    }
                    if (r == null) {
                        com.poixtig.pulso.diag.PulsoDiagnostics.log("Search", "ui timeout 10s tab=user kw=$kw")
                        users = emptyList(); errorMsg = "搜索请求超时（10s），请重试"
                    } else {
                        users = r.users
                        nextOffset = r.nextCursor
                        hasMore = r.hasMore
                        errorMsg = r.errorHint ?: if (r.users.isEmpty()) "未找到相关博主" else null
                    }
                } else {
                    val r = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                        DouyinExploreApi.searchVideos(app.httpClient, app.webBridge, app.sessionManager, kw, 0, tab.key, sort.code, qualityPref, codecPref)
                    }
                    if (r == null) {
                        com.poixtig.pulso.diag.PulsoDiagnostics.log("Search", "ui timeout 10s tab=${tab.key} kw=$kw")
                        videos = emptyList(); errorMsg = "搜索请求超时（10s），请重试"
                    } else {
                        videos = r.items
                        nextOffset = r.nextCursor.toInt()
                        hasMore = r.hasMore && r.items.isNotEmpty()
                        errorMsg = r.errorHint ?: if (r.items.isEmpty()) "未找到相关视频" else null
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Search", "ui err ${e.javaClass.simpleName}: ${e.message?.take(60)}")
                errorMsg = "搜索异常：${e.message?.take(40) ?: "请重试"}"
            } finally {
                loading = false
            }
            delay(70)
            runCatching { firstResultFocus.requestFocus() }
        }
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore || activeKw.isBlank()) return
        loadingMore = true
        val targetKw = activeKw; val targetTab = activeTab; val targetSort = activeSort; val off = nextOffset
        scope.launch {
            try {
                if (targetTab == SearchTab.USER) {
                    val r = DouyinExploreApi.searchUsers(app.httpClient, app.webBridge, app.sessionManager, targetKw, off)
                    if (activeKw == targetKw && activeTab == targetTab) {
                        val seen = users.map { it.secUid }.toHashSet()
                        val fresh = r.users.filter { it.secUid !in seen }
                        users = users + fresh
                        nextOffset = r.nextCursor
                        hasMore = r.hasMore && fresh.isNotEmpty()
                    }
                } else {
                    val r = DouyinExploreApi.searchVideos(app.httpClient, app.webBridge, app.sessionManager, targetKw, off, targetTab.key, targetSort.code, qualityPref, codecPref)
                    if (activeKw == targetKw && activeTab == targetTab) {
                        val seen = videos.map { it.awemeId }.toHashSet()
                        val fresh = r.items.filter { it.awemeId !in seen }
                        videos = videos + fresh
                        nextOffset = r.nextCursor.toInt()
                        hasMore = r.hasMore && fresh.isNotEmpty()
                    }
                }
            } finally { loadingMore = false }
        }
    }

    val nearBottom by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = gridState.layoutInfo.totalItemsCount
            total > 0 && last >= total - 6
        }
    }
    LaunchedEffect(nearBottom, videos.size, users.size) {
        if (showResults && nearBottom) loadMore()
    }

    LaunchedEffect(Unit) {
        delay(60)
        runCatching { inputBoxFocus.requestFocus() }
        hotWords = DouyinExploreApi.fetchHotSearch(app.httpClient, app.sessionManager, app.webBridge)
    }

    LaunchedEffect(visible) {
        if (visible) {
            delay(65)
            if (showResults && !loading) {
                val ok = runCatching { (resultFocusMap[lastClickedVideoIdx] ?: firstResultFocus).requestFocus(); true }.getOrDefault(false)
                if (!ok) runCatching { firstResultFocus.requestFocus() }
            } else if (!showResults) {
                runCatching { inputBoxFocus.requestFocus() }
            }
        }
    }

    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.isBlank()) { suggestions = emptyList(); return@LaunchedEffect }
        delay(260L)
        suggestions = DouyinExploreApi.fetchSearchSuggest(app.httpClient, app.sessionManager, clean)
    }

    BackHandler(enabled = true) {
        when {
            imeMode -> exitIme()
            showResults -> { showResults = false; scope.launch { delay(50); runCatching { searchBtnFocus.requestFocus() } } }
            else -> onDismiss()
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFF161823)).padding(24.dp)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0 && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    when {
                        imeMode -> exitIme()
                        showResults -> { showResults = false; scope.launch { delay(50); runCatching { inputBoxFocus.requestFocus() } } }
                        else -> onDismiss()
                    }
                    true
                } else false
            }
    ) {
        if (!showResults) {
            // ================= STAGE 1: Clean TV Search Input + Suggestions + History + Hot =================
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(
                    Modifier.fillMaxHeight().fillMaxWidth(0.38f)
                        .background(Color(0xFF1D202E), RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("搜索抖音视频 / 博主", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (imeMode) {
                        Box(
                            Modifier.fillMaxWidth().background(Color(0xFF12141E), RoundedCornerShape(10.dp))
                                .border(1.5.dp, PulsoColors.BorderFocused, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            BasicTextField(
                                value = query,
                                onValueChange = { if (it.length <= 32) query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                cursorBrush = SolidColor(Color.White),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                                modifier = Modifier.fillMaxWidth().focusRequester(imeFocus).onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_SEARCH)) {
                                        runSearch(); true
                                    } else false
                                }
                            )
                        }
                    } else {
                        var bf by remember { mutableStateOf(false) }
                        Box(
                            Modifier.fillMaxWidth().focusRequester(inputBoxFocus)
                                .background(if (bf) PulsoColors.ItemFocused else Color(0xFF222430), RoundedCornerShape(10.dp))
                                .border(if (bf) 1.5.dp else 1.dp, if (bf) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(10.dp))
                                .onFocusChanged { bf = it.isFocused }.focusable()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                        enterIme(); true
                                    } else false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(if (query.isBlank()) "按确认键呼出中文输入法，或下方字母键" else query, color = if (query.isBlank()) Color(0x88FFFFFF) else Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchPill("搜索", active = true, modifier = Modifier.weight(1f).focusRequester(searchBtnFocus)) { runSearch() }
                        SearchPill("中文输入", modifier = Modifier.weight(1f)) { enterIme() }
                        SearchPill("退格", modifier = Modifier.weight(0.75f)) { if (query.isNotEmpty()) query = query.dropLast(1) }
                        SearchPill("清空", modifier = Modifier.weight(0.75f)) { query = "" }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(6),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(keys) { _, k ->
                            var kf by remember { mutableStateOf(false) }
                            Box(
                                Modifier.height(34.dp)
                                    .background(if (kf) PulsoColors.ItemFocused else Color(0xFF222430), RoundedCornerShape(7.dp))
                                    .border(1.dp, if (kf) Color.White else Color(0x20FFFFFF), RoundedCornerShape(7.dp))
                                    .onFocusChanged { kf = it.isFocused }.focusable()
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                            if (query.length < 32) query += k; true
                                        } else false
                                    },
                                contentAlignment = Alignment.Center
                            ) { Text(k, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                    SearchPill("返回视频流", modifier = Modifier.fillMaxWidth()) { onDismiss() }
                }

                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .background(Color(0xFF1D202E), RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (suggestions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("搜索联想", color = PulsoColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(suggestions.size) { i ->
                                    val sg = suggestions[i]
                                    SearchPill(sg) { runSearch(sg, SearchTab.VIDEO, SearchSortMode.DEFAULT) }
                                }
                            }
                        }
                    }
                    if (history.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("搜索历史", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text("按菜单键删除单条", color = PulsoColors.TextMuted, fontSize = 11.sp)
                                }
                                SearchPill("清空全部") {
                                    history = clearSearchHistory(ctx)
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(history.size, key = { history[it] }) { i ->
                                    val hItem = history[i]
                                    var hfItem by remember { mutableStateOf(false) }
                                    Row(
                                        Modifier
                                            .background(if (hfItem) PulsoColors.ItemFocused else Color(0xFF222430), RoundedCornerShape(999.dp))
                                            .border(if (hfItem) 1.5.dp else 1.dp, if (hfItem) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(999.dp))
                                            .onFocusChanged { hfItem = it.isFocused }.focusable()
                                            .onPreviewKeyEvent { ev ->
                                                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0) {
                                                    when (ev.nativeKeyEvent.keyCode) {
                                                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                                            runSearch(hItem, SearchTab.VIDEO, SearchSortMode.DEFAULT); true
                                                        }
                                                        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL -> {
                                                            history = deleteSearchHistoryItem(ctx, hItem); true
                                                        }
                                                        else -> false
                                                    }
                                                } else false
                                            }
                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(hItem, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (hfItem) Text("×", color = PulsoColors.TextMuted, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                    Text("抖音热搜榜", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(hotWords) { i, hw ->
                            var hf by remember { mutableStateOf(false) }
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(if (hf) PulsoColors.ItemFocused else Color(0xFF222430), RoundedCornerShape(10.dp))
                                    .border(1.dp, if (hf) Color.White else Color(0x20FFFFFF), RoundedCornerShape(10.dp))
                                    .onFocusChanged { hf = it.isFocused }.focusable()
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                            runSearch(hw, SearchTab.VIDEO, SearchSortMode.DEFAULT); true
                                        } else false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("${i + 1}", color = if (hf || i < 3) Color.White else PulsoColors.TextMuted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                Text(hw, color = Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        } else {
            // ================= STAGE 2: Full-Screen Search Results (视频/综合/用户 + 排序 + 无限翻页) =================
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(Color(0xFF1D202E), RoundedCornerShape(14.dp))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SearchPill("← 修改搜索") {
                            showResults = false
                            scope.launch { delay(50); runCatching { searchBtnFocus.requestFocus() } }
                        }
                        Text("「$activeKw」", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        SearchTab.values().forEach { t ->
                            SearchPill(t.label, active = (activeTab == t)) {
                                if (activeTab != t) runSearch(activeKw, t, activeSort)
                            }
                        }
                    }
                    if (activeTab != SearchTab.USER) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SearchSortMode.values().forEach { s ->
                                SearchPill(s.label, active = (activeSort == s)) {
                                    if (activeSort != s) runSearch(activeKw, activeTab, s)
                                }
                            }
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { PulsoMiniLoader(size = 38.dp) }
                        errorMsg != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(errorMsg!!, color = Color(0xAAFFFFFF), fontSize = 15.sp)
                        }
                        activeTab == SearchTab.USER -> LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(4.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(users, key = { i, u -> "${u.secUid}_$i" }) { idx, u ->
                                SearchUserCard(u, if (idx == 0) Modifier.focusRequester(firstResultFocus) else Modifier) {
                                    onSelectAuthor(u.secUid, u.nickname)
                                }
                            }
                        }
                        else -> LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(4),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(4.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(videos, key = { i, v -> "${v.awemeId}_$i" }) { idx, item ->
                                val itemFocus = remember(idx) { resultFocusMap.getOrPut(idx) { FocusRequester() } }
                                val mod = if (idx == 0) Modifier.focusRequester(firstResultFocus).focusRequester(itemFocus) else Modifier.focusRequester(itemFocus)
                                SearchVideoCard(item, mod) {
                                    lastClickedVideoIdx = idx
                                    onSelectVideo(videos, idx, "搜索 · $activeKw")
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
private fun SearchVideoCard(item: ShortVideoItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.04f else 1f, spring(0.75f, Spring.StiffnessMediumLow), label = "svc_sc")
    val imgReq = remember(item.coverUrl) {
        ImageRequest.Builder(ctx).data(item.coverUrl).size(360, 202).bitmapConfig(Bitmap.Config.RGB_565).crossfade(false).build()
    }
    Column(
        modifier
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .background(if (f) Color(0xFF25293A) else Color(0xFF1D202E), RoundedCornerShape(12.dp))
            .border(if (f) 1.8.dp else 1.dp, if (f) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(12.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF12141E))) {
            AsyncImage(model = imgReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Row(
                Modifier.align(Alignment.BottomEnd).padding(5.dp).background(Color(0x99000000), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                HeartVectorIcon(Color.White, filled = false, size = 10.dp)
                Text(formatSearchNum(item.likeCount), color = Color.White, fontSize = 10.sp)
            }
        }
        Text(item.desc.ifBlank { "@${item.authorName}" }, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.5.sp)
        Text("@${item.authorName}", color = Color(0x99FFFFFF), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchUserCard(user: SearchUserItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.03f else 1f, spring(0.75f, Spring.StiffnessMediumLow), label = "suc_sc")
    val imgReq = remember(user.avatarUrl) {
        ImageRequest.Builder(ctx).data(user.avatarUrl).size(96, 96).bitmapConfig(Bitmap.Config.RGB_565).crossfade(false).build()
    }
    Row(
        modifier.fillMaxWidth()
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .background(if (f) Color(0xFF25293A) else Color(0xFF1D202E), RoundedCornerShape(14.dp))
            .border(if (f) 1.8.dp else 1.dp, if (f) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(14.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(model = imgReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF12141E)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(user.nickname, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("粉丝 ${formatSearchNum(user.followerCount)}", color = PulsoColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            if (user.signature.isNotBlank()) Text(user.signature, color = Color(0x99FFFFFF), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchPill(label: String, active: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        modifier
            .background(if (f) PulsoColors.ItemFocused else if (active) PulsoColors.ItemSelected else Color(0xFF222430), RoundedCornerShape(999.dp))
            .border(if (f) 1.5.dp else 1.dp, if (f) PulsoColors.BorderFocused else if (active) Color(0x44FFFFFF) else PulsoColors.BorderHairline, RoundedCornerShape(999.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontSize = 13.sp, fontWeight = if (f || active) FontWeight.Bold else FontWeight.Medium) }
}

private fun formatSearchNum(n: Long): String = when {
    n >= 100_000_000L -> String.format("%.1f亿", n / 100_000_000f)
    n >= 10_000L -> String.format("%.1fw", n / 10_000f)
    else -> n.toString()
}
