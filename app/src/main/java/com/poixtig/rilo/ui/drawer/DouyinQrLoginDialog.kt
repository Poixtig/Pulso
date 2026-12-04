package com.poixtig.rilo.ui.drawer

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.KeyEvent
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.brand.RiloTimelineLoader
import com.poixtig.rilo.data.api.DouyinEndpoints
import com.poixtig.rilo.data.api.DouyinSessionManager
import com.poixtig.rilo.diag.RiloDiagnostics
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

private const val QR_HOOK_JS = "(function(){if(window.__riloQrHooked)return;window.__riloQrHooked=true;window.__riloQrB64='';window.__riloQrErr='';var of=window.fetch;if(of){window.fetch=function(){return of.apply(this,arguments).then(function(r){try{var u=r.url||'';if(u.indexOf('get_qrcode')>=0){r.clone().text().then(function(t){try{var j=JSON.parse(t);if(j&&j.data&&j.data.qrcode){window.__riloQrB64=j.data.qrcode;}else if(j){window.__riloQrErr='api:'+(j.error_code||j.status_code||j.message||'');}}catch(e){}});}}catch(e){}return r;});};}var ox=XMLHttpRequest.prototype.open;var os=XMLHttpRequest.prototype.send;XMLHttpRequest.prototype.open=function(m,u){this.__ru=u||'';return ox.apply(this,arguments);};XMLHttpRequest.prototype.send=function(){this.addEventListener('load',function(){try{if((this.__ru||'').indexOf('get_qrcode')>=0){var j=JSON.parse(this.responseText);if(j&&j.data&&j.data.qrcode){window.__riloQrB64=j.data.qrcode;}else if(j){window.__riloQrErr='xhr:'+(j.error_code||j.status_code||j.message||'');}}}catch(e){}});return os.apply(this,arguments);};})();"
private const val QR_PROBE_JS = "(function(){var qr=window.__riloQrB64||'';if(!qr){var imgs=document.querySelectorAll('img');for(var i=0;i<imgs.length;i++){var s=imgs[i].src||'';if(s.indexOf('data:image/')===0&&s.indexOf('base64,')>0&&s.length>1200){qr=s;break;}}}if(!qr){var cs=document.querySelectorAll('canvas');for(var j=0;j<cs.length;j++){if(cs[j].width>=120&&cs[j].height>=120){try{var d=cs[j].toDataURL('image/png');if(d&&d.length>1500){qr=d;break;}}catch(e){}}}}var btns=document.querySelectorAll('button,a,div,span');if(!qr&&!window.__riloClickedLogin){for(var k=0;k<btns.length;k++){var tx=(btns[k].innerText||'').trim();if(tx==='登录'||tx==='扫码登录'){try{btns[k].click();window.__riloClickedLogin=true;}catch(e){}break;}}}return JSON.stringify({qr:qr,err:window.__riloQrErr||'',url:(location.href||'').slice(0,90),title:(document.title||'').slice(0,40),imgs:document.querySelectorAll('img').length,cs:document.querySelectorAll('canvas').length,ready:document.readyState});})();"

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DouyinQrLoginDialog(
    onLoginSuccess: (cookie: String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as RiloApp
    var qrBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var hasFreshQr by remember { mutableStateOf(false) }
    var cookiesCleared by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var retryTick by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("步骤 1/3：正在清理旧登录态并准备访客环境...") }
    var diagDetail by remember { mutableStateOf("") }
    var lastWebErr by remember { mutableStateOf("") }
    var lastProbeInfo by remember { mutableStateOf("等待页面响应") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val closeFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var retryFocused by remember { mutableStateOf(false) }
    var closeFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { delay(60); runCatching { closeFocus.requestFocus() } }
    LaunchedEffect(loadFailed) { if (loadFailed) { delay(80); runCatching { retryFocus.requestFocus() } } }

    LaunchedEffect(webViewRef, cookiesCleared, retryTick) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!cookiesCleared) return@LaunchedEffect
        val origin = DouyinEndpoints.baseOrigin()
        val startMs = System.currentTimeMillis()
        while (true) {
            delay(1_000L)
            if (loadFailed) break
            if (hasFreshQr) {
                val ck = CookieManager.getInstance().getCookie(origin).orEmpty()
                if (ck.contains("sessionid=") || ck.contains("sessionid_ss=")) {
                    statusText = "已扫码确认，正在同步完整鉴权 Cookie..."
                    delay(1_800L)
                    val fullCk = CookieManager.getInstance().getCookie(origin).orEmpty().ifBlank { ck }
                    RiloDiagnostics.log("QRLogin", "Fresh login session captured, len=${fullCk.length}")
                    onLoginSuccess(fullCk)
                    break
                }
            } else {
                val elapsed = System.currentTimeMillis() - startMs
                if (elapsed >= 15_000L) {
                    loadFailed = true
                    val reason = buildString {
                        append("超时(15s)｜")
                        if (lastWebErr.isNotBlank()) append("Web错误:$lastWebErr｜")
                        append(lastProbeInfo)
                    }
                    statusText = "获取二维码失败，请按「重试获取」"
                    diagDetail = reason
                    RiloDiagnostics.log("QRLogin", "QR failed: $reason")
                    break
                }
                wv.evaluateJavascript(QR_HOOK_JS, null)
                wv.evaluateJavascript(QR_PROBE_JS) { raw ->
                    val unescaped = runCatching { JSONObject("{\"v\":$raw}").optString("v") }.getOrDefault("")
                    val obj = runCatching { JSONObject(unescaped) }.getOrNull() ?: return@evaluateJavascript
                    val qrStr = obj.optString("qr")
                    val apiErr = obj.optString("err")
                    val pUrl = obj.optString("url")
                    val pTitle = obj.optString("title")
                    val imgs = obj.optInt("imgs", 0)
                    val cs = obj.optInt("cs", 0)
                    val ready = obj.optString("ready")
                    lastProbeInfo = "ready=$ready imgs=$imgs canvas=$cs title=$pTitle url=$pUrl" + if (apiErr.isNotBlank()) " api=$apiErr" else ""
                    if (ready == "complete" && !hasFreshQr && !loadFailed) {
                        statusText = "步骤 3/3：登录页已加载，正在等待二维码渲染..."
                    }
                    if (qrStr.isNotBlank()) {
                        val b64 = if (qrStr.contains("base64,")) qrStr.substringAfter("base64,") else qrStr
                        runCatching {
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            if (bmp != null) {
                                qrBitmap = bmp.asImageBitmap()
                                hasFreshQr = true
                                diagDetail = ""
                                statusText = "请打开手机「抖音 App」扫一扫确认登录"
                                RiloDiagnostics.log("QRLogin", "QR decoded OK, len=${b64.length}")
                            }
                        }
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onDismiss(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        key(retryTick) {
            DisposableEffect(retryTick) {
                onDispose {
                    runCatching { webViewRef?.stopLoading(); webViewRef?.destroy() }
                    webViewRef = null
                }
            }
            AndroidView(
                factory = { c ->
                    val wv = WebView(c).apply {
                        isFocusable = false
                        isFocusableInTouchMode = false
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        settings.userAgentString = DouyinSessionManager.DESKTOP_USER_AGENT
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?) = false
                            override fun onPageStarted(v: WebView?, u: String?, f: android.graphics.Bitmap?) {
                                v?.evaluateJavascript(QR_HOOK_JS, null)
                                if (!hasFreshQr && !loadFailed) statusText = "步骤 2/3：正在加载抖音桌面登录页..."
                            }
                            override fun onPageFinished(v: WebView?, u: String?) {
                                v?.evaluateJavascript(QR_HOOK_JS, null)
                                if (!hasFreshQr && !loadFailed) statusText = "步骤 3/3：登录页已就绪，正在提取二维码..."
                            }
                            override fun onReceivedError(v: WebView?, r: WebResourceRequest?, e: WebResourceError?) {
                                if (r?.isForMainFrame == true && !hasFreshQr) {
                                    lastWebErr = "${e?.errorCode}:${e?.description}"
                                    loadFailed = true
                                    statusText = "登录页加载失败，请按「重试获取」"
                                    diagDetail = "WebView错误：$lastWebErr"
                                    RiloDiagnostics.log("QRLogin", "MainFrameErr $lastWebErr")
                                }
                            }
                            override fun onReceivedHttpError(v: WebView?, r: WebResourceRequest?, resp: WebResourceResponse?) {
                                if (r?.isForMainFrame == true && !hasFreshQr) {
                                    lastWebErr = "HTTP_${resp?.statusCode}"
                                    RiloDiagnostics.log("QRLogin", "MainFrameHttpErr $lastWebErr url=${r.url}")
                                }
                            }
                        }
                    }
                    webViewRef = wv
                    cookiesCleared = false
                    hasFreshQr = false
                    qrBitmap = null
                    loadFailed = false
                    lastWebErr = ""
                    diagDetail = ""
                    statusText = "步骤 1/3：正在清理旧登录态并准备访客环境..."
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(wv, true)
                    runCatching { WebStorage.getInstance().deleteAllData() }
                    runCatching { wv.clearCache(true) }
                    val fired = AtomicBoolean(false)
                    val goLoad = {
                        if (fired.compareAndSet(false, true)) {
                            val guestTtwid = app.preferences.settings.value.ttwid
                            if (guestTtwid.isNotBlank()) {
                                runCatching { cm.setCookie(DouyinEndpoints.baseOrigin(), "ttwid=$guestTtwid; Path=/"); cm.flush() }
                            }
                            cookiesCleared = true
                            statusText = "步骤 2/3：正在加载抖音桌面登录页..."
                            val targetUrl = DouyinEndpoints.apiUrl("/user/self").build().toString()
                            wv.post { wv.loadUrl(targetUrl) }
                        }
                    }
                    runCatching { cm.removeAllCookies { runCatching { cm.flush() }; goLoad() } }.onFailure { goLoad() }
                    wv.postDelayed({ if (!fired.get()) { runCatching { cm.flush() }; goLoad() } }, 1_200L)
                    wv
                },
                modifier = Modifier.requiredSize(1280.dp, 720.dp).alpha(0.01f)
            )
        }

        Box(modifier = Modifier.fillMaxSize().background(Color(0xE60A0C0F)))

        Column(
            modifier = Modifier.width(480.dp)
                .background(Color(0xFF13161D), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(16.dp))
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("抖音 App 扫码登录", color = RiloColors.TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(statusText, color = if (loadFailed) Color(0xFFFF6B60) else RiloColors.TextSecondary, fontSize = 13.sp)
            if (diagDetail.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(diagDetail, color = Color(0xCCFFB3AB), fontSize = 11.sp, lineHeight = 15.sp)
            }
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier.size(200.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                val img = qrBitmap
                if (img != null) {
                    Image(bitmap = img, contentDescription = "抖音登录二维码", modifier = Modifier.fillMaxSize())
                } else if (loadFailed) {
                    Text("获取失败", color = Color(0xFF333333), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                } else {
                    RiloTimelineLoader(width = 48.dp, height = 22.dp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier.focusRequester(retryFocus)
                        .onFocusChanged { retryFocused = it.isFocused }
                        .focusable()
                        .background(if (retryFocused) Color(0xFF2D3342) else Color(0xFF1C202B), RoundedCornerShape(8.dp))
                        .border(1.5.dp, if (retryFocused) RiloColors.BorderFocused else Color(0x33FFFFFF), RoundedCornerShape(8.dp))
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                retryTick++; true
                            } else false
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) { Text("重试获取", color = RiloColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                Box(
                    modifier = Modifier.focusRequester(closeFocus)
                        .onFocusChanged { closeFocused = it.isFocused }
                        .focusable()
                        .background(if (closeFocused) Color(0xFF2D3342) else Color(0xFF1C202B), RoundedCornerShape(8.dp))
                        .border(1.5.dp, if (closeFocused) RiloColors.BorderFocused else Color(0x33FFFFFF), RoundedCornerShape(8.dp))
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                onDismiss(); true
                            } else false
                        }
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) { Text("返回", color = RiloColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
            }
        }
    }
}
