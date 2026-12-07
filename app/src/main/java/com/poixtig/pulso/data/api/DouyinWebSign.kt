package com.poixtig.pulso.data.api

import android.webkit.CookieManager
import java.security.MessageDigest

data class SignedWebRequest(
    val fullUrl: String,
    val extraHeaders: Map<String, String>
)

/**
 * Pure Kotlin implementation of Douyin's x-secsdk-web-signature (ArgusSecurityPlugin).
 * Required for protected paths like /aweme/v1/web/aweme/post/ and /aweme/v1/web/mix/aweme/
 * which otherwise return HTTP 403 in ~65ms.
 */
object DouyinWebSign {
    private const val SALT = "A96D855A08C0A9707F8BEF0D9A527E4E"
    private val UIFID_KEYS = listOf("uifid", "uifid_temp", "uifidtemp", "UIFID", "UIFID_TEMP", "UIFIDTEMP")

    fun extractCookieValue(cookieHeader: String, key: String): String? =
        cookieHeader.split(";").asSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter("$key=")
            ?.trim()
            ?.takeIf { it.isNotBlank() }

    fun getWebViewCookieString(): String = runCatching {
        CookieManager.getInstance().getCookie(DouyinEndpoints.baseOrigin()).orEmpty()
    }.getOrDefault("")

    fun pickUifid(cookieHeader: String): String? {
        for (k in UIFID_KEYS) {
            extractCookieValue(cookieHeader, k)?.let { return it }
        }
        val wvCk = getWebViewCookieString()
        if (wvCk.isNotBlank()) {
            for (k in UIFID_KEYS) {
                extractCookieValue(wvCk, k)?.let { return it }
            }
        }
        return null
    }

    fun pickVerifyFp(cookieHeader: String): String? {
        extractCookieValue(cookieHeader, "s_v_web_id")?.let { return it }
        val wvCk = getWebViewCookieString()
        return if (wvCk.isNotBlank()) extractCookieValue(wvCk, "s_v_web_id") else null
    }

    /** Exact JS URLSearchParams.toString() percent-encoding (* - . _ stay unencoded). */
    fun encodeComponent(s: String): String {
        val bytes = s.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val safe = (c in 'A'.code..'Z'.code) || (c in 'a'.code..'z'.code) ||
                (c in '0'.code..'9'.code) || c == '*'.code || c == '-'.code || c == '.'.code || c == '_'.code
            if (safe) {
                sb.append(c.toChar())
            } else {
                sb.append('%')
                val hex = "0123456789ABCDEF"
                sb.append(hex[(c ushr 4) and 0x0F])
                sb.append(hex[c and 0x0F])
            }
        }
        return sb.toString()
    }

    fun encodePairs(pairs: List<Pair<String, String>>): String =
        pairs.joinToString("&") { (k, v) -> "${encodeComponent(k)}=${encodeComponent(v)}" }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        val chars = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = chars[v ushr 4]
            hex[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(hex)
    }

    fun signProtectedUrl(
        path: String,
        pairs: List<Pair<String, String>>,
        uifid: String,
        userAgent: String = DouyinSessionManager.DESKTOP_USER_AGENT
    ): SignedWebRequest {
        val preAbQuery = encodePairs(pairs)
        val ab = DouyinABogusSigner.signQuery(preAbQuery, "", userAgent)
        val withAb = ArrayList<Pair<String, String>>(pairs.size + 3)
        withAb.addAll(pairs)
        withAb.add("a_bogus" to ab)
        if (withAb.none { it.first == "uifid" }) withAb.add("uifid" to uifid)
        val stamp = (System.currentTimeMillis() / 1000L).toString()
        withAb.add("timestamp" to stamp)
        val query = encodePairs(withAb)
        val sig = md5Hex("${uifid}_${stamp}_${SALT}_${query}")
        val fullUrl = "${DouyinEndpoints.baseOrigin()}${path}?${query}&x-secsdk-web-signature=${sig}"
        val headers = mapOf(
            "uifid" to uifid,
            "x-secsdk-web-signature" to sig,
            "x-secsdk-web-expire" to stamp
        )
        return SignedWebRequest(fullUrl, headers)
    }

    fun signUnprotectedUrl(
        path: String,
        pairs: List<Pair<String, String>>,
        userAgent: String = DouyinSessionManager.DESKTOP_USER_AGENT
    ): SignedWebRequest {
        val preAbQuery = encodePairs(pairs)
        val ab = DouyinABogusSigner.signQuery(preAbQuery, "", userAgent)
        val withAb = ArrayList<Pair<String, String>>(pairs.size + 1)
        withAb.addAll(pairs)
        withAb.add("a_bogus" to ab)
        val fullUrl = "${DouyinEndpoints.baseOrigin()}${path}?${encodePairs(withAb)}"
        return SignedWebRequest(fullUrl, emptyMap())
    }
}
