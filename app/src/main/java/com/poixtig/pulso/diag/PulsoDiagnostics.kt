package com.poixtig.pulso.diag

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import com.poixtig.pulso.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.ArrayDeque
import java.util.Date
import java.util.concurrent.Executors

object PulsoDiagnostics {
    private const val MAX_LINES = 500
    private const val CRASH_FILE = "last_crash.log"
    private const val SESSION_FILE = "diag_session.log"
    private const val SESSION_PREV_FILE = "diag_session.prev.log"
    private const val MAX_SESSION_BYTES = 128L * 1024L
    private val buffer = ArrayDeque<String>(MAX_LINES + 10)
    private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private val diskWriter = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pulso-diag-io").apply { isDaemon = true }
    }
    @Volatile private var sessionFileRef: File? = null
    @Volatile private var prevSessionFileRef: File? = null
    private var lastSignature: String = ""
    private var lastRepeatCount: Int = 0

    @Volatile
    var lastCrashSummary: String = ""
        private set

    fun clearLastCrash(context: Context) {
        lastCrashSummary = ""
        runCatching { File(context.applicationContext.filesDir, CRASH_FILE).delete() }
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        val sessionFile = File(appCtx.filesDir, SESSION_FILE)
        val prevFile = File(appCtx.filesDir, SESSION_PREV_FILE)
        sessionFileRef = sessionFile
        prevSessionFileRef = prevFile
        runCatching {
            if (sessionFile.exists() && sessionFile.length() > MAX_SESSION_BYTES) {
                prevFile.delete()
                sessionFile.renameTo(prevFile)
            }
        }
        val crashFile = File(appCtx.filesDir, CRASH_FILE)
        val diagPrefs = appCtx.getSharedPreferences("pulso_diag_prefs", Context.MODE_PRIVATE)
        val lastCode = diagPrefs.getInt("last_seen_version_code", -1)
        if (lastCode != BuildConfig.VERSION_CODE) {
            runCatching { if (crashFile.exists()) crashFile.delete() }
            diagPrefs.edit().putInt("last_seen_version_code", BuildConfig.VERSION_CODE).apply()
            lastCrashSummary = ""
        } else if (crashFile.exists()) {
            lastCrashSummary = runCatching { crashFile.readText(Charsets.UTF_8).take(4000) }.getOrDefault("")
        }
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val text = "Crash on thread=${thread.name} at ${Date()}:\n${sanitize(sw.toString())}"
                crashFile.writeText(text.take(8000), Charsets.UTF_8)
            }
            prev?.uncaughtException(thread, throwable)
        }
        log("App", "Pulso v${BuildConfig.VERSION_NAME} started on ${Build.MODEL} (${Build.SUPPORTED_ABIS.joinToString()})")
    }

    fun log(tag: String, message: String) {
        val clean = sanitize(message)
        val sig = "[$tag] $clean"
        val lineToPersist: String?
        synchronized(buffer) {
            val ts = LocalTime.now().format(timeFmt)
            if (sig == lastSignature && buffer.isNotEmpty()) {
                lastRepeatCount++
                buffer.removeLast()
                buffer.addLast("$ts $sig (×$lastRepeatCount)")
                lineToPersist = null
            } else {
                lastSignature = sig
                lastRepeatCount = 1
                if (buffer.size >= MAX_LINES) buffer.removeFirst()
                val formatted = "$ts $sig"
                buffer.addLast(formatted)
                lineToPersist = formatted
            }
        }
        if (lineToPersist != null) {
            val sf = sessionFileRef
            val pf = prevSessionFileRef
            if (sf != null) {
                diskWriter.execute {
                    runCatching {
                        if (sf.exists() && sf.length() > MAX_SESSION_BYTES && pf != null) {
                            pf.delete()
                            sf.renameTo(pf)
                        }
                        sf.appendText(lineToPersist + "\n", Charsets.UTF_8)
                    }
                }
            }
        }
    }

    fun clearLogs() {
        synchronized(buffer) {
            buffer.clear()
            lastSignature = ""
            lastRepeatCount = 0
        }
    }

    fun sanitize(raw: String): String {
        return raw
            .replace(Regex("(sessionid|sessionid_ss|passport_csrf_token|passport_auth_status|ttwid|odin_tt|msToken|s_v_web_id|cookie)=[^;\\s&\"']+", RegexOption.IGNORE_CASE), "$1=***")
            .replace(Regex("ghp_[A-Za-z0-9_]+"), "ghp_***")
            .replace(Regex("github_pat_[A-Za-z0-9_]+"), "github_pat_***")
    }

    fun recentLines(): List<String> = synchronized(buffer) { buffer.toList() }

    fun computeQoeSummary(lines: List<String>): String {
        if (lines.isEmpty()) return "samples=0"
        val ffRegex = Regex("firstFrame=(\\d+)ms preloaded=(true|false)")
        var ffSum = 0L; var ffCount = 0; var preHits = 0; var http403 = 0; var http429 = 0; var codecResets = 0
        for (l in lines) {
            ffRegex.find(l)?.let { m ->
                ffSum += m.groupValues[1].toLongOrNull() ?: 0L
                ffCount++
                if (m.groupValues[2] == "true") preHits++
            }
            if (l.contains("httpCode=403") || l.contains("httpExpired=true")) http403++
            if (l.contains("HTTP 429") || l.contains("httpCode=429")) http429++
            if (l.contains("reset MediaCodec")) codecResets++
        }
        val avgFf = if (ffCount > 0) ffSum / ffCount else 0L
        val hitPct = if (ffCount > 0) (preHits * 100) / ffCount else 0
        return "samples=$ffCount avgFirstFrame=${avgFf}ms preloadHit=${hitPct}% http403=$http403 http429=$http429 codecResets=$codecResets"
    }

    fun buildReport(context: Context): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val heapMb = am?.memoryClass ?: 0
        val logList = synchronized(buffer) { buffer.toList() }
        val qoeLine = computeQoeSummary(logList)
        val logs = logList.joinToString("\n")
        return buildString {
            appendLine("### Pulso 运行与崩溃诊断日志（已脱敏）")
            appendLine("- 应用版本: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
            appendLine("- 设备型号: ${Build.MANUFACTURER} ${Build.MODEL} (board=${Build.BOARD}, hw=${Build.HARDWARE})")
            appendLine("- ABI / 系统: ${Build.SUPPORTED_ABIS.joinToString()} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            val rt = Runtime.getRuntime()
            val javaUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
            val nativeUsedMb = Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
            appendLine("- Dalvik Heap 上限: ${heapMb} MB (当前 Java=${javaUsedMb} MB / Native=${nativeUsedMb} MB)")
            appendLine("- 本地 QoE 汇总: $qoeLine")
            appendLine()
            if (lastCrashSummary.isNotBlank()) {
                appendLine("#### 上次未捕获崩溃堆栈")
                appendLine("```text")
                appendLine(lastCrashSummary)
                appendLine("```")
                appendLine()
            } else {
                appendLine("#### 崩溃记录: 无未捕获崩溃")
                appendLine()
            }
            appendLine("#### 最近运行日志（最新 ${synchronized(buffer) { buffer.size }} 条）")
            appendLine("```text")
            appendLine(logs.ifBlank { "(暂无日志)" })
            appendLine("```")
            val prevLines = runCatching {
                val pf = File(context.applicationContext.filesDir, SESSION_PREV_FILE)
                if (pf.exists()) pf.readLines(Charsets.UTF_8).takeLast(120) else emptyList()
            }.getOrDefault(emptyList())
            if (prevLines.isNotEmpty()) {
                appendLine()
                appendLine("#### 上次会话滚动日志尾部（用于 LMK 强杀回溯，最新 ${prevLines.size} 条）")
                appendLine("```text")
                appendLine(prevLines.joinToString("\n"))
                appendLine("```")
            }
        }
    }

    suspend fun uploadGithubIssue(
        httpClient: OkHttpClient,
        githubToken: String,
        reportMarkdown: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val token = githubToken.trim()
        if (token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("未配置 GitHub Token，已切换局域网扫码导出"))
        }
        runCatching {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("api.github.com")
                .encodedPath("/repos/Poixtig/Pulso/issues")
                .build()
            val payload = JSONObject()
                .put("title", "[TV Log] Pulso v${BuildConfig.VERSION_NAME} on ${Build.MODEL}")
                .put("body", reportMarkdown.take(30_000))
                .toString()
            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer $token")
                .header("User-Agent", "Pulso/${BuildConfig.VERSION_NAME}")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("GitHub API HTTP ${resp.code}")
                }
                val htmlUrl = runCatching { JSONObject(text).optString("html_url") }.getOrDefault("")
                htmlUrl.ifBlank { "Poixtig/Pulso Issues" }
            }
        }
    }
}
