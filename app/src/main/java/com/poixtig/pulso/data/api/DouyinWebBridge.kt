package com.poixtig.pulso.data.api

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class DouyinWebBridge(private val appContext: Context) {
    private var webView: WebView? = null
    private var hostContainer: android.view.ViewGroup? = null
    private var readyDeferred = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val seq = AtomicInteger(1)
    private val warmUpMutex = Mutex()
    private var consecutiveTimeouts = 0
    private var lastSyncedCookieHash = 0
    private var warmUpBackoffMs = 15_000L
    private var nextRebuildAllowedAtMs = 0L
    @Volatile var isWarmedUp: Boolean = false
        private set

    fun attachHostContainer(container: android.view.ViewGroup) {
        hostContainer = container
        webView?.let { wv ->
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            container.addView(wv, android.view.ViewGroup.LayoutParams(1, 1))
        }
    }

    fun detachHostContainer(container: android.view.ViewGroup? = null) {
        if (container == null || hostContainer === container) {
            webView?.let { wv -> (wv.parent as? android.view.ViewGroup)?.removeView(wv) }
            hostContainer = null
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun ensureWarmedUp(cookieHeader: String): Boolean {
        if (isWarmedUp && webView != null) {
            withContext(Dispatchers.Main) { syncCookies(cookieHeader) }
            return true
        }
        return warmUpMutex.withLock {
            withContext(Dispatchers.Main) {
                if (isWarmedUp && webView != null) {
                    syncCookies(cookieHeader)
                    return@withContext true
                }
                val now = SystemClock.elapsedRealtime()
                if (webView != null && !isWarmedUp) {
                    if (consecutiveTimeouts >= 3 && now >= nextRebuildAllowedAtMs) {
                        com.poixtig.pulso.diag.PulsoDiagnostics.log("Bridge", "Rebuilding stalled WebView bridge after backoff (timeouts=$consecutiveTimeouts)")
                        destroyInternal()
                        consecutiveTimeouts = 0
                    } else {
                        // Keep the in-flight WebView alive so it can finish loading without Main-thread churn
                        val lateOk = withTimeoutOrNull(3_000L) { readyDeferred.await() } ?: false
                        if (lateOk) {
                            syncCookies(cookieHeader)
                            return@withContext true
                        }
                        return@withContext false
                    }
                } else if (webView == null && now < nextRebuildAllowedAtMs) {
                    return@withContext false
                }
                if (webView == null) {
                    readyDeferred = CompletableDeferred()
                    syncCookies(cookieHeader)
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Bridge", "Initializing mounted 1x1 WebView signing bridge")
                    val wv = WebView(appContext).apply {
                        alpha = 0f; isFocusable = false; isFocusableInTouchMode = false
                        settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.databaseEnabled = true
                        settings.allowFileAccess = false; settings.allowContentAccess = false
                        @Suppress("DEPRECATION") run { settings.allowFileAccessFromFileURLs = false; settings.allowUniversalAccessFromFileURLs = false }
                        settings.loadsImagesAutomatically = false; settings.blockNetworkImage = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.userAgentString = DouyinSessionManager.DESKTOP_USER_AGENT
                        addJavascriptInterface(JsCallback(), "PulsoBridge")
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?): Boolean {
                                val h = r?.url?.host?.lowercase().orEmpty()
                                val allowed = h.endsWith("douyin.com") || h.endsWith("iesdouyin.com") || h.endsWith("bytedance.com") || h.endsWith("snssdk.com") || h.endsWith("zijieapi.com")
                                return !allowed
                            }
                            override fun shouldInterceptRequest(v: WebView?, r: WebResourceRequest?): android.webkit.WebResourceResponse? {
                                val u = r?.url?.toString()?.lowercase().orEmpty()
                                if (u.isNotBlank() && !u.contains("/aweme/v1/") && !u.contains("/aweme/v2/") && !u.contains("passport") && !u.contains("sso")) {
                                    val isHeavy = u.contains(".mp4") || u.contains(".m4s") || u.contains(".ts?") || u.contains(".webm") ||
                                        u.contains(".woff") || u.contains(".ttf") || u.contains(".otf") || u.contains(".css") ||
                                        u.contains(".png") || u.contains(".jpg") || u.contains(".jpeg") || u.contains(".webp") || u.contains(".gif") || u.contains(".svg") ||
                                        u.contains("douyinpic.com") || u.contains("douyinvod.com") || u.contains("byteimg.com") || u.contains("pstatp.com") ||
                                        u.contains("mon.zijieapi.com") || u.contains("mcs.snssdk.com") || u.contains("app_log")
                                    if (isHeavy) {
                                        return android.webkit.WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
                                    }
                                }
                                return super.shouldInterceptRequest(v, r)
                            }
                            override fun onPageFinished(v: WebView?, url: String?) {
                                if (!readyDeferred.isCompleted && url?.contains(DouyinEndpoints.HOST) == true) {
                                    isWarmedUp = true
                                    warmUpBackoffMs = 15_000L
                                    nextRebuildAllowedAtMs = 0L
                                    consecutiveTimeouts = 0
                                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Bridge", "WebView ready on douyin host")
                                    readyDeferred.complete(true)
                                }
                            }
                        }
                    }
                    hostContainer?.addView(wv, android.view.ViewGroup.LayoutParams(1, 1))
                    webView = wv
                    wv.loadUrl(DouyinEndpoints.apiUrl("/").addQueryParameter("recommend", "1").build().toString())
                }
                val ok = withTimeoutOrNull(7_500L) { readyDeferred.await() } ?: false
                if (ok) {
                    kotlinx.coroutines.delay(350L)
                } else {
                    consecutiveTimeouts++
                    nextRebuildAllowedAtMs = SystemClock.elapsedRealtime() + warmUpBackoffMs
                    warmUpBackoffMs = (warmUpBackoffMs * 2L).coerceAtMost(60_000L)
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("Bridge", "Warm-up timed out (7.5s, keeping alive, backoff=${warmUpBackoffMs / 1000}s)")
                }
                ok
            }
        }
    }

    fun syncCookies(cookieHeader: String) {
        if (cookieHeader.isBlank()) return
        val h = cookieHeader.hashCode()
        if (h == lastSyncedCookieHash) return
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        val origin = DouyinEndpoints.baseOrigin()
        cookieHeader.split(";").forEach { part ->
            val t = part.trim()
            if (t.contains("=")) cm.setCookie(origin, "$t; Domain=.douyin.com; Path=/")
        }
        cm.flush()
        lastSyncedCookieHash = h
    }

    suspend fun signedFetch(relativeUrl: String, method: String, jsonBody: String?, cookieHeader: String): String? {
        for (attempt in 0..1) {
            if (!ensureWarmedUp(cookieHeader)) { consecutiveTimeouts++; return null }
            val id = seq.getAndIncrement()
            val def = CompletableDeferred<String>()
            pending[id] = def
            val bodyArg = if (jsonBody != null) JSONObject.quote(jsonBody) else "null"
            val js = "(function(){try{var x=new XMLHttpRequest();x.open(${JSONObject.quote(method)},${JSONObject.quote(relativeUrl)},true);x.withCredentials=true;x.timeout=6200;x.setRequestHeader('Accept','application/json,text/plain,*/*');if($bodyArg!==null){x.setRequestHeader('Content-Type','application/json;charset=UTF-8');}x.onload=function(){window.PulsoBridge.onResult($id,x.responseText||'');};x.onerror=function(){window.PulsoBridge.onResult($id,'');};x.ontimeout=function(){window.PulsoBridge.onResult($id,'');};x.send($bodyArg);}catch(e){window.PulsoBridge.onResult($id,'');}})();"
            withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
            val res = withTimeoutOrNull(6_800L) { def.await() }
            pending.remove(id)
            com.poixtig.pulso.diag.PulsoDiagnostics.log("Bridge", "XHR $method try=$attempt len=${res?.length ?: -1}")
            if (!res.isNullOrBlank()) {
                consecutiveTimeouts = 0
                return res
            }
            consecutiveTimeouts++
            if (attempt == 0) kotlinx.coroutines.delay(250L)
        }
        return null
    }

    /** Real WebView signature-only fallback: invokes Douyin's own window.use('webSignUrl') to sign URL without downloading JSON. */
    suspend fun signUrlViaWebSign(path: String, encodedQuery: String, cookieHeader: String): String? {
        if (!ensureWarmedUp(cookieHeader)) return null
        val id = seq.getAndIncrement()
        val def = CompletableDeferred<String>()
        pending[id] = def
        val target = "${DouyinEndpoints.baseOrigin()}$path?$encodedQuery"
        val js = "(function(){try{var u=${JSONObject.quote(target)};if(typeof window.use==='function'){var fn=window.use('webSignUrl');if(typeof fn==='function'){var r=fn(u);var out=(r&&r.url)?r.url:(typeof r==='string'?r:'');window.PulsoBridge.onResult($id,out||'');return;}}window.PulsoBridge.onResult($id,'');}catch(e){window.PulsoBridge.onResult($id,'');}})();"
        return try {
            withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
            withTimeoutOrNull(3_000L) { def.await() }?.takeIf { it.contains("x-secsdk-web-signature=") }
        } finally {
            pending.remove(id)
        }
    }

    /** Signature-only fallback: intercepts XHR open and aborts before network so WebView NEVER transfers JSON bodies. */
    suspend fun extractABogusSignature(relativeUrl: String, cookieHeader: String): String? {
        if (!ensureWarmedUp(cookieHeader)) return null
        val id = seq.getAndIncrement()
        val def = CompletableDeferred<String>()
        pending[id] = def
        val js = "(function(){try{var orig=XMLHttpRequest.prototype.open;var cap='';var x=new XMLHttpRequest();x.open=function(m,u){cap=String(u||'');return orig.apply(this,arguments);};x.open('GET',${JSONObject.quote(relativeUrl)},true);var oSend=x.send;try{x.abort();}catch(_){}var m=cap.match(/[?&]a_bogus=([^&]+)/);window.PulsoBridge.onResult($id,m?decodeURIComponent(m[1]):'');}catch(e){window.PulsoBridge.onResult($id,'');}})();"
        return try {
            withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
            withTimeoutOrNull(3_000L) { def.await() }?.takeIf { it.length >= 24 }
        } finally {
            pending.remove(id)
        }
    }

    fun isReady(): Boolean = isWarmedUp && webView != null

    /** Lightweight form-urlencoded POST inside already-warmed WebView (only used if already ready). */
    suspend fun executePostForm(relativeUrl: String, formBody: String, cookieHeader: String): String? {
        if (!isReady()) return null
        val id = seq.getAndIncrement()
        val def = CompletableDeferred<String>()
        pending[id] = def
        val js = "(function(){try{fetch(" + JSONObject.quote(relativeUrl) + ",{method:'POST',credentials:'include',headers:{'Content-Type':'application/x-www-form-urlencoded; charset=UTF-8','Accept':'application/json, text/plain, */*'},body:" + JSONObject.quote(formBody) + "}).then(function(r){return r.text().then(function(t){window.PulsoBridge.onResult(" + id + ",r.status+'|'+t.slice(0,240));});}).catch(function(e){window.PulsoBridge.onResult(" + id + ",'0|'+String(e));});}catch(e){window.PulsoBridge.onResult(" + id + ",'0|'+String(e));}})();"
        return try {
            withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
            withTimeoutOrNull(6_000L) { def.await() }
        } finally {
            pending.remove(id)
        }
    }

    /** Lightweight POST fetch inside mounted 1x1 WebView for write-API (digg) 403 fallback. */
    suspend fun executePostFetch(relativeUrl: String, cookieHeader: String): String? {
        if (!ensureWarmedUp(cookieHeader)) return null
        val id = seq.getAndIncrement()
        val def = CompletableDeferred<String>()
        pending[id] = def
        val js = "(function(){try{fetch(" + JSONObject.quote(relativeUrl) + ",{method:'POST',credentials:'include',headers:{'Accept':'application/json, text/plain, */*'}}).then(function(r){return r.text().then(function(t){window.PulsoBridge.onResult(" + id + ",r.status+'|'+t.slice(0,240));});}).catch(function(e){window.PulsoBridge.onResult(" + id + ",'0|'+String(e));});}catch(e){window.PulsoBridge.onResult(" + id + ",'0|'+String(e));}})();"
        return try {
            withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
            withTimeoutOrNull(8_000L) { def.await() }
        } finally {
            pending.remove(id)
        }
    }

    private fun destroyInternal() {
        pending.values.forEach { it.cancel() }; pending.clear()
        webView?.let { wv -> (wv.parent as? android.view.ViewGroup)?.removeView(wv); wv.destroy() }
        webView = null; isWarmedUp = false
    }

    private fun runOnMain(block: () -> Unit) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) block()
        else android.os.Handler(android.os.Looper.getMainLooper()).post(block)
    }

    fun resetBridgeForAccountChange() { DouyinInteractApi.resetCommentChannelCircuit(); runOnMain { destroyInternal(); consecutiveTimeouts = 0; lastSyncedCookieHash = 0; warmUpBackoffMs = 15_000L; nextRebuildAllowedAtMs = 0L } }
    fun destroy() { runOnMain { destroyInternal(); hostContainer = null } }

    inner class JsCallback {
        @JavascriptInterface
        fun onResult(callId: Int, body: String) { pending.remove(callId)?.complete(body) }
    }
}

