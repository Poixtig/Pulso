package com.poixtig.rilo.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.poixtig.rilo.BuildConfig
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class UpdateReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkName: String,
    val rawApkUrl: String,
    val sourceUsed: String
)

object RiloUpdater {
    private val chinaProxyHosts = listOf("gh-proxy.com", "ghfast.top")

    private fun buildApiCandidates(customMirrorHost: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val directApi = HttpUrl.Builder().scheme("https").host("api.github.com")
            .encodedPath("/repos/Poixtig/Rilo/releases/latest").build().toString()
        val custom = customMirrorHost.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (custom.isNotBlank()) {
            val u = HttpUrl.Builder().scheme("https").host(custom)
                .encodedPath("/repos/Poixtig/Rilo/releases/latest").build().toString()
            out.add("自定义镜像($custom)" to u)
        }
        for (proxy in chinaProxyHosts) {
            val u = "https" + "://$proxy/$directApi"
            out.add("国内镜像($proxy)" to u)
        }
        out.add("GitHub 直连" to directApi)
        return out
    }

    private fun buildDownloadCandidates(rawApkUrl: String, customMirrorHost: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val custom = customMirrorHost.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (custom.isNotBlank() && rawApkUrl.contains("github.com/")) {
            val pathPart = rawApkUrl.substringAfter("github.com")
            out.add("自定义镜像" to ("https" + "://$custom$pathPart"))
        }
        for (proxy in chinaProxyHosts) {
            out.add("国内镜像($proxy)" to ("https" + "://$proxy/$rawApkUrl"))
        }
        out.add("GitHub 直连" to rawApkUrl)
        return out
    }

    suspend fun checkLatestRelease(
        httpClient: OkHttpClient,
        customMirrorHost: String = ""
    ): Result<UpdateReleaseInfo?> = withContext(Dispatchers.IO) {
        var lastErr: String = "所有更新线路均不可达"
        for ((label, url) in buildApiCandidates(customMirrorHost)) {
            val res = runCatching {
                val req = Request.Builder().url(url).get()
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Rilo-TV/${BuildConfig.VERSION_NAME}")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val body = resp.body?.string().orEmpty()
                    val obj = JSONObject(body)
                    val tag = obj.optString("tag_name").trim()
                    val ver = tag.removePrefix("v").removePrefix("V")
                    if (ver.isBlank()) throw IllegalStateException("Empty tag_name")
                    val notes = obj.optString("body").ifBlank { "包含性能优化与问题修复。" }
                    val assets = obj.optJSONArray("assets")
                    var apkName = ""
                    var apkUrl = ""
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            val name = a.optString("name")
                            if (name.endsWith(".apk")) {
                                apkName = name
                                apkUrl = a.optString("browser_download_url")
                                break
                            }
                        }
                    }
                    if (apkUrl.isBlank()) throw IllegalStateException("No APK asset")
                    RiloDiagnostics.log("Update", "Checked via $label: remote=$ver local=${BuildConfig.VERSION_NAME}")
                    if (compareVersions(ver, BuildConfig.VERSION_NAME) > 0) {
                        UpdateReleaseInfo(tag, ver, notes, apkName, apkUrl, label)
                    } else {
                        null
                    }
                }
            }
            if (res.isSuccess) return@withContext res
            lastErr = "$label: ${res.exceptionOrNull()?.message}"
            RiloDiagnostics.log("Update", "Check failed on $lastErr")
        }
        Result.failure(IllegalStateException(lastErr))
    }

    suspend fun downloadApk(
        context: Context,
        httpClient: OkHttpClient,
        info: UpdateReleaseInfo,
        customMirrorHost: String = "",
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, "rilo-update.apk")
        var lastErr = "下载失败"
        for ((label, url) in buildDownloadCandidates(info.rawApkUrl, customMirrorHost)) {
            val res = runCatching {
                RiloDiagnostics.log("Update", "Downloading via $label")
                val req = Request.Builder().url(url).get()
                    .header("User-Agent", "Rilo-TV/${BuildConfig.VERSION_NAME}").build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val body = resp.body ?: throw IllegalStateException("Empty body")
                    val total = body.contentLength()
                    body.byteStream().use { input ->
                        FileOutputStream(outFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastPct = -1
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read)
                                downloaded += read
                                if (total > 0L) {
                                    val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                    if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                                }
                            }
                        }
                    }
                    if (outFile.length() < 500_000L) throw IllegalStateException("APK incomplete")
                    onProgress(100)
                    outFile
                }
            }
            if (res.isSuccess) return@withContext res
            lastErr = "$label: ${res.exceptionOrNull()?.message}"
            RiloDiagnostics.log("Update", "Download failed on $lastErr")
        }
        Result.failure(IllegalStateException(lastErr))
    }

    fun launchInstaller(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = a.substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val max = maxOf(pa.size, pb.size)
        for (i in 0 until max) {
            val va = pa.getOrElse(i) { 0 }; val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
