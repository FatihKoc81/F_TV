package com.iptvplayer.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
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
            // Yeni paket inince hızlı kopyası da hemen hazırlanır (kayıt kayıt, belleğe toplanmadan): sonraki açılış beklemez
            Thread {
                runCatching {
                    Thread.sleep(30_000) // açılışla yarışmasın
                    if (download(f)) convert(f, fast(f))
                }
            }.apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
        // Açılış (sahip 2026-12-24: 20 sn): 15 MB'lık JSON her açılışta baştan çözülüyordu; bir kez çözülüp hızlı biçimde saklanır
        readFast(f)?.let { return it }
        runCatching { convert(f, fast(f)) }
        return readFast(f) ?: runCatching { parse(GZIPInputStream(f.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) }) }.getOrDefault(emptyList())
    }

    private fun fast(f: File) = File(f.parentFile, "stream.bin")
    private fun stamp(f: File) = "${ChannelCodec.VERSION}|${f.length()}|${f.lastModified()}"

    internal fun readFast(f: File): List<Channel>? {
        val bin = fast(f)
        if (!f.exists() || !bin.exists()) return null
        return runCatching {
            java.io.DataInputStream(java.io.BufferedInputStream(bin.inputStream(), 1 shl 16)).use { i ->
                val r = ChannelCodec.Reader(i)
                if (r.text() != stamp(f)) return null
                val items = ArrayList<Channel>(16_000); val extra = ArrayList<Channel>(4_000)
                while (true) when (i.readByte().toInt()) { 1 -> items += r.channel(); 2 -> extra += r.channel(); else -> break }
                meta = extra
                items
            }
        }.getOrElse { bin.delete(); null }
    }

    /** Paketi (json.gz) okuyup hızlı biçimde yazar; aynı anda bellekte tek kayıt durur. */
    internal fun convert(f: File, bin: File) {
        val tmp = File(bin.path + ".tmp")
        val key = stamp(f)
        try {
            java.io.DataOutputStream(java.io.BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
                val w = ChannelCodec.Writer(o)
                w.text(key)
                android.util.JsonReader(GZIPInputStream(f.inputStream(), 1 shl 15).bufferedReader(Charsets.UTF_8)).use { r ->
                    read(r, { o.writeByte(1); w.channel(it) }, { o.writeByte(2); w.channel(it) })
                }
                o.writeByte(0)
            }
            if (key != stamp(f) || !tmp.renameTo(bin)) tmp.delete()
        } catch (e: Throwable) { tmp.delete(); throw e }
    }

    private fun download(dest: File): Boolean {
        var url = URL
        repeat(5) {
            val c = java.net.URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            val code = c.responseCode
            if (code in 300..399) { url = java.net.URL(java.net.URL(url), c.getHeaderField("Location")).toString(); c.disconnect(); return@repeat }
            if (code !in 200..299) { c.disconnect(); return false }
            val tmp = File(dest.path + ".tmp")
            c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            c.disconnect()
            return tmp.renameTo(dest)
        }
        return false
    }

    /** Teyit listesi: IMDb puanı ve oy sayısı belli filmler (IPTV filmlerini doğrulamak için; katalogda gösterilmez). */
    @Volatile var meta: List<Channel> = emptyList()

    fun parse(json: String): List<Channel> {
        val items = ArrayList<Channel>(); val extra = ArrayList<Channel>()
        android.util.JsonReader(java.io.StringReader(json)).use { r -> read(r, items::add, extra::add) }
        if (extra.isNotEmpty()) meta = extra
        return items
    }

    /** Paketteki tek kayıt (alan adları kısa: t ad, o özgün ad, p afiş, b geniş resim, g türler, v puan, n oy…). */
    private class Raw {
        val s = HashMap<String, String>(); val n = HashMap<String, Double>(); val l = HashMap<String, List<String>>()
        fun text(k: String) = s[k]?.ifBlank { null }
        fun int(k: String) = n[k]?.toInt()?.takeIf { it > 0 }
        fun list(k: String) = l[k].orEmpty()
    }

    private fun read(r: android.util.JsonReader, item: (Channel) -> Unit, extra: (Channel) -> Unit) {
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "items" -> each(r) { o -> itemOf(o)?.let(item) }
            "meta" -> { var i = 0; each(r) { o -> extra(metaOf(o, i++)) } }
            else -> r.skipValue()
        }
        r.endObject()
    }

    private fun each(r: android.util.JsonReader, use: (Raw) -> Unit) {
        r.beginArray()
        while (r.hasNext()) {
            val o = Raw()
            r.beginObject()
            while (r.hasNext()) {
                val k = r.nextName()
                when (r.peek()) {
                    android.util.JsonToken.STRING -> o.s[k] = r.nextString()
                    android.util.JsonToken.NUMBER -> o.n[k] = r.nextDouble()
                    android.util.JsonToken.BEGIN_ARRAY -> {
                        val l = ArrayList<String>(4)
                        r.beginArray()
                        while (r.hasNext()) if (r.peek() == android.util.JsonToken.STRING) l += r.nextString() else r.skipValue()
                        r.endArray(); o.l[k] = l
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
            use(o)
        }
        r.endArray()
    }

    private fun metaOf(o: Raw, i: Int) = Channel(
        name = o.text("t") ?: o.s["o"].orEmpty(), url = "meta://$i", kind = "movie", language = o.text("original_language") ?: o.text("l"),
        logo = o.text("p"), backdrop = o.text("b"), genres = o.list("g"), year = o.int("y"), description = o.text("d"),
        score = o.n["v"]?.takeIf { it > 0 }, votes = o.int("n"), originalName = o.text("o"), runtime = o.int("r"),
        cast = o.list("c"), directors = o.list("dr"),
    )

    private fun itemOf(o: Raw): Channel? {
        val p = Platform.values().firstOrNull { it.key == o.s["pf"] } ?: return null
        val genres = o.list("g")
        // Web adresi kimliği taşır; açarken uygulamaya verilir
        return Channel(
            name = o.text("t") ?: o.text("o") ?: "Film",
            url = p.scheme + (o.s["id"] ?: return null) + "|" + o.s["u"].orEmpty(),
            logo = o.text("p"), backdrop = o.text("b"), group = genres.firstOrNull() ?: p.label, genres = genres,
            year = o.int("y"), description = o.text("d"), score = o.n["v"]?.takeIf { it > 0 }, votes = o.int("n"),
            originalName = o.text("o"), runtime = o.int("r"), cast = o.list("c"), directors = o.list("dr"), age = o.text("a"),
            language = listOfNotNull(o.text("audio_language"), o.text("original_language"), o.text("l")).plus(o.list("audio_languages")).joinToString(",").ifBlank { null },
            kind = if (o.s["k"] == "show") "show" else "movie", platforms = p.label, seasons = o.int("s"), episodes = o.int("e"),
        )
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
