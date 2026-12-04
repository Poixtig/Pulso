package com.poixtig.rilo.ui.drawer

import android.annotation.SuppressLint
import android.view.KeyEvent
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

private const val AUTO_SELECT_QR_TAB_JS = """
(function(){
  try{
    if(window.__riloQrTabClicked) return "done";
    var nodes=document.querySelectorAll("div,span,li,button,a");
    for(var i=0;i<nodes.length;i++){
      var el=nodes[i];
      var t=(el.innerText||"").trim();
      if(t==="扫码登录" || t==="二维码登录"){
        el.click();
        window.__riloQrTabClicked=true;
        return "clicked:"+t;
      }
    }
    return "none";
  }catch(e){return "err:"+e.message;}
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
    var pageReady by remember { mutableStateOf(false) }
    var loginCompleted by remember { mutableStateOf(false) }
    var retryTick by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("正在加载抖音官方登录页，请稍候...") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val closeFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var retryFocused by remember { mutableStateOf(false) }
    var closeFocused by remember { mutableStateOf(false) }

    val origin = remember { DouyinEndpoints.baseOrigin() }
    val serviceTarget = remember { DouyinEndpoints.apiUrl("/robots.txt").build().toString() }
    val loginPageUrl = remember { DouyinEndpoints.apiUrl("/login_page").addQueryParameter("service", serviceTarget).build().toString() }

    LaunchedEffect(Unit) { delay(80); runCatching { closeFocus.requestFocus() } }

    fun finishLogin(reason: String) {
        if (loginCompleted) return
        loginCompleted = true
        statusText = "扫码确认成功，正在同步官方会话 Cookie..."
        uiScope.launch {
            runCatching { CookieManager.getInstance().flush() }
            delay(1_200L)
            val fullCk = CookieManager.getInstance().getCookie(origin).orEmpty()
            RiloDiagnostics.log("QRLogin", "Visible login done ($reason), cookieLen=${fullCk.length}")
            onLoginSuccess(fullCk)
        }
    }

    LaunchedEffect(webViewRef, retryTick) {
        val wv = webViewRef ?: return@LaunchedEffect
        while (isActive && !loginCompleted) {
            delay(1_500L)
            val ckNow = CookieManager.getInstance().getCookie(origin).orEmpty()
            if (pageReady && hasDouyinAuthCookie(ckNow)) {
                finishLogin("auth_cookie")
                break
            }
            if (pageReady) {
                wv.evaluateJavascript(AUTO_SELECT_QR_TAB_JS, null)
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
            modifier = Modifier.width(740.dp).height(470.dp)
                .background(Color(0xF5141821), RoundedCornerShape(18.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(horizontal = 22.dp, vertical = 18.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("抖音 App 扫码登录", color = RiloColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text(statusText, color = RiloColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier.focusRequester(retryFocus)
                            .onFocusChanged { retryFocused = it.isFocused }
                            .focusable()
                            .background(if (retryFocused) RiloColors.CinemaRed else Color(0xFF232834), RoundedCornerShape(9.dp))
                            .border(1.2.dp, if (retryFocused) Color.White else Color(0x28FFFFFF), RoundedCornerShape(9.dp))
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    retryTick++; true
                                } else false
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("刷新页面", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Box(
                        modifier = Modifier.focusRequester(closeFocus)
                            .onFocusChanged { closeFocused = it.isFocused }
                            .focusable()
                            .background(if (closeFocused) Color(0xFF2B3242) else Color(0xFF1A1E28), RoundedCornerShape(9.dp))
                            .border(1.2.dp, if (closeFocused) RiloColors.BorderFocused else Color(0x24FFFFFF), RoundedCornerShape(9.dp))
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    onDismiss(); true
                                } else false
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("关闭", color = RiloColors.TextPrimary, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White),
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
                        modifier = Modifier.fillMaxSize(),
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
                                        pageReady = true
                                        if (!loginCompleted) statusText = "请直接用手机「抖音 App」扫描下方官方二维码确认登录"
                                        v?.evaluateJavascript(AUTO_SELECT_QR_TAB_JS, null)
                                    }
                                    override fun onReceivedError(v: WebView?, r: WebResourceRequest?, e: WebResourceError?) {
                                        if (r?.isForMainFrame == true && !loginCompleted) {
                                            statusText = "登录页加载失败（${e?.errorCode}），请按「刷新页面」"
                                            RiloDiagnostics.log("QRLogin", "MainFrameErr ${e?.errorCode}:${e?.description}")
                                        }
                                    }
                                    override fun onReceivedHttpError(v: WebView?, r: WebResourceRequest?, resp: WebResourceResponse?) {
                                        if (r?.isForMainFrame == true && !loginCompleted) {
                                            RiloDiagnostics.log("QRLogin", "MainFrameHttpErr HTTP_${resp?.statusCode}")
                                        }
                                    }
                                }
                            }
                            webViewRef = wv
                            pageReady = false
                            loginCompleted = false
                            statusText = "正在加载抖音官方登录页，请稍候..."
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
                                    wv.loadUrl(loginPageUrl)
                                }
                            }
                            wv
                        }
                    )
                }
                if (!pageReady) {
                    RiloTimelineLoader(width = 56.dp, height = 24.dp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("提示：也可在「更多设置 → 局域网配对」通过手机/电脑一键推送 Cookie", color = RiloColors.TextMuted, fontSize = 11.sp)
        }
    }
}
