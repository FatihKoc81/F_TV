package com.iptvplayer.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * YouTube'daki resmi (lisanslı) tam filmler. Liste GitHub deposunun paketler/ klasöründe durur (anahtar uygulamada yok).
 * Filmler YouTube'un kendi uygulamasında/oynatıcısında açılır.
 */
object YoutubeSource {
    const val SCHEME = "youtube://"
    const val URL = "https://raw.githubusercontent.com/FatihKoc81/F_TV/main/paketler/youtube.json"

    fun isYoutube(url: String) = url.startsWith(SCHEME)

    /** Paketi (günde bir yenileyerek) yükler; yoksa boş liste. */
    fun load(context: Context): List<Channel> {
        val f = File(context.filesDir, "youtube.json")
        // Açılış hızı (sahip 2026-12-12): eski dosya varsa hemen o kullanılır, yenisi arka planda bir sonraki açılış için iner
        if (!f.exists()) runCatching { download(f) }
        else if (System.currentTimeMillis() - f.lastModified() > 86400_000L) Thread { runCatching { download(f) } }.apply { isDaemon = true }.start()
        return runCatching { parse(f.readText()) }.getOrDefault(emptyList())
    }

    private fun download(dest: File) {
        var url = URL
        repeat(5) {
            val c = java.net.URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            val code = c.responseCode
            if (code in 300..399) { url = java.net.URL(java.net.URL(url), c.getHeaderField("Location")).toString(); c.disconnect(); return@repeat }
            if (code !in 200..299) { c.disconnect(); return }
            val tmp = File(dest.path + ".tmp")
            c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            c.disconnect()
            tmp.renameTo(dest)
            return
        }
    }

    fun parse(json: String): List<Channel> {
        val items = JSONObject(json).getJSONArray("items")
        return List(items.length()) { i ->
            val o = items.getJSONObject(i)
            Channel(
                name = o.getString("t").ifBlank { "Film" },
                url = SCHEME + o.getString("id"),
                logo = o.optString("img").ifBlank { "https://i.ytimg.com/vi/${o.getString("id")}/hqdefault.jpg" },
                group = o.optString("g").ifBlank { "Türk Filmleri" },
                views = o.optLong("v").takeIf { it > 0 },
                year = o.optString("y").toIntOrNull(),
                description = listOfNotNull(o.optString("c").ifBlank { null }?.let { "Kanal: $it" },
                    o.optInt("m").takeIf { it > 0 }?.let { "${it / 60} sa ${it % 60} dk" }).joinToString(" · ")
                    .let { meta -> listOf(meta, o.optString("d")).filter { it.isNotBlank() }.joinToString("\n") }.ifBlank { null },
                language = "tr",
                kind = "movie",
            )
        }
    }

    /** YouTube uygulamasında (TV'de YouTube TV) açar; yoksa tarayıcıda. */
    fun open(context: Context, c: Channel) {
        val id = c.url.removePrefix(SCHEME)
        val app = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(app)
        } catch (e: Exception) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
