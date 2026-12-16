package com.poixtig.pulso

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.poixtig.pulso.cast.DlnaCastCallbacks
import com.poixtig.pulso.cast.DlnaPlaybackSnapshot
import com.poixtig.pulso.cast.PulsoDlnaCastReceiver
import com.poixtig.pulso.data.pairing.LanCookieServer
import com.poixtig.pulso.ui.feed.FeedPlayerScreen
import com.poixtig.pulso.ui.feed.FeedViewModel
import com.poixtig.pulso.ui.feed.*
import com.poixtig.pulso.ui.theme.PulsoTheme

class MainActivity : ComponentActivity() {
    private var feedViewModel: FeedViewModel? = null
    private var bridgeHostView: android.widget.FrameLayout? = null
    private var lanServerRef: LanCookieServer? = null
    private var dlnaReceiverRef: PulsoDlnaCastReceiver? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val app = application as PulsoApp
        lateinit var vm: FeedViewModel
        val bridgeHost = android.widget.FrameLayout(this)
        bridgeHostView = bridgeHost
        addContentView(bridgeHost, android.view.ViewGroup.LayoutParams(1, 1))
        app.webBridge.attachHostContainer(bridgeHost)
        val lanServer = LanCookieServer(app.preferences, app.sessionManager, applicationContext) { h -> vm.onCookiePushedFromLan(h) }
        lanServerRef = lanServer
        val dlnaReceiver = PulsoDlnaCastReceiver(
            context = applicationContext,
            callbacks = object : DlnaCastCallbacks {
                override fun onSetMediaUri(url: String, title: String) = vm.onDlnaSetMediaUri(url, title)
                override fun onPlay() = vm.onDlnaPlay()
                override fun onPause() = vm.onDlnaPause()
                override fun onStop() = vm.onDlnaStop()
                override fun onSeek(positionMs: Long) = vm.onDlnaSeek(positionMs)
                override fun getSnapshot(): DlnaPlaybackSnapshot = vm.getDlnaSnapshot()
            }
        )
        dlnaReceiverRef = dlnaReceiver
        val restoredTs = savedInstanceState?.getLong("saved_ts_ms", 0L) ?: 0L
        val validRestore = restoredTs > 0L && (System.currentTimeMillis() - restoredTs) <= 30L * 60_000L
        val restoredAwemeId = if (validRestore) savedInstanceState?.getString("saved_aweme_id").orEmpty() else ""
        val restoredPosMs = if (validRestore) savedInstanceState?.getLong("saved_position_ms", 0L) ?: 0L else 0L
        val restoredJingxuan = if (validRestore) savedInstanceState?.getBoolean("saved_jingxuan_open", false) ?: false else false
        vm = FeedViewModel(
            app.dedupEngine,
            app.recentWatchedDao,
            app.singlePlayerHost,
            app.preferences,
            lanServer,
            dlnaReceiver,
            lifecycleScope,
            restoredAwemeId = restoredAwemeId,
            restoredPositionMs = restoredPosMs,
            restoredJingxuanOpen = restoredJingxuan
        ) { finish() }
        feedViewModel = vm
        setContent {
            val appSettings by app.preferences.settings.collectAsState()
            PulsoTheme(mode = appSettings.themeMode, reduceMotion = appSettings.minimalTransitions) {
                FeedPlayerScreen(viewModel = vm, playerHost = app.singlePlayerHost)
            }
        }
    }
    override fun onStart() {
        super.onStart()
        feedViewModel?.onStart()
    }
    override fun onResume() {
        super.onResume()
        feedViewModel?.onResume()
    }
    override fun onPause() {
        feedViewModel?.onPause()
        super.onPause()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val vm = feedViewModel ?: return
        val st = vm.screenState.value
        val cur = st.items.getOrNull(st.currentIndex)
        if (cur != null && cur.awemeId.isNotBlank()) {
            outState.putString("saved_aweme_id", cur.awemeId)
            val livePos = (application as? PulsoApp)?.singlePlayerHost?.positionMs?.value ?: 0L
            outState.putLong("saved_position_ms", livePos.coerceAtLeast(0L))
        }
        outState.putBoolean("saved_jingxuan_open", st.jingxuanOpen)
        outState.putLong("saved_ts_ms", System.currentTimeMillis())
    }
    override fun onStop() {
        feedViewModel?.onStop()
        super.onStop()
    }
    override fun onDestroy() {
        feedViewModel?.onDestroy()
        lanServerRef?.stop()
        dlnaReceiverRef?.shutdown()
        (application as? PulsoApp)?.webBridge?.detachHostContainer(bridgeHostView)
        bridgeHostView = null
        lanServerRef = null
        dlnaReceiverRef = null
        feedViewModel = null
        super.onDestroy()
    }
}
