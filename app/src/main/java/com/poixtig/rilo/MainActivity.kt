package com.poixtig.rilo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.poixtig.rilo.cast.DlnaCastCallbacks
import com.poixtig.rilo.cast.DlnaPlaybackSnapshot
import com.poixtig.rilo.cast.RiloDlnaCastReceiver
import com.poixtig.rilo.data.pairing.LanCookieServer
import com.poixtig.rilo.ui.feed.FeedPlayerScreen
import com.poixtig.rilo.ui.feed.FeedViewModel
import com.poixtig.rilo.ui.theme.RiloTheme

class MainActivity : ComponentActivity() {
    private var feedViewModel: FeedViewModel? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val app = application as RiloApp
        lateinit var vm: FeedViewModel
        val bridgeHost = android.widget.FrameLayout(this)
        addContentView(bridgeHost, android.view.ViewGroup.LayoutParams(1, 1))
        app.webBridge.attachHostContainer(bridgeHost)
        val lanServer = LanCookieServer(app.preferences, app.sessionManager, applicationContext) { h -> vm.onCookiePushedFromLan(h) }
        val dlnaReceiver = RiloDlnaCastReceiver(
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
        vm = FeedViewModel(app.dedupEngine, app.singlePlayerHost, app.preferences, lanServer, dlnaReceiver, lifecycleScope) { finish() }
        feedViewModel = vm
        setContent {
            val appSettings by app.preferences.settings.collectAsState()
            RiloTheme(mode = appSettings.themeMode) {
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
    override fun onStop() {
        feedViewModel?.onStop()
        super.onStop()
    }
}
