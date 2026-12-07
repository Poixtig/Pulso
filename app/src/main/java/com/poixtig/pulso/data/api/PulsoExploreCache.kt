package com.poixtig.pulso.data.api

import android.util.LruCache

data class CachedExploreList(
    val items: List<ShortVideoItem>,
    val nextCursor: Long,
    val hasMore: Boolean,
    val isFullyLoaded: Boolean
)

/**
 * Strict bounded in-memory LRU cache with TTL for 192MB Dalvik Heap safety.
 * Stores cumulative multi-page Author/Mix lists (items + nextCursor + hasMore + isFullyLoaded)
 * so re-entering a loaded author triggers ZERO redundant network requests.
 */
object PulsoExploreCache {
    private data class Entry<T>(val value: T, val expireAtMs: Long)

    private const val PROFILE_TTL_MS = 10L * 60_000L
    private const val PAGE_TTL_MS = 10L * 60_000L
    private const val DANMAKU_TTL_MS = 10L * 60_000L

    private val profileCache = LruCache<String, Entry<AuthorProfileInfo>>(24)
    private val authorListCache = LruCache<String, Entry<CachedExploreList>>(16)
    private val mixListCache = LruCache<String, Entry<CachedExploreList>>(16)
    private val danmakuSegCache = LruCache<String, Entry<StreamDanmakuSegment>>(40)
    private val commentsPage0Cache = LruCache<String, Entry<StreamRichCommentsPage>>(8)

    @Volatile var lastPrefetchMs: Long = 0L
    @Volatile var prefetchBackoffUntilMs: Long = 0L

    fun getProfile(secUid: String): AuthorProfileInfo? {
        val e = profileCache.get(secUid) ?: return null
        return if (System.currentTimeMillis() < e.expireAtMs) e.value else { profileCache.remove(secUid); null }
    }

    fun putProfile(secUid: String, info: AuthorProfileInfo) {
        if (secUid.isNotBlank()) profileCache.put(secUid, Entry(info, System.currentTimeMillis() + PROFILE_TTL_MS))
    }

    fun getAuthorList(secUid: String): CachedExploreList? {
        val e = authorListCache.get(secUid) ?: return null
        return if (System.currentTimeMillis() < e.expireAtMs) e.value else { authorListCache.remove(secUid); null }
    }

    fun putAuthorList(secUid: String, items: List<ShortVideoItem>, nextCursor: Long, hasMore: Boolean) {
        if (secUid.isNotBlank() && items.isNotEmpty()) {
            authorListCache.put(
                secUid,
                Entry(CachedExploreList(items, nextCursor, hasMore, !hasMore), System.currentTimeMillis() + PAGE_TTL_MS)
            )
        }
    }

    fun getMixList(mixId: String): CachedExploreList? {
        val e = mixListCache.get(mixId) ?: return null
        return if (System.currentTimeMillis() < e.expireAtMs) e.value else { mixListCache.remove(mixId); null }
    }

    fun putMixList(mixId: String, items: List<ShortVideoItem>, nextCursor: Long, hasMore: Boolean) {
        if (mixId.isNotBlank() && items.isNotEmpty()) {
            mixListCache.put(
                mixId,
                Entry(CachedExploreList(items, nextCursor, hasMore, !hasMore), System.currentTimeMillis() + PAGE_TTL_MS)
            )
        }
    }

    fun getDanmakuSeg(awemeId: String, segIdx: Int): StreamDanmakuSegment? {
        val key = "${awemeId}:$segIdx"
        val e = danmakuSegCache.get(key) ?: return null
        return if (System.currentTimeMillis() < e.expireAtMs) e.value else { danmakuSegCache.remove(key); null }
    }

    fun putDanmakuSeg(awemeId: String, segIdx: Int, seg: StreamDanmakuSegment) {
        if (awemeId.isNotBlank() && seg.statusCode == 0) {
            danmakuSegCache.put("${awemeId}:$segIdx", Entry(seg, System.currentTimeMillis() + DANMAKU_TTL_MS))
        }
    }

    fun getCommentsPage0(awemeId: String): StreamRichCommentsPage? {
        val e = commentsPage0Cache.get(awemeId) ?: return null
        return if (System.currentTimeMillis() < e.expireAtMs) e.value else { commentsPage0Cache.remove(awemeId); null }
    }

    fun putCommentsPage0(awemeId: String, page: StreamRichCommentsPage) {
        if (awemeId.isNotBlank() && page.statusCode == 0) {
            commentsPage0Cache.put(awemeId, Entry(page, System.currentTimeMillis() + PAGE_TTL_MS))
        }
    }

    fun clearAll() {
        profileCache.evictAll()
        authorListCache.evictAll()
        mixListCache.evictAll()
        danmakuSegCache.evictAll()
        commentsPage0Cache.evictAll()
    }
}
