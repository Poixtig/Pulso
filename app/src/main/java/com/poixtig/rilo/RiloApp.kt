package com.poixtig.rilo

import android.app.Application
import com.poixtig.rilo.data.api.DouyinFeedApi
import com.poixtig.rilo.data.api.DouyinSessionManager
import com.poixtig.rilo.data.api.DouyinWebBridge
import com.poixtig.rilo.data.db.RiloDatabase
import com.poixtig.rilo.data.dedup.ThreeLayerDedupEngine
import com.poixtig.rilo.data.prefs.RiloPreferences
import com.poixtig.rilo.player.RiloCacheHolder
import com.poixtig.rilo.player.SinglePlayerHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class RiloApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var preferences: RiloPreferences private set
    lateinit var httpClient: OkHttpClient private set
    lateinit var sessionManager: DouyinSessionManager private set
    lateinit var webBridge: DouyinWebBridge private set
    lateinit var feedApi: DouyinFeedApi private set
    lateinit var dedupEngine: ThreeLayerDedupEngine private set
    lateinit var singlePlayerHost: SinglePlayerHost private set

    override fun onCreate() {
        super.onCreate()
                  com.poixtig.rilo.diag.RiloDiagnostics.init(this)
        preferences = RiloPreferences(this)
        httpClient = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).followRedirects(true).build()
        sessionManager = DouyinSessionManager(preferences, httpClient)
        webBridge = DouyinWebBridge(this)
        feedApi = DouyinFeedApi(httpClient, sessionManager, webBridge)
        val db = RiloDatabase.getInstance(this)
        dedupEngine = ThreeLayerDedupEngine(feedApi, sessionManager, db.watchedAwemeDao(), db.cachedFeedDao(), preferences)
        singlePlayerHost = SinglePlayerHost(this, httpClient, preferences, appScope)
    }

    override fun onTerminate() {
        webBridge.destroy(); singlePlayerHost.release(); RiloCacheHolder.release()
        super.onTerminate()
    }
}
