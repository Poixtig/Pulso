package com.poixtig.pulso.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import com.poixtig.pulso.data.api.DouyinEndpoints
import com.poixtig.pulso.data.api.DouyinSessionManager
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.prefs.PulsoPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.ArrayList

object PulsoCdnHealthTracker {
    const val PENALTY_TTL_MS: Long = 5L * 60L * 1000L
    private data class Entry(val score: Int, val lastFailMs: Long)
    private val entries = java.util.concurrent.ConcurrentHashMap<String, Entry>()
    private val avgFirstFrameMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun extractHost(url: String): String {
        if (url.isBlank()) return ""
        return runCatching { java.net.URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
    }

    fun recordFailure(url: String, nowMs: Long = System.currentTimeMillis()) {
        val host = extractHost(url)
        if (host.isBlank()) return
        entries.compute(host) { _, old ->
            val base = if (old != null && nowMs - old.lastFailMs <= PENALTY_TTL_MS) old.score else 0
            Entry((base + 1).coerceAtMost(5), nowMs)
        }
    }

    fun recordSuccess(url: String) {
        val host = extractHost(url)
        if (host.isNotBlank()) entries.remove(host)
    }

    fun recordFirstFrameLatency(url: String, latencyMs: Long) {
        val host = extractHost(url)
        if (host.isBlank() || latencyMs <= 0L) return
        val clamped = latencyMs.coerceIn(50L, 12_000L)
        avgFirstFrameMs.compute(host) { _, old ->
            if (old == null) clamped else ((old * 7L + clamped * 3L) / 10L)
        }
    }

    fun avgLatencyMs(url: String): Long {
        val host = extractHost(url)
        if (host.isBlank()) return 2500L
        return avgFirstFrameMs[host] ?: 2500L
    }

    fun penaltyScore(url: String, nowMs: Long = System.currentTimeMillis()): Int {
        val host = extractHost(url)
        if (host.isBlank()) return 0
        val e = entries[host] ?: return 0
        if (nowMs - e.lastFailMs > PENALTY_TTL_MS) {
            entries.remove(host, e)
            return 0
        }
        return e.score
    }

    fun rankUrls(urls: List<String>, nowMs: Long = System.currentTimeMillis()): List<String> {
        val clean = urls.filter { it.isNotBlank() }.distinct()
        if (clean.size <= 1) return clean
        return clean.withIndex()
            .sortedWith(
                compareBy<IndexedValue<String>> { penaltyScore(it.value, nowMs) }
                    .thenBy { avgLatencyMs(it.value) }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    fun reset() { entries.clear(); avgFirstFrameMs.clear() }
}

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
class MtkRenderersFactory(
    context: Context,
    private val workaroundEnabledProvider: () -> Boolean
) : DefaultRenderersFactory(context) {
    init {
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_OFF)
        setEnableDecoderFallback(true)
    }
    override fun buildVideoRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean, eventHandler: Handler, eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long, out: ArrayList<Renderer>
    ) {
        out.add(object : MediaCodecVideoRenderer(
            context, MediaCodecAdapter.Factory.getDefault(context), mediaCodecSelector,
            allowedVideoJoiningTimeMs, enableDecoderFallback, eventHandler, eventListener,
            MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY
        ) {
            override fun codecNeedsSetOutputSurfaceWorkaround(name: String): Boolean {
                if (android.os.Build.VERSION.SDK_INT < 31 && workaroundEnabledProvider()) {
                    val lower = name.lowercase()
                    if (lower.contains("mtk") || lower.contains("omx.ms") || lower.contains("hevc")) return true
                }
                return super.codecNeedsSetOutputSurfaceWorkaround(name)
            }
        })
    }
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
    private var activeWriter: CacheWriter? = null
    private var activeKey: String? = null
    private var lastBatchKey: String? = null
    private val cachedKeys = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    private val inFlightKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun isCached(url: String?): Boolean = !url.isNullOrBlank() && cachedKeys.contains(cacheKeyFor(url))
    fun prebufferNext(videoUrl: String?) { prebufferQueue(listOfNotNull(videoUrl)) }
    fun prebufferQueue(urls: List<String>) {
        val clean = urls.filter { it.isNotBlank() && !cachedKeys.contains(cacheKeyFor(it)) && !inFlightKeys.contains(cacheKeyFor(it)) }.take(2)
        if (clean.isEmpty()) return
        val batchKey = clean.joinToString("|") { cacheKeyFor(it) }
        val cleanKeys = clean.map { cacheKeyFor(it) }
        if ((batchKey == lastBatchKey || (activeKey != null && cleanKeys.contains(activeKey))) && activeJob?.isActive == true) return
        cancel()
        lastBatchKey = batchKey
        activeJob = scope.launch(Dispatchers.IO) {
            delay(120L)
            for (u in clean) {
                val k = cacheKeyFor(u)
                if (!inFlightKeys.add(k)) continue
                activeKey = k
                val t0 = System.currentTimeMillis()
                val res = try {
                    runCatching {
                        val ds = cacheDataSourceFactory.createDataSourceForDownloading()
                        val spec = DataSpec.Builder().setUri(Uri.parse(u)).setKey(k).setPosition(0L).setLength(960L * 1024L).build()
                        val w = CacheWriter(ds, spec, null, null)
                        activeWriter = w
                        val ok = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                            w.cache()
                            true
                        }
                        if (ok == null) {
                            runCatching { w.cancel() }
                            throw java.net.SocketTimeoutException("preload 6s timeout")
                        }
                    }
                } finally {
                    inFlightKeys.remove(k)
                }
                val dt = System.currentTimeMillis() - t0
                if (res.isSuccess) {
                    if (cachedKeys.size > 60) cachedKeys.clear()
                    cachedKeys.add(k)
                    PulsoCdnHealthTracker.recordSuccess(u)
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Preload", "OK ${dt}ms key=${k.take(28)}")
                } else {
                    val ex = res.exceptionOrNull()
                    if (ex !is kotlinx.coroutines.CancellationException) {
                        PulsoCdnHealthTracker.recordFailure(u)
                        com.poixtig.pulso.diag.PulsoDiagnostics.log("Preload", "FAIL ${dt}ms ${ex?.javaClass?.simpleName}: ${ex?.message?.take(80)}")
                    }
                }
                activeWriter = null
                activeKey = null
            }
        }
    }
    fun cancelExcept(keepUrl: String?) {
        if (!keepUrl.isNullOrBlank() && activeKey == cacheKeyFor(keepUrl)) return
        cancel()
    }
    fun cancel() { runCatching { activeWriter?.cancel() }; activeWriter = null; activeKey = null; activeJob?.cancel(); activeJob = null }
}

data class PlayerUiState(
    val isPlaying: Boolean = false, val isBuffering: Boolean = false, val firstFrameRendered: Boolean = false,
    val positionMs: Long = 0L, val durationMs: Long = 0L, val videoWidth: Int = 1080, val videoHeight: Int = 1920,
    val playbackSpeed: Float = 1.0f, val errorMessage: String? = null, val isHttpStatusError: Boolean = false
)

@OptIn(UnstableApi::class)
class SinglePlayerHost(
    context: Context, httpClient: OkHttpClient,
    private val preferences: PulsoPreferences, private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val cache = PulsoCacheHolder.get(appContext, (preferences.settings.value.cacheLimitTier.effectiveCapBytes(appContext.cacheDir) * 75L) / 100L)
    private val transferredBytes = java.util.concurrent.atomic.AtomicLong(0L)
    private var lastSpeedSampleBytes = 0L
    private var lastSpeedSampleMs = android.os.SystemClock.elapsedRealtime()
    @Volatile private var lastMeasuredBytesPerSec = 0L

    private val transferListener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork && bytesTransferred > 0) transferredBytes.addAndGet(bytesTransferred.toLong())
        }
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
    }

    private val okHttpFactory = OkHttpDataSource.Factory(httpClient)
        .setUserAgent(DouyinSessionManager.DESKTOP_USER_AGENT)
        .setDefaultRequestProperties(mapOf("Referer" to DouyinEndpoints.baseOrigin()))
        .setTransferListener(transferListener)
    val cacheDataSourceFactory: CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache).setUpstreamDataSourceFactory(okHttpFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    val prebufferManager = FeedPrebufferManager(cacheDataSourceFactory, scope)

    private val isLowMemoryTier: Boolean = run {
        val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        maxHeapMb <= 256L || (am?.isLowRamDevice == true)
    }
    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            if (isLowMemoryTier) 4_000 else 4_500,
            if (isLowMemoryTier) 14_000 else 16_000,
            150,
            1_200
        )
        .setTargetBufferBytes((if (isLowMemoryTier) 12 else 18) * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(true).build()
    private val renderersFactory = MtkRenderersFactory(appContext) { preferences.settings.value.enableMtkSurfaceWorkaround }

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
        .setLoadControl(loadControl)
        .setMediaSourceFactory(DefaultMediaSourceFactory(cacheDataSourceFactory))
        .experimentalSetDynamicSchedulingEnabled(true)
        .setStuckBufferingDetectionTimeoutMs(12_000)
        .setStuckPlayingDetectionTimeoutMs(8_000)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true
        ).build()

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()
    private var currentItem: ShortVideoItem? = null
    private var playStartMs: Long = 0L
    private var backupUrlIndex = 0
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var isAppForeground: Boolean = true
    @Volatile private var wasPlayingBeforeBg: Boolean = false
    @Volatile private var bgStopPositionMs: Long = 0L
    @Volatile private var bgStopTimeMs: Long = 0L
    private inline fun onMain(crossinline block: () -> Unit) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) block()
        else mainHandler.post { block() }
    }
    private var activeRankedUrls: List<String> = emptyList()
    private var usedH264Fallback = false
    private var lastLoadedUrl = ""
    private var onVideoEndedCb: (() -> Unit)? = null
    private var onFirstFrameCb: ((ShortVideoItem) -> Unit)? = null
              private var onHttpExpiredCb: (() -> Unit)? = null
    private var ticker: Job? = null
    private var firstFrameWatchdog: Job? = null
    private var stallRecoveryCount = 0

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_BUFFERING) prebufferManager.cancel()
                _uiState.value = _uiState.value.copy(isBuffering = state == Player.STATE_BUFFERING, durationMs = exoPlayer.duration.coerceAtLeast(0L))
                if (state == Player.STATE_ENDED) onVideoEndedCb?.invoke()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { _uiState.value = _uiState.value.copy(isPlaying = isPlaying) }
            override fun onRenderedFirstFrame() {
                firstFrameWatchdog?.cancel()
                stallRecoveryCount = 0
                PulsoCdnHealthTracker.recordSuccess(lastLoadedUrl)
                if (playStartMs > 0L) {
                    val ms = System.currentTimeMillis() - playStartMs
                    playStartMs = 0L
                    PulsoCdnHealthTracker.recordFirstFrameLatency(lastLoadedUrl, ms)
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "firstFrame=${ms}ms preloaded=${prebufferManager.isCached(currentItem?.videoUrl)}")
                }
                _uiState.value = _uiState.value.copy(firstFrameRendered = true, isBuffering = false, errorMessage = null)
                currentItem?.let { onFirstFrameCb?.invoke(it) }
            }
            override fun onVideoSizeChanged(sz: VideoSize) {
                if (sz.width > 0 && sz.height > 0) _uiState.value = _uiState.value.copy(videoWidth = sz.width, videoHeight = sz.height)
            }
            override fun onPlayerError(error: PlaybackException) {
                firstFrameWatchdog?.cancel()
                if (!isAppForeground) {
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "Ignore error in background: ${error.errorCodeName}")
                    return
                }
                val item = currentItem
                if (item != null && item.isImagePost) {
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "ImagePost BGM fallback to silent: ${error.errorCodeName}")
                    runCatching { exoPlayer.stop() }
                    _uiState.value = _uiState.value.copy(isBuffering = false, isPlaying = false, firstFrameRendered = true, errorMessage = null)
                    return
                }
                val isDecodeErr = error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED || error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                val resumePos = exoPlayer.currentPosition.coerceAtLeast(_uiState.value.positionMs).coerceAtLeast(0L)
                if (item != null && isDecodeErr && !usedH264Fallback) {
                    usedH264Fallback = true
                    val vidId = runCatching { android.net.Uri.parse(item.videoUrl).getQueryParameter("video_id") }.getOrNull().orEmpty()
                    val freshRedirect = if (vidId.isNotBlank()) {
                        com.poixtig.pulso.data.api.DouyinEndpoints.apiUrl("/aweme/v1/play/")
                            .addQueryParameter("video_id", vidId)
                            .addQueryParameter("ratio", "720p")
                            .addQueryParameter("line", "1")
                            .build().toString()
                    } else ""
                    val target = when {
                        item.h264FallbackUrl.isNotBlank() && item.h264FallbackUrl != lastLoadedUrl -> item.h264FallbackUrl
                        freshRedirect.isNotBlank() && freshRedirect != lastLoadedUrl -> freshRedirect
                        else -> ""
                    }
                    if (target.isNotBlank()) {
                        val safeResume = if (resumePos in 1L..2500L) 0L else resumePos
                        com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "Decode err (${error.errorCodeName}), fallback 720p/H264 resumePos=${safeResume}ms")
                        loadUrl(target, safeResume)
                        return
                    }
                }
                if (error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE && item != null && resumePos > 0L) {
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "Range err (${error.errorCodeName}), retry from 0ms")
                    loadUrl(lastLoadedUrl.ifBlank { item.videoUrl }, 0L)
                    return
                }
                if (!isDecodeErr && lastLoadedUrl.isNotBlank()) {
                    PulsoCdnHealthTracker.recordFailure(lastLoadedUrl)
                }
                var nextValidUrl = ""
                val isHttpBad = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                if (item != null) {
                    while (backupUrlIndex < activeRankedUrls.size && backupUrlIndex < 4) {
                        val cand = activeRankedUrls[backupUrlIndex++]
                        val host = PulsoCdnHealthTracker.extractHost(cand)
                        if (host.contains("music-east") || host == "www.douyin.com") continue
                        if (isHttpBad && host.contains("web-prime")) continue
                        nextValidUrl = cand
                        break
                    }
                }
                if (nextValidUrl.isNotBlank()) {
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "Retry backup#$backupUrlIndex host=${PulsoCdnHealthTracker.extractHost(nextValidUrl)} after ${error.errorCodeName} resumePos=${resumePos}ms")
                    loadUrl(nextValidUrl, resumePos)
                } else {
                    val httpCode = (error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode ?: -1
                    val isHttpExpired = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "Error ${error.errorCodeName} httpCode=$httpCode httpExpired=$isHttpExpired")
                    _uiState.value = _uiState.value.copy(isBuffering = false, isPlaying = false, isHttpStatusError = isHttpExpired,
                        errorMessage = if (isHttpExpired) "视频链接不可用 (HTTP $httpCode)，按确认键刷新内容池" else "视频播放失败 (${error.errorCodeName})，按确认键重试或下键切下一条")
                    if (isHttpExpired) onHttpExpiredCb?.invoke()
                }
            }
        })
        ticker = scope.launch(Dispatchers.Main) {
            while (isActive) {
                if (exoPlayer.isPlaying) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    _positionMs.value = pos
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    if (dur > 0L && _uiState.value.durationMs != dur) {
                        _uiState.value = _uiState.value.copy(durationMs = dur)
                    }
                }
                delay(500L)
            }
        }
    }

    fun setCallbacks(onVideoEnded: () -> Unit, onFirstFrame: (ShortVideoItem) -> Unit, onHttpExpired: () -> Unit = {}) {
        onVideoEndedCb = onVideoEnded; onFirstFrameCb = onFirstFrame; onHttpExpiredCb = onHttpExpired
    }
    fun refreshGuestCookieHeader(ttwid: String) {
        val props = if (ttwid.isNotBlank()) mapOf("Referer" to DouyinEndpoints.baseOrigin(), "Cookie" to "ttwid=$ttwid") else mapOf("Referer" to DouyinEndpoints.baseOrigin())
        okHttpFactory.setDefaultRequestProperties(props)
    }
    fun currentLoadedHost(): String = PulsoCdnHealthTracker.extractHost(lastLoadedUrl)
    fun bufferedAheadSec(): Float = ((exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L) / 1000f)

    fun sampleRealtimeSpeed(): Long {
        val now = android.os.SystemClock.elapsedRealtime()
        val dt = (now - lastSpeedSampleMs).coerceAtLeast(1L)
        if (dt < 350L) return lastMeasuredBytesPerSec
        val cur = transferredBytes.get()
        val delta = (cur - lastSpeedSampleBytes).coerceAtLeast(0L)
        val bps = (delta * 1000L) / dt
        lastSpeedSampleBytes = cur
        lastSpeedSampleMs = now
        lastMeasuredBytesPerSec = bps
        return bps
    }

    fun playItem(item: ShortVideoItem, startPositionMs: Long = 0L) = onMain {
        firstFrameWatchdog?.cancel()
        stallRecoveryCount = 0
        if (item.isImagePost) {
            currentItem = item; activeRankedUrls = emptyList(); backupUrlIndex = 0; usedH264Fallback = false
            playStartMs = 0L; prebufferManager.cancel()
            _positionMs.value = 0L
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            _uiState.value = PlayerUiState(
                isPlaying = isAppForeground, isBuffering = false, firstFrameRendered = true,
                videoWidth = item.width, videoHeight = item.height, playbackSpeed = 1.0f
            )
            if (item.musicUrl.isNotBlank()) {
                exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                exoPlayer.playbackParameters = PlaybackParameters(1.0f)
                loadUrl(item.musicUrl, 0L)
            } else {
                lastLoadedUrl = ""
            }
            return@onMain
        }
        val ranked = PulsoCdnHealthTracker.rankUrls(listOf(item.videoUrl) + item.backupUrls)
        val primaryUrl = ranked.firstOrNull() ?: item.videoUrl
        activeRankedUrls = ranked
        currentItem = item; backupUrlIndex = if (ranked.size > 1) 1 else 0; usedH264Fallback = false; playStartMs = System.currentTimeMillis(); prebufferManager.cancel()
        lastSpeedSampleBytes = transferredBytes.get(); lastSpeedSampleMs = android.os.SystemClock.elapsedRealtime(); lastMeasuredBytesPerSec = 0L
        val s = preferences.settings.value
        exoPlayer.repeatMode = if (s.autoAdvanceNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
        exoPlayer.playbackParameters = PlaybackParameters(s.playbackSpeed)
        _positionMs.value = startPositionMs.coerceAtLeast(0L)
        _uiState.value = PlayerUiState(isBuffering = true, videoWidth = item.width, videoHeight = item.height, playbackSpeed = s.playbackSpeed)
        loadUrl(primaryUrl, startPositionMs)
    }
    fun retryCurrent() { currentItem?.let { playItem(it) } }
    fun playExternalUrl(url: String, startPositionMs: Long = 0L) = onMain {
        currentItem = null; backupUrlIndex = 0; usedH264Fallback = false; playStartMs = System.currentTimeMillis(); prebufferManager.cancel()
        exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
        exoPlayer.playbackParameters = PlaybackParameters(1.0f)
        _positionMs.value = startPositionMs.coerceAtLeast(0L)
        _uiState.value = PlayerUiState(isBuffering = true, videoWidth = 1920, videoHeight = 1080, playbackSpeed = 1.0f)
        lastLoadedUrl = url
        val mi = MediaItem.Builder().setUri(Uri.parse(url)).build()
        if (startPositionMs > 500L) exoPlayer.setMediaItem(mi, startPositionMs) else exoPlayer.setMediaItem(mi)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = isAppForeground
    }
    fun setPlaying(play: Boolean) = onMain {
        val allow = play && isAppForeground
        if (allow && exoPlayer.playbackState == Player.STATE_IDLE && lastLoadedUrl.isNotBlank()) {
            loadUrl(lastLoadedUrl, bgStopPositionMs, autoPlay = true)
            return@onMain
        }
        if (!allow) firstFrameWatchdog?.cancel()
        exoPlayer.playWhenReady = allow
        if (!allow) exoPlayer.pause()
    }
    fun setScrubbingMode(enabled: Boolean) = onMain { runCatching { exoPlayer.isScrubbingModeEnabled = enabled } }
    fun seekToMs(targetMs: Long) = onMain {
        if (exoPlayer.playbackState == Player.STATE_IDLE && lastLoadedUrl.isNotBlank()) {
            loadUrl(lastLoadedUrl, targetMs.coerceAtLeast(0L), autoPlay = isAppForeground)
            return@onMain
        }
        val d = exoPlayer.duration.coerceAtLeast(0L)
        val t = if (d > 0L) targetMs.coerceIn(0L, d) else targetMs.coerceAtLeast(0L)
        exoPlayer.seekTo(t); _positionMs.value = t; _uiState.value = _uiState.value.copy(positionMs = t, durationMs = d)
    }
    private fun loadUrl(url: String, startPositionMs: Long = 0L, autoPlay: Boolean = true) = onMain {
        lastLoadedUrl = url
        if (preferences.settings.value.resetDecoderOnSwitch) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
        val mi = MediaItem.Builder().setUri(Uri.parse(url)).setCustomCacheKey(FeedPrebufferManager.cacheKeyFor(url)).build()
        if (startPositionMs > 500L) exoPlayer.setMediaItem(mi, startPositionMs) else exoPlayer.setMediaItem(mi)
        exoPlayer.prepare()
        exoPlayer.volume = if (isAppForeground) 1f else 0f
        val shouldPlay = isAppForeground && autoPlay
        exoPlayer.playWhenReady = shouldPlay
        if (shouldPlay) scheduleFirstFrameWatchdog(startPositionMs)
    }
    private fun scheduleFirstFrameWatchdog(startPositionMs: Long) {
        firstFrameWatchdog?.cancel()
        val item = currentItem ?: return
        if (!isAppForeground || item.isImagePost) return
        val expectedUrl = lastLoadedUrl
        firstFrameWatchdog = scope.launch(Dispatchers.Main) {
            delay(5_500L)
            if (!isAppForeground || currentItem?.awemeId != item.awemeId || currentItem?.isImagePost == true) return@launch
            if (_uiState.value.firstFrameRendered || !exoPlayer.playWhenReady) return@launch
            if (stallRecoveryCount >= 2) {
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "First-frame watchdog max retries reached")
                return@launch
            }
            stallRecoveryCount++
            PulsoCdnHealthTracker.recordFailure(expectedUrl)
            if (!usedH264Fallback && item.h264FallbackUrl.isNotBlank() && item.h264FallbackUrl != expectedUrl) {
                usedH264Fallback = true
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "First-frame 5.5s stall -> H.264 fallback (#$stallRecoveryCount)")
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
                loadUrl(item.h264FallbackUrl, startPositionMs)
                return@launch
            }
            var nextUrl = ""
            while (backupUrlIndex < activeRankedUrls.size && backupUrlIndex < 4) {
                val cand = activeRankedUrls[backupUrlIndex++]
                val host = PulsoCdnHealthTracker.extractHost(cand)
                if (host.contains("music-east") || host == "www.douyin.com" || cand == expectedUrl) continue
                nextUrl = cand
                break
            }
            if (nextUrl.isNotBlank()) {
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "First-frame 5.5s stall -> switch CDN host=${PulsoCdnHealthTracker.extractHost(nextUrl)}")
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
                loadUrl(nextUrl, startPositionMs)
            } else {
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "First-frame 5.5s stall -> reset MediaCodec reload")
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
                loadUrl(expectedUrl, startPositionMs)
            }
        }
    }
    fun togglePlayPause(): Boolean {
        if (_uiState.value.errorMessage != null) { retryCurrent(); return true }
        if (exoPlayer.playbackState == Player.STATE_IDLE && lastLoadedUrl.isNotBlank()) {
            loadUrl(lastLoadedUrl, bgStopPositionMs, autoPlay = true)
            return true
        }
        val next = !exoPlayer.isPlaying
        onMain {
            if (next && isAppForeground && exoPlayer.volume < 0.99f) exoPlayer.volume = 1f
            exoPlayer.playWhenReady = next
        }
        return next
    }
    fun seekBy(deltaMs: Long) = onMain {
        if (exoPlayer.playbackState == Player.STATE_IDLE && lastLoadedUrl.isNotBlank()) {
            val t = (bgStopPositionMs + deltaMs).coerceAtLeast(0L)
            loadUrl(lastLoadedUrl, t, autoPlay = isAppForeground)
            return@onMain
        }
        val d = exoPlayer.duration.coerceAtLeast(0L); if (d <= 0L) return@onMain
        val t = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, d)
        exoPlayer.seekTo(t); _uiState.value = _uiState.value.copy(positionMs = t, durationMs = d)
    }
    fun applySpeed(speed: Float) = onMain { exoPlayer.playbackParameters = PlaybackParameters(speed); _uiState.value = _uiState.value.copy(playbackSpeed = speed) }
    fun applyAutoAdvance(auto: Boolean) = onMain { exoPlayer.repeatMode = if (auto) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE }
    fun stopForChannelSwitch() = onMain {
        firstFrameWatchdog?.cancel()
        prebufferManager.cancel()
        isAppForeground = true
        exoPlayer.volume = 1f
        exoPlayer.playWhenReady = false
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
    }
    fun pauseForBackground() = onMain {
        if (isAppForeground) {
            wasPlayingBeforeBg = exoPlayer.isPlaying || exoPlayer.playWhenReady
            bgStopPositionMs = exoPlayer.currentPosition.coerceAtLeast(_positionMs.value).coerceAtLeast(0L)
            bgStopTimeMs = System.currentTimeMillis()
        }
        firstFrameWatchdog?.cancel()
        isAppForeground = false
        prebufferManager.cancel()
        exoPlayer.volume = 0f
        exoPlayer.playWhenReady = false
        exoPlayer.stop()
    }
    fun resumeForeground(shouldResumePlay: Boolean = true) = onMain {
        isAppForeground = true
        exoPlayer.volume = 1f
        val resumePlay = wasPlayingBeforeBg && shouldResumePlay
        wasPlayingBeforeBg = false
        if (lastLoadedUrl.isNotBlank() && (exoPlayer.playbackState == Player.STATE_IDLE || resumePlay)) {
            val awayMs = if (bgStopTimeMs > 0L) System.currentTimeMillis() - bgStopTimeMs else 0L
            if (awayMs > 35L * 60_000L && currentItem?.isImagePost != true) {
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Player", "Resume after ${awayMs / 60000}m, refreshing expired URL")
                onHttpExpiredCb?.invoke()
            } else {
                loadUrl(lastLoadedUrl, bgStopPositionMs, autoPlay = resumePlay)
            }
        }
    }
    fun enforceVideoCacheQuota(maxBytes: Long): Long {
        val cur = getVideoCacheSizeBytes()
        if (cur <= maxBytes) return cur
        val target = (maxBytes * 85L) / 100L
        val activeKey = if (lastLoadedUrl.isNotBlank()) FeedPrebufferManager.cacheKeyFor(lastLoadedUrl) else ""
        runCatching {
            val keysByOldest = cache.keys
                .filter { it.isNotBlank() && it != activeKey }
                .sortedBy { k -> runCatching { cache.getCachedSpans(k).minOfOrNull { it.lastTouchTimestamp } ?: 0L }.getOrDefault(0L) }
            for (k in keysByOldest) {
                if (getVideoCacheSizeBytes() <= target) break
                runCatching { cache.removeResource(k) }
            }
        }
        return getVideoCacheSizeBytes()
    }
    fun getVideoCacheSizeBytes(): Long = runCatching { cache.cacheSpace.coerceAtLeast(0L) }.getOrDefault(0L)
    fun clearVideoCache(): Long {
        prebufferManager.cancel()
        val before = getVideoCacheSizeBytes()
        val activeKey = if (lastLoadedUrl.isNotBlank()) FeedPrebufferManager.cacheKeyFor(lastLoadedUrl) else ""
        runCatching {
            val keys = cache.keys.toList()
            for (k in keys) {
                if (k.isNotBlank() && k != activeKey) {
                    runCatching { cache.removeResource(k) }
                }
            }
        }
        val after = getVideoCacheSizeBytes()
        return (before - after).coerceAtLeast(0L)
    }
    fun release() { firstFrameWatchdog?.cancel(); ticker?.cancel(); prebufferManager.cancel(); exoPlayer.release() }
}
