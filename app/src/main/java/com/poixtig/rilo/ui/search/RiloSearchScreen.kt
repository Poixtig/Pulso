package com.poixtig.rilo.ui.search

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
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
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.data.api.DouyinExploreApi
import com.poixtig.rilo.data.api.SearchUserItem
import com.poixtig.rilo.data.api.ShortVideoItem
import com.poixtig.rilo.data.prefs.VideoCodecPref
import com.poixtig.rilo.data.prefs.VideoQualityPref
import com.poixtig.rilo.ui.icons.HeartVectorIcon
import com.poixtig.rilo.ui.theme.LocalRiloPalette
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SearchTab(val label: String, val key: String) {
    GENERAL("综合", "general"),
    VIDEO("视频", "video"),
    USER("用户", "user")
}

private const val SEARCH_HISTORY_PREF = "rilo_search_history_v1"
private const val SEARCH_HISTORY_KEY = "items"

private fun loadSearchHistory(ctx: Context): List<String> {
    val raw = ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).getString(SEARCH_HISTORY_KEY, "").orEmpty()
    if (raw.isBlank()) return emptyList()
    return raw.split("\u001F").filter { it.isNotBlank() }.take(20)
}

private fun saveSearchHistory(ctx: Context, list: List<String>) {
    ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE)
        .edit()
        .putString(SEARCH_HISTORY_KEY, list.take(20).joinToString("\u001F"))
        .apply()
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloSearchScreen(
    qualityPref: VideoQualityPref,
    codecPref: VideoCodecPref,
    onSelectVideo: (List<ShortVideoItem>, Int, String) -> Unit,
    onSelectAuthor: (secUid: String, nickname: String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val app = remember { ctx.applicationContext as RiloApp }
    val scope = rememberCoroutineScope()
    val firstKeyFocus = remember { FocusRequester() }

    var query by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(SearchTab.GENERAL) }
    var history by remember { mutableStateOf(loadSearchHistory(ctx)) }
    var hotWords by remember { mutableStateOf<List<String>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var videoResults by remember { mutableStateOf<List<ShortVideoItem>>(emptyList()) }
    var userResults by remember { mutableStateOf<List<SearchUserItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var sugJob by remember { mutableStateOf<Job?>(null) }

    val voiceSupported = remember {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        ctx.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
    }

    fun executeSearch(kw: String, tab: SearchTab = activeTab) {
        val trimmed = kw.trim()
        if (trimmed.isBlank()) return
        query = trimmed
        activeTab = tab
        val nextHist = (listOf(trimmed) + history.filterNot { it == trimmed }).take(20)
        history = nextHist
        saveSearchHistory(ctx, nextHist)
        searchJob?.cancel()
        isSearching = true
        hasSearched = true
        searchError = null
        searchJob = scope.launch {
            if (tab == SearchTab.USER) {
                val res = DouyinExploreApi.searchUsers(app.httpClient, app.webBridge, app.sessionManager, trimmed, 0)
                userResults = res.users
                searchError = res.errorHint
                isSearching = false
            } else {
                val res = DouyinExploreApi.searchVideos(app.httpClient, app.webBridge, app.sessionManager, trimmed, 0, tab.key, qualityPref, codecPref)
                videoResults = res.items
                searchError = res.errorHint
                isSearching = false
            }
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty().trim()
            if (spoken.isNotBlank()) executeSearch(spoken)
        }
    }

    LaunchedEffect(Unit) {
        delay(60)
        runCatching { firstKeyFocus.requestFocus() }
        hotWords = DouyinExploreApi.fetchHotSearch(app.httpClient, app.sessionManager)
    }

    LaunchedEffect(query) {
        sugJob?.cancel()
        val q = query.trim()
        if (q.isBlank()) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        sugJob = scope.launch {
            delay(280L)
            suggestions = DouyinExploreApi.fetchSearchSuggest(app.httpClient, app.sessionManager, q)
        }
    }

    val keys = remember {
        listOf(
            "A", "B", "C", "D", "E", "F",
            "G", "H", "I", "J", "K", "L",
            "M", "N", "O", "P", "Q", "R",
            "S", "T", "U", "V", "W", "X",
            "Y", "Z", "1", "2", "3", "4",
            "5", "6", "7", "8", "9", "0"
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF50A0D12))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onDismiss(); true
                } else false
            }
            .padding(horizontal = 28.dp, vertical = 22.dp)
    ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            // Left Input Panel (35%)
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.35f)
                    .background(Color(0x14FFFFFF), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("搜索抖音", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("返回键退出", color = LocalRiloPalette.current.textMuted, fontSize = 11.sp)
                }

                // Input display bar
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0x22FFFFFF), RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (query.isBlank()) "输入拼音首字母、关键词或点击热搜" else query,
                        color = if (query.isBlank()) LocalRiloPalette.current.textMuted else Color.White,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Action row: Search / Backspace / Clear / Voice (if supported)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchKeyBtn("搜索", primary = true, modifier = Modifier.weight(1.3f).focusRequester(firstKeyFocus)) {
                        executeSearch(query)
                    }
                    SearchKeyBtn("退格", primary = false, modifier = Modifier.weight(1f)) {
                        if (query.isNotEmpty()) query = query.dropLast(1)
                    }
                    SearchKeyBtn("清空", primary = false, modifier = Modifier.weight(1f)) {
                        query = ""
                    }
                    if (voiceSupported) {
                        SearchKeyBtn("语音", primary = false, modifier = Modifier.weight(1f)) {
                            runCatching {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出想搜索的抖音内容")
                                }
                                voiceLauncher.launch(intent)
                            }
                        }
                    }
                }

                // Compact 6x6 TV Virtual Keyboard
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    keys.chunked(6).forEach { rowKeys ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            rowKeys.forEach { k ->
                                SearchKeyBtn(k, primary = false, modifier = Modifier.weight(1f), compact = true) {
                                    if (query.length < 32) query += k.lowercase()
                                }
                            }
                        }
                    }
                }

                // Live suggestions or History
                if (suggestions.isNotEmpty()) {
                    Text("猜你想搜", color = LocalRiloPalette.current.textSecondary, fontSize = 11.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suggestions.take(8)) { s ->
                            SearchTagChip(s) { executeSearch(s) }
                        }
                    }
                } else if (history.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("搜索历史", color = LocalRiloPalette.current.textSecondary, fontSize = 11.sp)
                        SearchTagChip("清空历史") {
                            history = emptyList()
                            saveSearchHistory(ctx, emptyList())
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(history.take(10)) { h ->
                            SearchTagChip(h) { executeSearch(h) }
                        }
                    }
                }
            }

            // Right Results / Hot Search Panel (65%)
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SearchTab.values().forEach { tab ->
                            val selected = activeTab == tab
                            SearchKeyBtn(tab.label, primary = selected, modifier = Modifier.width(74.dp)) {
                                activeTab = tab
                                if (query.isNotBlank()) executeSearch(query, tab)
                            }
                        }
                    }
                    if (isSearching) {
                        Text("搜索中...", color = LocalRiloPalette.current.textSecondary, fontSize = 13.sp)
                    } else if (hasSearched) {
                        val cnt = if (activeTab == SearchTab.USER) userResults.size else videoResults.size
                        Text("找到 $cnt 条结果", color = LocalRiloPalette.current.textSecondary, fontSize = 12.sp)
                    }
                }

                when {
                    !hasSearched -> {
                        Text("抖音热搜", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        if (hotWords.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("在左侧输入关键词，或按语音键直接搜索", color = LocalRiloPalette.current.textSecondary, fontSize = 14.sp)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(hotWords.take(12)) { idx, word ->
                                    SearchHotRow(rank = idx + 1, word = word) { executeSearch(word) }
                                }
                            }
                        }
                    }
                    isSearching -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("正在搜索「$query」...", color = LocalRiloPalette.current.textSecondary, fontSize = 15.sp)
                        }
                    }
                    activeTab == SearchTab.USER -> {
                        if (userResults.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(searchError ?: "未找到匹配用户", color = LocalRiloPalette.current.textSecondary, fontSize = 14.sp)
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                                listItemsIndexed(userResults, key = { i, u -> "${u.secUid}_$i" }) { _, u ->
                                    SearchUserCard(u) { onSelectAuthor(u.secUid, u.nickname) }
                                }
                            }
                        }
                    }
                    else -> {
                        if (videoResults.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(searchError ?: "未找到相关视频，试试换个关键词", color = LocalRiloPalette.current.textSecondary, fontSize = 14.sp)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(videoResults, key = { i, v -> "${v.awemeId}_$i" }, contentType = { _, _ -> "svideo" }) { idx, item ->
                                    SearchVideoCard(item) { onSelectVideo(videoResults, idx, "搜索：$query") }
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
private fun SearchKeyBtn(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val bg = when {
        f && primary -> RiloColors.CinemaRed
        f -> RiloColors.ItemFocusedWhite
        primary -> Color(0x44FE2C55)
        else -> Color(0x1EFFFFFF)
    }
    val fg = if (f && !primary) RiloColors.TextOnWhite else Color.White
    Box(
        modifier = modifier
            .height(if (compact) 30.dp else 34.dp)
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .background(bg, RoundedCornerShape(8.dp))
            .border(1.dp, if (f) Color.White else Color(0x22FFFFFF), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = if (compact) 12.sp else 13.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchTagChip(label: String, onClick: () -> Unit) {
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
            .background(if (f) RiloColors.ItemFocusedWhite else Color(0x22FFFFFF), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(label, color = if (f) RiloColors.TextOnWhite else Color(0xDDFFFFFF), fontSize = 11.sp, maxLines = 1)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchHotRow(rank: Int, word: String, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .background(if (f) RiloColors.ItemFocusedWhite else Color(0x16FFFFFF), RoundedCornerShape(10.dp))
            .border(1.dp, if (f) Color.White else Color(0x1CFFFFFF), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "$rank",
            color = if (rank <= 3) RiloColors.CinemaRed else if (f) RiloColors.TextOnWhite else LocalRiloPalette.current.textMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            word,
            color = if (f) RiloColors.TextOnWhite else Color.White,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchVideoCard(item: ShortVideoItem, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .background(if (f) Color(0x2EFFFFFF) else Color(0x14FFFFFF), RoundedCornerShape(10.dp))
            .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x1EFFFFFF), RoundedCornerShape(10.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.45f).clip(RoundedCornerShape(8.dp)).background(Color(0x22000000))) {
            if (item.coverUrl.isNotBlank()) {
                val coverReq = remember(item.coverUrl) {
                    ImageRequest.Builder(ctx).data(item.coverUrl).size(280, 200).crossfade(false)
                        .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build()
                }
                AsyncImage(
                    model = coverReq,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Row(
                Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                HeartVectorIcon(Color(0xFFFE2C55), filled = true, size = 10.dp)
                Text(formatSearchNum(item.likeCount), color = Color.White, fontSize = 10.sp)
            }
        }
        Text(
            item.desc.ifBlank { "@${item.authorName}" },
            color = Color.White,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp
        )
        Text("@${item.authorName}", color = LocalRiloPalette.current.textMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchUserCard(user: SearchUserItem, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .background(if (f) RiloColors.ItemFocusedWhite else Color(0x16FFFFFF), RoundedCornerShape(12.dp))
            .border(1.dp, if (f) Color.White else Color(0x20FFFFFF), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val avatarReq = remember(user.avatarUrl) {
            ImageRequest.Builder(ctx).data(user.avatarUrl).size(84, 84).crossfade(false)
                .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build()
        }
        AsyncImage(
            model = avatarReq,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(42.dp).clip(CircleShape).background(Color(0x22FFFFFF))
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(user.nickname.ifBlank { "抖音用户" }, color = if (f) RiloColors.TextOnWhite else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            val sub = buildString {
                if (user.followerCount > 0L) append("粉丝 ${formatSearchNum(user.followerCount)}")
                if (user.signature.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(user.signature)
                }
            }
            if (sub.isNotBlank()) {
                Text(sub, color = if (f) Color(0xFF444A54) else LocalRiloPalette.current.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("进入主页 ›", color = if (f) RiloColors.TextOnWhite else LocalRiloPalette.current.textSecondary, fontSize = 12.sp)
    }
}

private fun formatSearchNum(n: Long): String = when {
    n >= 100_000_000L -> String.format("%.1f亿", n / 100_000_000.0)
    n >= 10_000L -> String.format("%.1f万", n / 10_000.0)
    else -> n.toString()
}
