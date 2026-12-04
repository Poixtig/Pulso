package com.poixtig.rilo.data.dedup

import com.poixtig.rilo.data.api.CookieHealth
import com.poixtig.rilo.data.api.DouyinFeedApi
import com.poixtig.rilo.data.api.DouyinSessionManager
import com.poixtig.rilo.data.api.FeedChannel
import com.poixtig.rilo.data.api.FeedFetchDiagnostic
import com.poixtig.rilo.data.api.ShortVideoItem
import com.poixtig.rilo.data.db.CachedFeedDao
import com.poixtig.rilo.data.db.CachedFeedEntity
import com.poixtig.rilo.data.db.WatchedAwemeDao
import com.poixtig.rilo.data.db.WatchedAwemeEntity
import com.poixtig.rilo.data.prefs.RiloPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.TimeUnit

class ThreeLayerDedupEngine(
    private val feedApi: DouyinFeedApi,
    private val sessionManager: DouyinSessionManager,
    private val watchedDao: WatchedAwemeDao,
    private val cachedFeedDao: CachedFeedDao,
    private val preferences: RiloPreferences
) {
    private val sessionSeenIds = LinkedHashSet<String>()
    private val refreshIndexByChannel = mutableMapOf<FeedChannel, Int>()
    private var followCursor: Long = 0L
    private val _diagnostic = MutableStateFlow(FeedFetchDiagnostic())
    val diagnostic: StateFlow<FeedFetchDiagnostic> = _diagnostic.asStateFlow()

    fun observeWatchedCount(): Flow<Int> = watchedDao.observeCount()

    suspend fun loadColdStartCache(channel: FeedChannel): List<ShortVideoItem> {
        if (channel == FeedChannel.FOLLOW) return emptyList()
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(12)
        cachedFeedDao.deleteExpired(cutoff)
        val cached = cachedFeedDao.getFreshForChannel(channel.key, cutoff)
        if (cached.isEmpty()) return emptyList()
        val watched = watchedDao.findExistingIds(cached.map { it.awemeId }).toHashSet()
        return cached.filter { it.awemeId !in watched }.map { it.toDomain() }
            .also { l -> l.forEach { sessionSeenIds.add(it.awemeId) } }
    }

    suspend fun purgeExpiredHistory(): Int {
        val days = preferences.settings.value.dedupRetentionDays.coerceIn(7, 90)
        return watchedDao.deleteExpired(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong()))
    }

    suspend fun clearAllHistory(): Int {
        sessionSeenIds.clear(); cachedFeedDao.clearAll(); return watchedDao.clearAll()
    }

    fun resetPoolForManualRefresh(channel: FeedChannel) {
        val nextSeed = (preferences.settings.value.rollingRefreshSeed + 1).coerceAtLeast(1)
        preferences.update { it.copy(rollingRefreshSeed = nextSeed) }
        refreshIndexByChannel[channel] = nextSeed
        if (channel == FeedChannel.FOLLOW) followCursor = 0L
    }

    suspend fun markWatched(awemeId: String, channel: FeedChannel, playMs: Long = 0L) {
        sessionSeenIds.add(awemeId)
        cachedFeedDao.deleteById(awemeId)
        watchedDao.upsert(WatchedAwemeEntity(awemeId, System.currentTimeMillis(), channel.key, playMs))
    }

    suspend fun fetchNextUniqueBatch(channel: FeedChannel): List<ShortVideoItem> {
        val settings = preferences.settings.value
        val collected = mutableListOf<ShortVideoItem>()
        var totalRaw = 0; var attempts = 0; var usedBridge = false
        var currentIndex = refreshIndexByChannel[channel] ?: settings.rollingRefreshSeed

        val startMs = System.currentTimeMillis()
                  while (collected.size < 3 && attempts < 3 && (System.currentTimeMillis() - startMs) < 12_000L) {
            attempts++
            val page = feedApi.fetchFeedPage(channel, currentIndex, followCursor, 12, settings.preferH264, settings.prefer1080pCap)
            usedBridge = usedBridge || page.viaSigningBridge
            currentIndex++; refreshIndexByChannel[channel] = currentIndex
            preferences.update { it.copy(rollingRefreshSeed = currentIndex) }
            if (channel == FeedChannel.FOLLOW && page.nextCursor != null) followCursor = page.nextCursor
            if (page.items.isEmpty()) break
            totalRaw += page.items.size
            val persistedSeen = watchedDao.findExistingIds(page.items.map { it.awemeId }).toHashSet()
            for (item in page.items) {
                if (item.awemeId !in persistedSeen && item.awemeId !in sessionSeenIds) {
                    sessionSeenIds.add(item.awemeId); collected.add(item)
                }
            }
            if (channel == FeedChannel.FOLLOW && !page.hasMore) break
        }

        if (channel != FeedChannel.FOLLOW && collected.isNotEmpty()) {
            val now = System.currentTimeMillis()
            cachedFeedDao.insertAll(collected.map { CachedFeedEntity.fromDomain(it, channel.key, now) })
        }

        val dupRate = if (totalRaw > 0) (((totalRaw - collected.size).toFloat() / totalRaw) * 100f).toInt().coerceIn(0, 100) else 0
        val tag = if (usedBridge) "签名桥" else "直连"
        val msg = if (collected.isEmpty() && totalRaw > 0) "[$tag] 连续 $attempts 次拉取均命中去重池，建议刷新推荐池或扫码更新 Cookie"
            else "[$tag] 过滤重复 $dupRate%，交付 ${collected.size} 条未看视频"
        _diagnostic.value = FeedFetchDiagnostic(channel, currentIndex, totalRaw, collected.size, dupRate, attempts,
            if (settings.hasUserCookie) CookieHealth.VALID else CookieHealth.GUEST, msg)
        com.poixtig.rilo.diag.RiloDiagnostics.log("Dedup", "ch=${channel.key} idx=$currentIndex raw=$totalRaw uniq=${collected.size} dup=$dupRate% tries=$attempts")
                  return collected
    }

    suspend fun refreshCookieHealth(): CookieHealth {
        val h = sessionManager.validateCookieHealth()
        _diagnostic.value = _diagnostic.value.copy(cookieHealth = h)
        return h
    }
}
