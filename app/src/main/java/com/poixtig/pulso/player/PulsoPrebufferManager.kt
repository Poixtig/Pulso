package com.poixtig.pulso.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

@OptIn(UnstableApi::class)
object PulsoCacheHolder {
    @Volatile private var cache: SimpleCache? = null
    fun get(context: Context, maxBytes: Long = 512L * 1024 * 1024): SimpleCache =
        cache ?: synchronized(this) {
            cache ?: SimpleCache(
                File(context.applicationContext.cacheDir, "pulso_media_cache"),
                LeastRecentlyUsedCacheEvictor(maxBytes),
                StandaloneDatabaseProvider(context.applicationContext)
            ).also { cache = it }
        }
    fun release() { synchronized(this) { runCatching { cache?.release() }; cache = null } }
}


@OptIn(UnstableApi::class)
class FeedPrebufferManager(
    private val cacheDataSourceFactory: CacheDataSource.Factory,
    private val scope: CoroutineScope
) {
    companion object {
        fun cacheKeyFor(url: String): String = runCatching {
            val u = Uri.parse(url)
            val vid = u.getQueryParameter("video_id")
            if (!vid.isNullOrBlank()) "dy_$vid" else (u.path?.takeIf { it.length > 8 } ?: url)
        }.getOrDefault(url)
    }
    private var activeJob: Job? = null
    @Volatile private var activeWriter: CacheWriter? = null
    @Volatile private var activeKey: String? = null
    private var lastBatchKey: String? = null
    @Volatile private var userCancelled: Boolean = false
    private val cachedKeys = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    private val expired403Keys = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    private val inFlightKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun isCached(url: String?): Boolean = !url.isNullOrBlank() && cachedKeys.contains(cacheKeyFor(url))
    fun isExpired403(url: String?): Boolean = !url.isNullOrBlank() && expired403Keys.contains(cacheKeyFor(url))
    fun clearExpiredKey(url: String?) { if (!url.isNullOrBlank()) expired403Keys.remove(cacheKeyFor(url)) }
    fun prebufferNext(videoUrl: String?) { prebufferQueue(listOfNotNull(videoUrl)) }
    fun prebufferQueue(urls: List<String>) {
        val clean = urls.filter {
            val k = cacheKeyFor(it)
            it.isNotBlank() && !cachedKeys.contains(k) && !expired403Keys.contains(k) && !inFlightKeys.contains(k)
        }.take(2)
        if (clean.isEmpty()) return
        val batchKey = clean.joinToString("|") { cacheKeyFor(it) }
        val cleanKeys = clean.map { cacheKeyFor(it) }
        if ((batchKey == lastBatchKey || (activeKey != null && cleanKeys.contains(activeKey))) && activeJob?.isActive == true) return
        cancel()
        userCancelled = false
        lastBatchKey = batchKey
        activeJob = scope.launch(Dispatchers.IO) {
            delay(120L)
            for (u in clean) {
                if (!isActive || userCancelled) break
                val k = cacheKeyFor(u)
                if (!inFlightKeys.add(k)) continue
                activeKey = k
                val t0 = System.currentTimeMillis()
                var timedOut = false
                var watchdog: Job? = null
                var localWriter: CacheWriter? = null
                val res = try {
                    runCatching {
                        val ds = cacheDataSourceFactory.createDataSourceForDownloading()
                        val spec = DataSpec.Builder().setUri(Uri.parse(u)).setKey(k).setPosition(0L).setLength(960L * 1024L).build()
                        val w = CacheWriter(ds, spec, null, null)
                        localWriter = w
                        activeWriter = w
                        watchdog = launch {
                            delay(6_000L)
                            timedOut = true
                            runCatching { w.cancel() }
                        }
                        w.cache()
                        if (timedOut) throw java.net.SocketTimeoutException("preload 6s timeout")
                    }
                } finally {
                    watchdog?.cancel()
                    inFlightKeys.remove(k)
                }
                val dt = System.currentTimeMillis() - t0
                if (res.isSuccess) {
                    synchronized(cachedKeys) {
                        cachedKeys.remove(k)
                        cachedKeys.add(k)
                        if (cachedKeys.size > 60) {
                            val it = cachedKeys.iterator()
                            if (it.hasNext()) { it.next(); it.remove() }
                        }
                    }
                    PulsoCdnHealthTracker.recordSuccess(u)
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Preload", "OK ${dt}ms key=${k.take(28)}")
                } else {
                    val ex = res.exceptionOrNull()
                    val isAbort = userCancelled || !isActive ||
                        ex is kotlinx.coroutines.CancellationException ||
                        (!timedOut && (ex is java.io.InterruptedIOException || ex is InterruptedException))
                    if (!isAbort) {
                        val is403 = (ex as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode == 403 ||
                            ex?.message?.contains("403") == true
                        if (is403) {
                            synchronized(expired403Keys) {
                                expired403Keys.remove(k)
                                expired403Keys.add(k)
                                if (expired403Keys.size > 80) {
                                    val it = expired403Keys.iterator()
                                    if (it.hasNext()) { it.next(); it.remove() }
                                }
                            }
                        }
                        PulsoCdnHealthTracker.recordFailure(u)
                        com.poixtig.pulso.diag.PulsoDiagnostics.log("Preload", "FAIL ${dt}ms ${ex?.javaClass?.simpleName}: ${ex?.message?.take(80)}")
                    }
                }
                if (activeWriter === localWriter) activeWriter = null
                if (activeKey == k) activeKey = null
            }
        }
    }
    fun cancelExcept(keepUrl: String?) {
        if (!keepUrl.isNullOrBlank() && activeKey == cacheKeyFor(keepUrl)) return
        cancel()
    }
    fun cancel() { userCancelled = true; runCatching { activeWriter?.cancel() }; activeWriter = null; activeKey = null; activeJob?.cancel(); activeJob = null }
}

