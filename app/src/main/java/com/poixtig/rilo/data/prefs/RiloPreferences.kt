package com.poixtig.rilo.data.prefs

import android.content.Context
import com.poixtig.rilo.data.api.FeedChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RiloSettings(
    val cookie: String = "",
    val ttwid: String = "",
    val webid: String = "",
    val rollingRefreshSeed: Int = 1,
    val dedupRetentionDays: Int = 30,
    val autoAdvanceNext: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val preferH264: Boolean = false,
    val prefer1080pCap: Boolean = true,
    val enableMtkSurfaceWorkaround: Boolean = true,
    val useTextureViewFallback: Boolean = false,
    val minimalTransitions: Boolean = false,
    val confirmOnExit: Boolean = false,
    val sleepTimerMinutes: Int = 0,
    val diskCacheMb: Int = 512,
    val preloadEnabled: Boolean = true,
    val preloadCount: Int = 1,
    val activeChannel: FeedChannel = FeedChannel.RECOMMEND
) {
    val hasUserCookie: Boolean get() = cookie.isNotBlank()
}

class RiloPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("rilo_prefs", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<RiloSettings> = _settings.asStateFlow()

    private fun load(): RiloSettings {
        val key = prefs.getString("active_channel", FeedChannel.RECOMMEND.key)
        val ch = FeedChannel.entries.firstOrNull { it.key == key } ?: FeedChannel.RECOMMEND
        return RiloSettings(
            cookie = prefs.getString("cookie", "").orEmpty(),
            ttwid = prefs.getString("ttwid", "").orEmpty(),
            webid = prefs.getString("webid", "").orEmpty(),
            rollingRefreshSeed = prefs.getInt("refresh_seed", 1).coerceAtLeast(1),
            dedupRetentionDays = prefs.getInt("retention_days", 30),
            autoAdvanceNext = prefs.getBoolean("auto_advance", true),
            playbackSpeed = prefs.getFloat("speed", 1.0f),
            preferH264 = prefs.getBoolean("prefer_h264", false),
            prefer1080pCap = prefs.getBoolean("prefer_1080p", true),
            enableMtkSurfaceWorkaround = prefs.getBoolean("mtk_workaround", true),
            useTextureViewFallback = prefs.getBoolean("texture_view", false),
            minimalTransitions = prefs.getBoolean("minimal_transitions", false),
            confirmOnExit = prefs.getBoolean("confirm_exit", false),
            sleepTimerMinutes = prefs.getInt("sleep_timer", 0),
            diskCacheMb = prefs.getInt("disk_cache_mb", 512),
            preloadEnabled = prefs.getBoolean("preload_enabled", true),
            preloadCount = prefs.getInt("preload_count", 1).coerceIn(1, 2),
            activeChannel = ch
        )
    }

    fun update(transform: (RiloSettings) -> RiloSettings) {
        val u = transform(_settings.value)
        _settings.value = u
        prefs.edit()
            .putString("cookie", u.cookie).putString("ttwid", u.ttwid).putString("webid", u.webid)
            .putInt("refresh_seed", u.rollingRefreshSeed).putInt("retention_days", u.dedupRetentionDays)
            .putBoolean("auto_advance", u.autoAdvanceNext).putFloat("speed", u.playbackSpeed)
            .putBoolean("prefer_h264", u.preferH264).putBoolean("prefer_1080p", u.prefer1080pCap)
            .putBoolean("mtk_workaround", u.enableMtkSurfaceWorkaround)
            .putBoolean("texture_view", u.useTextureViewFallback)
            .putBoolean("minimal_transitions", u.minimalTransitions)
            .putBoolean("confirm_exit", u.confirmOnExit).putInt("sleep_timer", u.sleepTimerMinutes)
            .putInt("disk_cache_mb", u.diskCacheMb).putBoolean("preload_enabled", u.preloadEnabled).putInt("preload_count", u.preloadCount).putString("active_channel", u.activeChannel.key)
            .apply()
    }
}
