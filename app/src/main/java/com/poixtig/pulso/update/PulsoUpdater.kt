package com.poixtig.pulso.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.poixtig.pulso.BuildConfig
import com.poixtig.pulso.data.prefs.UpdateChannel
import com.poixtig.pulso.diag.PulsoDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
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

enum class InstallLaunchResult {
    LAUNCHED,
    NEED_PERMISSION,
    FAILED
}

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
        "gh-proxy.org",
        "hk.gh-proxy.org",
        "cdn.gh-proxy.org",
        "edgeone.gh-proxy.org",
        "gh-proxy.com",
        "gh-proxy.net",
        "ghfast.top",
        "ghproxy.net",
        "ghproxy.cc",
        "mirror.ghproxy.com",
        "gh.llkk.cc",
        "gh.ddlc.top",
        "github.moeyy.xyz"
    )
    @Volatile private var fastestProxyHost: String? = null
    private val autoCheckDone = java.util.concurrent.atomic.AtomicBoolean(false)
    fun claimAutoCheckOnce(): Boolean = autoCheckDone.compareAndSet(false, true)

    private fun shortTimeoutClient(base: OkHttpClient): OkHttpClient =
        base.newBuilder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).build()

    private fun probeTimeoutClient(base: OkHttpClient): OkHttpClient =
        base.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).callTimeout(5, TimeUnit.SECONDS).build()

    private fun buildManifestCandidates(manifestFile: String): List<Pair<String, String>> {
        val jsDelivr = HttpUrl.Builder().scheme("https").host("cdn.jsdelivr.net")
            .encodedPath("/gh/Poixtig/Pulso@main/$manifestFile").build().toString()
        val fastlyJsDelivr = HttpUrl.Builder().scheme("https").host("fastly.jsdelivr.net")
            .encodedPath("/gh/Poixtig/Pulso@main/$manifestFile").build().toString()
        val rawGh = HttpUrl.Builder().scheme("https").host("raw.githubusercontent.com")
            .encodedPath("/Poixtig/Pulso/main/$manifestFile").build().toString()
        val list = mutableListOf<Pair<String, String>>()
        for (proxy in chinaProxyHosts) {
            list.add("国内镜像($proxy)" to ("https://$proxy/$rawGh"))
        }
        list.add("jsDelivr 国内直连" to jsDelivr)
        list.add("Fastly jsDelivr 镜像" to fastlyJsDelivr)
        list.add("GitHub Raw 直连" to rawGh)
        return list
    }

    private fun buildDownloadCandidates(rawApkUrl: String, fastestWinner: Pair<String, String>? = null): List<Pair<String, String>> {
        val out = LinkedHashMap<String, String>()
        fastestWinner?.let { out[it.first] = it.second }
        fastestProxyHost?.let { host ->
            out.putIfAbsent("国内高速镜像($host)", "https://$host/$rawApkUrl")
        }
        for (proxy in chinaProxyHosts) {
            out.putIfAbsent("国内高速镜像($proxy)", "https://$proxy/$rawApkUrl")
        }
        out.putIfAbsent("GitHub 直连", rawApkUrl)
        return out.entries.map { it.key to it.value }
    }

    private suspend fun Call.awaitCancellable(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response)
                } else {
                    runCatching { response.close() }
                }
            }
        })
    }

    private suspend fun probeFastestApkMirror(baseClient: OkHttpClient, rawApkUrl: String): Pair<String, String>? = coroutineScope {
        val probeClient = probeTimeoutClient(baseClient)
        val all = buildDownloadCandidates(rawApkUrl)
        val ch = Channel<Pair<String, String>?>(all.size)
        all.forEachIndexed { idx, (label, url) ->
            launch(Dispatchers.IO) {
                val batchDelayMs = (idx / 3) * 1200L
                if (batchDelayMs > 0L) delay(batchDelayMs)
                val ok = runCatching {
                    val req = Request.Builder().url(url).get()
                        .header("Range", "bytes=0-0")
                        .header("User-Agent", "Pulso/${BuildConfig.VERSION_NAME}")
                        .header("Cache-Control", "no-cache")
                        .build()
                    probeClient.newCall(req).awaitCancellable().use { resp ->
                        if (resp.code != 200 && resp.code != 206) return@use false
                        val ct = resp.header("Content-Type").orEmpty()
                        if (ct.contains("text/html", true) || ct.contains("text/plain", true)) return@use false
                        val totalFromRange = resp.header("Content-Range")
                            ?.substringAfterLast("/")?.toLongOrNull() ?: -1L
                        val len = resp.body?.contentLength() ?: -1L
                        totalFromRange > 500_000L || (resp.code == 206 && len == 1L) || len > 500_000L
                    }
                }.getOrDefault(false)
                ch.trySend(if (ok) (label to url) else null)
            }
        }
        repeat(all.size) {
            val winner = ch.receive()
            if (winner != null) {
                PulsoDiagnostics.log("Update", "APK probe fastest winner=${winner.first}")
                coroutineContext.cancelChildren()
                return@coroutineScope winner
            }
        }
        null
    }

    private suspend fun raceManifest(client: OkHttpClient, manifestFile: String, isBeta: Boolean): Result<ParsedManifest> = coroutineScope {
        val allCands = buildManifestCandidates(manifestFile)
        val wonOnce = java.util.concurrent.atomic.AtomicBoolean(false)
        val ch = Channel<Result<ParsedManifest>>(allCands.size)
        allCands.forEachIndexed { idx, (label, url) ->
            launch(Dispatchers.IO) {
                val batchDelayMs = (idx / 3) * 1200L
                if (batchDelayMs > 0L) delay(batchDelayMs)
                val res = runCatching {
                    val req = Request.Builder().url(url).get()
                        .header("User-Agent", "Pulso/${BuildConfig.VERSION_NAME}")
                        .header("Cache-Control", "no-cache")
                        .build()
                    client.newCall(req).awaitCancellable().use { resp ->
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
        val partFile = File(dir, "pulso-update.apk.part")
        val outFile = File(dir, "pulso-update.apk")
        val dlClient = httpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
        val fastestWinner = probeFastestApkMirror(httpClient, info.rawApkUrl)
        val errors = mutableListOf<String>()

        for ((label, url) in buildDownloadCandidates(info.rawApkUrl, fastestWinner)) {
            partFile.delete()
            val res = runCatching {
                PulsoDiagnostics.log("Update", "Downloading via $label")
                val req = Request.Builder().url(url).get()
                    .header("User-Agent", "Pulso/${BuildConfig.VERSION_NAME}")
                    .header("Cache-Control", "no-cache")
                    .build()
                dlClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val ct = resp.header("Content-Type").orEmpty()
                    if (ct.contains("text/html", true) || ct.contains("text/plain", true)) {
                        throw IllegalStateException("非 APK 响应 ($ct)")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty body")
                    val total = body.contentLength()
                    var headerChecked = false
                    val headerBytes = ByteArray(2)
                    var headerFill = 0
                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buf = ByteArray(64 * 1024)
                            var downloaded = 0L; var lastPct = -1
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buf)
                                if (read <= 0) break
                                if (!headerChecked) {
                                    val need = minOf(2 - headerFill, read)
                                    System.arraycopy(buf, 0, headerBytes, headerFill, need)
                                    headerFill += need
                                    if (headerFill == 2) {
                                        if (headerBytes[0] != 0x50.toByte() || headerBytes[1] != 0x4B.toByte()) {
                                            throw IllegalStateException("APK 文件头校验失败")
                                        }
                                        headerChecked = true
                                    }
                                }
                                output.write(buf, 0, read); downloaded += read
                                if (total > 0L) {
                                    val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
                                    if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                                }
                            }
                        }
                    }
                    if (partFile.length() < 500_000L) throw IllegalStateException("APK 不完整")
                    outFile.delete()
                    if (!partFile.renameTo(outFile)) {
                        partFile.copyTo(outFile, overwrite = true)
                        partFile.delete()
                    }
                    onProgress(100); outFile
                }
            }
            if (res.isSuccess) return@withContext res
            val ex = res.exceptionOrNull()
            if (ex is CancellationException) throw ex
            errors.add("$label(${ex?.message})")
        }
        Result.failure(IllegalStateException(errors.joinToString("；")))
    }

    fun launchInstaller(context: Context, apkFile: File): InstallLaunchResult {
        val canInstall = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
        if (!canInstall) {
            PulsoDiagnostics.log("Update", "canRequestPackageInstalls=false -> opening unknown app sources settings")
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
                .onFailure { PulsoDiagnostics.log("Update", "Open unknown sources failed: ${it.message}") }
            return InstallLaunchResult.NEED_PERMISSION
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallLaunchResult.LAUNCHED
        }.getOrElse { err ->
            PulsoDiagnostics.log("Update", "launchInstaller failed: ${err.message}")
            InstallLaunchResult.FAILED
        }
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = a.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }
}
