package com.iptvplayer.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import com.iptvplayer.app.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String, val sizeBytes: Long)

/** GitHub Releases üzerinden uygulama içi güncelleme. */
object Updater {
    /** Uygulama içinden ayarlanan kaynak; boşsa derlemedeki (CI) kaynak. Örn. "codeberg.org/ad/iptv-player" ya da "ad/iptv-player" (GitHub). */
    @Volatile var customRepo: String = ""
    /** F TV Test'in sürüm öneki: yalnız "ön sürüm" olarak yayınlanır, asıl F TV bunları görmez. */
    const val TEST_PREFIX = "ftv-test-"
    val repo: String get() = if (BuildConfig.RELEASE_PREFIX == TEST_PREFIX) BuildConfig.UPDATE_REPO
        else customRepo.trim().ifBlank { BuildConfig.UPDATE_REPO }

    /** GitHub ve Codeberg (Gitea) aynı "releases/latest" yanıt biçimini kullanır. */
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
    val currentVersion: Int get() = BuildConfig.VERSION_CODE
    val currentName: String get() = BuildConfig.VERSION_NAME

    /** "v1.0.42" -> 42 */
    fun versionFromTag(tag: String): Int? = tag.trim().substringAfterLast('-').removePrefix("v").split('.').lastOrNull()?.toIntOrNull()

    /** Yeni sürüm varsa bilgisini, yoksa null döndürür. Engelleyicidir (IO iş parçacığında çağırın). */
    fun check(): UpdateInfo? {
        if (repo.isBlank()) throw IOException("Güncelleme kaynağı ayarlanmamış. ⓘ menüsünden kaynağı girin.")
        val prefix = BuildConfig.RELEASE_PREFIX
        val url = if (prefix.isBlank()) latestUrl(repo) else listUrl(repo)
        val c = URL(url).openConnection() as HttpURLConnection
        val text = try {
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("User-Agent", "IPTVPlayer")
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            if (c.responseCode == 404) throw IOException("Kaynakta henüz yayınlanmış sürüm yok (ya da depo gizli).")
            if (c.responseCode !in 200..299) throw IOException("Güncelleme sunucusu hata döndürdü (HTTP ${c.responseCode})")
            c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
        val json = if (prefix.isBlank()) text else pickRelease(text, prefix) ?: return null
        return parse(json)?.takeIf { it.versionCode > currentVersion }
    }

    /** GitHub sürüm listesi (İBRAHİM kendi "ibrahim-v…" sürümlerini F TV'ninkilerden ayırır). */
    fun listUrl(source: String): String =
        "https://api.github.com/repos/${source.trim().removePrefix("https://").removePrefix("http://").removePrefix("github.com/").trimEnd('/')}/releases?per_page=30"

    /** Listeden etiketi [prefix] ile başlayan en yüksek sürüm (JSON nesnesi olarak). */
    fun pickRelease(listJson: String, prefix: String): String? {
        val a = org.json.JSONArray(listJson)
        return (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optString("tag_name").startsWith(prefix) && !it.optBoolean("draft") &&
                (prefix != TEST_PREFIX || it.optBoolean("prerelease")) }
            .maxByOrNull { versionFromTag(it.optString("tag_name").removePrefix(prefix)) ?: -1 }?.toString()
    }

    fun parse(json: String, apkName: String = BuildConfig.APK_NAME): UpdateInfo? {
        val o = JSONObject(json)
        val tag = o.optString("tag_name")
        val code = versionFromTag(tag) ?: return null
        // GitLab: assets.links[] (name, direct_asset_url / url), açıklama "description"
        o.optJSONObject("assets")?.optJSONArray("links")?.let { links ->
            for (i in 0 until links.length()) {
                val l = links.getJSONObject(i)
                val url = l.optString("direct_asset_url").ifBlank { l.optString("url") }
                if (l.optString("name").endsWith(".apk", true) || url.endsWith(".apk", true)) {
                    return UpdateInfo(code, tag.removePrefix("v"), url, o.optString("description").trim(), 0L)
                }
            }
            return null
        }
        val assets = o.optJSONArray("assets") ?: return null
        // Aynı sürümde F-TV.apk ve IBRAHIM.apk birlikte durur: önce bu uygulamanın kendi APK'sı
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").equals(apkName, true)) {
                return UpdateInfo(code, tag.removePrefix("v"), a.getString("browser_download_url"),
                    o.optString("body").trim(), a.optLong("size"))
            }
        }
        if (apkName != "F-TV.apk") return null  // İBRAHİM başka uygulamanın APK'sını kurmaya çalışmasın
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk", true)) {
                return UpdateInfo(code, tag.removePrefix("v"), a.getString("browser_download_url"),
                    o.optString("body").trim(), a.optLong("size"))
            }
        }
        return null
    }

    /** APK'yı indirir; ilerleme 0..1 olarak bildirilir. */
    fun download(context: Context, info: UpdateInfo, progress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "${BuildConfig.APK_NAME.removeSuffix(".apk")}-${info.versionCode}.apk")
        var url = info.apkUrl
        repeat(5) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "IPTVPlayer")
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            val code = c.responseCode
            if (code in 300..399) {
                url = URL(URL(url), c.getHeaderField("Location")).toString()
                c.disconnect()
                return@repeat
            }
            if (code !in 200..299) throw IOException("İndirme hatası (HTTP $code)")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            c.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
            c.disconnect()
            return out
        }
        throw IOException("Çok fazla yönlendirme")
    }

    /** Android 8+ "bilinmeyen kaynaklardan yükleme" izni var mı? */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** İzin ekranını açar (TV'lerde bu ekran yoksa genel güvenlik ayarlarına gider). */
    fun openInstallPermission(context: Context) {
        val intents = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (i in intents) {
            try {
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {
            }
        }
    }

    /** Kurulum sonucu/hata mesajı (arayüz gösterir). */
    @Volatile var lastError: String? = null
    var onError: ((String) -> Unit)? = null

    /** Klasik yöntem: APK'yı sistemin paket yükleyicisiyle açar (yedek yol). */
    fun installWithIntent(context: Context, apk: File) {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", apk)
        @Suppress("DEPRECATION")
        val i = Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }

    @Volatile var lastApk: File? = null

    /** Sistemin kurulum onay ekranını açar (PackageInstaller); olmazsa klasik yönteme geçer. */
    fun install(context: Context, apk: File) {
        lastApk = apk
        try {
            installWithSession(context, apk)
        } catch (e: Exception) {
            installWithIntent(context, apk)
        }
    }

    private fun installWithSession(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("update.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags)
            session.commit(pi.intentSender)
        }
    }
}

/** Kurulum oturumunun sonucunu alır; onay gerekiyorsa sistem ekranını açar. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                try {
                    context.startActivity(confirm!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    // Onay ekranı açılamadıysa klasik yükleyiciyle dene
                    Updater.lastApk?.let { runCatching { Updater.installWithIntent(context, it) } }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // uygulama yeniden başlatılır
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit // kullanıcı vazgeçti
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "bilinmeyen hata"
                val text = "Güncelleme kurulamadı: $msg"
                Updater.lastError = text
                Updater.onError?.invoke(text) ?: Toast.makeText(context, text, Toast.LENGTH_LONG).show()
                // Oturum yöntemi reddedildiyse klasik yükleyiciyi dene
                Updater.lastApk?.let { runCatching { Updater.installWithIntent(context, it) } }
            }
        }
    }
}
