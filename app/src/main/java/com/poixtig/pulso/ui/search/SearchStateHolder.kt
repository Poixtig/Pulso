package com.poixtig.pulso.ui.search

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.data.api.DouyinSearchApi
import com.poixtig.pulso.data.api.SearchUserItem
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

internal fun loadSearchHistory(ctx: Context): List<String> {
    val raw = ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).getString(SEARCH_HISTORY_KEY, "").orEmpty()
    return raw.split("\n").map { it.trim() }.filter { it.isNotBlank() }.take(10)
}

internal fun saveSearchHistory(ctx: Context, kw: String): List<String> {
    val next = (listOf(kw) + loadSearchHistory(ctx).filter { it != kw }).take(12)
    ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).edit().putString(SEARCH_HISTORY_KEY, next.joinToString("\n")).apply()
    return next
}

internal fun deleteSearchHistoryItem(ctx: Context, kw: String): List<String> {
    val next = loadSearchHistory(ctx).filter { it != kw }
    ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).edit().putString(SEARCH_HISTORY_KEY, next.joinToString("\n")).apply()
    return next
}

internal fun clearSearchHistory(ctx: Context): List<String> {
    ctx.getSharedPreferences(SEARCH_HISTORY_PREF, Context.MODE_PRIVATE).edit().remove(SEARCH_HISTORY_KEY).apply()
    return emptyList()
}

/**
 * Replaces trailing ASCII pinyin letters with the chosen Chinese candidate word,
 * preserving any already-committed Chinese prefix.
 */
internal fun applyPinyinCandidate(currentQuery: String, candidate: String): String {
    val trimmed = currentQuery.trimEnd()
    val cutIdx = trimmed.indexOfLast { it !in 'a'..'z' && it !in 'A'..'Z' }
    val prefix = if (cutIdx >= 0) trimmed.substring(0, cutIdx + 1) else ""
    return (prefix + candidate).take(32)
}

@Stable
internal class PulsoSearchState(
    private val ctx: Context,
    private val app: PulsoApp,
    private val scope: CoroutineScope,
    private val qualityPref: VideoQualityPref,
    private val codecPref: VideoCodecPref
) {
    var query by mutableStateOf("")
    var showResults by mutableStateOf(false)
    var activeTab by mutableStateOf(SearchTab.VIDEO)
    var activeSort by mutableStateOf(SearchSortMode.DEFAULT)
    var activeKw by mutableStateOf("")

    var history by mutableStateOf(loadSearchHistory(ctx))
    var hotWords by mutableStateOf<List<String>>(emptyList())
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var localMatches by mutableStateOf<List<String>>(emptyList())

    var videos by mutableStateOf<List<ShortVideoItem>>(emptyList())
    var users by mutableStateOf<List<SearchUserItem>>(emptyList())
    var nextOffset by mutableIntStateOf(0)
    var hasMore by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var errorMsg by mutableStateOf<String?>(null)
    var lastClickedVideoIdx by mutableIntStateOf(0)

    private var searchJob: Job? = null
    private var searchSeq: Int = 0

    fun removeHistory(kw: String) { history = deleteSearchHistoryItem(ctx, kw) }
    fun clearAllHistory() { history = clearSearchHistory(ctx) }

    fun runSearch(
        kwOverride: String? = null,
        tabOverride: SearchTab? = null,
        sortOverride: SearchSortMode? = null,
        onEmptyQuery: () -> Unit = {},
        onResultsReady: () -> Unit = {}
    ) {
        val kw = (kwOverride ?: query).trim()
        val tab = tabOverride ?: activeTab
        val sort = sortOverride ?: activeSort
        if (kw.isBlank()) {
            PulsoDiagnostics.log("Search", "trigger skipped: empty query")
            errorMsg = "请先输入关键词，或点击右侧实时热搜词"
            onEmptyQuery()
            return
        }
        PulsoDiagnostics.log("Search", "trigger kw=$kw tab=${tab.key} sort=${sort.code}")
        query = kw; activeKw = kw; activeTab = tab; activeSort = sort
        showResults = true
        history = saveSearchHistory(ctx, kw)
        searchJob?.cancel()
        val reqSeq = ++searchSeq
        loading = true; loadingMore = false; errorMsg = null; nextOffset = 0; hasMore = false
        searchJob = scope.launch {
            try {
                if (tab == SearchTab.USER) {
                    val r = withTimeoutOrNull(9_000L) {
                        DouyinSearchApi.searchUsers(app.httpClient, app.webBridge, app.sessionManager, kw, 0)
                    }
                    if (reqSeq != searchSeq) return@launch
                    if (r == null) {
                        PulsoDiagnostics.log("Search", "ui timeout 9s tab=user kw=$kw")
                        users = emptyList(); errorMsg = "搜索请求超时，请重试"
                    } else {
                        users = r.users
                        nextOffset = r.nextCursor
                        hasMore = r.hasMore
                        errorMsg = r.errorHint ?: if (r.users.isEmpty()) "未找到相关博主" else null
                    }
                } else {
                    val r = withTimeoutOrNull(9_000L) {
                        DouyinSearchApi.searchVideos(app.httpClient, app.webBridge, app.sessionManager, kw, 0, tab.key, sort.code, qualityPref, codecPref)
                    }
                    if (reqSeq != searchSeq) return@launch
                    if (r == null) {
                        PulsoDiagnostics.log("Search", "ui timeout 9s tab=${tab.key} kw=$kw")
                        videos = emptyList(); errorMsg = "搜索请求超时，请重试"
                    } else {
                        videos = r.items
                        nextOffset = r.nextCursor.toInt()
                        hasMore = r.hasMore && r.items.isNotEmpty()
                        errorMsg = r.errorHint ?: if (r.items.isEmpty()) "未找到相关视频" else null
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (reqSeq == searchSeq) {
                    PulsoDiagnostics.log("Search", "ui err ${e.javaClass.simpleName}: ${e.message?.take(60)}")
                    errorMsg = "搜索异常：${e.message?.take(40) ?: "请重试"}"
                }
            } finally {
                if (reqSeq == searchSeq) loading = false
            }
            if (reqSeq == searchSeq) {
                delay(70)
                onResultsReady()
            }
        }
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore || activeKw.isBlank()) return
        loadingMore = true
        val targetKw = activeKw; val targetTab = activeTab; val targetSort = activeSort; val off = nextOffset
        val reqSeq = searchSeq
        scope.launch {
            try {
                if (targetTab == SearchTab.USER) {
                    val r = DouyinSearchApi.searchUsers(app.httpClient, app.webBridge, app.sessionManager, targetKw, off)
                    if (reqSeq == searchSeq && activeKw == targetKw && activeTab == targetTab) {
                        val seen = users.map { it.secUid }.toHashSet()
                        val fresh = r.users.filter { it.secUid !in seen }
                        users = users + fresh
                        nextOffset = r.nextCursor
                        hasMore = r.hasMore && fresh.isNotEmpty()
                    }
                } else {
                    val r = DouyinSearchApi.searchVideos(app.httpClient, app.webBridge, app.sessionManager, targetKw, off, targetTab.key, targetSort.code, qualityPref, codecPref)
                    if (reqSeq == searchSeq && activeKw == targetKw && activeTab == targetTab) {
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
}
