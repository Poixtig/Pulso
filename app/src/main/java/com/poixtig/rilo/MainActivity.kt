package com.poixtig.rilo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.poixtig.rilo.brand.RiloSplashScreen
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
        vm = FeedViewModel(app.dedupEngine, app.singlePlayerHost, app.preferences, lanServer, lifecycleScope) { finish() }
        feedViewModel = vm
        setContent {
            val appSettings by app.preferences.settings.collectAsState()
            RiloTheme(mode = appSettings.themeMode) {
                var showSplash by remember { mutableStateOf(true) }
                if (showSplash) RiloSplashScreen(onFinished = { showSplash = false })
                else FeedPlayerScreen(viewModel = vm, playerHost = app.singlePlayerHost)
            }
        }
    }
    override fun onStop() { feedViewModel?.onStop(); super.onStop() }
}
