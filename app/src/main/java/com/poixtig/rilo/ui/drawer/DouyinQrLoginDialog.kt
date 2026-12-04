package com.poixtig.rilo.ui.drawer

import android.graphics.BitmapFactory
import android.util.Base64
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.brand.RiloTimelineLoader
import com.poixtig.rilo.data.api.DouyinEndpoints
import com.poixtig.rilo.data.api.DouyinSessionManager
import com.poixtig.rilo.diag.RiloDiagnostics
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private class SsoMemoryCookieJar(private val cookieDomain: String) : CookieJar {
    private val store = ConcurrentHashMap<String, Cookie>()
    fun seed(name: String, value: String) {
        if (value.isBlank()) return
        store[name] = Cookie.Builder().name(name).value(value).domain(cookieDomain).path("/").build()
    }
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (c in cookies) { if (c.value.isNotBlank()) store[c.name] = c }
    }
    override fun loadForRequest(url: HttpUrl): List<Cookie> = store.values.toList()
    fun toCookieHeader(): String = store.entries.joinToString("; ") { "${it.key}=${it.value.value}" }
    fun hasSession(): Boolean = store.containsKey("sessionid") || store.containsKey("sessionid_ss") || store.containsKey("sid_tt")
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DouyinQrLoginDialog(
    onLoginSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = true) { onDismiss() }
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as RiloApp }
    var qrBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var retryTick by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("正在向抖音官方 SSO 获取扫码二维码...") }
    var diagDetail by remember { mutableStateOf("") }
    val closeFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var retryFocused by remember { mutableStateOf(false) }
    var closeFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { delay(60); runCatching { closeFocus.requestFocus() } }
    LaunchedEffect(loadFailed) { if (loadFailed) { delay(80); runCatching { retryFocus.requestFocus() } } }

    LaunchedEffect(retryTick) {
        qrBitmap = null
        loadFailed = false
        diagDetail = ""
        statusText = "步骤 1/2：正在准备访客参数并请求官方二维码..."
        val serviceUrl = DouyinEndpoints.baseOrigin()
        val rootDomain = android.net.Uri.parse(serviceUrl).host?.removePrefix("www.") ?: listOf("douyin", "com").joinToString(".")
        val ssoHost = "sso.$rootDomain"
        val jar = SsoMemoryCookieJar(rootDomain)
        val ssoClient = app.httpClient.newBuilder()
            .cookieJar(jar)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        val ttwid = withContext(Dispatchers.IO) { runCatching { app.sessionManager.ensureTtwid() }.getOrDefault("") }
        jar.seed("ttwid", ttwid)

        val qrReqUrl = HttpUrl.Builder()
            .scheme("https").host(ssoHost).encodedPath("/get_qrcode/")
            .addQueryParameter("aid", "6383")
            .addQueryParameter("service", serviceUrl)
            .addQueryParameter("need_logo", "false")
            .addQueryParameter("account_sdk_source", "web")
            .addQueryParameter("t", System.currentTimeMillis().toString())
            .build()

        val initResult = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(qrReqUrl).get()
                    .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                    .header("Referer", serviceUrl)
                    .header("Origin", serviceUrl.trimEnd('/'))
                    .header("Accept", "application/json, text/plain, */*")
                    .build()
                ssoClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    Triple(resp.code, body, resp.message)
                }
            }
        }
        if (initResult.isFailure) {
            val e = initResult.exceptionOrNull()
            loadFailed = true
            statusText = "获取二维码失败，请按「重试获取」"
            diagDetail = "网络异常：${e?.javaClass?.simpleName}: ${e?.message}"
            RiloDiagnostics.log("QRLogin", "get_qrcode IO fail: $diagDetail")
            return@LaunchedEffect
        }
        val (httpCode, bodyStr, httpMsg) = initResult.getOrThrow()
        val root = runCatching { JSONObject(bodyStr) }.getOrNull()
        val dataObj = root?.optJSONObject("data")
        val b64Raw = dataObj?.optString("qrcode").orEmpty()
        val token = dataObj?.optString("token").orEmpty()
        val errCode = root?.optInt("error_code", dataObj?.optInt("error_code", 0) ?: 0) ?: -1
        val desc = root?.optString("description").orEmpty().ifBlank { dataObj?.optString("description").orEmpty() }
        if (httpCode != 200 || b64Raw.isBlank() || token.isBlank()) {
            loadFailed = true
            statusText = "官方接口未返回二维码，请按「重试获取」"
            diagDetail = "HTTP $httpCode($httpMsg)｜code=$errCode｜desc=$desc｜snippet=${bodyStr.take(120)}"
            RiloDiagnostics.log("QRLogin", "get_qrcode bad resp: $diagDetail")
            return@LaunchedEffect
        }
        val cleanB64 = if (b64Raw.contains("base64,")) b64Raw.substringAfter("base64,") else b64Raw
        val bmp = runCatching {
            val bytes = Base64.decode(cleanB64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
        if (bmp == null) {
            loadFailed = true
            statusText = "二维码图片解码失败，请按「重试获取」"
            diagDetail = "Base64解码失败 len=${cleanB64.length}"
            RiloDiagnostics.log("QRLogin", "QR decode fail: $diagDetail")
            return@LaunchedEffect
        }
        qrBitmap = bmp.asImageBitmap()
        statusText = "步骤 2/2：请打开手机「抖音 App」扫一扫确认登录"
        RiloDiagnostics.log("QRLogin", "SSO QR ready! tokenLen=${token.length} b64Len=${cleanB64.length}")

        val pollStart = System.currentTimeMillis()
        while (isActive && !loadFailed) {
            delay(2_000L)
            if (System.currentTimeMillis() - pollStart > 120_000L) {
                loadFailed = true
                statusText = "二维码已过期（120 秒），请按「重试获取」"
                diagDetail = "等待扫码超时"
                break
            }
            val checkUrl = HttpUrl.Builder()
                .scheme("https").host(ssoHost).encodedPath("/check_qrconnect/")
                .addQueryParameter("aid", "6383")
                .addQueryParameter("token", token)
                .addQueryParameter("service", serviceUrl)
                .addQueryParameter("account_sdk_source", "web")
                .addQueryParameter("t", System.currentTimeMillis().toString())
                .build()
            val checkRes = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url(checkUrl).get()
                        .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                        .header("Referer", serviceUrl)
                        .header("Origin", serviceUrl.trimEnd('/'))
                        .build()
                    ssoClient.newCall(req).execute().use { it.body?.string().orEmpty() }
                }.getOrNull()
            } ?: continue
            val cRoot = runCatching { JSONObject(checkRes) }.getOrNull() ?: continue
            val cData = cRoot.optJSONObject("data") ?: continue
            val st = cData.optString("status").trim().lowercase()
            when (st) {
                "2", "scanned" -> statusText = "已扫码！请在手机抖音上点击「确认登录」..."
                "3", "confirmed" -> {
                    statusText = "已确认登录，正在同步官方会话 Cookie..."
                    val redirectUrl = cData.optString("redirect_url").trim()
                    val finalCookie = withContext(Dispatchers.IO) {
                        if (redirectUrl.startsWith("http")) {
                            runCatching {
                                val rReq = Request.Builder().url(redirectUrl).get()
                                    .header("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
                                    .header("Referer", serviceUrl).build()
                                ssoClient.newCall(rReq).execute().use { it.body?.close() }
                            }
                        }
                        jar.toCookieHeader()
                    }
                    if (jar.hasSession() || finalCookie.contains("sessionid")) {
                        RiloDiagnostics.log("QRLogin", "SSO login confirmed! cookieLen=${finalCookie.length}")
                        onLoginSuccess(finalCookie)
                        break
                    } else {
                        loadFailed = true
                        statusText = "扫码已确认但未获取到会话凭证，请重试"
                        diagDetail = "redirect=${redirectUrl.take(60)} cookieLen=${finalCookie.length}"
                        RiloDiagnostics.log("QRLogin", "SSO confirmed but no sessionid: $diagDetail")
                        break
                    }
                }
                "4", "5", "expired", "refused" -> {
                    loadFailed = true
                    statusText = "二维码已失效或被取消，请按「重试获取」"
                    diagDetail = "status=$st"
                    break
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .background(Color(0xD80A0C0F))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onDismiss(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.width(460.dp)
                .background(Color(0xF5151922), RoundedCornerShape(18.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("抖音 App 扫码登录", color = RiloColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(statusText, color = if (loadFailed) Color(0xFFFF6B60) else RiloColors.TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
            if (diagDetail.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(diagDetail, color = Color(0xFFFFB020), fontSize = 11.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier.size(212.dp)
                    .background(Color.White, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = qrBitmap
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = "Douyin Login QR", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else if (loadFailed) {
                    Text("未获取到二维码", color = Color(0xFF444444), fontSize = 13.sp, textAlign = TextAlign.Center)
                } else {
                    RiloTimelineLoader(width = 56.dp, height = 24.dp)
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier.focusRequester(retryFocus)
                        .onFocusChanged { retryFocused = it.isFocused }
                        .focusable()
                        .background(if (retryFocused) Color(0xFFFF3B30) else Color(0xFF232834), RoundedCornerShape(10.dp))
                        .border(1.2.dp, if (retryFocused) Color.White else Color(0x28FFFFFF), RoundedCornerShape(10.dp))
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                retryTick++; true
                            } else false
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text("重试获取", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier.focusRequester(closeFocus)
                        .onFocusChanged { closeFocused = it.isFocused }
                        .focusable()
                        .background(if (closeFocused) Color(0xFF2B3242) else Color(0xFF1A1E28), RoundedCornerShape(10.dp))
                        .border(1.2.dp, if (closeFocused) RiloColors.BorderFocused else Color(0x24FFFFFF), RoundedCornerShape(10.dp))
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                onDismiss(); true
                            } else false
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text("关闭", color = RiloColors.TextPrimary, fontSize = 14.sp)
                }
            }
        }
    }
}
