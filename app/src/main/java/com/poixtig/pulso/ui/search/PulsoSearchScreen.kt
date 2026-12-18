package com.poixtig.pulso.ui.search

import android.content.Context
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.brand.PulsoMiniLoader
import com.poixtig.pulso.data.api.DouyinSearchApi
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.pairing.PulsoLanSearchServer
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.ui.drawer.QrCodeCanvas
import com.poixtig.pulso.ui.theme.PulsoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PulsoSearchScreen(
    visible: Boolean = true,
    qualityPref: VideoQualityPref,
    codecPref: VideoCodecPref,
    hoistedState: PulsoSearchState? = null,
    onSelectVideo: (List<ShortVideoItem>, Int, String) -> Unit,
    onSelectAuthor: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    val app = remember(ctx) { ctx.applicationContext as PulsoApp }
    val scope = rememberCoroutineScope()
    val state = hoistedState ?: remember(qualityPref, codecPref) { PulsoSearchState(ctx, app, scope, qualityPref, codecPref) }
    LaunchedEffect(qualityPref, codecPref) {
        state.qualityPref = qualityPref
        state.codecPref = codecPref
    }

    val searchBtnFocus = remember { FocusRequester() }
    val inputBoxFocus = remember { FocusRequester() }
    val imeFocus = remember { FocusRequester() }
    val firstResultFocus = remember { FocusRequester() }
    val resultFocusMap = remember { mutableMapOf<Int, FocusRequester>() }
    val gridState = rememberLazyGridState()

    var imeMode by remember { mutableStateOf(false) }
    var nineKeyMode by remember { mutableStateOf(true) }
    var crossWheelKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    val crossWheelFocus = remember { FocusRequester() }
    var lastWheelDigit by remember { mutableStateOf("2") }
    val nineKeyFocusMap = remember { mutableMapOf<String, FocusRequester>() }
    val firstSuggestFocus = remember { FocusRequester() }
    val firstHotFocus = remember { FocusRequester() }
    var lanSearchUrl by remember { mutableStateOf<String?>(null) }
    val lanSearchServer = remember { PulsoLanSearchServer() }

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

    fun triggerSearch(kw: String? = null, tab: SearchTab? = null, sort: SearchSortMode? = null) {
        imeMode = false
        keyboard?.hide()
        state.runSearch(
            kwOverride = kw,
            tabOverride = tab,
            sortOverride = sort,
            onEmptyQuery = { runCatching { inputBoxFocus.requestFocus() } },
            onResultsReady = { runCatching { firstResultFocus.requestFocus() } }
        )
    }

    val nearBottom by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = gridState.layoutInfo.totalItemsCount
            total > 0 && last >= total - 6
        }
    }
    LaunchedEffect(nearBottom, state.videos.size, state.users.size) {
        if (state.showResults && nearBottom) state.loadMore()
    }
    LaunchedEffect(state.showResults, state.activeKw) {
        if (!state.showResults) resultFocusMap.clear()
    }

    LaunchedEffect(visible) {
        if (visible) {
            launch(Dispatchers.IO) {
                val ck = app.sessionManager.buildEffectiveCookieHeader()
                runCatching { app.webBridge.ensureWarmedUp(ck) }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (state.hotWords.isEmpty()) {
            state.hotWords = DouyinSearchApi.fetchHotSearch(app.httpClient, app.sessionManager, app.webBridge)
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            delay(75)
            if (state.showResults && !state.loading) {
                val ok = runCatching { (resultFocusMap[state.lastClickedVideoIdx] ?: firstResultFocus).requestFocus(); true }.getOrDefault(false)
                if (!ok) runCatching { firstResultFocus.requestFocus() }
            } else if (!state.showResults) {
                if (state.hotWords.isNotEmpty()) {
                    val ok = runCatching { firstHotFocus.requestFocus(); true }.getOrDefault(false)
                    if (!ok) runCatching { if (nineKeyMode) nineKeyFocusMap[lastWheelDigit]?.requestFocus() else inputBoxFocus.requestFocus() }
                } else if (nineKeyMode) {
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
                state.query = kw
                triggerSearch(kw, SearchTab.VIDEO, SearchSortMode.DEFAULT)
            }
        }
        onDispose { lanSearchServer.stop() }
    }

    var wheelWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(crossWheelKey) {
        if (crossWheelKey != null) {
            wheelWasOpen = true
        } else if (wheelWasOpen && nineKeyMode && !state.showResults) {
            wheelWasOpen = false
            delay(25)
            runCatching { nineKeyFocusMap[lastWheelDigit]?.requestFocus() }
        }
    }

    LaunchedEffect(state.query) {
        if (state.query.isNotBlank()) state.errorMsg = null
        val clean = state.query.trim()
        if (clean.isBlank()) {
            state.localMatches = emptyList()
            state.suggestions = emptyList()
            return@LaunchedEffect
        }
        state.localMatches = withContext(Dispatchers.Default) {
            PulsoPinyinEngine.lookupCandidates(ctx, clean, 12)
        }
        delay(220L)
        val online = DouyinSearchApi.fetchSearchSuggest(app.httpClient, app.sessionManager, clean)
        state.suggestions = (online + state.localMatches).distinct().take(16)
    }

    BackHandler(enabled = true) {
        when {
            crossWheelKey != null -> crossWheelKey = null
            imeMode -> exitIme()
            state.showResults -> {
                state.showResults = false
                scope.launch { delay(50); runCatching { searchBtnFocus.requestFocus() } }
            }
            else -> onDismiss()
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0A0C12)).padding(22.dp)) {
        AnimatedContent(
            targetState = state.showResults,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "pulso_search_stage"
        ) { showingResults ->
            if (!showingResults) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvKeyboardPanel(
                        query = state.query,
                        errorMsg = state.errorMsg,
                        pinyinCandidates = state.localMatches,
                        imeMode = imeMode,
                        nineKeyMode = nineKeyMode,
                        crossWheelKey = crossWheelKey,
                        lastWheelDigit = lastWheelDigit,
                        searchBtnFocus = searchBtnFocus,
                        inputBoxFocus = inputBoxFocus,
                        imeFocus = imeFocus,
                        crossWheelFocus = crossWheelFocus,
                        nineKeyFocusMap = nineKeyFocusMap,
                        onQueryChange = { state.query = it; if (it.isBlank()) state.errorMsg = null },
                        onToggleNineKey = { crossWheelKey = null; nineKeyMode = !nineKeyMode },
                        onEnterIme = { enterIme() },
                        onRunSearch = { triggerSearch() },
                        onOpenCrossWheel = { d, l -> lastWheelDigit = d; crossWheelKey = d to l },
                        onCloseCrossWheel = { crossWheelKey = null },
                        onCommitCandidate = { word -> state.query = applyPinyinCandidate(state.query, word) },
                        onDismiss = onDismiss
                    )

                    SearchDiscoverColumn(
                        query = state.query,
                        suggestions = state.suggestions,
                        localMatches = state.localMatches,
                        history = state.history,
                        hotWords = state.hotWords,
                        firstSuggestFocus = firstSuggestFocus,
                        firstHotFocus = firstHotFocus,
                        onPickWord = { kw -> triggerSearch(kw, SearchTab.VIDEO, SearchSortMode.DEFAULT) },
                        onDeleteHistory = { state.removeHistory(it) },
                        onClearHistory = { state.clearAllHistory() },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )

                    SearchLanQrColumn(lanSearchUrl = lanSearchUrl)
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Color(0xEB12141B), RoundedCornerShape(16.dp))
                            .border(0.75.dp, Color(0x1EFFFFFF), RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SearchPill("← 修改搜索") {
                                state.showResults = false
                                scope.launch { delay(50); runCatching { searchBtnFocus.requestFocus() } }
                            }
                            Text("「${state.activeKw}」", color = Color(0xFFE4E7EE), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            SearchTab.entries.forEach { t ->
                                SearchPill(t.label, active = (state.activeTab == t)) {
                                    if (state.activeTab != t) triggerSearch(state.activeKw, t, state.activeSort)
                                }
                            }
                        }
                        if (state.activeTab != SearchTab.USER) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SearchSortMode.entries.forEach { s ->
                                    SearchPill(s.label, active = (state.activeSort == s)) {
                                        if (state.activeSort != s) triggerSearch(state.activeKw, state.activeTab, s)
                                    }
                                }
                            }
                        }
                    }

                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { PulsoMiniLoader(size = 38.dp) }
                            state.errorMsg != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(state.errorMsg!!, color = Color(0xAAFFFFFF), fontSize = 15.sp)
                            }
                            state.activeTab == SearchTab.USER -> LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(4.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(state.users, key = { i, u -> "${u.secUid}_$i" }) { idx, u ->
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
                                itemsIndexed(state.videos, key = { i, v -> "${v.awemeId}_$i" }) { idx, item ->
                                    val itemFocus = remember(idx) { resultFocusMap.getOrPut(idx) { FocusRequester() } }
                                    val mod = if (idx == 0) Modifier.focusRequester(firstResultFocus).focusRequester(itemFocus) else Modifier.focusRequester(itemFocus)
                                    SearchVideoCard(item, mod) {
                                        state.lastClickedVideoIdx = idx
                                        onSelectVideo(state.videos, idx, "搜索 · ${state.activeKw}")
                                    }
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
private fun SearchDiscoverColumn(
    query: String,
    suggestions: List<String>,
    localMatches: List<String>,
    history: List<String>,
    hotWords: List<String>,
    firstSuggestFocus: FocusRequester,
    firstHotFocus: FocusRequester,
    onPickWord: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .background(Color(0xEB12141B), RoundedCornerShape(24.dp))
            .border(0.75.dp, Color(0x1EFFFFFF), RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val liveList = if (suggestions.isNotEmpty()) suggestions else localMatches
        if (query.isNotBlank() && liveList.isNotEmpty()) {
            Text("实时联想（点选直接搜索）", color = Color(0xCCFFFFFF), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                items(liveList.size) { i ->
                    val sg = liveList[i]
                    SearchListRow(
                        label = sg,
                        trailing = "搜索 ›",
                        modifier = if (i == 0) Modifier.focusRequester(firstSuggestFocus) else Modifier
                    ) { onPickWord(sg) }
                }
            }
        } else {
            if (history.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("搜索历史", color = Color(0xFFE4E7EE), fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("菜单键删单条", color = PulsoColors.TextMuted, fontSize = 13.sp)
                        }
                        SearchPill("清空全部") { onClearHistory() }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(history.size, key = { history[it] }) { i ->
                            val hItem = history[i]
                            var hf by remember { mutableStateOf(false) }
                            Row(
                                Modifier
                                    .background(if (hf) Color(0xFFD8DDE6) else Color(0x16FFFFFF), RoundedCornerShape(999.dp))
                                    .onFocusChanged { hf = it.isFocused }.focusable()
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0) {
                                            when (ev.nativeKeyEvent.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { onPickWord(hItem); true }
                                                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL -> { onDeleteHistory(hItem); true }
                                                else -> false
                                            }
                                        } else false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(hItem, color = if (hf) Color(0xFF0E1015) else Color(0xFFE4E7EE), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (hf) Text("×", color = Color(0xFF4A5060), fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            Text("抖音热搜榜", color = Color(0xFFE4E7EE), fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                items(hotWords.size) { i ->
                    val hw = hotWords[i]
                    SearchListRow(
                        label = hw,
                        rank = i + 1,
                        modifier = if (i == 0) Modifier.focusRequester(firstHotFocus) else Modifier
                    ) { onPickWord(hw) }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchListRow(
    label: String,
    rank: Int? = null,
    trailing: String = "",
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.02f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "slr_sc")
    Row(
        modifier.fillMaxWidth()
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .background(if (f) Color(0xFFD8DDE6) else Color(0x12FFFFFF), RoundedCornerShape(10.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (rank != null) {
            Text(
                "$rank",
                color = if (f) Color(0xFF0E1015) else if (rank <= 3) Color(0xFFFF6B81) else PulsoColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        Text(
            label,
            color = if (f) Color(0xFF0E1015) else Color(0xFFE4E7EE),
            fontSize = 13.5.sp,
            fontWeight = if (f) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing.isNotBlank()) {
            Text(trailing, color = if (f) Color(0xFF4A5060) else PulsoColors.TextMuted, fontSize = 13.sp)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchLanQrColumn(lanSearchUrl: String?) {
    Column(
        Modifier.width(214.dp).fillMaxHeight()
            .background(Color(0xEB12141B), RoundedCornerShape(24.dp))
            .border(0.75.dp, Color(0x1EFFFFFF), RoundedCornerShape(24.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("手机扫码输入", color = Color(0xFFE4E7EE), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("微信 / 相机扫码\n语音或打字直达电视", color = PulsoColors.TextSecondary, fontSize = 13.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(14.dp))
        if (lanSearchUrl != null) {
            QrCodeCanvas(content = lanSearchUrl, size = 152.dp)
            Spacer(Modifier.height(10.dp))
            Text(lanSearchUrl.removePrefix("http://"), color = PulsoColors.TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Box(
                Modifier.size(152.dp).background(Color(0x18FFFFFF), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("未检测到局域网", color = PulsoColors.TextMuted, fontSize = 13.sp)
            }
        }
    }
}
