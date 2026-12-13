package com.poixtig.pulso.data.dedup

import com.poixtig.pulso.data.api.CookieHealth
import com.poixtig.pulso.data.api.DouyinFeedApi
import com.poixtig.pulso.data.api.DouyinSessionManager
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.api.FeedFetchDiagnostic
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.db.CachedFeedDao
import com.poixtig.pulso.data.db.CachedFeedEntity
import com.poixtig.pulso.data.db.WatchedAwemeDao
import com.poixtig.pulso.data.db.WatchedAwemeEntity
import com.poixtig.pulso.data.prefs.PulsoPreferences
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class ThreeLayerDedupEngine(
    private val feedApi: DouyinFeedApi,
    private val sessionManager: DouyinSessionManager,
    private val watchedDao: WatchedAwemeDao,
    private val cachedFeedDao: CachedFeedDao,
    private val preferences: PulsoPreferences
) {
    private val sessionSeenIds = ConcurrentHashMap.newKeySet<String>()
    private val refreshIndexByChannel = ConcurrentHashMap<FeedChannel, Int>()
    private var followCursor: Long = 0L
    private var followHasMore: Boolean = true
    private val _diagnostic = MutableStateFlow(FeedFetchDiagnostic())
    val diagnostic: StateFlow<FeedFetchDiagnostic> = _diagnostic.asStateFlow()

    fun observeWatchedCount(): Flow<Int> = watchedDao.observeCount()

    suspend fun loadColdStartCache(channel: FeedChannel): List<ShortVideoItem> {
        if (channel == FeedChannel.FOLLOW) return emptyList()
        val curVer = com.poixtig.pulso.BuildConfig.VERSION_CODE
        if (preferences.settings.value.lastVersionCode != curVer) {
            cachedFeedDao.clearAll()
            preferences.update { it.copy(lastVersionCode = curVer) }
            PulsoDiagnostics.log("Cache", "Version upgraded to code=$curVer, cleared stale CDN URL cache (kept watched_aweme & Cookie)")
            return emptyList()
        }
        val cutoff = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(20)
        cachedFeedDao.deleteExpired(cutoff)
        val cached = cachedFeedDao.getFreshForChannel(channel.key, cutoff)
        if (cached.isEmpty()) return emptyList()
        val watched = watchedDao.findExistingIds(cached.map { it.awemeId }).toHashSet()
        val landscapeOnly = preferences.settings.value.landscapeOnly
        return cached
            .filter { it.awemeId !in watched }
            .map { it.toDomain() }
            .filter { !landscapeOnly || it.width > it.height }
            .also { l -> l.forEach { sessionSeenIds.add(it.awemeId) } }
    }

    suspend fun purgeExpiredHistory(): Int {
        val days = preferences.settings.value.dedupRetentionDays.coerceIn(7, 90)
        return watchedDao.deleteExpired(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong()))
    }

    suspend fun clearUnseenCache() { cachedFeedDao.clearAll() }
              suspend fun clearAllHistory(): Int {
        sessionSeenIds.clear(); cachedFeedDao.clearAll(); return watchedDao.clearAll()
    }

    private var diversityCursor = 0
    private val diversityPool = listOf(
        FeedChannel.FOOD,
        FeedChannel.MUSIC,
        FeedChannel.ANIME,
        FeedChannel.GAME,
        FeedChannel.KNOWLEDGE,
        FeedChannel.MOVIE
    )

    fun resetPoolForManualRefresh(channel: FeedChannel) {
        // Reset session refresh_index back to 1 (pull_type=0) so Douyin serves a genuinely fresh feed!
        refreshIndexByChannel[channel] = 1
        preferences.update { it.copy(rollingRefreshSeed = 1) }
        if (channel == FeedChannel.FOLLOW) { followCursor = 0L; followHasMore = true }
    }

    suspend fun markWatched(awemeId: String, channel: FeedChannel, playMs: Long = 0L) {
        sessionSeenIds.add(awemeId)
        cachedFeedDao.deleteById(awemeId)
        watchedDao.upsert(WatchedAwemeEntity(awemeId, System.currentTimeMillis(), channel.key, playMs))
    }

    suspend fun fetchNextUniqueBatch(channel: FeedChannel): List<ShortVideoItem> {
        val settings = preferences.settings.value
        val collected = mutableListOf<ShortVideoItem>()
        var totalRaw = 0
        var landscapeSkipped = 0
        var attempts = 0
        var usedBridge = false
        // Session-local refresh_index starts at 1..50 (never drifts to 450+!)
        var currentIndex = (refreshIndexByChannel[channel] ?: 1).coerceIn(1, 50)
        val maxAttempts = if (settings.landscapeOnly) 3 else 2
        val timeBudgetMs = if (settings.landscapeOnly) 18_000L else 14_000L
        val startMs = System.currentTimeMillis()
        val targetMin = if (channel == FeedChannel.RECOMMEND) 1 else 2

        while (collected.size < targetMin && attempts < maxAttempts && (System.currentTimeMillis() - startMs) < timeBudgetMs) {
            if (attempts > 0) delay(350L)
            attempts++
            // Smart anti-repeat cross-pool mixing: if RECOMMEND attempt 1 had heavy duplicates, pull fresh diverse pool!
            val fetchChannel = if (channel == FeedChannel.RECOMMEND && attempts >= 2) {
                val pick = diversityPool[diversityCursor % diversityPool.size]
                diversityCursor++
                pick
            } else channel
            val fetchIdx = if (fetchChannel == channel) currentIndex else ((refreshIndexByChannel[fetchChannel] ?: 1).coerceIn(1, 20))
            val page = runCatching {
                feedApi.fetchFeedPage(
                    channel = fetchChannel,
                    refreshIndex = fetchIdx,
                    cursor = followCursor,
                    count = 12,
                    qualityPref = settings.qualityPref,
                    codecPref = settings.codecPref
                )
            }.getOrElse { err ->
                if (attempts == 1) throw err
                com.poixtig.pulso.data.api.RawFeedPage(emptyList(), null, false, false)
            }
            usedBridge = usedBridge || page.viaSigningBridge
            if (fetchChannel == channel) {
                currentIndex = if (currentIndex >= 40) 1 else currentIndex + 1
                refreshIndexByChannel[channel] = currentIndex
            } else {
                refreshIndexByChannel[fetchChannel] = if (fetchIdx >= 20) 1 else fetchIdx + 1
            }
            if (channel == FeedChannel.FOLLOW) {
                if (page.nextCursor != null && page.nextCursor != 0L) followCursor = page.nextCursor
                followHasMore = page.hasMore
            }
            if (page.items.isEmpty()) continue
            totalRaw += page.items.size

            val persistedSeen = watchedDao.findExistingIds(page.items.map { it.awemeId }).toHashSet()
            for (item in page.items) {
                if (settings.landscapeOnly && item.width <= item.height) {
                    landscapeSkipped++
                    continue
                }
                if (item.awemeId !in persistedSeen && item.awemeId !in sessionSeenIds) {
                    sessionSeenIds.add(item.awemeId)
                    collected.add(item)
                }
            }
            if (channel == FeedChannel.FOLLOW && !page.hasMore) break
        }

        if (sessionSeenIds.size > 5000) sessionSeenIds.clear()

        val delivered: List<ShortVideoItem> = if (channel == FeedChannel.RECOMMEND && !settings.landscapeOnly && collected.size > 1) {
            // Strong vertical-first Douyin experience: prioritize portrait videos & cap landscape to <= 20%
            val vertical = collected.filter { it.height >= it.width }
            val horizontal = collected.filter { it.width > it.height }
            if (vertical.isNotEmpty()) {
                val maxHoriz = maxOf(1, vertical.size / 4)
                val keptHoriz = horizontal.sortedByDescending { it.likeCount }.take(maxHoriz)
                val merged = ArrayList<ShortVideoItem>(vertical.size + keptHoriz.size)
                var hi = 0
                vertical.forEachIndexed { idx, v ->
                    merged.add(v)
                    if ((idx + 1) % 4 == 0 && hi < keptHoriz.size) merged.add(keptHoriz[hi++])
                }
                while (hi < keptHoriz.size) merged.add(keptHoriz[hi++])
                merged
            } else {
                horizontal
            }
        } else {
            collected
        }

        if (channel != FeedChannel.FOLLOW && delivered.isNotEmpty()) {
            val now = System.currentTimeMillis()
            cachedFeedDao.insertAll(delivered.map { CachedFeedEntity.fromDomain(it, channel.key, now) })
        }

        val dupRate = if (totalRaw > 0) (((totalRaw - collected.size - landscapeSkipped).coerceAtLeast(0).toFloat() / totalRaw) * 100f).toInt().coerceIn(0, 100) else 0
        val tag = if (usedBridge) "签名桥" else "直连"
        val msg = when {
            channel == FeedChannel.FOLLOW && delivered.isEmpty() && !followHasMore ->
                "关注的博主暂无更多新作品（按菜单键可切换推荐或刷新）"
            settings.landscapeOnly && delivered.isEmpty() && landscapeSkipped > 0 ->
                "已屏蔽 $landscapeSkipped 条竖屏视频，当前批次未找到横屏内容；按确认键继续加载，或关闭「仅看横屏」"
            delivered.isEmpty() && totalRaw > 0 ->
                "[$tag] 连续 $attempts 次拉取均命中去重池，按确认重试或刷新推荐池"
            delivered.isEmpty() ->
                "[$tag] 暂未拉取到新视频（可能是签名桥超时或风控），按确认键重试"
            else ->
                "[$tag] 过滤重复 $dupRate%${if (landscapeSkipped > 0) " · 屏蔽竖屏 $landscapeSkipped 条" else ""}，交付 ${delivered.size} 条"
        }
        _diagnostic.value = FeedFetchDiagnostic(
            channel, currentIndex, totalRaw, delivered.size, dupRate, attempts,
            if (settings.hasUserCookie) CookieHealth.VALID else CookieHealth.GUEST, msg
        )
        PulsoDiagnostics.log("Dedup", "ch=${channel.key} idx=$currentIndex raw=$totalRaw uniq=${delivered.size} vSkip=$landscapeSkipped dup=$dupRate% tries=$attempts")
        return delivered
    }

    suspend fun verifyRealAccount(webBridge: com.poixtig.pulso.data.api.DouyinWebBridge?): com.poixtig.pulso.data.api.AccountCheckResult {
        val res = sessionManager.verifyRealAccount(webBridge)
        _diagnostic.update { it.copy(cookieHealth = res.health) }
        return res
    }
    suspend fun ensureGuestTtwid(): String = runCatching { sessionManager.ensureTtwid() }.getOrDefault("")
    suspend fun refreshCookieHealth(): CookieHealth {
        val h = sessionManager.validateCookieHealth()
        _diagnostic.update { it.copy(cookieHealth = h) }
        return h
    }
}
