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
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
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
import com.poixtig.pulso.data.pairing.PulsoLanSearchServer
import com.poixtig.pulso.ui.drawer.QrCodeCanvas
import com.poixtig.pulso.ui.theme.PulsoColors
import com.poixtig.pulso.ui.theme.pulsoTvOsGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    var localMatches by remember { mutableStateOf<List<String>>(emptyList()) }
    var nineKeyMode by remember { mutableStateOf(true) }
    var crossWheelKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    val crossWheelFocus = remember { FocusRequester() }
    var lastWheelDigit by remember { mutableStateOf("2") }
    val nineKeyFocusMap = remember { mutableMapOf<String, FocusRequester>() }
    val firstSuggestFocus = remember { FocusRequester() }
    val firstHotFocus = remember { FocusRequester() }
    var lanSearchUrl by remember { mutableStateOf<String?>(null) }
    val lanSearchServer = remember { PulsoLanSearchServer() }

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
        hotWords = DouyinExploreApi.fetchHotSearch(app.httpClient, app.sessionManager, app.webBridge)
    }

    LaunchedEffect(visible) {
        if (visible) {
            delay(75)
            if (showResults && !loading) {
                val ok = runCatching { (resultFocusMap[lastClickedVideoIdx] ?: firstResultFocus).requestFocus(); true }.getOrDefault(false)
                if (!ok) runCatching { firstResultFocus.requestFocus() }
            } else if (!showResults) {
                if (nineKeyMode) {
                    val ok = runCatching { nineKeyFocusMap[lastWheelDigit]?.requestFocus(); true }.getOrDefault(false)
                    if (!ok) runCatching { inputBoxFocus.requestFocus() }
                } else {
                    runCatching { inputBoxFocus.requestFocus() }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        lanSearchUrl = lanSearchServer.start(scope) { kw ->
            scope.launch {
                crossWheelKey = null
                query = kw
                runSearch(kw, SearchTab.VIDEO, SearchSortMode.DEFAULT)
            }
        }
        onDispose { lanSearchServer.stop() }
    }

    var wheelWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(crossWheelKey) {
        if (crossWheelKey != null) {
            wheelWasOpen = true
            delay(25)
            runCatching { crossWheelFocus.requestFocus() }
        } else if (wheelWasOpen && nineKeyMode && !showResults) {
            wheelWasOpen = false
            delay(25)
            runCatching { nineKeyFocusMap[lastWheelDigit]?.requestFocus() }
        }
    }

    LaunchedEffect(query) {
        if (query.isNotBlank()) errorMsg = null
        val clean = query.trim()
        if (clean.isBlank()) {
            localMatches = emptyList()
            suggestions = emptyList()
            return@LaunchedEffect
        }
        localMatches = withContext(Dispatchers.Default) {
            PulsoPinyinEngine.lookupCandidates(ctx, clean, 12)
        }
        delay(220L)
        val online = DouyinExploreApi.fetchSearchSuggest(app.httpClient, app.sessionManager, clean)
        suggestions = (online + localMatches).distinct().take(16)
    }

    BackHandler(enabled = true) {
        when {
            crossWheelKey != null -> crossWheelKey = null
            imeMode -> exitIme()
            showResults -> { showResults = false; scope.launch { delay(50); runCatching { searchBtnFocus.requestFocus() } } }
            else -> onDismiss()
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFF0E1017)).padding(22.dp)
    ) {
        if (!showResults) {
            // ================= STAGE 1: 3-Column Zero-Roundtrip TV Search (Cross-Wheel 9-Key | Initialism+Suggest | Phone QR) =================
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    Modifier.width(360.dp).fillMaxHeight()
                        .pulsoTvOsGlass(RoundedCornerShape(22.dp))
                        .padding(16.dp)
                ) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("搜索抖音", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            SearchPill(if (nineKeyMode) "切全键盘" else "切九宫格") {
                                crossWheelKey = null
                                nineKeyMode = !nineKeyMode
                            }
                        }

                        if (imeMode) {
                            Box(
                                Modifier.fillMaxWidth().background(Color(0xCC12141E), RoundedCornerShape(12.dp))
                                    .border(1.5.dp, PulsoColors.BorderFocused, RoundedCornerShape(12.dp))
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
                                    .background(if (bf) PulsoColors.ItemFocused else Color(0x991A1D29), RoundedCornerShape(12.dp))
                                    .border(if (bf) 1.5.dp else 1.dp, if (bf) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(12.dp))
                                    .onFocusChanged { bf = it.isFocused }.focusable()
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                            enterIme(); true
                                        } else false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    if (query.isBlank()) "输首字母、呼出输入法或右侧扫码" else query,
                                    color = if (query.isBlank()) Color(0x88FFFFFF) else Color.White,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SearchPill("搜索", active = true, modifier = Modifier.weight(1.1f).focusRequester(searchBtnFocus)) { runSearch() }
                            SearchPill("退格", modifier = Modifier.weight(0.9f)) { if (query.isNotEmpty()) query = query.dropLast(1) }
                            SearchPill("清空", modifier = Modifier.weight(0.9f)) { query = ""; errorMsg = null }
                        }
                        if (!errorMsg.isNullOrBlank()) {
                            Text(errorMsg!!, color = Color(0xFFFF6B81), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        if (nineKeyMode) {
                            val t9Rows = remember {
                                listOf(
                                    listOf("1" to "", "2" to "ABC", "3" to "DEF"),
                                    listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
                                    listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
                                    listOf("清空" to "", "0" to "", "退格" to "")
                                )
                            }
                            Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                t9Rows.forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        row.forEach { (digit, letters) ->
                                            val req = nineKeyFocusMap.getOrPut(digit) { FocusRequester() }
                                            Surface(
                                                onClick = {
                                                    when (digit) {
                                                        "清空" -> query = ""
                                                        "退格" -> if (query.isNotEmpty()) query = query.dropLast(1)
                                                        "1", "0" -> if (query.length < 32) query += digit
                                                        else -> {
                                                            lastWheelDigit = digit
                                                            crossWheelKey = digit to letters
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f).height(50.dp).focusRequester(req),
                                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(11.dp)),
                                                colors = ClickableSurfaceDefaults.colors(
                                                    containerColor = Color(0x88242838),
                                                    focusedContainerColor = Color(0xFFFE2C55),
                                                    pressedContainerColor = Color(0xFFFE2C55),
                                                    contentColor = Color.White,
                                                    focusedContentColor = Color.White
                                                ),
                                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)
                                            ) {
                                                Column(
                                                    Modifier.fillMaxSize(),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    Text(digit, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                                    if (letters.isNotBlank()) Text(letters, fontSize = 10.sp, color = Color(0xCCFFFFFF))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val qwertyRows = remember {
                                listOf(
                                    listOf("A", "B", "C", "D", "E", "F"),
                                    listOf("G", "H", "I", "J", "K", "L"),
                                    listOf("M", "N", "O", "P", "Q", "R"),
                                    listOf("S", "T", "U", "V", "W", "X"),
                                    listOf("Y", "Z", "1", "2", "3", "4"),
                                    listOf("5", "6", "7", "8", "9", "0")
                                )
                            }
                            Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                qwertyRows.forEach { rKeys ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        rKeys.forEach { k ->
                                            Surface(
                                                onClick = { if (query.length < 32) query += k },
                                                modifier = Modifier.weight(1f).height(34.dp),
                                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                                colors = ClickableSurfaceDefaults.colors(
                                                    containerColor = Color(0x88242838),
                                                    focusedContainerColor = Color(0xFFFE2C55),
                                                    pressedContainerColor = Color(0xFFFE2C55),
                                                    contentColor = Color.White,
                                                    focusedContentColor = Color.White
                                                ),
                                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
                                            ) {
                                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                    Text(k, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        SearchPill("返回视频流", modifier = Modifier.fillMaxWidth()) { onDismiss() }
                    }

                    val cw = crossWheelKey
                    if (cw != null) {
                        val (digit, letters) = cw
                        val lUp = letters.getOrNull(0)?.toString().orEmpty()
                        val lLeft = letters.getOrNull(1)?.toString().orEmpty()
                        val lRight = letters.getOrNull(2)?.toString().orEmpty()
                        val lDown = letters.getOrNull(3)?.toString().orEmpty()
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color(0xAA080A10), RoundedCornerShape(18.dp))
                                .focusRequester(crossWheelFocus)
                                .focusable()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown) {
                                        val picked = when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_UP -> lUp
                                            KeyEvent.KEYCODE_DPAD_LEFT -> lLeft
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> lRight
                                            KeyEvent.KEYCODE_DPAD_DOWN -> lDown
                                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> digit
                                            KeyEvent.KEYCODE_BACK -> { crossWheelKey = null; return@onPreviewKeyEvent true }
                                            else -> ""
                                        }
                                        if (picked.isNotBlank()) {
                                            if (query.length < 32) query += picked
                                            crossWheelKey = null
                                        }
                                        true
                                    } else false
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                Modifier
                                    .pulsoTvOsGlass(RoundedCornerShape(22.dp), focused = true)
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("方向键选字母 · 确认输 $digit", color = Color(0xBBFFFFFF), fontSize = 11.sp)
                                Box(Modifier.size(44.dp).background(Color(0xFFFE2C55), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                    Text(lUp, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(44.dp).background(Color(0xFFFE2C55), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                        Text(lLeft, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Box(Modifier.size(44.dp).background(Color(0x33FFFFFF), RoundedCornerShape(10.dp)).border(1.dp, Color.White, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                        Text(digit, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Box(Modifier.size(44.dp).background(Color(0xFFFE2C55), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                        Text(lRight, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (lDown.isNotBlank()) {
                                    Box(Modifier.size(44.dp).background(Color(0xFFFE2C55), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                        Text(lDown, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .pulsoTvOsGlass(RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val liveList = if (suggestions.isNotEmpty()) suggestions else localMatches
                    if (query.isNotBlank() && liveList.isNotEmpty()) {
                        Text("首字母 / 实时联想（点选直接搜索）", color = Color(0xFFFE2C55), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                            items(liveList.size) { i ->
                                val sg = liveList[i]
                                var f by remember { mutableStateOf(false) }
                                Row(
                                    Modifier.fillMaxWidth()
                                        .let { if (i == 0) it.focusRequester(firstSuggestFocus) else it }
                                        .background(if (f) Color(0xFFFE2C55) else Color(0x88242838), RoundedCornerShape(10.dp))
                                        .border(1.dp, if (f) Color.White else PulsoColors.BorderHairline, RoundedCornerShape(10.dp))
                                        .onFocusChanged { f = it.isFocused }.focusable()
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                                runSearch(sg, SearchTab.VIDEO, SearchSortMode.DEFAULT); true
                                            } else false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(sg, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("搜索 ›", color = if (f) Color.White else PulsoColors.TextMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    } else {
                        if (history.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("搜索历史", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Text("按菜单键删单条", color = PulsoColors.TextMuted, fontSize = 11.sp)
                                    }
                                    SearchPill("清空全部") { history = clearSearchHistory(ctx) }
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    items(history.size, key = { history[it] }) { i ->
                                        val hItem = history[i]
                                        var hfItem by remember { mutableStateOf(false) }
                                        Row(
                                            Modifier
                                                .background(if (hfItem) Color(0xFFFE2C55) else Color(0x88242838), RoundedCornerShape(999.dp))
                                                .border(if (hfItem) 1.5.dp else 1.dp, if (hfItem) Color.White else PulsoColors.BorderHairline, RoundedCornerShape(999.dp))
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
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(hItem, color = Color.White, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (hfItem) Text("×", color = Color.White, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                        Text("抖音热搜榜", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            items(hotWords.size) { i ->
                                val hw = hotWords[i]
                                var hf by remember { mutableStateOf(false) }
                                Row(
                                    Modifier.fillMaxWidth()
                                        .let { if (i == 0) it.focusRequester(firstHotFocus) else it }
                                        .background(if (hf) Color(0xFFFE2C55) else Color(0x88242838), RoundedCornerShape(10.dp))
                                        .border(1.dp, if (hf) Color.White else PulsoColors.BorderHairline, RoundedCornerShape(10.dp))
                                        .onFocusChanged { hf = it.isFocused }.focusable()
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                                runSearch(hw, SearchTab.VIDEO, SearchSortMode.DEFAULT); true
                                            } else false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("${i + 1}", color = if (hf) Color.White else if (i < 3) Color(0xFFFE2C55) else PulsoColors.TextMuted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(hw, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                Column(
                    Modifier.width(214.dp).fillMaxHeight()
                        .pulsoTvOsGlass(RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("手机扫码输入", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("微信 / 相机扫码\n语音或打字直达电视", color = PulsoColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
                    Spacer(Modifier.height(14.dp))
                    val url = lanSearchUrl
                    if (url != null) {
                        QrCodeCanvas(content = url, size = 152.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(url.removePrefix("http://"), color = PulsoColors.TextMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Box(
                            Modifier.size(152.dp).background(Color(0x55242838), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("未检测到局域网", color = PulsoColors.TextMuted, fontSize = 11.5.sp)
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
