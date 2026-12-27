package com.iptvplayer.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.util.zip.GZIPInputStream

/**
 * Abonelikli 20 platformun (Netflix, HBO Max, Prime Video, Disney+…) Türkiye kataloğu (paketler/stream.json.gz, JustWatch'tan her gün yenilenir).
 * Yalnız sahibin üyeliği açık olan platformlar gösterilir (Ayarlar → Üyelikler); üyelik kapatılınca o platformun
 * filmleri ve dizileri her yerden kalkar, açılınca geri gelir. Netflix/HBO Max üçüncü taraf uygulamalara üyelik
 * durumunu vermez; bu yüzden durum uygulamada açılıp kapatılır. Filmler platformun kendi uygulamasında açılır (DRM).
 */
object StreamSource {
    const val URL = "https://raw.githubusercontent.com/FatihKoc81/F_TV/main/paketler/stream.json.gz"

    /** free: yasal ücretsiz (reklamlı) site; üyelik gerekmez, film sitenin kendi sayfasında açılır. */
    enum class Platform(val key: String, val label: String, val scheme: String, val packages: List<String>, val free: Boolean = false) {
        NETFLIX("netflix", "Netflix", "netflix://", listOf("com.netflix.ninja", "com.netflix.mediaclient")),
        HBOMAX("hbomax", "HBO Max", "hbomax://", listOf("com.wbd.stream", "com.hbo.hbonow", "com.hbo.max.android.tv")),
        PRIME("prime", "Prime Video", "primevideo://", listOf("com.amazon.avod.thirdpartyclient", "com.amazon.amazonvideo.livingroom")),
        DISNEY("disney", "Disney+", "disneyplus://", listOf("com.disney.disneyplus")),
        // 2026-12-12 (sahip: "dünyanın en çok tercih edilen 20 platformu ekle"). Türkiye'de olmayanın kataloğu boş gelir.
        // Paket adı boş olanlar filmin adresiyle açılır: kuruluysa Android platformun uygulamasını, değilse Chrome'u seçer.
        APPLETV("appletv", "Apple TV+", "pf-appletv://", listOf("com.apple.atve.androidtv.appletv")),
        MUBI("mubi", "MUBI", "pf-mubi://", listOf("com.mubi")),
        EXXEN("exxen", "Exxen", "pf-exxen://", emptyList()),
        GAIN("gain", "Gain", "pf-gain://", emptyList()),
        TOD("tod", "TOD", "pf-tod://", emptyList()),
        TABII("tabii", "tabii", "pf-tabii://", emptyList()),
        TVPLUS("tvplus", "TV+", "pf-tvplus://", emptyList()),
        TIVIBU("tivibu", "Tivibu", "pf-tivibu://", emptyList()),
        DSMART("dsmart", "D-Smart GO", "pf-dsmart://", emptyList()),
        CRUNCHYROLL("crunchyroll", "Crunchyroll", "pf-crunchyroll://", listOf("com.crunchyroll.crunchyroid")),
        YOUTUBE("youtube", "YouTube Premium", "pf-youtube://", listOf("com.google.android.youtube", "com.google.android.youtube.tv")),
        PARAMOUNT("paramount", "Paramount+", "pf-paramount://", listOf("com.cbs.app", "com.cbs.ott")),
        VIKI("viki", "Rakuten Viki", "pf-viki://", listOf("com.viki.android")),
        SHAHID("shahid", "Shahid VIP", "pf-shahid://", listOf("net.mbc.shahid")),
        FILMBOX("filmbox", "FilmBox+", "pf-filmbox://", emptyList()),
        BEIN("bein", "beIN CONNECT", "pf-bein://", emptyList()),
        // Yasal ücretsiz film siteleri (sahip 2026-12-12). Türkiye'de olmayanın kataloğu boş gelir.
        PLUTO("pluto", "Pluto TV", "pf-pluto://", listOf("tv.pluto.android"), true),
        PLEX("plex", "Plex", "pf-plex://", listOf("com.plexapp.android"), true),
        TUBI("tubi", "Tubi", "pf-tubi://", listOf("com.tubitv"), true),
        FILMZIE("filmzie", "Filmzie", "pf-filmzie://", emptyList(), true),
        FOUNDTV("foundtv", "FOUND TV", "pf-foundtv://", emptyList(), true),
        JWTV("jwtv", "JustWatch TV", "pf-jwtv://", emptyList(), true),
        BLOODSTREAM("bloodstream", "Bloodstream", "pf-bloodstream://", emptyList(), true),
        ARTIFLIX("artiflix", "Artiflix", "pf-artiflix://", emptyList(), true),
        MOVIEME("movieme", "MovieMe", "pf-movieme://", emptyList(), true),
        TAKFLIX("takflix", "Takflix", "pf-takflix://", emptyList(), true),
        CULTPIX("cultpix", "Cultpix", "pf-cultpix://", emptyList(), true),
        PUHUTV("puhutv", "puhutv", "pf-puhutv://", emptyList(), true),
        POPCORNFLIX("popcornflix", "Popcornflix", "pf-popcornflix://", emptyList(), true),
    }

    fun platformOf(url: String): Platform? = Platform.values().firstOrNull { url.startsWith(it.scheme) }
    fun isStream(url: String) = platformOf(url) != null

    /** Platformun uygulaması cihazda kurulu mu? */
    fun installed(context: Context, p: Platform) = p.packages.any { pkg ->
        runCatching { context.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)
    }

    fun load(context: Context): List<Channel> {
        val f = File(context.filesDir, "stream.json.gz")
        // 6 saatte bir ya da uygulama güncellenince yenilenir (yeni platformlar hemen gelsin)
        val updated = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        // Açılış hızı (sahip 2026-12-12): yalnız ilk kurulumda ve güncellemeden sonra beklenir; süresi dolan dosya arka planda yenilenir
        // Yalnız ilk kurulumda beklenir; dosya varsa hemen kullanılır, güncellemeden sonra ya da 6 saatte bir arkada yenilenir
        if (!f.exists()) runCatching { download(f) }
        else if (f.lastModified() < updated || System.currentTimeMillis() - f.lastModified() > 6 * 3600_000L)
            Thread { runCatching { download(f) } }.apply { isDaemon = true }.start()
        return runCatching { parse(GZIPInputStream(f.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) }) }
            .getOrDefault(emptyList())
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

    /** Teyit listesi: IMDb puanı ve oy sayısı belli filmler (IPTV filmlerini doğrulamak için; katalogda gösterilmez). */
    @Volatile var meta: List<Channel> = emptyList()

    fun parse(json: String): List<Channel> {
        val root = JSONObject(json)
        root.optJSONArray("meta")?.let { m ->
            meta = (0 until m.length()).map { i ->
                val o = m.getJSONObject(i)
                fun strings(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
                Channel(
                    name = o.optString("t").ifBlank { o.optString("o") }, url = "meta://$i", kind = "movie", language=o.optString("original_language").ifBlank { o.optString("l") }.ifBlank { null },
                    logo = o.optString("p").ifBlank { null }, backdrop = o.optString("b").ifBlank { null },
                    genres = strings("g"), year = o.optInt("y", 0).takeIf { it > 0 }, description = o.optString("d").ifBlank { null },
                    score = o.optDouble("v").takeIf { !it.isNaN() && it > 0 }, votes = o.optInt("n", 0).takeIf { it > 0 },
                    originalName = o.optString("o").ifBlank { null }, runtime = o.optInt("r", 0).takeIf { it > 0 },
                    cast = strings("c"), directors = strings("dr"),
                )
            }
        }
        val items = root.getJSONArray("items")
        return (0 until items.length()).mapNotNull { i ->
            val o = items.getJSONObject(i)
            val p = Platform.values().firstOrNull { it.key == o.optString("pf") } ?: return@mapNotNull null
            fun strings(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
            val genres = strings("g")
            val show = o.optString("k") == "show"
            // Web adresi kimliği taşır; açarken uygulamaya verilir
            Channel(
                name = o.optString("t").ifBlank { o.optString("o").ifBlank { "Film" } },
                url = p.scheme + o.getString("id") + "|" + o.optString("u"),
                logo = o.optString("p").ifBlank { null },
                backdrop = o.optString("b").ifBlank { null },
                group = genres.firstOrNull() ?: p.label,
                genres = genres,
                year = o.optInt("y", 0).takeIf { it > 0 },
                description = o.optString("d").ifBlank { null },
                score = o.optDouble("v").takeIf { !it.isNaN() && it > 0 },
                votes = o.optInt("n", 0).takeIf { it > 0 },
                originalName = o.optString("o").ifBlank { null },
                runtime = o.optInt("r", 0).takeIf { it > 0 },
                cast = strings("c"), directors = strings("dr"),
                age = o.optString("a").ifBlank { null },
                language = (listOf("audio_language","original_language","l").map { o.optString(it) } + strings("audio_languages")).filter { it.isNotBlank() && it!="null" }.joinToString(",").ifBlank { null },
                kind = if (show) "show" else "movie",
                platforms = p.label,
                seasons = o.optInt("s", 0).takeIf { it > 0 },
                episodes = o.optInt("e", 0).takeIf { it > 0 },
            )
        }
    }

    /**
     * Uygulamaya verilecek adresler. HBO Max uygulaması JustWatch'un www.hbomax.com/tr/en/movie/<id> adresini
     * tanımayıp ana sayfayı açıyor (sahip 2026-12-04); oynatma adresi play.hbomax.com/<movie|show>/<id> önce denenir.
     */
    fun links(p: Platform, web: String?): List<String> {
        if (web == null) return emptyList()
        if (p != Platform.HBOMAX) return listOf(web)
        val m = Regex("/(movies?|shows?)/(?:[^/]+/)?([0-9a-f-]{36})").find(web) ?: return listOf(web)
        val kind = if (m.groupValues[1].startsWith("show")) "show" else "movie"
        val id = m.groupValues[2]
        return listOf("https://play.hbomax.com/$kind/$id", "https://play.max.com/$kind/$id", web)
    }

    /**
     * Platformun kendi uygulamasında açar. Uygulama kurulu değilse filmin sayfası tarayıcıda (Chrome) açılır
     * (sahip 2026-12-12: "filme tıklayınca açılacağı platforma yönlendirsin"). Adres de yoksa false.
     */
    fun open(context: Context, c: Channel): Boolean {
        if (!PlaylistStore(context).redirectCatalog()) return false  // yönlendirme kapalı: hiçbir yoldan açılmaz
        val p = platformOf(c.url) ?: return false
        val web = c.url.substringAfter('|', "").ifBlank { null }
        val pm = context.packageManager
        for (pkg in p.packages) {
            if (runCatching { pm.getPackageInfo(pkg, 0) }.isFailure) continue
            for (link in links(p, web)) {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (p == Platform.NETFLIX) i.putExtra("source", "30")
                // Uygulama bu adresi tanımıyorsa (çözülemiyorsa) sıradakini dene
                if (pm.queryIntentActivities(i, 0).isEmpty()) continue
                if (runCatching { context.startActivity(i) }.isSuccess) return true
            }
            val launch = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: continue
            if (runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
        }
        val page = web ?: return false
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }

}
