package com.iptvplayer.app.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import com.iptvplayer.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String, val sizeBytes: Long)

/** Each sideload channel accepts only its own published GitHub APK, then validates package, version and signer. */
object Updater {
    // Kept for stored settings compatibility; never allow an old arbitrary source to redirect an update.
    @Volatile var customRepo: String = ""
    const val TEST_PREFIX = "ftv-test-"
    val repo: String get() = BuildConfig.UPDATE_REPO
    val currentVersion: Int get() = BuildConfig.VERSION_CODE
    val currentName: String get() = BuildConfig.VERSION_NAME
    private const val MAX_APK_BYTES = 512L * 1024 * 1024
    private val tagPattern = Regex("(?:ibrahim-|ftv-test-)?v1[.]0[.]([1-9][0-9]*)")

    fun versionFromTag(tag: String): Int? = tagPattern.matchEntire(tag)?.groupValues?.get(1)?.toIntOrNull()

    fun listUrl(source: String): String =
        "https://api.github.com/repos/${source.trim().removePrefix("https://").removePrefix("http://").removePrefix("github.com/").trimEnd('/')}/releases?per_page=30"

    // Legacy callers may show the canonical API location, but download selection always uses listUrl(repo).
    fun latestUrl(source: String): String {
        val s = source.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        return when {
            s.startsWith("gitlab.com/") -> "https://gitlab.com/api/v4/projects/" +
                java.net.URLEncoder.encode(s.removePrefix("gitlab.com/"), "UTF-8") + "/releases/permalink/latest"
            s.startsWith("codeberg.org/") -> "https://codeberg.org/api/v1/repos/${s.removePrefix("codeberg.org/")}/releases/latest"
            s.startsWith("github.com/") -> "https://api.github.com/repos/${s.removePrefix("github.com/")}/releases/latest"
            else -> "https://api.github.com/repos/$s/releases/latest"
        }
    }

    private fun apkFor(prefix: String): String? = when(prefix) {
        "" -> "F-TV.apk"; "ibrahim-" -> "IBRAHIM.apk"; TEST_PREFIX -> "F-TV-Test.apk"; else -> null
    }
    private fun prefixFor(apk: String): String? = when(apk) {
        "F-TV.apk" -> ""; "IBRAHIM.apk" -> "ibrahim-"; "F-TV-Test.apk" -> TEST_PREFIX; else -> null
    }

    /** A build's package and release channel cannot be chosen by remote metadata. */
    fun isTrustedAsset(url: String, source: String, tag: String, apk: String): Boolean {
        if (!source.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) return false
        val u = runCatching { URI(url) }.getOrNull() ?: return false
        return u.scheme == "https" && u.host.equals("github.com", true) && u.port == -1 &&
            u.userInfo == null && u.query == null && u.fragment == null &&
            u.rawPath == "/$source/releases/download/$tag/$apk"
    }

    fun isTrustedRedirect(url: String): Boolean {
        val u = runCatching { URI(url) }.getOrNull() ?: return false
        return u.scheme == "https" && u.port == -1 && u.userInfo == null && u.fragment == null &&
            u.host?.lowercase() in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com")
    }

    fun parse(json: String, apkName: String = BuildConfig.APK_NAME, source: String = repo): UpdateInfo? {
        val prefix = prefixFor(apkName) ?: return null
        val o = JSONObject(json)
        val tag = o.optString("tag_name")
        val code = versionFromTag(tag) ?: return null
        if (tag != "${prefix}v1.0.$code" || o.optBoolean("draft") ||
            o.optBoolean("prerelease") != (prefix == TEST_PREFIX)) return null
        val assets = o.optJSONArray("assets") ?: return null
        val matches = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
            .filter { it.optString("name") == apkName }
        if (matches.size != 1) return null
        val a = matches.single()
        val url = a.optString("browser_download_url")
        val size = a.optLong("size", -1L)
        if (!isTrustedAsset(url, source, tag, apkName) || size !in 1L..MAX_APK_BYTES) return null
        return UpdateInfo(code, "1.0.$code", url, o.optString("body").trim(), size)
    }

    /** Pick an actual compatible asset; skip unrelated channels and incomplete drafts. */
    fun pickRelease(listJson: String, prefix: String, source: String = repo): String? {
        val apk = apkFor(prefix) ?: return null
        val a = JSONArray(listJson)
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.toString() }
            .mapNotNull { json -> parse(json, apk, source)?.let { Pair(it.versionCode, json) } }
            .maxByOrNull { it.first }?.second
    }

    fun check(): UpdateInfo? {
        if (!repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")))
            throw IOException("Geçersiz resmî güncelleme kaynağı.")
        val c = URL(listUrl(repo)).openConnection() as HttpURLConnection
        val text = try {
            c.instanceFollowRedirects = false
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "IPTVPlayer")
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            if (c.responseCode !in 200..299) throw IOException("Güncelleme sunucusu: HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
        val json = pickRelease(text, BuildConfig.RELEASE_PREFIX) ?: return null
        return parse(json)?.takeIf { it.versionCode > currentVersion }
    }

    @Suppress("DEPRECATION")
    fun isPlayInstall(context: Context): Boolean {
        if (context.packageName == "com.fatihkoc.ftvplayer") return true
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            else context.packageManager.getInstallerPackageName(context.packageName)
        }.getOrNull()
        return installer == "com.android.vending"
    }

    /** Play owns Play updates; the system's own Play listing is the single-tap destination. */
    fun openPlayListing(context: Context) {
        val id = context.packageName
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id"))
            .setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(market) }
        catch (_: Exception) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Download to private cache, publish the file only after full size and package/signing checks. */
    fun download(context: Context, info: UpdateInfo, progress: (Float) -> Unit): File {
        if (isPlayInstall(context)) throw IOException("Google Play güncellemesi kullanılır.")
        val tag = "${BuildConfig.RELEASE_PREFIX}v1.0.${info.versionCode}"
        if (info.versionCode <= currentVersion || info.sizeBytes !in 1L..MAX_APK_BYTES ||
            !isTrustedAsset(info.apkUrl, repo, tag, BuildConfig.APK_NAME)) throw IOException("Geçersiz güncelleme.")
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "${BuildConfig.APK_NAME.removeSuffix(".apk")}-${info.versionCode}.apk")
        val part = File(dir, out.name.removeSuffix(".apk") + ".part.apk")
        part.delete()
        try {
            var url = info.apkUrl
            repeat(5) {
                if (!isTrustedRedirect(url)) throw IOException("Güvenli olmayan yönlendirme.")
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.instanceFollowRedirects = false
                    c.setRequestProperty("User-Agent", "IPTVPlayer")
                    c.connectTimeout = 15_000
                    c.readTimeout = 60_000
                    val code = c.responseCode
                    if (code in 300..399) {
                        val location = c.getHeaderField("Location") ?: throw IOException("Yönlendirme adresi eksik.")
                        url = URL(URL(url), location).toString()
                        return@repeat
                    }
                    if (code !in 200..299) throw IOException("İndirme hatası (HTTP $code)")
                    val length = c.contentLengthLong
                    if (length > 0 && length != info.sizeBytes) throw IOException("Dosya boyutu uyuşmuyor.")
                    var done = 0L
                    var lastPercent = -1
                    c.inputStream.use { input ->
                        part.outputStream().use { target ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                done += n
                                if (done > info.sizeBytes) throw IOException("Dosya boyutu aşıldı.")
                                target.write(buf, 0, n)
                                val percent = (done * 100 / info.sizeBytes).toInt()
                                if (percent != lastPercent) { lastPercent = percent; progress(percent / 100f) }
                            }
                        }
                    }
                    if (done != info.sizeBytes) throw IOException("İndirme eksik.")
                    validateApk(context, part, info.versionCode.toLong(), allowPart = true)
                    if (out.exists() && !out.delete()) throw IOException("Eski geçici APK silinemedi.")
                    if (!part.renameTo(out)) throw IOException("APK kaydedilemedi.")
                    return out
                } finally { c.disconnect() }
            }
            throw IOException("Çok fazla yönlendirme.")
        } finally { part.delete() }
    }

    @Suppress("DEPRECATION")
    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return signatures.orEmpty().map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
        }.toSet()
    }

    fun compatible(installedPackage: String, installedVersion: Long, installedSigners: Set<String>,
                   archivePackage: String, archiveVersion: Long, archiveSigners: Set<String>, expectedVersion: Long?): Boolean =
        installedPackage == archivePackage && archiveVersion > installedVersion &&
            (expectedVersion == null || archiveVersion == expectedVersion) &&
            installedSigners.isNotEmpty() && installedSigners == archiveSigners

    @Suppress("DEPRECATION")
    private fun validateApk(context: Context, apk: File, expectedVersion: Long?, allowPart: Boolean = false) {
        val dir = File(context.cacheDir, "updates").canonicalFile
        val file = apk.canonicalFile
        if (!file.isFile || file.parentFile != dir ||
            (!file.name.endsWith(".apk") && !(allowPart && file.name.endsWith(".part.apk"))))
            throw IOException("Geçersiz güncelleme dosyası.")
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: throw IOException("APK doğrulanamadı.")
        if (!compatible(context.packageName, versionCode(installed), signerDigests(installed),
                archive.packageName, versionCode(archive), signerDigests(archive), expectedVersion))
            throw IOException("APK paketi, sürümü veya imzası bu uygulamayla uyumsuz.")
    }

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        for (i in listOf(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                Intent(Settings.ACTION_SECURITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))) {
            try { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return }
            catch (_: Exception) {}
        }
        throw IOException("Kurulum izni ekranı açılamadı.")
    }

    @Volatile var lastError: String? = null
    var onError: ((String) -> Unit)? = null

    /** Always use the visible OS installer. No session that may skip confirmation, no fallback on validation failure. */
    fun install(context: Context, apk: File, expectedVersion: Int) {
        if (isPlayInstall(context) || !canInstall(context)) throw IOException("Kurulum izni yok.")
        validateApk(context, apk, expectedVersion.toLong())
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", apk)
        @Suppress("DEPRECATION")
        val i = Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }
}

/** Retained manifest receiver for older pending installer sessions; never retry or install unverified files. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE)
        if (status == android.content.pm.PackageInstaller.STATUS_SUCCESS ||
            status == android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED) return
        val msg = "Güncelleme tamamlanmadı. Tekrar güncelle'ye dokunun."
        Updater.lastError = msg
        Updater.onError?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    }
}
