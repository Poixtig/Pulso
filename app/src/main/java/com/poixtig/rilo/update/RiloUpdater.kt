package com.poixtig.rilo.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.poixtig.rilo.BuildConfig
import com.poixtig.rilo.diag.RiloDiagnostics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class UpdateReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkName: String,
    val rawApkUrl: String,
    val sourceUsed: String
)

data class UpdateCheckOutcome(
    val latest: UpdateReleaseInfo?,
    val sourceUsed: String,
    val remoteVersion: String
)

object RiloUpdater {
    private val chinaProxyHosts = listOf(
        "gh-proxy.com",
        "gh-proxy.net",
        "gh-proxy.org",
        "ghfast.top",
        "ghproxy.net",
        "mirror.ghproxy.com",
        "gh.llkk.cc",
        "github.moeyy.xyz"
    )
    @Volatile private var fastestProxyHost: String? = null
    private val autoCheckDone = java.util.concurrent.atomic.AtomicBoolean(false)
    fun claimAutoCheckOnce(): Boolean = autoCheckDone.compareAndSet(false, true)

    private fun shortTimeoutClient(base: OkHttpClient): OkHttpClient =
        base.newBuilder().connectTimeout(7, TimeUnit.SECONDS).readTimeout(9, TimeUnit.SECONDS).build()

    private fun buildManifestCandidates(): List<Pair<String, String>> {
        val jsDelivr = HttpUrl.Builder().scheme("https").host("cdn.jsdelivr.net")
            .encodedPath("/gh/Poixtig/Rilo@main/latest.json").build().toString()
        val rawGh = HttpUrl.Builder().scheme("https").host("raw.githubusercontent.com")
            .encodedPath("/Poixtig/Rilo/main/latest.json").build().toString()
        val apiGh = HttpUrl.Builder().scheme("https").host("api.github.com")
            .encodedPath("/repos/Poixtig/Rilo/releases/latest").build().toString()
        val list = mutableListOf<Pair<String, String>>()
        for (proxy in chinaProxyHosts) {
            list.add("国内镜像($proxy)" to ("https" + "://$proxy/$rawGh"))
        }
        val fastlyJsDelivr = HttpUrl.Builder().scheme("https").host("fastly.jsdelivr.net")
            .encodedPath("/gh/Poixtig/Rilo@main/latest.json").build().toString()
        list.add("jsDelivr 国内直连" to jsDelivr)
        list.add("Fastly jsDelivr 镜像" to fastlyJsDelivr)
        list.add("GitHub Raw 直连" to rawGh)
        list.add("GitHub API 直连" to apiGh)
        return list
    }

    private fun buildDownloadCandidates(rawApkUrl: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val ordered = buildList {
            fastestProxyHost?.let { add(it) }
            for (p in chinaProxyHosts) if (p != fastestProxyHost) add(p)
        }
        for (proxy in ordered) {
            out.add("国内高速镜像($proxy)" to ("https" + "://$proxy/$rawApkUrl"))
        }
        out.add("GitHub 直连" to rawApkUrl)
        return out
    }

    suspend fun checkLatestRelease(httpClient: OkHttpClient): Result<UpdateCheckOutcome> = withContext(Dispatchers.IO) {
        val client = shortTimeoutClient(httpClient)
        val errors = mutableListOf<String>()
        val allCands = buildManifestCandidates()
        val proxyCands = allCands.filter { it.first.startsWith("国内镜像(") }
        val fallbackCands = allCands.filter { !it.first.startsWith("国内镜像(") }
        val cacheBust = System.currentTimeMillis()
        val racedWinner = coroutineScope {
            val winner = CompletableDeferred<Pair<String, UpdateCheckOutcome>?>()
            val wonFlag = java.util.concurrent.atomic.AtomicBoolean(false)
            val remaining = java.util.concurrent.atomic.AtomicInteger(proxyCands.size)
            val jobs = proxyCands.map { (label, url) ->
                async(Dispatchers.IO) {
                    val r = runCatching {
                        val bustedUrl = if (url.contains("?")) "$url&t=$cacheBust" else "$url?t=$cacheBust"
                        val req = Request.Builder().url(bustedUrl).get()
                            .header("User-Agent", "Rilo-TV/${BuildConfig.VERSION_NAME}")
                            .header("Cache-Control", "no-cache, no-store")
                            .build()
                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                            val obj = JSONObject(resp.body?.string().orEmpty())
                            val ver = obj.optString("version").trim().ifBlank { obj.optString("versionName").trim() }.ifBlank { obj.optString("tag").trim().removePrefix("v") }
                            val tag = obj.optString("tag").trim().takeIf { it.removePrefix("v") == ver } ?: "v$ver"
                            val notes = obj.optString("notes").ifBlank { obj.optString("releaseNotes").ifBlank { "包含性能优化与问题修复。" } }
                            val apkName = "Rilo-$ver-tv-armeabi-v7a.apk"
                            val rawUrl = obj.optString("apkUrl").trim().takeIf { it.contains(ver) && it.endsWith(".apk") }
                                ?: HttpUrl.Builder().scheme("https").host("github.com").encodedPath("/Poixtig/Rilo/releases/download/$tag/$apkName").build().toString()
                            if (ver.isBlank() || rawUrl.isBlank()) throw IllegalStateException("版本字段缺失")
                            val updateInfo = if (compareVersions(ver, BuildConfig.VERSION_NAME) > 0) UpdateReleaseInfo(tag, ver, notes, apkName, rawUrl, label) else null
                            UpdateCheckOutcome(updateInfo, label, ver)
                        }
                    }
                    if (r.isSuccess) {
                        if (wonFlag.compareAndSet(false, true)) {
                            val host = label.substringAfter("(").substringBefore(")")
                            fastestProxyHost = host
                            RiloDiagnostics.log("Update", "Fastest mirror won: $label remote=${r.getOrThrow().remoteVersion}")
                            winner.complete(label to r.getOrThrow())
                        }
                    } else {
                        if (remaining.decrementAndGet() == 0 && wonFlag.compareAndSet(false, true)) winner.complete(null)
                    }
                }
            }
            val out = winner.await()
            jobs.forEach { it.cancel() }
            out
        }
        if (racedWinner != null) return@withContext Result.success(racedWinner.second)
        for ((label, url) in fallbackCands) {
            val res = runCatching {
                val req = Request.Builder().url(url).get()
                    .header("User-Agent", "Rilo-TV/${BuildConfig.VERSION_NAME}").build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val tag: String
                    val ver: String
                    val notes: String
                    val apkName: String
                    val apkUrl: String
                    if (obj.has("tag_name")) {
                        // GitHub Releases API format
                        tag = obj.optString("tag_name").trim()
                        ver = tag.removePrefix("v").removePrefix("V")
                        notes = obj.optString("body").ifBlank { "包含性能优化与问题修复。" }
                        val assets = obj.optJSONArray("assets")
                        var foundName = ""; var foundUrl = ""
                        if (assets != null) {
                            for (i in 0 until assets.length()) {
                                val a = assets.getJSONObject(i)
                                if (a.optString("name").endsWith(".apk")) {
                                    foundName = a.optString("name")
                                    foundUrl = a.optString("browser_download_url")
                                    break
                                }
                            }
                        }
                        apkName = foundName; apkUrl = foundUrl
                    } else {
                        // latest.json format
                        tag = obj.optString("tag").trim()
                        ver = obj.optString("version").trim().ifBlank { tag.removePrefix("v") }
                        notes = obj.optString("notes").ifBlank { "包含性能优化与问题修复。" }
                        apkName = obj.optString("apkName").ifBlank { "Rilo-$ver-tv-armeabi-v7a.apk" }
                        apkUrl = HttpUrl.Builder().scheme("https").host("github.com")
                            .encodedPath("/Poixtig/Rilo/releases/download/$tag/$apkName").build().toString()
                    }
                    if (ver.isBlank() || apkUrl.isBlank()) throw IllegalStateException("版本字段缺失")
                    RiloDiagnostics.log("Update", "Checked via $label: remote=$ver local=${BuildConfig.VERSION_NAME}")
                    val updateInfo = if (compareVersions(ver, BuildConfig.VERSION_NAME) > 0) {
                        UpdateReleaseInfo(tag, ver, notes, apkName, apkUrl, label)
                    } else null
                    UpdateCheckOutcome(updateInfo, label, ver)
                }
            }
            if (res.isSuccess) return@withContext res
            val err = "$label(${res.exceptionOrNull()?.message})"
            errors.add(err)
            RiloDiagnostics.log("Update", "Fail: $err")
        }
        Result.failure(IllegalStateException(errors.joinToString("；")))
    }

    suspend fun downloadApk(
        context: Context, httpClient: OkHttpClient, info: UpdateReleaseInfo, onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, "rilo-update.apk")
        val errors = mutableListOf<String>()
        for ((label, url) in buildDownloadCandidates(info.rawApkUrl)) {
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
                            val buf = ByteArray(64 * 1024)
                            var downloaded = 0L; var lastPct = -1
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read); downloaded += read
                                if (total > 0L) {
                                    val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                    if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                                }
                            }
                        }
                    }
                    if (outFile.length() < 500_000L) throw IllegalStateException("APK 不完整")
                    onProgress(100); outFile
                }
            }
            if (res.isSuccess) return@withContext res
            errors.add("$label(${res.exceptionOrNull()?.message})")
        }
        Result.failure(IllegalStateException(errors.joinToString("；")))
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
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val va = pa.getOrElse(i) { 0 }; val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
