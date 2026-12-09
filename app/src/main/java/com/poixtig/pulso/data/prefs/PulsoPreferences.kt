package com.poixtig.pulso.data.prefs

import android.content.Context
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.ui.theme.PulsoThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class UpdateChannel(val key: String, val label: String) {
    STABLE("stable", "正式版 (Stable)"),
    BETA("beta", "测试版 (Beta)");
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: STABLE }
}

enum class VideoQualityPref(val key: String, val label: String) {
    AUTO("auto", "自动（最高可用）"),
    ORIGINAL_4K("4k", "原画质（支持 4K）"),
    P1080("1080p", "1080P 高清"),
    P720("720p", "720P 流畅");
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: AUTO }
}

enum class VideoCodecPref(val key: String, val label: String) {
    AUTO("auto", "自动（硬解优先）"),
    H265("h265", "H.265 (HEVC)"),
    H264("h264", "H.264 (AVC)"),
    AV1("av1", "AV1");
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: AUTO }
}

enum class LiquidGlassMode(val key: String, val label: String, val alphaTop: Float, val alphaBottom: Float, val rimAlpha: Float) {
    CLEAR("clear", "通透", 0.76f, 0.85f, 0.48f),
    BALANCED("balanced", "均衡", 0.82f, 0.90f, 0.44f),
    DEEP("deep", "深邃", 0.90f, 0.96f, 0.34f),
    SOLID("solid", "降低透明度（纯色）", 1.0f, 1.0f, 0.22f);
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: BALANCED }
}

enum class CacheLimitTier(val key: String, val label: String, val limitMb: Int) {
    MB_64("64", "64 MB", 64),
    MB_128("128", "128 MB", 128),
    MB_256("256", "256 MB（推荐）", 256),
    MB_512("512", "512 MB", 512),
    UNLIMITED("unlimited", "无限制", 0);

    fun effectiveCapBytes(cacheDir: java.io.File): Long {
        val avail = runCatching { android.os.StatFs(cacheDir.absolutePath).availableBytes }.getOrDefault(1024L * 1024L * 1024L)
        val safeFreeFloor = 500L * 1024L * 1024L
        val maxByDisk = (avail - safeFreeFloor).coerceAtLeast(64L * 1024L * 1024L)
        val raw = if (limitMb <= 0) 2048L * 1024L * 1024L else limitMb.toLong() * 1024L * 1024L
        return minOf(raw, maxByDisk)
    }

    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: MB_256 }
}

enum class DetailDisplayMode(val key: String, val label: String) {
    AUTO_HIDE("auto", "自动隐藏"),
    ALWAYS_SHOW("always", "始终显示"),
    CLEAN("clean", "沉浸清屏");
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: AUTO_HIDE }
}

enum class AutoplayMode(val key: String, val label: String, val shortLabel: String) {
    UP("up", "正序连播 (旧→新)", "正序连播"),
    DOWN("down", "倒序连播 (新→旧)", "倒序连播"),
    OFF("off", "关闭连播", "关闭连播");
    companion object { fun fromKey(k: String?, legacyAuto: Boolean) = entries.firstOrNull { it.key == k } ?: if (legacyAuto) DOWN else OFF }
}

data class PulsoSettings(
    val cookie: String = "",
    val cachedNickname: String = "",
    val cachedMaskedUid: String = "",
    val ttwid: String = "",
    val webid: String = "",
    val rollingRefreshSeed: Int = 1,
    val lastVersionCode: Int = 0,
    val dedupRetentionDays: Int = 30,
    val autoAdvanceNext: Boolean = true,
    val autoplayMode: AutoplayMode = AutoplayMode.DOWN,
    val playbackSpeed: Float = 1.0f,
    val qualityPref: VideoQualityPref = VideoQualityPref.AUTO,
    val codecPref: VideoCodecPref = VideoCodecPref.AUTO,
    val landscapeOnly: Boolean = false,
    val enableMtkSurfaceWorkaround: Boolean = true,
    val useTextureViewFallback: Boolean = false,
    val minimalTransitions: Boolean = false,
    val confirmOnExit: Boolean = true,
    val sleepTimerMinutes: Int = 0,
    val diskCacheMb: Int = 512,
    val preloadEnabled: Boolean = true,
    val syncCloudHistory: Boolean = true,
    val showPlayerStats: Boolean = false,
    val preloadCount: Int = 1,
    val activeChannel: FeedChannel = FeedChannel.RECOMMEND,
    val danmakuEnabled: Boolean = false,
    val danmakuOpacity: Float = 0.8f,
    val danmakuAreaRatio: Float = 0.50f,
    val danmakuFontSizeSp: Int = 19,
    val danmakuSpeedLevel: Int = 1,
    val danmakuDedupEnabled: Boolean = true,
    val danmakuMergeCount: Boolean = true,
    val danmakuOffsetMs: Int = 0,
    val showDetailsOnSwitch: Boolean = false,
    val detailDisplayMode: DetailDisplayMode = DetailDisplayMode.AUTO_HIDE,
    val resetDecoderOnSwitch: Boolean = false,
    val showClockCapsule: Boolean = true,
    val cacheLimitTier: CacheLimitTier = CacheLimitTier.MB_256,
    val themeMode: PulsoThemeMode = PulsoThemeMode.DARK,
    val liquidGlassMode: LiquidGlassMode = LiquidGlassMode.BALANCED,
    val dlnaCastEnabled: Boolean = true,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE
) {
    val hasUserCookie: Boolean get() = cookie.isNotBlank()
}

class PulsoPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pulso_prefs", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<PulsoSettings> = _settings.asStateFlow()

    private fun load(): PulsoSettings {
        val key = prefs.getString("active_channel", FeedChannel.RECOMMEND.key)
        val ch = FeedChannel.entries.firstOrNull { it.key == key } ?: FeedChannel.RECOMMEND
        val legacyH264 = prefs.getBoolean("prefer_h264", false)
        val codecKey = prefs.getString("codec_pref", if (legacyH264) VideoCodecPref.H264.key else VideoCodecPref.AUTO.key)
        return PulsoSettings(
            cookie = prefs.getString("cookie", "").orEmpty(),
            cachedNickname = prefs.getString("cached_nickname", "").orEmpty(),
            cachedMaskedUid = prefs.getString("cached_masked_uid", "").orEmpty(),
            ttwid = prefs.getString("ttwid", "").orEmpty(),
            webid = prefs.getString("webid", "").orEmpty(),
            rollingRefreshSeed = prefs.getInt("refresh_seed", 1).coerceAtLeast(1),
            lastVersionCode = prefs.getInt("last_version_code", 0),
            dedupRetentionDays = prefs.getInt("retention_days", 30),
            autoAdvanceNext = AutoplayMode.fromKey(prefs.getString("autoplay_mode", null), prefs.getBoolean("auto_advance", true)) != AutoplayMode.OFF,
            autoplayMode = AutoplayMode.fromKey(prefs.getString("autoplay_mode", null), prefs.getBoolean("auto_advance", true)),
            playbackSpeed = prefs.getFloat("speed", 1.0f),
            qualityPref = VideoQualityPref.fromKey(prefs.getString("quality_pref", VideoQualityPref.AUTO.key)),
            codecPref = VideoCodecPref.fromKey(codecKey),
            landscapeOnly = prefs.getBoolean("landscape_only", false),
            enableMtkSurfaceWorkaround = prefs.getBoolean("mtk_workaround", true),
            useTextureViewFallback = prefs.getBoolean("texture_view", false),
            minimalTransitions = prefs.getBoolean("minimal_transitions", false),
            confirmOnExit = prefs.getBoolean("confirm_exit", true),
            sleepTimerMinutes = prefs.getInt("sleep_timer", 0),
            diskCacheMb = prefs.getInt("disk_cache_mb", 512),
            preloadEnabled = prefs.getBoolean("preload_enabled", true),
            syncCloudHistory = prefs.getBoolean("sync_cloud_history", true),
            showPlayerStats = prefs.getBoolean("show_player_stats", false),
            preloadCount = prefs.getInt("preload_count", 1).coerceIn(1, 2),
            activeChannel = ch,
            danmakuEnabled = prefs.getBoolean("danmaku_enabled", false),
            danmakuOpacity = prefs.getFloat("danmaku_opacity", 0.8f).coerceIn(0.35f, 1.0f),
            danmakuAreaRatio = prefs.getFloat("danmaku_area", 0.50f).coerceIn(0.25f, 1.0f),
            danmakuFontSizeSp = prefs.getInt("danmaku_font_sp", 19).coerceIn(14, 26),
            danmakuSpeedLevel = prefs.getInt("danmaku_speed_lvl", 1).coerceIn(0, 2),
            danmakuDedupEnabled = prefs.getBoolean("danmaku_dedup", true),
            danmakuMergeCount = prefs.getBoolean("danmaku_merge_count", true),
            danmakuOffsetMs = prefs.getInt("danmaku_offset_ms", 0).coerceIn(-3000, 3000),
            showDetailsOnSwitch = prefs.getBoolean("show_details_on_switch", false),
            detailDisplayMode = DetailDisplayMode.fromKey(prefs.getString("detail_display_mode", null)),
            resetDecoderOnSwitch = prefs.getBoolean("reset_decoder_on_switch", false),
            showClockCapsule = prefs.getBoolean("show_clock_capsule", true),
            cacheLimitTier = CacheLimitTier.fromKey(prefs.getString("cache_limit_tier", CacheLimitTier.MB_256.key)),
            themeMode = PulsoThemeMode.fromKey(prefs.getString("theme_mode", PulsoThemeMode.DARK.key)),
            liquidGlassMode = LiquidGlassMode.fromKey(prefs.getString("liquid_glass_mode", LiquidGlassMode.BALANCED.key)),
            dlnaCastEnabled = prefs.getBoolean("dlna_cast_enabled", true),
            updateChannel = UpdateChannel.fromKey(prefs.getString("update_channel", UpdateChannel.STABLE.key))
        )
    }

    fun update(transform: (PulsoSettings) -> PulsoSettings) {
        val u = transform(_settings.value)
        _settings.value = u
        prefs.edit()
            .putString("cookie", u.cookie).putString("cached_nickname", u.cachedNickname).putString("cached_masked_uid", u.cachedMaskedUid).putString("ttwid", u.ttwid).putString("webid", u.webid)
            .putInt("refresh_seed", u.rollingRefreshSeed).putInt("last_version_code", u.lastVersionCode).putInt("retention_days", u.dedupRetentionDays)
            .putBoolean("auto_advance", u.autoplayMode != AutoplayMode.OFF).putString("autoplay_mode", u.autoplayMode.key).putFloat("speed", u.playbackSpeed)
            .putString("quality_pref", u.qualityPref.key).putString("codec_pref", u.codecPref.key)
            .putBoolean("landscape_only", u.landscapeOnly)
            .putBoolean("mtk_workaround", u.enableMtkSurfaceWorkaround)
            .putBoolean("texture_view", u.useTextureViewFallback)
            .putBoolean("minimal_transitions", u.minimalTransitions)
            .putBoolean("confirm_exit", u.confirmOnExit).putInt("sleep_timer", u.sleepTimerMinutes)
            .putInt("disk_cache_mb", u.diskCacheMb).putBoolean("preload_enabled", u.preloadEnabled).putBoolean("sync_cloud_history", u.syncCloudHistory).putBoolean("show_player_stats", u.showPlayerStats)
            .putInt("preload_count", u.preloadCount).putString("active_channel", u.activeChannel.key)
            .putBoolean("danmaku_enabled", u.danmakuEnabled).putFloat("danmaku_opacity", u.danmakuOpacity).putFloat("danmaku_area", u.danmakuAreaRatio).putInt("danmaku_font_sp", u.danmakuFontSizeSp).putInt("danmaku_speed_lvl", u.danmakuSpeedLevel).putBoolean("danmaku_dedup", u.danmakuDedupEnabled).putBoolean("danmaku_merge_count", u.danmakuMergeCount).putInt("danmaku_offset_ms", u.danmakuOffsetMs).putBoolean("show_details_on_switch", u.showDetailsOnSwitch).putString("detail_display_mode", u.detailDisplayMode.key).putBoolean("reset_decoder_on_switch", u.resetDecoderOnSwitch).putBoolean("show_clock_capsule", u.showClockCapsule).putString("cache_limit_tier", u.cacheLimitTier.key).putString("theme_mode", u.themeMode.key).putString("liquid_glass_mode", u.liquidGlassMode.key).putBoolean("dlna_cast_enabled", u.dlnaCastEnabled)
            .putString("update_channel", u.updateChannel.key)
            .apply()
    }
}
