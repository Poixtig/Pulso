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

