package com.poixtig.pulso.data.api

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.poixtig.pulso.data.prefs.PulsoPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class FeedChannel(val label: String, val key: String, val tagId: String = "") {
    RECOMMEND("推荐", "recommend", ""),
    FEATURED("精选", "featured", ""),
    FOLLOW("关注", "follow", ""),
    KNOWLEDGE("知识", "knowledge", "300203"),
    MOVIE("影视", "movie", "300201"),
    GAME("游戏", "game", "300205"),
    FOOD("美食", "food", "300204"),
    ANIME("二次元", "anime", "300206"),
    MUSIC("音乐", "music", "300209")
}

enum class CookieHealth(val label: String) {
    GUEST("访客态"), VALID("已登录"), EXPIRED("Cookie 已失效"), RISK_CONTROL("触发风控验证")
}


data class AccountCheckResult(
    val health: CookieHealth,
    val nickname: String = "",
    val maskedUid: String = "",
    val cookieKeys: List<String> = emptyList(),
    val detailMessage: String = ""
)

data class ShortVideoItem(
    val awemeId: String, val desc: String, val authorName: String, val authorId: String, val authorUid: String = "", val authorAvatarUrl: String = "",
    val videoUrl: String, val backupUrls: List<String> = emptyList(), val coverUrl: String = "",
    val durationMs: Long = 0L, val width: Int = 1080, val height: Int = 1920,
    val codecLabel: String = "H.264", val resolutionLabel: String = "1080P",
    val likeCount: Long = 0L, val commentCount: Long = 0L, val collectCount: Long = 0L, val shareCount: Long = 0L,
    val isLiked: Boolean = false, val isCollected: Boolean = false,
    val createTimeSec: Long = 0L, val followStatus: Int = 0,
    val mixId: String = "", val mixName: String = "", val mixCurrentEpisode: Int = 0, val mixTotalEpisodes: Int = 0, val h264FallbackUrl: String = "", val isTop: Boolean = false, val liveRoomId: String = "",
    val isImagePost: Boolean = false, val imageUrls: List<String> = emptyList(), val musicUrl: String = ""
)

data class FeedFetchDiagnostic(
    val channel: FeedChannel = FeedChannel.RECOMMEND, val refreshIndex: Int = 1,
    val lastRawCount: Int = 0, val lastUniqueCount: Int = 0,
    val lastDuplicateRatePercent: Int = 0, val backfillAttempts: Int = 0,
    val cookieHealth: CookieHealth = CookieHealth.GUEST, val statusMessage: String = "就绪"
)

sealed class FeedApiError(message: String) : Exception(message) {
    class RiskControl(message: String) : FeedApiError(message)
    class CookieRequired(message: String) : FeedApiError(message)
    class Network(message: String) : FeedApiError(message)
}

data class RawFeedPage(
    val items: List<ShortVideoItem>, val nextCursor: Long? = null,
    val hasMore: Boolean = true, val viaSigningBridge: Boolean = false
)

object DouyinEndpoints {
    const val HOST = "www.douyin.com"
    const val TTWID_HOST = "ttwid.bytedance.com"
    fun baseOrigin(): String = HttpUrl.Builder().scheme("https").host(HOST).build().toString()
    fun apiUrl(path: String): HttpUrl.Builder = HttpUrl.Builder().scheme("https").host(HOST).encodedPath(path)
    fun ttwidRegisterUrl(): HttpUrl = HttpUrl.Builder().scheme("https").host(TTWID_HOST).encodedPath("/ttwid/union/register/").build()
}

class DouyinSessionManager(
    private val preferences: PulsoPreferences,
    private val httpClient: OkHttpClient
) {
    private val random = SecureRandom()

    fun resolveMsToken(cookieHeader: String): String =
        extractCookie(cookieHeader, "msToken")?.takeIf { it.length >= 32 } ?: generateMsToken()

    fun generateMsToken(length: Int = 107): String = buildString(length) {
        repeat(length) { append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)]) }
    }

    fun getOrCreateWebId(): String {
        val existing = preferences.settings.value.webid
        if (existing.length >= 18) return existing
        val gen = buildString(19) { append('7'); repeat(18) { append(random.nextInt(10)) } }
        preferences.update { it.copy(webid = gen) }
        return gen
    }

    suspend fun ensureTtwid(): String = withContext(Dispatchers.IO) {
        val cur = preferences.settings.value
        val fromCk = extractCookie(cur.cookie, "ttwid")
        if (!fromCk.isNullOrBlank()) {
            if (fromCk != cur.ttwid) preferences.update { it.copy(ttwid = fromCk) }
            return@withContext fromCk
        }
        if (cur.ttwid.isNotBlank()) return@withContext cur.ttwid
        runCatching {
            val body = """{"region":"cn","aid":6383,"needFid":false,"service":"www.ixigua.com","migrate_info":{"ticket":"","source":"node"},"cbUrlProtocol":"https","union":true}"""
            val req = Request.Builder().url(DouyinEndpoints.ttwidRegisterUrl())
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("User-Agent", DESKTOP_USER_AGENT).build()
            httpClient.newCall(req).execute().use { resp ->
                for (h in resp.headers("Set-Cookie")) {
                    val v = extractCookie(h, "ttwid")
                    if (!v.isNullOrBlank()) {
                        preferences.update { it.copy(ttwid = v) }
                        return@withContext v
                    }
                }
            }
        }
        ""
    }

    suspend fun buildEffectiveCookieHeader(): String {
        val ttwid = ensureTtwid()
        val raw = preferences.settings.value.cookie.trim()
        val map = LinkedHashMap<String, String>()
        val wvCk = DouyinWebSign.getWebViewCookieString()
        fun absorb(src: String, overwrite: Boolean) {
            src.split(";").forEach { part ->
                val t = part.trim()
                val eq = t.indexOf('=')
                if (eq > 0) {
                    val k = t.substring(0, eq).trim()
                    val v = t.substring(eq + 1).trim()
                    if (k.isNotBlank() && v.isNotBlank() && (overwrite || !map.containsKey(k))) map[k] = v
                }
            }
        }
        if (wvCk.isNotBlank()) absorb(wvCk, overwrite = true)
        if (raw.isNotBlank()) absorb(raw, overwrite = true)
        if (ttwid.isNotBlank() && !map.containsKey("ttwid")) map["ttwid"] = ttwid
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    suspend fun validateCookieHealth(): CookieHealth = withContext(Dispatchers.IO) {
        val raw = preferences.settings.value.cookie.trim()
        if (raw.isBlank()) return@withContext CookieHealth.GUEST
        if (!raw.contains("sessionid=") && !raw.contains("sessionid_ss=") && !raw.contains("passport_csrf_token=")) {
            return@withContext CookieHealth.EXPIRED
        }
        runCatching {
            val url = DouyinEndpoints.apiUrl("/aweme/v1/web/im/user/info/")
                .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383").build()
            val req = Request.Builder().url(url).get()
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Referer", DouyinEndpoints.baseOrigin())
                .header("Cookie", buildEffectiveCookieHeader()).build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                when {
                    text.contains("verify_check", true) -> CookieHealth.RISK_CONTROL
                    resp.isSuccessful && text.contains("\"status_code\":0") -> CookieHealth.VALID
                    text.contains("\"status_code\":8") -> CookieHealth.EXPIRED
                    else -> CookieHealth.EXPIRED
                }
            }
        }.getOrElse { CookieHealth.EXPIRED }
    }

        fun extractCookieKeyNames(raw: String): List<String> = raw.split(";")
        .mapNotNull { it.trim().substringBefore("=", "").takeIf { k -> k.isNotBlank() } }.distinct()

    suspend fun verifyRealAccount(webBridge: DouyinWebBridge? = null): AccountCheckResult = withContext(Dispatchers.IO) {
        val raw = preferences.settings.value.cookie.trim()
        val keys = extractCookieKeyNames(raw)
        if (raw.isBlank()) {
            preferences.update { it.copy(cachedNickname = "", cachedMaskedUid = "") }
            return@withContext AccountCheckResult(CookieHealth.GUEST, cookieKeys = keys, detailMessage = "当前未登录（访客态），本地无 Cookie")
        }
        val requiredAny = listOf("sessionid", "sessionid_ss", "sid_tt", "uid_tt")
        val hasCore = requiredAny.any { it in keys }
        if (!hasCore) {
            preferences.update { it.copy(cachedNickname = "", cachedMaskedUid = "") }
            return@withContext AccountCheckResult(CookieHealth.EXPIRED, cookieKeys = keys, detailMessage = "缺少核心鉴权键（需含 sessionid/sid_tt/uid_tt），当前仅有：${keys.joinToString(", ")}")
        }
        val effectiveCookie = buildEffectiveCookieHeader()
        // 1) Try /passport/web/account/info/ via OkHttp + WebBridge
        val passportPaths = listOf("/aweme/v1/web/user/profile/self/?device_platform=webapp&aid=6383&source=channel_pc_web&personal_center_strategy=1", "/passport/web/account/info/")
        var lastReason = "未能从抖音获取账号资料"
        for (path in passportPaths) {
            var body = ""
            val quickClient = httpClient.newBuilder().connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS).readTimeout(6, java.util.concurrent.TimeUnit.SECONDS).callTimeout(7, java.util.concurrent.TimeUnit.SECONDS).build()
            if (body.isBlank()) {
                runCatching {
                    val cleanPath = path.substringBefore("?")
                    val b = DouyinEndpoints.apiUrl(cleanPath)
                    if (path.contains("?")) {
                        path.substringAfter("?").split("&").forEach { kv ->
                            val parts = kv.split("=", limit = 2)
                            if (parts.size == 2) b.addQueryParameter(parts[0], parts[1])
                        }
                    }
                    val req = Request.Builder().url(b.build()).get()
                        .header("User-Agent", DESKTOP_USER_AGENT)
                        .header("Referer", DouyinEndpoints.baseOrigin())
                        .header("Cookie", effectiveCookie).build()
                    quickClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) lastReason = "$cleanPath HTTP ${resp.code}"
                        else body = resp.body?.string().orEmpty()
                    }
                }.onFailure { lastReason = "网络异常：${it.message}" }
            }
            if (body.isBlank() && webBridge != null && path == passportPaths.first()) { body = kotlinx.coroutines.withTimeoutOrNull(6_000L) { webBridge.signedFetch(path, "GET", null, effectiveCookie) }.orEmpty() }
            if (body.isBlank()) continue
            if (body.contains("verify_check", true)) {
                return@withContext AccountCheckResult(CookieHealth.RISK_CONTROL, cookieKeys = keys, detailMessage = "触发抖音人机验证（verify_check），请重新扫码登录")
            }
            val parsed = runCatching { JSONObject(body) }.getOrNull() ?: continue
            // Case A: /passport/web/account/info/ -> data.screen_name / data.user_id_str
            val dataObj = parsed.optJSONObject("data")
            val userObj = parsed.optJSONObject("user")
            val nick = dataObj?.optString("screen_name")?.takeIf { it.isNotBlank() }
                ?: dataObj?.optString("name")?.takeIf { it.isNotBlank() }
                ?: userObj?.optString("nickname")?.takeIf { it.isNotBlank() }
                ?: ""
            val uidRaw = dataObj?.optString("user_id_str")?.takeIf { it.isNotBlank() && it != "0" }
                ?: dataObj?.optLong("user_id", 0L)?.takeIf { it > 0L }?.toString()
                ?: userObj?.optString("unique_id")?.takeIf { it.isNotBlank() }
                ?: userObj?.optString("short_id")?.takeIf { it.isNotBlank() }
                ?: userObj?.optString("uid")?.takeIf { it.isNotBlank() && it != "0" }
                ?: ""
            if (nick.isNotBlank()) {
                val masked = if (uidRaw.length >= 6) uidRaw.take(3) + "***" + uidRaw.takeLast(3) else uidRaw
                preferences.update { it.copy(cachedNickname = nick, cachedMaskedUid = masked) }
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Auth", "Verified real account nick=$nick uid=$masked keys=${keys.size}")
                return@withContext AccountCheckResult(
                    health = CookieHealth.VALID, nickname = nick, maskedUid = masked, cookieKeys = keys,
                    detailMessage = "登录态真实有效\n昵称：@$nick${if (masked.isNotBlank()) "\nID：$masked" else ""}\n已携带关键键：${keys.filter { it in listOf("sessionid","sessionid_ss","sid_tt","uid_tt","ttwid","odin_tt","passport_csrf_token") }.joinToString(", ")}"
                )
            } else {
                val errCode = parsed.optInt("status_code", dataObj?.optInt("error_code", -1) ?: -1)
                val desc = dataObj?.optString("description").orEmpty().ifBlank { parsed.optString("status_msg").orEmpty() }
                lastReason = "接口未返回用户信息（code=$errCode ${desc.take(60)}），当前 Cookie 可能已过期"
            }
        }
        preferences.update { it.copy(cachedNickname = "", cachedMaskedUid = "") }
        com.poixtig.pulso.diag.PulsoDiagnostics.log("Auth", "Verification failed: $lastReason keys=[${keys.joinToString(",")}]")
        AccountCheckResult(CookieHealth.EXPIRED, cookieKeys = keys, detailMessage = "登录态失效：$lastReason\n已存键名：${keys.joinToString(", ")}")
    }

    private fun extractCookie(header: String, key: String): String? =
        header.split(";").map { it.trim() }.firstOrNull { it.startsWith("$key=") }?.substringAfter("$key=")?.trim()

    companion object {
        const val DESKTOP_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
        private const val TOKEN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-"
    }
}

object HardwareCodecProbe {
    private val supportedMimes: Set<String> by lazy {
        val set = mutableSetOf<String>()
        runCatching {
            val list = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
            for (info in list.codecInfos) {
                if (info.isEncoder) continue
                val isHw = if (android.os.Build.VERSION.SDK_INT >= 29) !info.isSoftwareOnly else !info.name.lowercase().startsWith("omx.google")
                if (isHw) info.supportedTypes.forEach { set.add(it.lowercase()) }
            }
        }
        set
    }
    fun supportsHevcHw(): Boolean = "video/hevc" in supportedMimes
    fun supportsAv1Hw(): Boolean = "video/av01" in supportedMimes
    fun supportsAvcHw(): Boolean = "video/avc" in supportedMimes || supportedMimes.isEmpty()
}

class DouyinWebBridge(private val appContext: Context) {
    private var webView: WebView? = null
    private var hostContainer: android.view.ViewGroup? = null
    private var readyDeferred = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val seq = AtomicInteger(1)
    private var consecutiveTimeouts = 0
    @Volatile var isWarmedUp: Boolean = false
        private set

    fun attachHostContainer(container: android.view.ViewGroup) {
        hostContainer = container
        webView?.let { wv ->
            if (wv.parent == null) container.addView(wv, android.view.ViewGroup.LayoutParams(1, 1))
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun ensureWarmedUp(cookieHeader: String): Boolean = withContext(Dispatchers.Main) {
        if (consecutiveTimeouts >= 2) {
            com.poixtig.pulso.diag.PulsoDiagnostics.log("Bridge", "Rebuilding stalled WebView bridge after $consecutiveTimeouts timeouts")
            destroyInternal()
            consecutiveTimeouts = 0
        }
        if (isWarmedUp && webView != null) { syncCookies(cookieHeader); return@withContext true }
        if (webView == null) {
            readyDeferred = CompletableDeferred()
            syncCookies(cookieHeader)
            com.poixtig.pulso.diag.PulsoDiagnostics.log("Bridge", "Initializing mounted 1x1 WebView signing bridge")
            val wv = WebView(hostContainer?.context ?: appContext).apply {
                alpha = 0f; isFocusable = false; isFocusableInTouchMode = false
                settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.databaseEnabled = true
                settings.loadsImagesAutomatically = false; settings.blockNetworkImage = true
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.userAgentString = DouyinSessionManager.DESKTOP_USER_AGENT
                addJavascriptInterface(JsCallback(), "PulsoBridge")
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?) = false
                    override fun shouldInterceptRequest(v: WebView?, r: WebResourceRequest?): android.webkit.WebResourceResponse? {
                        val u = r?.url?.toString()?.lowercase().orEmpty()
                        if (u.isNotBlank() && !u.contains("/aweme/v1/") && !u.contains("/aweme/v2/") && !u.contains("passport") && !u.contains("sso")) {
                            val isHeavy = u.contains(".mp4") || u.contains(".m4s") || u.contains(".ts?") || u.contains(".webm") ||
                                u.contains(".woff") || u.contains(".ttf") || u.contains(".otf") ||
                                u.contains(".png") || u.contains(".jpg") || u.contains(".jpeg") || u.contains(".webp") || u.contains(".gif") || u.contains(".svg") ||
                                u.contains("douyinpic.com") || u.contains("douyinvod.com") || u.contains("mon.zijieapi.com") || u.contains("mcs.snssdk.com")
                            if (isHeavy) {
                                return android.webkit.WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
                            }
                        }
                        return super.shouldInterceptRequest(v, r)
                    }
                    override fun onPageFinished(v: WebView?, url: String?) {
                        if (!readyDeferred.isCompleted && url?.contains(DouyinEndpoints.HOST) == true) {
                            isWarmedUp = true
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
        if (ok) kotlinx.coroutines.delay(450L)
        else com.poixtig.pulso.diag.PulsoDiagnostics.log("Bridge", "Warm-up timed out (7.5s)")
        ok
    }

    fun syncCookies(cookieHeader: String) {
        if (cookieHeader.isBlank()) return
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        val origin = DouyinEndpoints.baseOrigin()
        cookieHeader.split(";").forEach { part ->
            val t = part.trim()
            if (t.contains("=")) cm.setCookie(origin, "$t; Domain=.douyin.com; Path=/")
        }
        cm.flush()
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
        withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
        val res = withTimeoutOrNull(3_000L) { def.await() }
        return res?.takeIf { it.contains("x-secsdk-web-signature=") }
    }

    /** Signature-only fallback: intercepts XHR open and aborts before network so WebView NEVER transfers JSON bodies. */
    suspend fun extractABogusSignature(relativeUrl: String, cookieHeader: String): String? {
        if (!ensureWarmedUp(cookieHeader)) return null
        val id = seq.getAndIncrement()
        val def = CompletableDeferred<String>()
        pending[id] = def
        val js = "(function(){try{var orig=XMLHttpRequest.prototype.open;var cap='';var x=new XMLHttpRequest();x.open=function(m,u){cap=String(u||'');return orig.apply(this,arguments);};x.open('GET',${JSONObject.quote(relativeUrl)},true);var oSend=x.send;try{x.abort();}catch(_){}var m=cap.match(/[?&]a_bogus=([^&]+)/);window.PulsoBridge.onResult($id,m?decodeURIComponent(m[1]):'');}catch(e){window.PulsoBridge.onResult($id,'');}})();"
        withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
        val res = withTimeoutOrNull(3_000L) { def.await() }
        return res?.takeIf { it.length >= 24 }
    }

    fun isReady(): Boolean = isWarmedUp && webView != null

    /** Lightweight form-urlencoded POST inside already-warmed WebView (only used if already ready). */
    suspend fun executePostForm(relativeUrl: String, formBody: String, cookieHeader: String): String? {
        if (!isReady()) return null
        val id = seq.getAndIncrement()
        val def = CompletableDeferred<String>()
        pending[id] = def
        val js = "(function(){try{fetch(" + JSONObject.quote(relativeUrl) + ",{method:'POST',credentials:'include',headers:{'Content-Type':'application/x-www-form-urlencoded; charset=UTF-8','Accept':'application/json, text/plain, */*'},body:" + JSONObject.quote(formBody) + "}).then(function(r){return r.text().then(function(t){window.PulsoBridge.onResult(" + id + ",r.status+'|'+t.slice(0,240));});}).catch(function(e){window.PulsoBridge.onResult(" + id + ",'0|'+String(e));});}catch(e){window.PulsoBridge.onResult(" + id + ",'0|'+String(e));}})();"
        withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
        return withTimeoutOrNull(6_000L) { def.await() }
    }

    /** Lightweight POST fetch inside mounted 1x1 WebView for write-API (digg) 403 fallback. */
    suspend fun executePostFetch(relativeUrl: String, cookieHeader: String): String? {
        if (!ensureWarmedUp(cookieHeader)) return null
        val id = seq.getAndIncrement()
        val def = CompletableDeferred<String>()
        pending[id] = def
        val js = "(function(){try{fetch(" + JSONObject.quote(relativeUrl) + ",{method:'POST',credentials:'include',headers:{'Accept':'application/json, text/plain, */*'}}).then(function(r){return r.text().then(function(t){window.PulsoBridge.onResult(" + id + ",r.status+'|'+t.slice(0,240));});}).catch(function(e){window.PulsoBridge.onResult(" + id + ",'0|'+String(e));});}catch(e){window.PulsoBridge.onResult(" + id + ",'0|'+String(e));}})();"
        withContext(Dispatchers.Main) { webView?.evaluateJavascript(js, null) }
        return withTimeoutOrNull(8_000L) { def.await() }
    }

    private fun destroyInternal() {
        pending.values.forEach { it.cancel() }; pending.clear()
        webView?.let { wv -> (wv.parent as? android.view.ViewGroup)?.removeView(wv); wv.destroy() }
        webView = null; isWarmedUp = false
    }

    fun resetBridgeForAccountChange() { destroyInternal(); consecutiveTimeouts = 0 }
    fun destroy() { destroyInternal(); hostContainer = null }

    inner class JsCallback {
        @JavascriptInterface
        fun onResult(callId: Int, body: String) { pending.remove(callId)?.complete(body) }
    }
}

class DouyinFeedApi(
    private val httpClient: OkHttpClient,
    private val sessionManager: DouyinSessionManager,
    private val webBridge: DouyinWebBridge? = null
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun fetchFeedPage(
        channel: FeedChannel, refreshIndex: Int, cursor: Long = 0L, count: Int = 12,
        qualityPref: com.poixtig.pulso.data.prefs.VideoQualityPref = com.poixtig.pulso.data.prefs.VideoQualityPref.AUTO, codecPref: com.poixtig.pulso.data.prefs.VideoCodecPref = com.poixtig.pulso.data.prefs.VideoCodecPref.AUTO
    ): RawFeedPage = withContext(Dispatchers.IO) {
        val cookieHeader = sessionManager.buildEffectiveCookieHeader()
        // CRITICAL FIX: use REAL session msToken (not random fake token every pull!) so Douyin tracks seen videos!
        val msToken = sessionManager.resolveMsToken(cookieHeader)
        val webid = sessionManager.getOrCreateWebId()
        val safeIdx = refreshIndex.coerceIn(1, 50)

        val (urlObj, method, bodyJson) = when (channel) {
            FeedChannel.RECOMMEND -> Triple(
                DouyinEndpoints.apiUrl("/aweme/v1/web/tab/feed/")
                    .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
                    .addQueryParameter("channel", "channel_pc_web").addQueryParameter("live_insert_room", "0")
                    .addQueryParameter("refresh_index", safeIdx.toString())
                    .addQueryParameter("globalwid", webid)
                    .addQueryParameter("fresh_type", "0")
                    .addQueryParameter("pull_type", if (safeIdx <= 1) "0" else "2")
                    .addQueryParameter("count", count.coerceAtLeast(20).toString())
                    .addQueryParameter("pc_client_type", "1").addQueryParameter("version_code", "170400")
                    .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build(),
                "GET", null
            )
            FeedChannel.FEATURED -> Triple(
                DouyinEndpoints.apiUrl("/aweme/v2/web/module/feed/")
                    .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
                    .addQueryParameter("channel", "channel_pc_web").addQueryParameter("module_id", "3003101")
                    .addQueryParameter("count", "20").addQueryParameter("refresh_index", safeIdx.toString())
                    .addQueryParameter("refer_type", "10").addQueryParameter("pc_client_type", "1")
                    .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build(),
                "POST", "{}"
            )
            FeedChannel.FOLLOW -> {
                if (!cookieHeader.contains("sessionid")) throw FeedApiError.CookieRequired("关注流需要有效登录态，请扫码推送 Cookie")
                Triple(
                    DouyinEndpoints.apiUrl("/aweme/v1/web/follow/feed/")
                        .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
                        .addQueryParameter("channel", "channel_pc_web").addQueryParameter("cursor", cursor.toString())
                        .addQueryParameter("level", "1").addQueryParameter("count", "20")
                        .addQueryParameter("pull_type", if (cursor == 0L) "0" else "2")
                        .addQueryParameter("pc_client_type", "1").addQueryParameter("webid", webid)
                        .addQueryParameter("msToken", msToken).build(),
                    "GET", null
                )
            }
            else -> Triple(
                DouyinEndpoints.apiUrl("/aweme/v1/web/channel/feed/")
                    .addQueryParameter("device_platform", "webapp").addQueryParameter("aid", "6383")
                    .addQueryParameter("channel", "channel_pc_web")
                    .addQueryParameter("tag_id", channel.tagId)
                    .addQueryParameter("count", "16")
                    .addQueryParameter("refresh_index", safeIdx.toString())
                    .addQueryParameter("pull_type", if (safeIdx <= 1) "0" else "2")
                    .addQueryParameter("pc_client_type", "1").addQueryParameter("version_code", "170400")
                    .addQueryParameter("webid", webid).addQueryParameter("msToken", msToken).build(),
                "GET", null
            )
        }

        var usedBridge = false
        var bodyText = ""
        val rel = buildString {
            append(urlObj.encodedPath)
            urlObj.encodedQuery?.let { append('?').append(it) }
        }
        fun executeOkHttp(targetUrl: okhttp3.HttpUrl): String {
            val req = Request.Builder().url(targetUrl)
                .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                .header("Referer", DouyinEndpoints.baseOrigin() + "/")
                .header("Accept", "application/json, text/plain, */*")
                .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
                .apply {
                    if (method == "POST") post((bodyJson ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaType()))
                    else get()
                }.build()
            return runCatching {
                httpClient.newCall(req).execute().use { r ->
                    if (r.isSuccessful) r.body?.string().orEmpty() else ""
                }
            }.onFailure { err ->
                com.poixtig.pulso.diag.PulsoDiagnostics.log("Api", "OkHttp err=${err.message}")
            }.getOrDefault("")
        }

        val rawQ = urlObj.encodedQuery.orEmpty()
        val nativeAb = runCatching { DouyinABogusSigner.signQuery(rawQ, bodyJson.orEmpty(), DouyinSessionManager.DESKTOP_USER_AGENT) }.getOrNull().orEmpty()
        val signedUrl = if (nativeAb.isNotBlank()) urlObj.newBuilder().addQueryParameter("a_bogus", nativeAb).build() else urlObj
        val t0 = System.currentTimeMillis()
        bodyText = executeOkHttp(signedUrl)
        if (bodyText.isNotBlank() && !bodyText.contains("verify_check", true)) {
            com.poixtig.pulso.diag.PulsoDiagnostics.log("FeedApi", "Native OK ch=${channel.name} ${System.currentTimeMillis() - t0}ms len=${bodyText.length}")
        } else {
            if (webBridge != null) {
                val bridgeAb = webBridge.extractABogusSignature(rel, cookieHeader)
                if (!bridgeAb.isNullOrBlank()) {
                    val bUrl = urlObj.newBuilder().addQueryParameter("a_bogus", bridgeAb).build()
                    usedBridge = true
                    bodyText = executeOkHttp(bUrl)
                    com.poixtig.pulso.diag.PulsoDiagnostics.log("FeedApi", "BridgeSig OK ch=${channel.name} ${System.currentTimeMillis() - t0}ms len=${bodyText.length}")
                }
            }
            if ((bodyText.isBlank() || bodyText.contains("verify_check", true)) && channel == FeedChannel.FOLLOW && webBridge != null) {
                val bridgeBody = webBridge.signedFetch(rel, method, bodyJson, cookieHeader)
                if (!bridgeBody.isNullOrBlank()) { bodyText = bridgeBody; usedBridge = true }
            }
        }
        if (bodyText.isBlank() && channel == FeedChannel.FOLLOW) {
            throw FeedApiError.RiskControl("关注接口签名请求未返回数据（请先在账号页校验登录态是否显示真实昵称，或按确认键重试）")
        }

        if (bodyText.isBlank()) throw FeedApiError.RiskControl("接口返回空体（可能触发风控或需扫码更新 Cookie）")
        if (bodyText.contains("verify_check", true)) throw FeedApiError.RiskControl("触发抖音风控校验（verify_check），请在网页端完成滑块验证后刷新 Cookie")
        val root = runCatching { json.parseToJsonElement(bodyText).jsonObject }.getOrElse { throw FeedApiError.Network("接口 JSON 解析失败") }
        if ((root["status_code"]?.jsonPrimitive?.intOrNull ?: 0) == 8) throw FeedApiError.CookieRequired("登录态已过期，请扫码重新推送 Cookie")

        val arr: JsonArray = when (channel) {
            FeedChannel.FOLLOW -> (root["data"] as? JsonArray) ?: (root["aweme_list"] as? JsonArray) ?: JsonArray(emptyList())
            else -> root["aweme_list"]?.jsonArray ?: JsonArray(emptyList())
        }
        val items = arr.mapNotNull { elem ->
            val o = elem as? JsonObject ?: return@mapNotNull null
            val aweme = if (channel == FeedChannel.FOLLOW && o.containsKey("aweme")) (o["aweme"] as? JsonObject) ?: o else o
            parseAweme(aweme, qualityPref, codecPref)
        }
        val finalItems = if (channel == FeedChannel.FOLLOW) {
            val onlyFollowed = items.filter { it.followStatus >= 1 }
            val ckKeyList = cookieHeader.split(";").mapNotNull { it.trim().substringBefore("=", "").takeIf { k -> k.isNotBlank() } }; val missingCore = listOf("sessionid", "ttwid", "UIFID_TEMP").filter { k -> ckKeyList.none { it.equals(k, true) } }; com.poixtig.pulso.diag.PulsoDiagnostics.log("Follow", "ckCount=${ckKeyList.size} missingCore=$missingCore raw=${items.size} followed=${onlyFollowed.size} dropped=${items.size - onlyFollowed.size}")
            if (items.isNotEmpty() && onlyFollowed.isEmpty()) {
                throw FeedApiError.CookieRequired("关注接口仅返回推荐内容（未识别到有效登录态），请重新扫码登录")
            }
            onlyFollowed
        } else items
        val nc = root["cursor"]?.jsonPrimitive?.longOrNull ?: root["min_time"]?.jsonPrimitive?.longOrNull ?: root["max_time"]?.jsonPrimitive?.longOrNull
        val hm = (root["has_more"]?.jsonPrimitive?.intOrNull ?: 1) != 0
        RawFeedPage(finalItems, nc, hm, usedBridge)
    }

    @Volatile private var cachedCsrfToken: String = ""

    private fun fetchCsrfToken(cookieHeader: String, forceRefresh: Boolean = false): String {
        if (!forceRefresh && cachedCsrfToken.isNotBlank()) return cachedCsrfToken
        val headReq = Request.Builder()
            .url(DouyinEndpoints.apiUrl("/aweme/v1/web/history/write/").build())
            .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
            .header("Referer", DouyinEndpoints.baseOrigin() + "/")
            .header("Origin", DouyinEndpoints.baseOrigin())
            .header("Cookie", cookieHeader)
            .header("x-secsdk-csrf-request", "1")
            .header("x-secsdk-csrf-version", "1.2.22")
            .head()
            .build()
        val token = runCatching {
            httpClient.newCall(headReq).execute().use { resp ->
                val raw = resp.header("x-ware-csrf-token").orEmpty().trim()
                if (raw.contains(",")) raw.split(",").getOrNull(1).orEmpty().trim() else raw
            }
        }.getOrDefault("")
        if (token.isNotBlank()) cachedCsrfToken = token
        return token
    }

    suspend fun reportWatchHistory(
        awemeId: String,
        authorUid: String,
        preItemId: String,
        preItemSeen: Boolean
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (awemeId.isBlank()) return@withContext Result.success(false)
        val cookieHeader = sessionManager.buildEffectiveCookieHeader()
        if (!cookieHeader.contains("sessionid=") && !cookieHeader.contains("sessionid_ss=")) {
            return@withContext Result.success(false)
        }
        val msToken = sessionManager.resolveMsToken(cookieHeader)
        val webid = sessionManager.getOrCreateWebId()
        val urlObj = DouyinEndpoints.apiUrl("/aweme/v1/web/history/write/")
            .addQueryParameter("device_platform", "webapp")
            .addQueryParameter("aid", "6383")
            .addQueryParameter("channel", "channel_pc_web")
            .addQueryParameter("pc_client_type", "1")
            .addQueryParameter("version_code", "190500")
            .addQueryParameter("version_name", "19.5.0")
            .addQueryParameter("cookie_enabled", "true")
            .addQueryParameter("platform", "PC")
            .addQueryParameter("webid", webid)
            .addQueryParameter("msToken", msToken)
            .build()
        val encId = java.net.URLEncoder.encode(awemeId, "UTF-8")
        val formParts = buildList {
            add("aweme_id=$encId")
            add("item_id=$encId")
            if (authorUid.isNotBlank() && authorUid.all { it.isDigit() }) {
                add("author_id=$authorUid")
            }
            if (preItemId.isNotBlank()) {
                add("pre_item_id=${java.net.URLEncoder.encode(preItemId, "UTF-8")}")
                add("pre_item_seen=${if (preItemSeen) "1" else "0"}")
            }
        }
        val formBody = formParts.joinToString("&")
        val rawQ = urlObj.encodedQuery.orEmpty()
        val ab = runCatching { DouyinABogusSigner.signQuery(rawQ, formBody, DouyinSessionManager.DESKTOP_USER_AGENT) }.getOrNull().orEmpty()
        val finalUrl = if (ab.isNotBlank()) urlObj.newBuilder().addQueryParameter("a_bogus", ab).build() else urlObj
        var code = -1
        var statusCode = -1
        for (attempt in 0..1) {
            val csrf = fetchCsrfToken(cookieHeader, forceRefresh = attempt > 0)
            val req = Request.Builder().url(finalUrl)
                .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                .header("Referer", DouyinEndpoints.baseOrigin() + "/?recommend=1")
                .header("Origin", DouyinEndpoints.baseOrigin())
                .header("Accept", "application/json, text/plain, */*")
                .header("Sec-Fetch-Dest", "empty")
                .header("Sec-Fetch-Mode", "cors")
                .header("Sec-Fetch-Site", "same-origin")
                .apply { if (csrf.isNotBlank()) header("X-Secsdk-Csrf-Token", csrf) }
                .header("Cookie", cookieHeader)
                .post(formBody.toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType()))
                .build()
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    code = resp.code
                    val txt = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && txt.isNotBlank()) {
                        statusCode = runCatching { json.parseToJsonElement(txt).jsonObject["status_code"]?.jsonPrimitive?.intOrNull ?: -1 }.getOrDefault(-1)
                    }
                }
            }
            if (statusCode == 0 || code != 403) break
            cachedCsrfToken = ""
        }
        if (statusCode != 0 && webBridge != null && webBridge.isReady()) {
            val rel = "${urlObj.encodedPath}?${urlObj.encodedQuery.orEmpty()}"
            val br = webBridge.executePostForm(rel, formBody, cookieHeader).orEmpty()
            val parts = br.split("|", limit = 2)
            val bCode = parts.getOrNull(0)?.toIntOrNull() ?: 0
            val bTxt = parts.getOrNull(1).orEmpty()
            if (bCode in 200..299 && bTxt.contains("\"status_code\":0")) {
                code = bCode
                statusCode = 0
            }
        }
        com.poixtig.pulso.diag.PulsoDiagnostics.log("HistorySync", "aweme=${awemeId.takeLast(6)} http=$code sc=$statusCode")
        if (statusCode == 0) Result.success(true) else Result.failure(IllegalStateException("http=$code sc=$statusCode"))
    }

    internal fun parseAweme(
        obj: JsonObject,
        qualityPref: com.poixtig.pulso.data.prefs.VideoQualityPref,
        codecPref: com.poixtig.pulso.data.prefs.VideoCodecPref
    ): ShortVideoItem? {
        val id = obj["aweme_id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val v = obj["video"] as? JsonObject ?: return null
        val sel = selectStream(v, qualityPref, codecPref) ?: return null
        val a = obj["author"] as? JsonObject
        val st = obj["statistics"] as? JsonObject
        val cover = (v["cover"] as? JsonObject)?.get("url_list")?.let { it as? JsonArray }?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
        val avatarUrl = ((a?.get("avatar_thumb") as? JsonObject)?.get("url_list") as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?: ((a?.get("avatar_medium") as? JsonObject)?.get("url_list") as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?: ((a?.get("avatar_larger") as? JsonObject)?.get("url_list") as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?: ""
        val h264Urls = ((v["play_addr_h264"] as? JsonObject)?.get("url_list") as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf { u -> u.startsWith("http") } }
            .orEmpty()
        val videoUri = (v["play_addr"] as? JsonObject)?.get("uri")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: (v["play_addr_h264"] as? JsonObject)?.get("uri")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val playRedirectUrl = videoUri?.let {
            DouyinEndpoints.apiUrl("/aweme/v1/play/")
                .addQueryParameter("video_id", it)
                .addQueryParameter("ratio", "1080p")
                .addQueryParameter("line", "0")
                .build().toString()
        }.orEmpty()
        val nonPrimeUrls = (sel.urls + h264Urls).filter { !it.contains("v3-web-prime") }.distinct()
        val primaryUrl = playRedirectUrl.ifBlank { nonPrimeUrls.firstOrNull() ?: sel.urls.first() }
        val h264Fallback = h264Urls.firstOrNull { !it.contains("v3-web-prime") && it != primaryUrl } ?: h264Urls.firstOrNull { it != primaryUrl }.orEmpty()
        val allBackups = (nonPrimeUrls + sel.urls + h264Urls).distinct().filter { it != primaryUrl }
        return ShortVideoItem(
            awemeId = id, desc = obj["desc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            authorName = a?.get("nickname")?.jsonPrimitive?.contentOrNull ?: "抖音创作者",
            authorId = a?.get("sec_uid")?.jsonPrimitive?.contentOrNull.orEmpty(),
            authorUid = a?.get("uid")?.jsonPrimitive?.contentOrNull.orEmpty(),
            authorAvatarUrl = avatarUrl,
            liveRoomId = a?.get("room_id_str")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "0" } ?: a?.get("room_id")?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }?.toString().orEmpty(),
            videoUrl = primaryUrl, backupUrls = allBackups, coverUrl = cover,
            durationMs = v["duration"]?.jsonPrimitive?.longOrNull ?: 0L,
            width = sel.w, height = sel.h, codecLabel = sel.codecLabel,
            resolutionLabel = when {
                minOf(sel.w, sel.h) >= 2160 || maxOf(sel.w, sel.h) >= 3840 -> "4K"
                minOf(sel.w, sel.h) >= 1440 -> "2K"
                minOf(sel.w, sel.h) >= 1080 -> "1080P"
                minOf(sel.w, sel.h) >= 720 -> "720P"
                else -> "540P"
            },
            likeCount = st?.get("digg_count")?.jsonPrimitive?.longOrNull ?: 0L,
            commentCount = st?.get("comment_count")?.jsonPrimitive?.longOrNull ?: 0L,
            collectCount = st?.get("collect_count")?.jsonPrimitive?.longOrNull ?: 0L,
            shareCount = st?.get("share_count")?.jsonPrimitive?.longOrNull ?: 0L,
                      createTimeSec = obj["create_time"]?.jsonPrimitive?.longOrNull ?: 0L,
                      followStatus = a?.get("follow_status")?.jsonPrimitive?.intOrNull ?: 0,
            mixId = (obj["mix_info"] as? JsonObject)?.get("mix_id")?.jsonPrimitive?.contentOrNull.orEmpty(),
            mixName = (obj["mix_info"] as? JsonObject)?.get("mix_name")?.jsonPrimitive?.contentOrNull.orEmpty(),
            mixCurrentEpisode = ((obj["mix_info"] as? JsonObject)?.get("statis") as? JsonObject)?.get("current_episode")?.jsonPrimitive?.intOrNull ?: 0,
            mixTotalEpisodes = ((obj["mix_info"] as? JsonObject)?.get("statis") as? JsonObject)?.get("updated_to_episode")?.jsonPrimitive?.intOrNull ?: 0,
            h264FallbackUrl = h264Fallback
        )
    }

    private data class Cand(val urls: List<String>, val w: Int, val h: Int, val codec: com.poixtig.pulso.data.prefs.VideoCodecPref, val codecLabel: String, val br: Long)

    private fun selectStream(
        v: JsonObject,
        qualityPref: com.poixtig.pulso.data.prefs.VideoQualityPref,
        codecPref: com.poixtig.pulso.data.prefs.VideoCodecPref
    ): Cand? {
        val list = mutableListOf<Cand>()
        val bitRates = v["bit_rate"] as? JsonArray
        if (bitRates != null) {
            for (e in bitRates) {
                val bo = e as? JsonObject ?: continue
                val pa = bo["play_addr"] as? JsonObject ?: continue
                val urls = (pa["url_list"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.filter { it.startsWith("http") }.orEmpty()
                if (urls.isEmpty()) continue
                val w = pa["width"]?.jsonPrimitive?.intOrNull ?: v["width"]?.jsonPrimitive?.intOrNull ?: 1080
                val h = pa["height"]?.jsonPrimitive?.intOrNull ?: v["height"]?.jsonPrimitive?.intOrNull ?: 1920
                val gear = bo["gear_name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
                val isHdrOr10Bit = (bo["HDR_type"]?.jsonPrimitive?.intOrNull ?: 0) > 0 || (bo["hdr_type"]?.jsonPrimitive?.intOrNull ?: 0) > 0 || gear.contains("hdr") || gear.contains("10bit")
                if (isHdrOr10Bit) continue
                val isHevc = (bo["is_h265"]?.jsonPrimitive?.intOrNull ?: 0) == 1 || gear.contains("bytevc1") || gear.contains("hevc")
                val isAv1 = gear.contains("av1") || (bo["is_bytevc2"]?.jsonPrimitive?.intOrNull ?: 0) == 1
                val (cPref, cLabel) = when {
                    isAv1 -> com.poixtig.pulso.data.prefs.VideoCodecPref.AV1 to "AV1"
                    isHevc -> com.poixtig.pulso.data.prefs.VideoCodecPref.H265 to "H.265"
                    else -> com.poixtig.pulso.data.prefs.VideoCodecPref.H264 to "H.264"
                }
                list.add(Cand(urls, w, h, cPref, cLabel, bo["bit_rate"]?.jsonPrimitive?.longOrNull ?: 0L))
            }
        }
        if (list.isEmpty()) {
            val pa = v["play_addr"] as? JsonObject ?: return null
            val urls = (pa["url_list"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.filter { it.startsWith("http") }.orEmpty()
            if (urls.isEmpty()) return null
            return Cand(urls, pa["width"]?.jsonPrimitive?.intOrNull ?: v["width"]?.jsonPrimitive?.intOrNull ?: 1080,
                pa["height"]?.jsonPrimitive?.intOrNull ?: v["height"]?.jsonPrimitive?.intOrNull ?: 1920,
                com.poixtig.pulso.data.prefs.VideoCodecPref.H264, "H.264", 0L)
        }

        // 1. Hardware-capable codec pool
        val hwSafe = list.filter { c ->
            when (c.codec) {
                com.poixtig.pulso.data.prefs.VideoCodecPref.AV1 -> HardwareCodecProbe.supportsAv1Hw()
                com.poixtig.pulso.data.prefs.VideoCodecPref.H265 -> HardwareCodecProbe.supportsHevcHw()
                else -> HardwareCodecProbe.supportsAvcHw()
            }
        }.ifEmpty { list }

        // 2. Apply user codec preference with graceful fallback
        val byCodec = when (codecPref) {
            com.poixtig.pulso.data.prefs.VideoCodecPref.AUTO -> hwSafe
            else -> hwSafe.filter { it.codec == codecPref }.ifEmpty { hwSafe }
        }

        // 3. Apply user quality preference (4K fully unlocked!)
        val byQuality = when (qualityPref) {
            com.poixtig.pulso.data.prefs.VideoQualityPref.ORIGINAL_4K,
            com.poixtig.pulso.data.prefs.VideoQualityPref.AUTO -> byCodec
            com.poixtig.pulso.data.prefs.VideoQualityPref.P1080 -> byCodec.filter { minOf(it.w, it.h) <= 1080 }.ifEmpty { byCodec }
            com.poixtig.pulso.data.prefs.VideoQualityPref.P720 -> byCodec.filter { minOf(it.w, it.h) <= 720 }.ifEmpty { byCodec }
        }

        return byQuality.maxWithOrNull(compareBy<Cand> { minOf(it.w, it.h) }.thenBy { it.br })
    }
}
