package com.iptvplayer.app.data

import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Country(val code: String, val name: String, val flag: String)

/**
 * Hazır canlı TV: iptv-org (github.com/iptv-org/iptv) ülke listeleri.
 * Herkese açık, yasal yayınlar; her ülke ayrı M3U olarak çekilir.
 */
object LiveTv {
    const val PREFIX = "live:"

    /** Sık kullanılanlar önde, Türkçe adlarıyla. */
    val POPULAR = listOf(
        Country("TR", "Türkiye", "🇹🇷"), Country("AZ", "Azerbaycan", "🇦🇿"), Country("DE", "Almanya", "🇩🇪"),
        Country("US", "ABD", "🇺🇸"), Country("GB", "İngiltere", "🇬🇧"), Country("FR", "Fransa", "🇫🇷"),
        Country("NL", "Hollanda", "🇳🇱"), Country("IT", "İtalya", "🇮🇹"), Country("ES", "İspanya", "🇪🇸"),
        Country("RU", "Rusya", "🇷🇺"), Country("SA", "Suudi Arabistan", "🇸🇦"), Country("AE", "BAE", "🇦🇪"),
        Country("CY", "Kıbrıs", "🇨🇾"), Country("GR", "Yunanistan", "🇬🇷"), Country("BG", "Bulgaristan", "🇧🇬"),
        Country("INT", "Uluslararası", "🌐"),
    )

    private val CATEGORY_TR = mapOf(
        "general" to "Genel", "news" to "Haber", "sports" to "Spor", "documentary" to "Belgesel",
        "music" to "Müzik", "kids" to "Çocuk", "animation" to "Çizgi Film", "entertainment" to "Eğlence",
        "movies" to "Film", "series" to "Dizi", "religious" to "Dini", "education" to "Eğitim",
        "business" to "Ekonomi", "culture" to "Kültür", "lifestyle" to "Yaşam", "cooking" to "Yemek",
        "travel" to "Gezi", "comedy" to "Komedi", "classic" to "Klasik", "family" to "Aile",
        "legislative" to "Meclis", "weather" to "Hava Durumu", "science" to "Bilim", "shop" to "Alışveriş",
        "outdoor" to "Doğa", "auto" to "Otomobil", "relax" to "Rahatlama", "public" to "Kamu",
        "undefined" to "Diğer",
    )

    fun categoryTr(group: String): String {
        val first = group.split(';').map { it.trim() }.firstOrNull { it.isNotBlank() && !it.equals("Undefined", true) }
            ?: return "Diğer"
        return CATEGORY_TR[first.lowercase()] ?: first
    }

    fun source(code: String) = PREFIX + code.lowercase()
    fun codeOf(source: String) = source.removePrefix(PREFIX).uppercase(java.util.Locale.forLanguageTag("tr"))

    /** Kategori listesi (ör. "movies" = 7/24 ücretsiz film kanalları). */
    fun categoryUrl(cat: String) = "https://iptv-org.github.io/iptv/categories/$cat.m3u"

    fun playlistUrl(code: String) = "https://iptv-org.github.io/iptv/countries/${code.lowercase()}.m3u"

    /**
     * Türkiye kanallarının izlenme sırası (en çok izlenenden aza). Kaynak: TİAK reyting ölçümlerinin 2024-2025
     * ortalamalarına göre elle hazırlanmış yaklaşık sıra; canlı ölçüm değildir, güncellemek için listeyi düzenle.
     * Listede olmayan kanallar bunlardan sonra, kategori ve ada göre gelir.
     */
    val TR_RANK = listOf(
        "ATV", "Show TV", "Kanal D", "Star TV", "NOW", "TV8", "TRT 1", "Kanal 7", "Beyaz TV", "360",
        "Halk TV SD", "Sozcu TV", "A Haber", "CNN Turk", "Haberturk TV", "NTV", "TRT Haber", "Haber Global", "TGRT Haber", "24 TV",
        "Ulke TV", "TVNET", "Tele 1", "Bloomberg HT", "A Spor SD", "TRT Spor", "beIN Sports 1 Turk", "S Sport 2", "HTSpor TV", "TRT Cocuk",
        "Minika Cocuk", "Minika Go", "Cartoon Network", "Disney Jr.", "A2TV", "TRT 2", "TRT Belgesel", "Euro D", "Show Turk", "ATV Avrupa",
        "Kanal 7 Avrupa", "TRT Turk", "TRT Muzik", "TRT Genc", "TRT Avaz", "TRT 3", "TRT Kurdi", "TRT Spor Yildiz", "Diyanet TV", "TRT Diyanet Cocuk",
        "CNBC-e", "Ekoturk", "GZT", "Flash Haber TV", "TurkHaber TV", "Kral Pop TV", "PowerTurk TV", "Power TV", "Dream Turk", "Number 1 TV",
        "FB TV", "TJK TV", "Cine 1", "MovieSmart Turk", "BBC First Turkiye", "BBC Earth Turkiye", "National Geographic Wild", "Viasat History", "Eurosport 1 Turkiye", "Eurosport 2 Turkiye",
        "FX", "BabyTV Turkiye", "Spacetoon Turkey", "TGRT Belgesel", "TBMM TV", "Semerkand TV", "Lalegul TV", "Kanal Hayat", "Meltem TV", "Benguturk TV",
        "Bir TV", "Tivi 6", "Tempo TV", "Kanal 12", "TV 1", "Kocaeli TV", "KRT", "Ilke TV", "Kayi TV", "Bi Kanal",
        "TRT EBA", "TRT EBA Ilkokul", "TRT EBA Lise", "PowerTurk Taptaze", "PowerTurk Slow", "PowerTurk Akustik", "Power Love", "Power Dance", "Number 1 Damar", "Number 1 Ask",
        "Number 1 Dance", "KN Music TV", "Med Muzik", "Finans Turk TV", "DHA",
    )

    /** "ATV (Turkiye) (1080p) [Geo-blocked]" -> "atv" */
    fun rankKey(name: String): String = name.replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
        .lowercase(java.util.Locale.forLanguageTag("tr"))
        .replace('ı', 'i').replace('ş', 's').replace('ğ', 'g').replace('ü', 'u').replace('ö', 'o').replace('ç', 'c')
        .filter { it.isLetterOrDigit() }

    private val trRank: Map<String, Int> by lazy { TR_RANK.withIndex().associate { rankKey(it.value) to it.index } }

    /** Sahibin sabit sırası (2026-12-15, F TV ve İBRAHİM): canlı TV her zaman bunlarla başlar. */
    val OWNER_TOP = listOf("TRT 1", "ATV", "Show TV", "Star TV", "Kanal D", "Beyaz TV", "TRT Belgesel")
    private val ownerTop: Map<String, Int> by lazy { OWNER_TOP.withIndex().associate { rankKey(it.value) to it.index } }
    fun ownerRank(c: Channel): Int? = ownerTop[rankKey(c.name)]

    /** Kanalın izlenme sırası (bilinmiyorsa null). */
    fun rank(c: Channel): Int? = trRank[rankKey(c.name)]

    /** Türkiye canlı TV: önce sahibin sırası (TRT 1, ATV, Show, Star, Kanal D, Beyaz, TRT Belgesel), sonra Türkçe film kanalları, ardından diğer kanallar izlenme sırası ve ada göre. */
    fun channels(m3u: String): List<Channel> =
        M3uParser.mergeDuplicates(M3uParser.parse(m3u).map { it.copy(group = categoryTr(it.group)) })
            .sortedWith(compareBy({ ownerRank(it) ?: Int.MAX_VALUE }, { it.group != "Film" }, { rank(it) ?: Int.MAX_VALUE }, { it.group == "Diğer" }, { it.name.lowercase() }))

    /** Tüm ülkeler (iptv-org API); popülerler başta. */
    fun countries(): List<Country> {
        val arr = JSONArray(get("https://iptv-org.github.io/api/countries.json"))
        val popular = POPULAR.map { it.code }.toSet()
        val rest = (0 until arr.length()).map { arr.getJSONObject(it) }
            .map { Country(it.optString("code"), it.optString("name"), it.optString("flag")) }
            .filter { it.code.isNotBlank() && it.code !in popular }
            .sortedBy { it.name }
        return POPULAR + rest
    }

    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", PlaylistStore.USER_AGENT)
            if (c.responseCode == 404) throw IOException("Bu ülke için kanal listesi yok.")
            if (c.responseCode !in 200..299) throw IOException("Kanal listesi alınamadı (HTTP ${c.responseCode})")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }
}
