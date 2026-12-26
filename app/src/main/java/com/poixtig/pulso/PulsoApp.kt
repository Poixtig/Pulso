package com.poixtig.pulso

import android.app.Application
import com.poixtig.pulso.data.api.DouyinFeedApi
import com.poixtig.pulso.data.api.DouyinSessionManager
import com.poixtig.pulso.data.api.DouyinWebBridge
import com.poixtig.pulso.data.db.PulsoDatabase
import com.poixtig.pulso.data.dedup.ThreeLayerDedupEngine
import com.poixtig.pulso.data.prefs.PulsoPreferences
import com.poixtig.pulso.player.PulsoCacheHolder
import com.poixtig.pulso.player.SinglePlayerHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.memoryCacheMaxSizePercentWhileInBackground
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.bitmapConfig
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class PulsoApp : Application() {
    companion object {
        const val IMG_CACHE_DIR = "pulso_img_cache"
    }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var preferences: PulsoPreferences private set
    lateinit var httpClient: OkHttpClient private set
    lateinit var danmakuHttpClient: OkHttpClient private set
    lateinit var sessionManager: DouyinSessionManager private set
    lateinit var webBridge: DouyinWebBridge private set
    lateinit var feedApi: DouyinFeedApi private set
    lateinit var dedupEngine: ThreeLayerDedupEngine private set
    lateinit var recentWatchedDao: com.poixtig.pulso.data.db.RecentWatchedDao private set
    lateinit var singlePlayerHost: SinglePlayerHost private set

    override fun onCreate() {
        super.onCreate()
                  com.poixtig.pulso.diag.PulsoDiagnostics.init(this)
        preferences = PulsoPreferences(this)
        val sharedPool = okhttp3.ConnectionPool(8, 5, TimeUnit.MINUTES)
        httpClient = OkHttpClient.Builder()
            .connectionPool(sharedPool)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true).build()
        val lowPrioDispatcher = okhttp3.Dispatcher().apply { maxRequests = 4; maxRequestsPerHost = 2 }
        danmakuHttpClient = httpClient.newBuilder()
            .dispatcher(lowPrioDispatcher)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS).build()
        val coilClient = httpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val orig = chain.request()
                val req = orig.newBuilder()
                    .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                    .header("Referer", com.poixtig.pulso.data.api.DouyinEndpoints.baseOrigin() + "/")
                    .build()
                chain.proceed(req)
            }
            .build()
        val initCapBytes = preferences.settings.value.cacheLimitTier.effectiveCapBytes(cacheDir)
        val imgDiskCapBytes = ((initCapBytes * 25L) / 100L).coerceIn(32L * 1024L * 1024L, 128L * 1024L * 1024L)
        SingletonImageLoader.setSafe {
            ImageLoader.Builder(this)
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { coilClient })) }
                .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
                .memoryCache { MemoryCache.Builder().maxSizeBytes(16L * 1024L * 1024L).build() }
                .memoryCacheMaxSizePercentWhileInBackground(0.0)
                .diskCache { DiskCache.Builder().directory(cacheDir.resolve(IMG_CACHE_DIR)).maxSizeBytes(imgDiskCapBytes).build() }
                .build()
        }
        sessionManager = DouyinSessionManager(preferences, httpClient)
        webBridge = DouyinWebBridge(this)
        feedApi = DouyinFeedApi(httpClient, sessionManager, webBridge)
        val db = PulsoDatabase.getInstance(this)
        recentWatchedDao = db.recentWatchedDao()
        dedupEngine = ThreeLayerDedupEngine(feedApi, sessionManager, db.watchedAwemeDao(), db.cachedFeedDao(), preferences)
        val mediaHttpClient = OkHttpClient.Builder()
            .connectionPool(okhttp3.ConnectionPool(6, 3, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .followRedirects(true).build()
        singlePlayerHost = SinglePlayerHost(this, mediaHttpClient, preferences, appScope)
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { java.io.File(cacheDir, "updates/pulso-update.apk").takeIf { it.exists() }?.delete() }
            val cap = preferences.settings.value.cacheLimitTier.effectiveCapBytes(cacheDir)
            singlePlayerHost.enforceVideoCacheQuota((cap * 75L) / 100L)
            trimImageCacheDir(java.io.File(cacheDir, IMG_CACHE_DIR), (cap * 25L) / 100L)
        }
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            while (true) {
                kotlinx.coroutines.delay(15L * 60_000L)
                val rt = Runtime.getRuntime()
                val javaMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
                val nativeMb = android.os.Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Memory", "watermark java=${javaMb}MB native=${nativeMb}MB")
            }
        }
    }

    fun trimImageCacheDir(imgDir: java.io.File, maxBytes: Long) {
        runCatching {
            if (!imgDir.exists()) return
            val total = imgDir.walkTopDown()
                .filter { it.isFile && !it.name.startsWith("journal") }
                .sumOf { it.length() }
            if (total > maxBytes) {
                SingletonImageLoader.get(this).diskCache?.clear()
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Cache", "Cleared Coil disk cache (${total / (1024 * 1024)}MB > ${maxBytes / (1024 * 1024)}MB)")
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_UI_HIDDEN) {
            runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
            com.poixtig.pulso.data.api.PulsoExploreCache.clearAll()
            com.poixtig.pulso.ui.feed.PulsoJingxuanCacheRegistry.trimMemory()
            if (::singlePlayerHost.isInitialized) {
                singlePlayerHost.prebufferManager.cancel()
            }
            com.poixtig.pulso.diag.PulsoDiagnostics.log("Memory", "onTrimMemory level=$level cleared memory caches")
        }
    }

    override fun onTerminate() {
        webBridge.destroy(); singlePlayerHost.release(); PulsoCacheHolder.release()
        super.onTerminate()
    }
}
