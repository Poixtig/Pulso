package com.poixtig.rilo.data.api

import android.util.LruCache

/**
 * Strict bounded in-memory LRU cache with TTL for 192MB Dalvik Heap safety.
 * Enables 0ms instant open for AuthorProfile, AuthorPost page-1, MixAweme page-1, and Danmaku segments.
 */
object RiloExploreCache {
    private data class Entry<T>(val value: T, val expireAtMs: Long)

    private const val PROFILE_TTL_MS = 10L * 60_000L
    private const val PAGE_TTL_MS = 6L * 60_000L
    private const val DANMAKU_TTL_MS = 10L * 60_000L

    private val profileCache = LruCache<String, Entry<AuthorProfileInfo>>(24)
    private val authorPageCache = LruCache<String, Entry<ExplorePageResult>>(16)
    private val mixPageCache = LruCache<String, Entry<ExplorePageResult>>(16)
    private val danmakuSegCache = LruCache<String, Entry<StreamDanmakuSegment>>(40)

    @Volatile var lastPrefetchMs: Long = 0L
    @Volatile var prefetchBackoffUntilMs: Long = 0L

    fun getProfile(secUid: String): AuthorProfileInfo? {
        val e = profileCache.get(secUid) ?: return null
        return if (System.currentTimeMillis() < e.expireAtMs) e.value else { profileCache.remove(secUid); null }
    }

    fun putProfile(secUid: String, info: AuthorProfileInfo) {
        if (secUid.isNotBlank()) profileCache.put(secUid, Entry(info, System.currentTimeMillis() + PROFILE_TTL_MS))
    }

    fun getAuthorPage0(secUid: String): ExplorePageResult? {
        val e = authorPageCache.get(secUid) ?: return null
        return if (System.currentTimeMillis() < e.expireAtMs) e.value else { authorPageCache.remove(secUid); null }
    }

    fun putAuthorPage0(secUid: String, page: ExplorePageResult) {
        if (secUid.isNotBlank() && page.items.isNotEmpty()) {
            authorPageCache.put(secUid, Entry(page, System.currentTimeMillis() + PAGE_TTL_MS))
        }
    }

    fun getMixPage0(mixId: String): ExplorePageResult? {
        val e = mixPageCache.get(mixId) ?: return null
        return if (System.currentTimeMillis() < e.expireAtMs) e.value else { mixPageCache.remove(mixId); null }
    }

    fun putMixPage0(mixId: String, page: ExplorePageResult) {
        if (mixId.isNotBlank() && page.items.isNotEmpty()) {
            mixPageCache.put(mixId, Entry(page, System.currentTimeMillis() + PAGE_TTL_MS))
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

    fun clearAll() {
        profileCache.evictAll()
        authorPageCache.evictAll()
        mixPageCache.evictAll()
        danmakuSegCache.evictAll()
    }
}
