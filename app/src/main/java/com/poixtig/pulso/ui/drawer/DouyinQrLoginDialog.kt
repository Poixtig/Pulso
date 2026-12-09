package com.poixtig.pulso.ui.drawer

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
import com.poixtig.pulso.PulsoApp
import com.poixtig.pulso.brand.PulsoNetworkBufferLoader
import com.poixtig.pulso.data.api.DouyinEndpoints
import com.poixtig.pulso.data.api.DouyinSessionManager
import com.poixtig.pulso.diag.PulsoDiagnostics
import com.poixtig.pulso.ui.theme.PulsoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val QR_XHR_INTERCEPT_JS = """
(function(){
  function handleBody(url, status, text){
    if(!text || !window.PulsoQrBridge) return;
    try{
      var j=JSON.parse(text);
      var d=j&&j.data?j.data:j;
      if(url.indexOf("get_qrcode")>=0 && d && d.qrcode){
        window.PulsoQrBridge.onQrBase64(String(d.qrcode));
      }else if(url.indexOf("check_qrconnect")>=0 && d && d.status!==undefined){
        window.PulsoQrBridge.onQrStatus(String(d.status));
      }
    }catch(e){}
  }
  if(!window.__pulsoQrHooked){
    window.__pulsoQrHooked=true;
    var oOpen=XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open=function(m,u){this.__rUrl=String(u||"");return oOpen.apply(this,arguments);};
    var oSend=XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.send=function(){
      var self=this;
      this.addEventListener("load",function(){
        if(self.__rUrl && (self.__rUrl.indexOf("get_qrcode")>=0 || self.__rUrl.indexOf("check_qrconnect")>=0)){
          handleBody(self.__rUrl, self.status, self.responseText);
        }
      });
      return oSend.apply(this,arguments);
    };
    if(window.fetch){
      var oFetch=window.fetch;
      window.fetch=function(input,init){
        var u=typeof input==="string"?input:(input&&input.url?input.url:"");
        return oFetch.apply(this,arguments).then(function(resp){
          if(u.indexOf("get_qrcode")>=0 || u.indexOf("check_qrconnect")>=0){
            resp.clone().text().then(function(tx){handleBody(u, resp.status, tx);}).catch(function(){});
          }
          return resp;
        });
      };
    }
  }
  try{
    var imgs=document.querySelectorAll("img");
    var found=false;
    for(var i=0;i<imgs.length;i++){
      var s=imgs[i].src||"";
      if(s.indexOf("data:image/")===0 && s.length>200 && window.PulsoQrBridge){
        window.PulsoQrBridge.onQrBase64(s);found=true;break;
      }
    }
    if(!found){
      var cvs=document.querySelectorAll("canvas");
      for(var j=0;j<cvs.length;j++){
        if(cvs[j].width>=120 && cvs[j].height>=120 && Math.abs(cvs[j].width-cvs[j].height)<=20){
          var du=cvs[j].toDataURL("image/png");
          if(du && du.length>200 && window.PulsoQrBridge){window.PulsoQrBridge.onQrBase64(du);break;}
        }
      }
    }
  }catch(e){}
})();
"""

private fun extractAuthSessionToken(ck: String): String {
    if (ck.isBlank()) return ""
    val pairs = ck.split(";").map { it.trim() }
    for (k in listOf("sessionid_ss", "sessionid", "sid_tt")) {
        val v = pairs.firstOrNull { it.startsWith("$k=") }?.substringAfter("$k=")?.trim().orEmpty()
        if (v.length >= 12) return "$k=$v"
    }
    return ""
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
    val app = remember(context) { context.applicationContext as PulsoApp }
    val uiScope = rememberCoroutineScope()
    var qrBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var lastQrHash by remember { mutableIntStateOf(0) }
    var loginCompleted by remember { mutableStateOf(false) }
    val initialSessionToken = remember { extractAuthSessionToken(CookieManager.getInstance().getCookie(DouyinEndpoints.baseOrigin()).orEmpty()) }
    val origin = remember { DouyinEndpoints.baseOrigin() }
    val rootDomain = remember { android.net.Uri.parse(origin).host?.removePrefix("www.") ?: listOf("douyin", "com").joinToString(".") }
    val serviceTarget = remember { DouyinEndpoints.apiUrl("/robots.txt").build().toString() }
    val loginPageUrl = remember { DouyinEndpoints.apiUrl("/login_page").addQueryParameter("service", serviceTarget).build().toString() }
    var cookiesCleared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val cm = CookieManager.getInstance()
        val authKeys = listOf("sessionid", "sessionid_ss", "sid_tt", "uid_tt", "passport_csrf_token", "passport_csrf_token_default")
        val ssoOrigin = okhttp3.HttpUrl.Builder().scheme("https").host("sso.$rootDomain").build().toString()
        for (k in authKeys) {
            val exp = "$k=; Max-Age=0; Domain=.$rootDomain; Path=/"
            cm.setCookie(origin, exp)
            cm.setCookie(ssoOrigin, exp)
        }
        runCatching { cm.flush() }
        cookiesCleared = true
    }
    var statusText by remember { mutableStateOf("正在获取抖音官方扫码二维码...") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val closeFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var retryFocused by remember { mutableStateOf(false) }
    var closeFocused by remember { mutableStateOf(false) }


    LaunchedEffect(Unit) { delay(80); runCatching { closeFocus.requestFocus() } }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { webViewRef?.stopLoading(); webViewRef?.destroy() }
            webViewRef = null
        }
    }

    fun finishLogin(reason: String) {
        if (loginCompleted) return
        loginCompleted = true
        statusText = "扫码确认成功，正在同步官方会话 Cookie..."
        uiScope.launch {
            runCatching { CookieManager.getInstance().flush() }
            delay(1_200L)
            val fullCk = CookieManager.getInstance().getCookie(origin).orEmpty()
            PulsoDiagnostics.log("QRLogin", "Login done ($reason), cookieLen=${fullCk.length}")
            onLoginSuccess(fullCk)
        }
    }

    LaunchedEffect(webViewRef, cookiesCleared) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!cookiesCleared) return@LaunchedEffect
        while (isActive && !loginCompleted) {
            delay(if (qrBitmap == null) 450L else 1_200L)
            val ckNow = CookieManager.getInstance().getCookie(origin).orEmpty()
            val curTok = extractAuthSessionToken(ckNow)
            if (qrBitmap != null && curTok.isNotBlank() && curTok != initialSessionToken) {
                finishLogin("new_session")
                break
            }
            wv.evaluateJavascript(QR_XHR_INTERCEPT_JS, null)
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
        AndroidView(
            modifier = Modifier.fillMaxSize().alpha(0.01f),
            factory = { c ->
                val wv = WebView(c).apply {
                    isFocusable = false
                    isFocusableInTouchMode = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    @Suppress("DEPRECATION") run { settings.allowFileAccessFromFileURLs = false; settings.allowUniversalAccessFromFileURLs = false }
                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun onQrBase64(raw: String) {
                            val clean = if (raw.contains("base64,")) raw.substringAfter("base64,") else raw
                            if (clean.length < 100) return
                            val h = clean.hashCode()
                            if (h == lastQrHash) return
                            runCatching {
                                val bytes = Base64.decode(clean, Base64.DEFAULT)
                                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                if (bmp != null && bmp.width >= 160 && bmp.height >= 160) {
                                    uiScope.launch {
                                        qrBitmap = bmp.asImageBitmap()
                                        lastQrHash = h
                                        if (!loginCompleted) statusText = "请打开手机「抖音 App」扫一扫确认登录"
                                        PulsoDiagnostics.log("QRLogin", "XHR QR decoded! ${bmp.width}x${bmp.height}")
                                    }
                                }
                            }
                        }
                        @JavascriptInterface
                        fun onQrStatus(st: String) {
                            val s = st.trim().lowercase()
                            uiScope.launch {
                                if (loginCompleted) return@launch
                                when (s) {
                                    "2", "scanned" -> statusText = "已扫码！请在手机抖音上点击「确认登录」..."
                                    "3", "confirmed" -> statusText = "已确认登录，正在同步会话 Cookie..."
                                    "4", "5", "expired" -> statusText = "二维码已过期，正在自动刷新..."
                                }
                            }
                        }
                    }, "PulsoQrBridge")
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.userAgentString = DouyinSessionManager.DESKTOP_USER_AGENT
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(cm: ConsoleMessage?): Boolean = true
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(v: WebView?, r: WebResourceRequest?): WebResourceResponse? {
                            val u = r?.url?.toString()?.lowercase().orEmpty()
                            if (u.isNotBlank() && !u.contains("qrcode") && !u.contains("qrconnect") && !u.contains("passport") && !u.contains("sso")) {
                                val skip = u.contains(".mp4") || u.contains(".webm") || u.contains(".woff") || u.contains(".ttf") ||
                                    u.contains("douyinpic.com") || u.contains("douyinvod.com") || u.contains("mon.zijieapi.com") || u.contains("mcs.snssdk.com")
                                if (skip) return WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
                            }
                            return super.shouldInterceptRequest(v, r)
                        }
                        override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?): Boolean {
                            val u = r?.url?.toString().orEmpty()
                            if (u.contains("/robots.txt")) { finishLogin("shouldOverride_robots"); return true }
                            return false
                        }
                        override fun onPageStarted(v: WebView?, u: String?, f: android.graphics.Bitmap?) {
                            if (u?.contains("/robots.txt") == true) { finishLogin("pageStarted_robots"); return }
                            v?.evaluateJavascript(QR_XHR_INTERCEPT_JS, null)
                        }
                        override fun onPageFinished(v: WebView?, u: String?) {
                            if (u?.contains("/robots.txt") == true) { finishLogin("pageFinished_robots"); return }
                            v?.evaluateJavascript(QR_XHR_INTERCEPT_JS, null)
                        }
                        override fun onReceivedError(v: WebView?, r: WebResourceRequest?, e: WebResourceError?) {
                            if (r?.isForMainFrame == true && qrBitmap == null && !loginCompleted) {
                                statusText = "加载失败（${e?.errorCode}），请按「刷新二维码」"
                            }
                        }
                        override fun onReceivedHttpError(v: WebView?, r: WebResourceRequest?, resp: WebResourceResponse?) {}
                    }
                }
                webViewRef = wv
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(wv, true)
                uiScope.launch {
                    while (!cookiesCleared) delay(30L)
                    val tw = withContext(Dispatchers.IO) { runCatching { app.sessionManager.ensureTtwid() }.getOrDefault("") }
                    if (tw.isNotBlank()) {
                        val cStr = "ttwid=$tw; Domain=.$rootDomain; Path=/; Secure; SameSite=None"
                        cm.setCookie(origin, cStr)
                        cm.setCookie(okhttp3.HttpUrl.Builder().scheme("https").host("sso.$rootDomain").build().toString(), cStr)
                        cm.flush()
                    }
                    wv.loadUrl(loginPageUrl)
                }
                wv
            }
        )

        Box(Modifier.fillMaxSize().background(Color(0xEB0A0C0F)), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.width(460.dp)
                    .background(Color(0xF5141821), RoundedCornerShape(18.dp))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("抖音 App 扫码登录", color = PulsoColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(statusText, color = PulsoColors.TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Box(
                    modifier = Modifier.size(228.dp)
                        .background(Color.White, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = qrBitmap
                    if (bmp != null) {
                        Image(bitmap = bmp, contentDescription = "Douyin Login QR", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    } else {
                        PulsoNetworkBufferLoader(size = 32.dp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("提示：也可在「更多设置 → 局域网配对」一键推送 Cookie", color = PulsoColors.TextMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        modifier = Modifier.focusRequester(retryFocus)
                            .onFocusChanged { retryFocused = it.isFocused }
                            .focusable()
                            .background(if (retryFocused) PulsoColors.CinemaRed else Color(0xFF232834), RoundedCornerShape(10.dp))
                            .border(1.2.dp, if (retryFocused) Color.White else Color(0x28FFFFFF), RoundedCornerShape(10.dp))
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    qrBitmap = null
                                    lastQrHash = 0
                                    statusText = "正在重新获取官方二维码..."
                                    webViewRef?.loadUrl(loginPageUrl)
                                    true
                                } else false
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text("刷新二维码", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    Box(
                        modifier = Modifier.focusRequester(closeFocus)
                            .onFocusChanged { closeFocused = it.isFocused }
                            .focusable()
                            .background(if (closeFocused) Color(0xFF2B3242) else Color(0xFF1A1E28), RoundedCornerShape(10.dp))
                            .border(1.2.dp, if (closeFocused) PulsoColors.BorderFocused else Color(0x24FFFFFF), RoundedCornerShape(10.dp))
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    onDismiss(); true
                                } else false
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text("关闭", color = PulsoColors.TextPrimary, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}
