package com.iptvplayer.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.util.zip.GZIPInputStream

/**
 * Türkiye'de yasal olarak ücretsiz (reklamlı/reklamsız) izlenebilen filmler: TMDB "nerede izlenir" verisi (JustWatch).
 * Paket GitHub deposunun paketler/ klasöründe durur (tools/build-free-pack.py üretir; anahtar uygulamada yok). Uygulama film dosyası barındırmaz:
 * film, yayın hakkına sahip platformun (Filmzie, JustWatch TV, Artiflix…) kendi sitesinde/uygulamasında açılır.
 * Bu ürün TMDB API'sini kullanır ancak TMDB tarafından onaylanmamış ya da sertifikalandırılmamıştır. Veriler: JustWatch.
 */
object FreeSource {
    const val SCHEME = "free://"
    /** Diziler (puhutv, JustWatch TV, Crunchyroll, Shahid…): ayrı paket, ayrı adres biçimi. */
    const val TV_SCHEME = "free-tv://"
    private const val BASE = "https://raw.githubusercontent.com/FatihKoc81/F_TV/main/paketler/"
    const val URL = BASE + "free.json.gz"
    const val TV_URL = BASE + "free-tv.json.gz"

    fun isFree(url: String) = url.startsWith(SCHEME) || url.startsWith(TV_SCHEME)

    /** Film paketini (günde bir yenileyerek) yükler; yoksa boş liste. */
    fun load(context: Context): List<Channel> = loadPack(context, URL, "free.json.gz", SCHEME)

    /** Dizi paketini yükler; yoksa boş liste. */
    fun loadSeries(context: Context): List<Channel> = loadPack(context, TV_URL, "free-tv.json.gz", TV_SCHEME)

    private fun loadPack(context: Context, url: String, name: String, scheme: String): List<Channel> {
        val f = File(context.filesDir, name)
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 86400_000L) runCatching { download(url, f) }
        return runCatching { parse(GZIPInputStream(f.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) }, scheme) }
            .getOrDefault(emptyList())
    }

    private fun download(from: String, dest: File) {
        var url = from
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

    fun parse(json: String, scheme: String = SCHEME): List<Channel> {
        val root = JSONObject(json)
        val img = root.optString("img", "https://image.tmdb.org/t/p/")
        val items = root.getJSONArray("items")
        return List(items.length()) { i ->
            val o = items.getJSONObject(i)
            val w = o.optJSONObject("w")
            val platforms = w?.keys()?.asSequence()?.map { it to w.optString(it) }?.toList().orEmpty()
            val where = platforms.joinToString(", ") { (p, m) -> if (m == "ads") "$p (reklamlı)" else p }
            val g = o.optJSONArray("g")
            val genres = if (g == null) emptyList() else List(g.length()) { g.optString(it) }
            fun strings(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
            fun path(k: String) = o.optString(k).takeIf { it.isNotBlank() && it != "null" }
            Channel(
                name = o.optString("t").ifBlank { "Film" },
                url = scheme + o.getLong("id"),
                logo = path("p")?.let { img + "w342" + it },
                backdrop = path("b")?.let { img + "w1280" + it },
                group = genres.firstOrNull() ?: "Diğer",
                year = o.optInt("y", 0).takeIf { it > 0 },
                score = o.optDouble("v").takeIf { !it.isNaN() && it > 0 && o.optInt("n") >= 3 },
                votes = o.optInt("n").takeIf { it > 0 },
                originalName = path("o"),
                genres = genres,
                language = o.optString("l").ifBlank { null },
                description = path("d"),
                platforms = where.ifBlank { null },
                runtime = o.optInt("r", 0).takeIf { it > 0 },
                cast = strings("c"),
                directors = strings("dr"),
                age = path("a"),
                seasons = o.optInt("s", 0).takeIf { it > 0 },
                kind = if (scheme == TV_SCHEME) "show" else "movie",
            )
        }
    }

    /** Filmin TMDB "nerede izlenir" sayfası: platform düğmeleri doğrudan filme götürür. */
    fun watchPage(c: Channel) = if (c.url.startsWith(TV_SCHEME)) "https://www.themoviedb.org/tv/${c.url.removePrefix(TV_SCHEME)}/watch?locale=TR"
        else "https://www.themoviedb.org/movie/${c.url.removePrefix(SCHEME)}/watch?locale=TR"

    /** Filmi yayın hakkı olan platformda açar (tarayıcı/uygulama seçimi sistemde). */
    fun open(context: Context, c: Channel): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(watchPage(c))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }
}
