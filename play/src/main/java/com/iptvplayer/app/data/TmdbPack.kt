package com.iptvplayer.app.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * TMDB bilgi paketi: arşivdeki filmler/diziler için afiş, arka plan, Türkçe ad ve özet, tür, puan.
 * Paket GitHub deposunun paketler/ klasöründe durur (anahtar uygulamada yok); 7 günde bir yenilenir.
 * Bu ürün TMDB API'sini kullanır ancak TMDB tarafından onaylanmamış ya da sertifikalandırılmamıştır.
 */
object TmdbPack {
    const val URL = "https://raw.githubusercontent.com/FatihKoc81/F_TV/main/paketler/tmdb.json.gz"

    data class Meta(
        val title: String?, val poster: String?, val backdrop: String?, val score: Double?,
        val genres: List<String>, val year: Int?, val overview: String?, val language: String? = null,
    )

    @Volatile private var cache: Map<String, Meta>? = null

    /** Paketi (gerekirse indirip) yükler. Hata olursa boş döner; uygulama paketsiz de çalışır. */
    fun load(context: Context): Map<String, Meta> {
        cache?.let { return it }
        val f = File(context.filesDir, "tmdb.json.gz")
        val stale = !f.exists() || System.currentTimeMillis() - f.lastModified() > 7 * 86400_000L
        if (stale) runCatching { download(f) }
        val map = runCatching { parse(GZIPInputStream(f.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) }) }
            .getOrDefault(emptyMap())
        cache = map
        return map
    }

    private fun download(dest: File) {
        var url = URL
        repeat(5) {
            val c = java.net.URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", PlaylistStore.USER_AGENT)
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

    fun parse(json: String): Map<String, Meta> {
        val root = JSONObject(json)
        val img = root.optString("img", "https://image.tmdb.org/t/p/")
        val items = root.getJSONObject("items")
        val out = HashMap<String, Meta>(items.length() * 2)
        for (k in items.keys()) {
            val o = items.getJSONObject(k)
            val g = o.optJSONArray("g")
            out[k] = Meta(
                title = o.optString("t").ifBlank { null },
                poster = o.optString("p").takeIf { it.isNotBlank() && it != "null" }?.let { img + "w342" + it },
                backdrop = o.optString("b").takeIf { it.isNotBlank() && it != "null" }?.let { img + "w1280" + it },
                score = o.optDouble("v").takeIf { !it.isNaN() && it > 0 && o.optInt("n") >= 3 },
                genres = if (g == null) emptyList() else List(g.length()) { g.optString(it) },
                year = o.optInt("y", 0).takeIf { it > 0 },
                overview = o.optString("d").ifBlank { null }, language = o.optString("l").ifBlank { null },
            )
        }
        return out
    }

    /** Arşiv kaydına TMDB bilgisini uygular. */
    fun enrich(c: Channel, pack: Map<String, Meta>): Channel {
        val id = c.url.substringAfter("://")
        val m = pack[id] ?: return c
        return c.copy(
            name = m.title ?: c.name,
            originalName = if (m.title != null && M3uParser.cleanName(m.title) != M3uParser.cleanName(c.name)) c.name else null,
            logo = m.poster ?: c.logo,
            backdrop = m.backdrop,
            score = m.score,
            description = m.overview ?: c.description,
            year = m.year ?: c.year,
            language = c.language ?: m.language,
            group = if (c.isSeries) c.group else (m.genres.firstOrNull() ?: c.group),
        )
    }
}
