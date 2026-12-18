package com.poixtig.pulso.data.pairing

import android.content.Context
import com.poixtig.pulso.data.api.CookieHealth
import com.poixtig.pulso.data.api.DouyinSessionManager
import com.poixtig.pulso.data.prefs.PulsoPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

object LanIpResolver {
    private val ignored = listOf("lo", "tun", "tap", "rmnet", "ccmni", "p2p", "dummy", "docker")
    fun resolveLanIpv4(): String? {
        val cands = mutableListOf<Pair<Int, String>>()
        val nifs = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null
        while (nifs.hasMoreElements()) {
            val n = nifs.nextElement()
            val name = n.name.orEmpty().lowercase()
            if (!n.isUp || n.isLoopback || n.isVirtual || ignored.any { name.startsWith(it) }) continue
            val addrs = n.inetAddresses
            while (addrs.hasMoreElements()) {
                val a = addrs.nextElement()
                if (a is Inet4Address && !a.isLoopbackAddress && a.isSiteLocalAddress) {
                    val ip = a.hostAddress ?: continue
                    cands.add((if (name.startsWith("eth")) 0 else if (name.startsWith("wlan")) 1 else 2) to ip)
                }
            }
        }
        return cands.minByOrNull { it.first }?.second
    }

    fun isAllowedLanPeer(addr: InetAddress?): Boolean {
        if (addr == null) return false
        return addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
    }
}

class LanCookieServer(
    private val preferences: PulsoPreferences,
    private val sessionManager: DouyinSessionManager,
    private val appContext: Context,
              private val onCookieUpdated: (CookieHealth) -> Unit
) {
    private var socket: ServerSocket? = null
    private var job: Job? = null
    private val activeClients = AtomicInteger(0)
    var activePort: Int = 8789
        private set

    fun start(scope: CoroutineScope): String? {
        if (socket != null && job?.isActive == true) return buildPairingUrl()
        val s = (8789..8799).firstNotNullOfOrNull { p -> runCatching { ServerSocket(p) }.getOrNull() } ?: return null
        socket = s; activePort = s.localPort
        job = scope.launch(Dispatchers.IO) {
            while (isActive && !s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: continue
                if (activeClients.incrementAndGet() > 12) {
                    activeClients.decrementAndGet()
                    runCatching { c.close() }
                    continue
                }
                launch(Dispatchers.IO) {
                    try { handleClient(c) } finally { activeClients.decrementAndGet() }
                }
            }
        }
        return buildPairingUrl()
    }

    fun stop() { job?.cancel(); runCatching { socket?.close() }; socket = null }
    fun buildPairingUrl(): String? = LanIpResolver.resolveLanIpv4()?.let { ip -> "http" + "://$ip:$activePort" }
    fun buildLogsUrl(): String? = buildPairingUrl()?.let { "$it/logs" }
    
    suspend fun importCookieFromLocalFile(context: Context): Result<CookieHealth> = withContext(Dispatchers.IO) {
        val f = listOfNotNull(
            context.getExternalFilesDir(null)?.let { File(it, "cookie.txt") },
            File("/sdcard/Download/pulso_cookie.txt"), File("/sdcard/Download/cookie.txt")
        ).firstOrNull { it.exists() && it.canRead() && it.length() > 16 }
            ?: return@withContext Result.failure(IllegalStateException("未找到本地 cookie.txt（可置于 Download/pulso_cookie.txt）"))
        val text = f.readText(Charsets.UTF_8).trim()
        if (text.isBlank()) return@withContext Result.failure(IllegalStateException("cookie.txt 内容为空"))
        preferences.update { it.copy(cookie = text) }
        val h = sessionManager.validateCookieHealth()
        onCookieUpdated(h); Result.success(h)
    }

    private suspend fun handleClient(c: Socket) {
        c.use { s ->
            if (!LanIpResolver.isAllowedLanPeer(s.inetAddress)) {
                writeHttp(s, 403, "text/plain; charset=utf-8", "Forbidden: LAN peers only")
                return
            }
            s.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val line = reader.readLine() ?: return
            val parts = line.split(" "); if (parts.size < 2) return
            val method = parts[0]; val path = parts[1]
            var len = 0
            while (true) {
                val h = reader.readLine() ?: break; if (h.isEmpty()) break
                if (h.startsWith("Content-Length:", true)) len = h.substringAfter(":").trim().toIntOrNull() ?: 0
            }
            val body = if (len in 1..65535) {
                val buf = CharArray(len); var r = 0
                while (r < len) { val n = reader.read(buf, r, len - r); if (n <= 0) break; r += n }
                String(buf, 0, r)
            } else ""
            when {
                method == "GET" && path == "/" -> writeHttp(s, 200, "text/html; charset=utf-8", HTML)
                          method == "GET" && path == "/logs" -> writeHttp(s, 200, "text/html; charset=utf-8", LOGS_HTML)
                          method == "GET" && path == "/api/logs" -> writeHttp(s, 200, "text/plain; charset=utf-8", com.poixtig.pulso.diag.PulsoDiagnostics.buildReport(appContext))
                method == "POST" && path == "/api/cookie" -> {
                    val ck = body.split("&").firstOrNull { it.startsWith("cookie=") }?.substringAfter("cookie=")
                        ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }?.trim().orEmpty()
                    preferences.update { it.copy(cookie = ck) }
                    val h = sessionManager.validateCookieHealth(); onCookieUpdated(h)
                    writeHttp(s, 200, "application/json; charset=utf-8", """{"ok":true,"status":"${h.label}"}""")
                }
                method == "POST" && path == "/api/clear" -> {
                    preferences.update { it.copy(cookie = "") }; onCookieUpdated(CookieHealth.GUEST)
                    writeHttp(s, 200, "application/json; charset=utf-8", """{"ok":true,"status":"访客态"}""")
                }
                method == "GET" && path == "/api/status" -> {
                    val h = sessionManager.validateCookieHealth()
                    writeHttp(s, 200, "application/json; charset=utf-8", """{"status":"${h.label}"}""")
                }
                else -> writeHttp(s, 404, "text/plain; charset=utf-8", "Not Found")
            }
        }
    }

    private fun writeHttp(s: Socket, code: Int, ct: String, body: String) {
        val b = body.toByteArray(Charsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "Error"
        }
        val hdr = "HTTP/1.1 $code $reason\r\nContent-Type: $ct\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n"
        s.getOutputStream().apply { write(hdr.toByteArray(Charsets.UTF_8)); write(b); flush() }
    }

    companion object {
        private const val LOGS_HTML = """<!DOCTYPE html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Pulso 运行与崩溃日志</title><style>body{margin:0;background:#0E1013;color:#F5F7FA;font-family:sans-serif;padding:20px}.w{max-width:760px;margin:0 auto}pre{background:#161920;border:1px solid #2D3340;border-radius:10px;padding:14px;overflow:auto;max-height:60vh;font-size:12px;line-height:1.5;white-space:pre-wrap}.r{display:flex;flex-wrap:wrap;gap:10px;margin:14px 0}button{padding:11px 16px;border-radius:8px;border:none;font-weight:600;cursor:pointer}.p{background:#F2F4F8;color:#0E1013}.g{background:#1E222B;color:#F5F7FA;border:1px solid #353C4A}</style></head><body><div class="w"><h2>Pulso 运行与崩溃日志（已脱敏）</h2><div class="r"><button class="p" onclick="openGh()">一键提交到 GitHub Issue</button><button class="g" onclick="cp()">一键复制日志</button><button class="g" onclick="dl()">下载 .txt</button><button class="g" onclick="location.href='/'">返回 Cookie 配对</button></div><pre id="out">正在加载日志...</pre></div><script>let raw='';fetch('/api/logs').then(r=>r.text()).then(t=>{raw=t;out.textContent=t});function cp(){navigator.clipboard.writeText(raw).then(()=>alert('已复制全部脱敏日志'))}function dl(){const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([raw],{type:'text/plain'}));a.download='pulso-tv-logs.txt';a.click()}function openGh(){const u='https'+':/'+'/github.com/Poixtig/Pulso/issues/new?title='+encodeURIComponent('[TV Log] Pulso 诊断日志')+'&body='+encodeURIComponent(raw.slice(0,5500));window.open(u,'_blank')}</script></body></html>"""
        private const val HTML = """<!DOCTYPE html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Pulso 配对</title><style>body{margin:0;background:#0E1013;color:#F5F7FA;font-family:sans-serif;padding:24px}.w{max-width:540px;margin:0 auto}textarea{width:100%;height:150px;background:#161920;color:#F5F7FA;border:1px solid #2D3340;border-radius:10px;padding:12px;box-sizing:border-box}.r{display:flex;gap:10px;margin-top:12px}button{flex:1;padding:12px;border-radius:8px;border:none;font-weight:600;cursor:pointer}.p{background:#F2F4F8;color:#0E1013}.g{background:#1E222B;color:#F5F7FA;border:1px solid #353C4A}</style></head><body><div class="w"><h2>Pulso 局域网 Cookie 配对</h2><textarea id="ck" placeholder="粘贴抖音 Cookie"></textarea><div class="r"><button class="p" onclick="pushCk()">推送并校验</button><button class="g" onclick="clearCk()">切访客态</button></div><p id="m">检查中...</p></div><script>async function rf(){const r=await fetch('/api/status').then(x=>x.json());m.textContent='当前状态：'+r.status}async function pushCk(){const v=ck.value.trim();if(!v)return;const r=await fetch('/api/cookie',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:'cookie='+encodeURIComponent(v)}).then(x=>x.json());m.textContent='已推送 · '+r.status}async function clearCk(){const r=await fetch('/api/clear',{method:'POST'}).then(x=>x.json());ck.value='';m.textContent='已清除 · '+r.status}rf();</script></body></html>"""
    }
}


class PulsoLanSearchServer {
    private var ss: java.net.ServerSocket? = null
    private var job: kotlinx.coroutines.Job? = null
    private val activeClients = AtomicInteger(0)
    @Volatile var onSearch: ((String) -> Unit)? = null

    fun start(scope: kotlinx.coroutines.CoroutineScope, cb: (String) -> Unit): String? {
        stop()
        onSearch = cb
        val ip = LanIpResolver.resolveLanIpv4() ?: return null
        val sock = runCatching { java.net.ServerSocket(0) }.getOrNull() ?: return null
        ss = sock
        val port = sock.localPort
        job = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            while (!sock.isClosed) {
                val client = runCatching { sock.accept() }.getOrNull() ?: break
                if (activeClients.incrementAndGet() > 12) {
                    activeClients.decrementAndGet()
                    runCatching { client.close() }
                    continue
                }
                launch(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        runCatching {
                            client.use { c ->
                                if (!LanIpResolver.isAllowedLanPeer(c.inetAddress)) {
                                    val msg = "Forbidden: LAN peers only".toByteArray(Charsets.UTF_8)
                                    val hdr = "HTTP/1.1 403 Forbidden\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${msg.size}\r\nConnection: close\r\n\r\n"
                                    c.getOutputStream().apply { write(hdr.toByteArray(Charsets.UTF_8)); write(msg); flush() }
                                    return@use
                                }
                                c.soTimeout = 4000
                                val r = java.io.BufferedReader(java.io.InputStreamReader(c.getInputStream(), Charsets.UTF_8))
                                val reqLine = r.readLine().orEmpty()
                                var hCount = 0
                                while (hCount < 40) {
                                    val hl = r.readLine() ?: break
                                    if (hl.isEmpty()) break
                                    hCount++
                                }
                                val parts = reqLine.split(" ")
                                val method = parts.getOrNull(0).orEmpty()
                                val path = parts.getOrNull(1).orEmpty()
                                if (method != "GET") {
                                    val msg = "Method Not Allowed".toByteArray(Charsets.UTF_8)
                                    val hdr = "HTTP/1.1 405 Method Not Allowed\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${msg.size}\r\nConnection: close\r\n\r\n"
                                    c.getOutputStream().apply { write(hdr.toByteArray(Charsets.UTF_8)); write(msg); flush() }
                                    return@use
                                }
                                val (ct, body) = if (path.startsWith("/api/search")) {
                                    val raw = path.substringAfter("q=", "").substringBefore("&")
                                    val kw = runCatching { java.net.URLDecoder.decode(raw, "UTF-8").trim() }.getOrDefault("").take(120)
                                    if (kw.isNotBlank()) onSearch?.invoke(kw)
                                    "application/json; charset=utf-8" to "{\"ok\":true}"
                                } else {
                                    "text/html; charset=utf-8" to "<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1'><title>Pulso 手机扫码输入</title><style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0a0c12;color:#f5f6fa;font-family:-apple-system,BlinkMacSystemFont,sans-serif;padding:20px;box-sizing:border-box}.card{width:100%;max-width:420px;background:#161a24;border:1px solid rgba(255,255,255,.12);border-radius:20px;padding:24px}h2{margin:0 0 6px;font-size:20px}p{margin:0 0 18px;font-size:13px;color:#9aa3b5}input{width:100%;box-sizing:border-box;padding:14px 16px;border-radius:14px;border:1.5px solid rgba(255,255,255,.18);background:#0d1018;color:#fff;font-size:16px;outline:none}input:focus{border-color:#F2F4F8}button{width:100%;margin-top:14px;padding:14px;border:0;border-radius:14px;background:#F2F4F8;color:#0E1013;font-size:16px;font-weight:700}#st{margin-top:12px;font-size:13px;color:#D4D8E0;min-height:18px;text-align:center}</style></head><body><div class='card'><h2>Pulso 抖音搜索</h2><p>用手机输入法或语音打字，点发送电视立即搜索</p><form onsubmit='send(event)'><input id='q' placeholder='输入想搜的抖音视频或作者...' autofocus autocomplete='off'><button type='submit'>发送到电视搜索</button></form><div id='st'></div></div><script>function send(e){e.preventDefault();var v=document.getElementById('q').value.trim();if(!v)return;fetch('/api/search?q='+encodeURIComponent(v)).then(function(){document.getElementById('st').textContent='已发送到电视：'+v;}).catch(function(){document.getElementById('st').textContent='发送失败，请确认与电视在同一 Wi-Fi';});}</script></body></html>"
                                }
                                val bytes = body.toByteArray(Charsets.UTF_8)
                                val hdr = "HTTP/1.1 200 OK\r\nContent-Type: $ct\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                                c.getOutputStream().apply { write(hdr.toByteArray(Charsets.UTF_8)); write(bytes); flush() }
                            }
                        }
                    } finally {
                        activeClients.decrementAndGet()
                    }
                }
            }
        }
        return "http://$ip:$port/search"
    }

    fun stop() {
        onSearch = null; job?.cancel(); job = null
        runCatching { ss?.close() }; ss = null
    }
}
