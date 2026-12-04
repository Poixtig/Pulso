package com.poixtig.rilo.ui.drawer

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.KeyEvent
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.rilo.brand.RiloTimelineLoader
import com.poixtig.rilo.data.api.DouyinEndpoints
import com.poixtig.rilo.data.api.DouyinSessionManager
import com.poixtig.rilo.diag.RiloDiagnostics
import com.poixtig.rilo.ui.theme.RiloColors
import android.webkit.WebResourceError
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DouyinQrLoginDialog(
    onLoginSuccess: (cookie: String) -> Unit,
    onDismiss: () -> Unit
) {
    var qrBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var hasFreshQr by remember { mutableStateOf(false) }
    var cookiesCleared by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var retryTick by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("步骤 1/3：正在清理旧登录态...") }
    val retryFocus = remember { FocusRequester() }
    var retryFocused by remember { mutableStateOf(false) }
    var closeFocused by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val closeFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { closeFocus.requestFocus() } }

    // Poll ONLY after stale cookies are completely wiped; only accept sessionid AFTER a fresh QR was rendered!
    LaunchedEffect(loadFailed) { if (loadFailed) { delay(80); runCatching { retryFocus.requestFocus() } } }
    LaunchedEffect(webViewRef, cookiesCleared, retryTick) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!cookiesCleared) return@LaunchedEffect
        val origin = DouyinEndpoints.baseOrigin()
        val startMs = System.currentTimeMillis()
        while (true) {
            delay(1_000L)
            if (loadFailed) break
            if (!hasFreshQr && System.currentTimeMillis() - startMs >= 12_000L) {
                loadFailed = true
                statusText = "获取二维码超时（12秒），请按「重试获取」"
                RiloDiagnostics.log("QRLogin", "QR timeout 12s")
                break
            }
            if (hasFreshQr) {
                val ck = CookieManager.getInstance().getCookie(origin).orEmpty()
                if (ck.contains("sessionid=") || ck.contains("sessionid_ss=")) {
                    statusText = "已扫码确认，正在等待完整鉴权 Cookie 落盘..."
                    delay(2_200L)
                    val fullCk = CookieManager.getInstance().getCookie(origin).orEmpty().ifBlank { ck }
                    RiloDiagnostics.log("QRLogin", "Fresh login session captured, len=${fullCk.length}")
                    onLoginSuccess(fullCk)
                    break
                }
            }
            wv.evaluateJavascript(
                "(function(){var imgs=document.querySelectorAll('img');for(var i=0;i<imgs.length;i++){var s=imgs[i].src||'';if(s.indexOf('data:image/png;base64,')===0&&s.length>1500){return s;}}return '';})();"
            ) { raw ->
                val clean = raw?.trim()?.removeSurrounding("\"")?.replace("\\u003d", "=")?.replace("\\/", "/").orEmpty()
                if (clean.startsWith("data:image/png;base64,")) {
                    val b64 = clean.substringAfter("base64,")
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            qrBitmap = bmp.asImageBitmap()
                            hasFreshQr = true
                            statusText = "请打开手机「抖音 App」扫一扫确认登录"
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { webViewRef?.destroy() }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xD90A0C0F))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onDismiss(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                val wv = WebView(ctx).apply {
                    isFocusableInTouchMode = false
                    isFocusable = false
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.userAgentString = DouyinSessionManager.DESKTOP_USER_AGENT
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?) = false
                        override fun onPageFinished(v: WebView?, u: String?) { if (!hasFreshQr && !loadFailed) statusText = "步骤 3/3：登录页已就绪，正在提取二维码..." }
                        override fun onReceivedError(v: WebView?, r: WebResourceRequest?, e: WebResourceError?) { if (r?.isForMainFrame == true && !hasFreshQr) { loadFailed = true; statusText = "登录页加载失败，请按「重试获取」" } }
                    }
                }
                webViewRef = wv
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(wv, true)
                // CRITICAL: wipe ALL stale/expired cookies & storage BEFORE loading login_page!
                WebStorage.getInstance().deleteAllData()
                wv.clearCache(true)
                val fired = AtomicBoolean(false)
                val goLoad = {
                    if (fired.compareAndSet(false, true)) {
                        cookiesCleared = true
                        statusText = "步骤 2/3：正在加载抖音登录页..."
                        val loginUrl = DouyinEndpoints.apiUrl("/login_page").addQueryParameter("service", DouyinEndpoints.baseOrigin()).build().toString()
                        wv.post { wv.loadUrl(loginUrl) }
                    }
                }
                runCatching { cm.removeAllCookies { runCatching { cm.flush() }; goLoad() } }.onFailure { goLoad() }
                wv.postDelayed({ if (!fired.get()) { runCatching { cm.flush() }; goLoad() } }, 1_500L)
                wv
            },
            modifier = Modifier.size(420.dp).alpha(0.01f)
        )

        Column(
            modifier = Modifier.width(420.dp)
                .background(Color(0xFF13161D), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(16.dp))
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("抖音 App 扫码登录", color = RiloColors.TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(statusText, color = RiloColors.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(22.dp))

            Box(
                modifier = Modifier.size(200.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                val img = qrBitmap
                if (img != null) {
                    Image(bitmap = img, contentDescription = "抖音登录二维码", modifier = Modifier.fillMaxSize())
                } else {
                    RiloTimelineLoader(width = 48.dp, height = 22.dp)
                }
            }

            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(modifier = Modifier.focusRequester(retryFocus).onFocusChanged { retryFocused = it.isFocused }.focusable().background(if (retryFocused) Color(0xFF2D3342) else Color(0xFF1C202B), RoundedCornerShape(8.dp)).border(1.5.dp, if (retryFocused) RiloColors.BorderFocused else Color(0x33FFFFFF), RoundedCornerShape(8.dp)).onPreviewKeyEvent { ev -> if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { loadFailed = false; hasFreshQr = false; qrBitmap = null; statusText = "步骤 2/3：正在重新加载登录页..."; retryTick++; val u = DouyinEndpoints.apiUrl("/login_page").addQueryParameter("service", DouyinEndpoints.baseOrigin()).build().toString(); webViewRef?.post { webViewRef?.loadUrl(u) }; true } else false }.padding(horizontal = 20.dp, vertical = 10.dp)) { Text("重试获取", color = RiloColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                Box(
                    modifier = Modifier.focusRequester(closeFocus).focusable()
                        .background(Color(0xFF222733), RoundedCornerShape(8.dp))
                        .border(1.5.dp, RiloColors.BorderFocused, RoundedCornerShape(8.dp))
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown &&
                                (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                            ) { onDismiss(); true } else false
                        }
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) {
                    Text("返回", color = RiloColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
