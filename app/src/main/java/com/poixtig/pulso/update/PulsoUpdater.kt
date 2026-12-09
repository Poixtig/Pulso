package com.poixtig.pulso.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.poixtig.pulso.BuildConfig
import com.poixtig.pulso.data.prefs.UpdateChannel
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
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
    val sourceUsed: String,
    val versionCode: Int = 0,
    val isBeta: Boolean = false
)

data class UpdateCheckOutcome(
    val latest: UpdateReleaseInfo?,
    val sourceUsed: String,
    val remoteVersion: String
)

private data class ParsedManifest(
    val tag: String,
    val version: String,
    val versionCode: Int,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val sourceLabel: String,
    val isBeta: Boolean
)

object PulsoUpdater {
    private val chinaProxyHosts = listOf(
        "gh-proxy.com",
        "gh-proxy.net",
        "gh-proxy.org",
        "ghfast.top",
        "ghproxy.net",
        "mirror.ghproxy.com",
        "gh.llkk.cc",
        "gh.ddlc.top",
        "github.moeyy.xyz"
    )
    @Volatile private var fastestProxyHost: String? = null
    private val autoCheckDone = java.util.concurrent.atomic.AtomicBoolean(false)
    fun claimAutoCheckOnce(): Boolean = autoCheckDone.compareAndSet(false, true)

    private fun shortTimeoutClient(base: OkHttpClient): OkHttpClient =
        base.newBuilder().connectTimeout(7, TimeUnit.SECONDS).readTimeout(9, TimeUnit.SECONDS).build()

    private fun buildManifestCandidates(manifestFile: String): List<Pair<String, String>> {
        val jsDelivr = HttpUrl.Builder().scheme("https").host("cdn.jsdelivr.net")
            .encodedPath("/gh/Poixtig/Pulso@main/$manifestFile").build().toString()
        val fastlyJsDelivr = HttpUrl.Builder().scheme("https").host("fastly.jsdelivr.net")
            .encodedPath("/gh/Poixtig/Pulso@main/$manifestFile").build().toString()
        val rawGh = HttpUrl.Builder().scheme("https").host("raw.githubusercontent.com")
            .encodedPath("/Poixtig/Pulso/main/$manifestFile").build().toString()
        val list = mutableListOf<Pair<String, String>>()
        for (proxy in chinaProxyHosts) {
            list.add("国内镜像($proxy)" to ("https" + "://$proxy/$rawGh"))
        }
        list.add("jsDelivr 国内直连" to jsDelivr)
        list.add("Fastly jsDelivr 镜像" to fastlyJsDelivr)
        list.add("GitHub Raw 直连" to rawGh)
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

    private suspend fun raceManifest(client: OkHttpClient, manifestFile: String, isBeta: Boolean): Result<ParsedManifest> = coroutineScope {
        val allCands = buildManifestCandidates(manifestFile)
        val wonOnce = java.util.concurrent.atomic.AtomicBoolean(false)
        val ch = Channel<Result<ParsedManifest>>(allCands.size)
        for ((label, url) in allCands) {
            launch(Dispatchers.IO) {
                val res = runCatching {
                    val req = Request.Builder().url(url).get()
                        .header("User-Agent", "Pulso/${BuildConfig.VERSION_NAME}")
                        .header("Cache-Control", "no-cache")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                        val bodyStr = resp.body?.string().orEmpty().trim()
                        if (!bodyStr.startsWith("{")) throw IllegalStateException("非 JSON 响应")
                        val obj = JSONObject(bodyStr)
                        val ver = obj.optString("version").trim()
                            .ifBlank { obj.optString("versionName").trim() }
                            .ifBlank { obj.optString("tag").trim().removePrefix("v") }
                        val tag = obj.optString("tag").trim().ifBlank { if (isBeta) "beta" else "v$ver" }
                        val remoteCode = obj.optInt("versionCode", 0)
                        val notes = obj.optString("releaseNotes").ifBlank { obj.optString("notes").ifBlank { "包含性能优化与问题修复。" } }
                        val rawApk = obj.optString("apkUrl").trim().takeIf {
                            it.endsWith(".apk") && (
                                it.startsWith("https://github.com/Poixtig/Pulso/releases/download/") ||
                                    it.startsWith("https://objects.githubusercontent.com/")
                            )
                        }
                            ?: HttpUrl.Builder().scheme("https").host("github.com")
                                .encodedPath("/Poixtig/Pulso/releases/download/$tag/Pulso-$tag-armeabi-v7a-release.apk").build().toString()
                        val apkName = rawApk.substringAfterLast("/").ifBlank { "Pulso-$ver-armeabi-v7a-release.apk" }
                        if (ver.isBlank() || rawApk.isBlank()) throw IllegalStateException("版本字段缺失")
                        if (wonOnce.compareAndSet(false, true) && label.startsWith("国内镜像(")) {
                            fastestProxyHost = label.substringAfter("(").substringBefore(")")
                        }
                        ParsedManifest(tag, ver, remoteCode, notes, apkName, rawApk, label, isBeta)
                    }
                }
                ch.trySend(res)
            }
        }
        var lastErr: Throwable = IllegalStateException("所有更新线路暂时不可用")
        repeat(allCands.size) {
            val r = ch.receive()
            if (r.isSuccess) {
                coroutineContext.cancelChildren()
                return@coroutineScope r
            } else {
                lastErr = r.exceptionOrNull() ?: lastErr
            }
        }
        Result.failure(lastErr)
    }

    suspend fun checkLatestRelease(
        httpClient: OkHttpClient,
        channel: UpdateChannel = UpdateChannel.STABLE
    ): Result<UpdateCheckOutcome> = withContext(Dispatchers.IO) {
        val client = shortTimeoutClient(httpClient)
        val chosen: ParsedManifest = if (channel == UpdateChannel.BETA) {
            coroutineScope {
                val stableDef = async { raceManifest(client, "latest.json", isBeta = false) }
                val betaDef = async { raceManifest(client, "beta.json", isBeta = true) }
                val sRes = stableDef.await().getOrNull()
                val bRes = betaDef.await().getOrNull()
                when {
                    sRes != null && bRes != null -> if (bRes.versionCode > sRes.versionCode) bRes else sRes
                    bRes != null -> bRes
                    sRes != null -> sRes
                    else -> return@coroutineScope null
                }
            } ?: return@withContext Result.failure(IllegalStateException("所有更新线路暂时不可用"))
        } else {
            val sRes = raceManifest(client, "latest.json", isBeta = false)
            sRes.getOrElse { return@withContext Result.failure(it) }
        }

        // Primary comparison uses monotonic versionCode so versionName reset (e.g. v1.0.0 code 74) works reliably!
        val isNewer = if (chosen.versionCode > 0) {
            chosen.versionCode > BuildConfig.VERSION_CODE
        } else {
            compareVersions(chosen.version, BuildConfig.VERSION_NAME) > 0
        }
        PulsoDiagnostics.log(
            "Update",
            "Channel=${channel.key} winner=${chosen.sourceLabel} remote=${chosen.version}(${chosen.versionCode}) local=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) newer=$isNewer"
        )
        val labelTag = if (chosen.isBeta) "${chosen.version} (Beta)" else chosen.version
        val updateInfo = if (isNewer) {
            UpdateReleaseInfo(
                tagName = chosen.tag,
                versionName = labelTag,
                releaseNotes = chosen.notes,
                apkName = chosen.apkName,
                rawApkUrl = chosen.apkUrl,
                sourceUsed = chosen.sourceLabel,
                versionCode = chosen.versionCode,
                isBeta = chosen.isBeta
            )
        } else null
        Result.success(UpdateCheckOutcome(updateInfo, chosen.sourceLabel, labelTag))
    }

    suspend fun downloadApk(
        context: Context, httpClient: OkHttpClient, info: UpdateReleaseInfo, onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, "pulso-update.apk")
        val errors = mutableListOf<String>()
        for ((label, url) in buildDownloadCandidates(info.rawApkUrl)) {
            val res = runCatching {
                PulsoDiagnostics.log("Update", "Downloading via $label")
                val req = Request.Builder().url(url).get()
                    .header("User-Agent", "Pulso/${BuildConfig.VERSION_NAME}").build()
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
