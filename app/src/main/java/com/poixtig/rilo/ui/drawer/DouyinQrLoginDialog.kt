package com.poixtig.rilo.ui.drawer

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.KeyEvent
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val LOGIN_PAGE_QR_PROBE_JS = """
(function(){
  var out={qr:"",ready:document.readyState||"",url:location.pathname||"",imgs:0,pngs:0,pngLen:0,pngW:0,hint:""};
  try{
    var imgs=document.querySelectorAll("img");
    out.imgs=imgs.length;
    var best="";var bestW=0;var bestEl=null;
    for(var i=0;i<imgs.length;i++){
      var im=imgs[i];var s=im.src||"";
      if(s.indexOf("data:image/")===0){
        out.pngs++;
        var w=im.naturalWidth||im.width||0;
        if(s.length>180 && (w>=bestW || s.length>best.length)){best=s;bestW=w;bestEl=im;}
      }
    }
    if(!best){
      var cs=document.querySelectorAll("canvas");
      for(var j=0;j<cs.length;j++){
        var c=cs[j];
        if(c.width>=120 && c.height>=120){try{var d=c.toDataURL("image/png");if(d.length>180){best=d;bestEl=c;break;}}catch(e){}}
      }
    }
    out.qr=best;out.pngLen=best.length;out.pngW=bestW;if(best && window.RiloQrBridge){try{window.RiloQrBridge.onQr(best,out.hint||"");}catch(e){}}
    if(bestEl){
      var p=bestEl;
      for(var k=0;k<4 && p && p.parentElement;k++){p=p.parentElement;}
      var t=(p&&p.innerText?p.innerText:"").replace(/\s+/g," ").trim();
      if(t.indexOf("正在登录")>=0) out.hint="logging_in";
      else if(t.indexOf("确认登录")>=0||t.indexOf("已扫码")>=0) out.hint="scanned";
      else if(t.indexOf("过期")>=0||t.indexOf("失效")>=0) out.hint="expired";
    }
  }catch(e){out.hint="js_err:"+e.message;}
  return JSON.stringify(out);
})();
"""

private fun hasDouyinAuthCookie(ck: String): Boolean {
    return ck.contains("sessionid=") || ck.contains("sessionid_ss=") || ck.contains("sid_tt=") || ck.contains("passport_assist_user=") || ck.contains("_bd_ticket_crypt_cookie=")
}

@OptIn(ExperimentalTvMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DouyinQrLoginDialog(
    onLoginSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = true) { onDismiss() }
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as RiloApp }
    val uiScope = rememberCoroutineScope()
    var qrBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var lastQrHash by remember { mutableIntStateOf(0) }
    var hasFreshQr by remember { mutableStateOf(false) }
    var loginCompleted by remember { mutableStateOf(false) }
    var cookiesReady by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var retryTick by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("正在加载抖音官方独立登录页（约 5~12 秒）...") }
    var diagDetail by remember { mutableStateOf("") }
    var lastWebErr by remember { mutableStateOf("") }
    var lastProbeInfo by remember { mutableStateOf("初始化中") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val closeFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var retryFocused by remember { mutableStateOf(false) }
    var closeFocused by remember { mutableStateOf(false) }

    val origin = remember { DouyinEndpoints.baseOrigin() }
    val serviceTarget = remember { DouyinEndpoints.apiUrl("/robots.txt").build().toString() }
    val loginPageUrl = remember { DouyinEndpoints.apiUrl("/login_page").addQueryParameter("service", serviceTarget).build().toString() }

    LaunchedEffect(Unit) { delay(60); runCatching { closeFocus.requestFocus() } }
    LaunchedEffect(loadFailed) { if (loadFailed) { delay(80); runCatching { retryFocus.requestFocus() } } }

    fun finishLogin(reason: String) {
        if (loginCompleted) return
        loginCompleted = true
        statusText = "扫码确认成功，正在同步官方会话 Cookie..."
        uiScope.launch {
            runCatching { CookieManager.getInstance().flush() }
            delay(1_200L)
            val fullCk = CookieManager.getInstance().getCookie(origin).orEmpty()
            RiloDiagnostics.log("QRLogin", "Login done ($reason), cookieLen=${fullCk.length}")
            onLoginSuccess(fullCk)
        }
    }

    LaunchedEffect(webViewRef, cookiesReady, retryTick) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!cookiesReady) return@LaunchedEffect
        val startMs = System.currentTimeMillis()
        while (isActive && !loadFailed && !loginCompleted) {
            delay(1_000L)
            val ckNow = CookieManager.getInstance().getCookie(origin).orEmpty()
            if (hasFreshQr && hasDouyinAuthCookie(ckNow)) {
                finishLogin("auth_cookie")
                break
            }
            val elapsed = System.currentTimeMillis() - startMs
            if (!hasFreshQr && elapsed >= 25_000L) {
                loadFailed = true
                val reason = buildString {
                    append("超时(25s)｜")
                    if (lastWebErr.isNotBlank()) append("Web错误:$lastWebErr｜")
                    append(lastProbeInfo)
                }
                statusText = "未能在登录页获取到二维码，请按「重试获取」"
                diagDetail = reason
                RiloDiagnostics.log("QRLogin", "QR timeout: $reason")
                break
            }
            wv.evaluateJavascript(LOGIN_PAGE_QR_PROBE_JS) { raw ->
                val unescaped = runCatching { JSONObject("{\"v\":$raw}").optString("v") }.getOrDefault("")
                val obj = runCatching { JSONObject(unescaped) }.getOrNull() ?: return@evaluateJavascript
                val qrStr = obj.optString("qr")
                val pUrl = obj.optString("url")
                val imgs = obj.optInt("imgs", 0)
                val pngs = obj.optInt("pngs", 0)
                val pngLen = obj.optInt("pngLen", 0)
                val pngW = obj.optInt("pngW", 0)
                val ready = obj.optString("ready")
                val hint = obj.optString("hint")
                lastProbeInfo = "ready=$ready imgs=$imgs pngs=$pngs len=$pngLen w=$pngW path=$pUrl" + if (hint.isNotBlank()) " hint=$hint" else ""
                if (pUrl.contains("robots.txt")) {
                    finishLogin("robots_redirect")
                    return@evaluateJavascript
                }
                if (qrStr.isNotBlank()) {
                    val h = qrStr.hashCode()
                    if (h != lastQrHash) {
                        val b64 = if (qrStr.contains("base64,")) qrStr.substringAfter("base64,") else qrStr
                        runCatching {
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            if (bmp != null) {
                                qrBitmap = bmp.asImageBitmap()
                                lastQrHash = h
                                hasFreshQr = true
                                diagDetail = ""
                                statusText = "请打开手机「抖音 App」扫一扫确认登录"
                                RiloDiagnostics.log("QRLogin", "LoginPage QR ready! ${bmp.width}x${bmp.height} len=${b64.length}")
                            }
                        }
                    }
                }
                if (hasFreshQr && !loginCompleted) {
                    when (hint) {
                        "scanned" -> statusText = "已扫码！请在手机抖音上点击「确认登录」..."
                        "logging_in" -> statusText = "正在登录中，请稍候..."
                        "expired" -> statusText = "二维码正在自动刷新，请稍候..."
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
                modifier = Modifier.fillMaxSize().alpha(0.02f),
                factory = { c ->
                    val wv = WebView(c).apply {
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun onQr(dataUrl: String, hint: String) {
                                if (dataUrl.isBlank()) return
                                val h = dataUrl.hashCode()
                                if (h == lastQrHash) return
                                val b64 = if (dataUrl.contains("base64,")) dataUrl.substringAfter("base64,") else dataUrl
                                runCatching {
                                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    if (bmp != null) {
                                        uiScope.launch {
                                            qrBitmap = bmp.asImageBitmap()
                                            lastQrHash = h
                                            hasFreshQr = true
                                            diagDetail = ""
                                            statusText = "请打开手机「抖音 App」扫一扫确认登录"
                                            RiloDiagnostics.log("QRLogin", "Bridge QR ready! ${bmp.width}x${bmp.height} len=${b64.length}")
                                        }
                                    }
                                }
                            }
                        }, "RiloQrBridge")
                        isFocusable = false
                        isFocusableInTouchMode = false
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        settings.userAgentString = DouyinSessionManager.DESKTOP_USER_AGENT
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                if (cm?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                    RiloDiagnostics.log("QRLogin", "JS err: ${cm.message()?.take(100)}")
                                }
                                return true
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?): Boolean {
                                val u = r?.url?.toString().orEmpty()
                                if (u.contains("/robots.txt")) { finishLogin("shouldOverride_robots"); return true }
                                return false
                            }
                            override fun onPageStarted(v: WebView?, u: String?, f: android.graphics.Bitmap?) {
                                if (u?.contains("/robots.txt") == true) { finishLogin("pageStarted_robots"); return }
                            }
                            override fun onPageFinished(v: WebView?, u: String?) {
                                if (u?.contains("/robots.txt") == true) { finishLogin("pageFinished_robots"); return }
                                if (!hasFreshQr && !loadFailed) statusText = "登录页已就绪，正在等待官方二维码生成..."
                            }
                            override fun onReceivedError(v: WebView?, r: WebResourceRequest?, e: WebResourceError?) {
                                if (r?.isForMainFrame == true && !hasFreshQr && !loginCompleted) {
                                    lastWebErr = "${e?.errorCode}:${e?.description}"
                                    loadFailed = true
                                    statusText = "登录页加载失败，请按「重试获取」"
                                    diagDetail = "WebView错误：$lastWebErr"
                                    RiloDiagnostics.log("QRLogin", "MainFrameErr $lastWebErr")
                                }
                            }
                            override fun onReceivedHttpError(v: WebView?, r: WebResourceRequest?, resp: WebResourceResponse?) {
                                if (r?.isForMainFrame == true && !hasFreshQr && !loginCompleted) {
                                    lastWebErr = "HTTP_${resp?.statusCode}"
                                    RiloDiagnostics.log("QRLogin", "MainFrameHttpErr $lastWebErr")
                                }
                            }
                        }
                    }
                    webViewRef = wv
                    cookiesReady = false
                    hasFreshQr = false
                    loginCompleted = false
                    lastQrHash = 0
                    qrBitmap = null
                    loadFailed = false
                    lastWebErr = ""
                    diagDetail = ""
                    statusText = "正在加载抖音官方独立登录页（约 5~12 秒）..."
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(wv, true)
                    cm.removeAllCookies {
                        cm.flush()
                        runCatching { WebStorage.getInstance().deleteAllData() }
                        uiScope.launch {
                            val tw = withContext(Dispatchers.IO) { runCatching { app.sessionManager.ensureTtwid() }.getOrDefault("") }
                            if (tw.isNotBlank()) {
                                cm.setCookie(origin, "ttwid=$tw; Path=/; Secure")
                                cm.flush()
                            }
                            cookiesReady = true
                            wv.loadUrl(loginPageUrl)
                        }
                    }
                    wv
                }
            )
        }

        Box(Modifier.fillMaxSize().background(Color(0xEB0A0C0F)), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.width(480.dp)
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
                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier.size(220.dp)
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
                Spacer(Modifier.height(10.dp))
                Text("提示：也可在「更多设置 → 局域网配对」通过手机/电脑一键推送 Cookie", color = RiloColors.TextMuted, fontSize = 11.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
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
}
