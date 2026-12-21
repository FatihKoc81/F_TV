package com.iptvplayer.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Internet Archive (archive.org) telif süresi dolmuş / kamu malı film arşivi.
 * Liste "archive://<kimlik>" adresleriyle M3U olarak üretilir; gerçek video adresi
 * oynatma anında bulunur (binlerce film için binlerce istek atmamak için).
 */
object ArchiveSource {
    const val SOURCE = "archive:films"
    const val SOURCE_SERIES = "archive:series"
    private const val SERIES_COLLECTIONS = "classic_tv"
    const val SCHEME = "archive://"
    const val SERIES_SCHEME = "archive-series://"

    private val GENRES = linkedMapOf(
        "Film_Noir" to "Kara Film",
        "SciFi_Horror" to "Bilim Kurgu & Korku",
        "Comedy_Films" to "Komedi",
        "animationandcartoons" to "Animasyon",
        "silent_films" to "Sessiz Film",
        "feature_films" to "Klasik Filmler",
    )

    /** Telifi bitmiş (1977 öncesi) ya da açık lisanslı içerik. Kullanıcıların yüklediği yeni, telifli filmler alınmaz. */
    private const val LEGAL = "(year:[1890 TO 1977] OR licenseurl:*creativecommons* OR licenseurl:*publicdomain*)"

    /** Konu etiketi -> tür (ilk eşleşen). */
    private val SUBJECT_GENRES = listOf(
        "western" to "Western", "horror" to "Korku", "sci-fi" to "Bilim Kurgu", "science fiction" to "Bilim Kurgu",
        "war" to "Savaş", "crime" to "Polisiye", "mystery" to "Gerilim", "thriller" to "Gerilim", "noir" to "Kara Film",
        "comedy" to "Komedi", "musical" to "Müzikal", "romance" to "Romantik", "adventure" to "Macera",
        "action" to "Aksiyon", "documentary" to "Belgesel", "drama" to "Dram", "animation" to "Animasyon", "cartoon" to "Animasyon",
    )

    fun isArchive(url: String) = url.startsWith(SCHEME)

    /** Arşivdeki filmleri (en çok izlenenden aza) M3U metni olarak döndürür. */
    /** Dizi aramaları: biri boş dönerse sıradaki denenir. */
    private val SERIES_QUERIES = listOf(
        "mediatype:movies AND collection:(classic_tv) AND $LEGAL",
        "mediatype:movies AND subject:(\"tv series\" OR \"television series\" OR sitcom)",
    )

    fun buildM3u(maxItems: Int = 6000, series: Boolean = false): String {
        if (series) {
            var last: Exception? = null
            for (q in SERIES_QUERIES) {
                try {
                    return buildFor(q, maxItems, true)
                } catch (e: Exception) {
                    last = e
                }
            }
            throw IOException("Dizi arşivi boş geldi ya da ulaşılamadı. (${last?.message})")
        }
        return buildFor("mediatype:movies AND collection:(" + GENRES.keys.joinToString(" OR ") + ") AND NOT collection:($SERIES_COLLECTIONS) AND $LEGAL", maxItems, false)
    }

    private fun buildFor(q: String, maxItems: Int, series: Boolean): String {
        // Tarama servisi: 10.000 sonuç sınırı yok (imleçle sayfalanır)
        val fields = "identifier,title,year,collection,downloads,avg_rating,num_reviews,language,description,subject"
        val all = ArrayList<JSONObject>()
        var cursor: String? = null
        do {
            val url = "https://archive.org/services/search/v1/scrape?q=${enc(q)}&fields=$fields&count=10000" +
                (cursor?.let { "&cursor=${enc(it)}" } ?: "")
            val o = JSONObject(get(url))
            val items = o.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) all += items.getJSONObject(i)
            cursor = o.optString("cursor").ifBlank { null }
        } while (cursor != null && all.size < 60_000)
        all.sortByDescending { it.optLong("downloads", 0) }
        val docs = JSONArray()
        all.take(maxItems).forEach { docs.put(it) }
        val sb = StringBuilder("#EXTM3U\n")
        val count = appendDocs(docs, sb, HashSet(), maxItems, series)
        if (count == 0) throw IOException(if (series) "Bu aramada dizi bulunamadı." else "Film arşivine ulaşılamadı.")
        return sb.toString()
    }

    /** advancedsearch "docs" dizisini M3U satırlarına çevirir; eklenen sayıyı döndürür. */
    fun appendDocs(docs: JSONArray, sb: StringBuilder, seen: MutableSet<String>, limit: Int, series: Boolean = false): Int {
        var n = 0
        for (i in 0 until docs.length()) {
            if (n >= limit) break
            val d = docs.getJSONObject(i)
            val id = d.optString("identifier")
            if (id.isBlank() || !seen.add(id)) continue
            val title = d.optString("title").ifBlank { id }.replace(',', ' ').replace('\n', ' ').replace('"', '\'').trim()
            val year = d.opt("year")?.toString()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            val lang = languageCode(d.opt("language"))
            val group = when {
                series -> decadeOf(d.opt("collection"), year)
                lang == "tr" -> "Türk Filmleri"
                else -> subjectGenre(d.opt("subject")) ?: genreOf(d.opt("collection"))
            }
            val name = if (series) seriesTitle(title) else if (year != null) "$title ($year)" else title
            val attrs = StringBuilder()
            attrs.append(" tvg-logo=\"https://archive.org/services/img/$id\" group-title=\"$group\"")
            year?.let { attrs.append(" year=\"$it\"") }
            d.optLong("downloads", -1).takeIf { it >= 0 }?.let { attrs.append(" views=\"$it\"") }
            d.optDouble("avg_rating").takeIf { !it.isNaN() }?.let { attrs.append(" rating=\"$it\"") }
            d.optInt("num_reviews", 0).takeIf { it > 0 }?.let { attrs.append(" votes=\"$it\"") }
            lang?.let { attrs.append(" language=\"$it\"") }
            cleanDescription(d.opt("description"))?.let { attrs.append(" desc=\"$it\"") }
            sb.append("#EXTINF:-1").append(attrs).append(",").append(name).append('\n')
            sb.append(if (series) SERIES_SCHEME else SCHEME).append(id).append('\n')
            n++
        }
        return n
    }

    fun subjectGenre(v: Any?): String? {
        val text = when (v) {
            is JSONArray -> (0 until v.length()).joinToString(" ") { v.optString(it) }
            null -> return null
            else -> v.toString()
        }.lowercase()
        return SUBJECT_GENRES.firstOrNull { Regex("\\b" + Regex.escape(it.first) + "\\b").containsMatchIn(text) }?.second
    }

    /** HTML'siz, tek satır, en fazla 300 karakter açıklama. */
    fun cleanDescription(v: Any?): String? {
        val raw = when (v) {
            is JSONArray -> (0 until v.length()).joinToString(" ") { v.optString(it) }
            null -> return null
            else -> v.toString()
        }
        val t = raw.replace(Regex("<[^>]+>"), " ").replace("&nbsp;", " ").replace("&amp;", "&")
            .replace('"', '\'').replace(',', '‚').replace(Regex("\\s+"), " ").trim()
        if (t.length < 15) return null
        return if (t.length > 240) t.take(237).substringBeforeLast(' ') + "…" else t
    }

    /** classic_tv_1960s -> "1960'lar" */
    fun decadeOf(c: Any?, year: String?): String {
        val cols = when (c) {
            is JSONArray -> List(c.length()) { c.optString(it) }
            null -> emptyList()
            else -> listOf(c.toString())
        }
        val dec = cols.firstNotNullOfOrNull { Regex("classic_tv_(\\d{4})s").find(it)?.groupValues?.get(1) }
            ?: year?.take(3)?.let { it + "0" }
        return if (dec != null) "$dec'ler" else "Klasik Diziler"
    }

    /** "Bonanza public domain episodes" -> "Bonanza" */
    fun seriesTitle(t: String): String = t
        .replace(Regex("(?i)\\b(public domain episodes|complete series|tv show|tv series|episodes|full episodes)\\b"), "")
        .replace(Regex("\\(\\s*\\d{0,2}\\s*\\)"), "")
        .replace(Regex("\\s{2,}"), " ").trim().trimEnd('-', ':', '|', '.').trim().ifBlank { t }

    /** Dizi kaydındaki bölüm videoları (aynı bölümün farklı biçimleri tekilleştirilir). */
    fun episodes(id: String, seriesName: String): List<Channel> {
        val json = get("https://archive.org/metadata/${enc(id)}/files")
        val files = JSONObject(json).optJSONArray("result") ?: return emptyList()
        data class F(val name: String, val format: String, val size: Long, val title: String)
        val vids = (0 until files.length()).map { files.getJSONObject(it) }
            .map { F(it.optString("name"), it.optString("format"), it.optString("size").toLongOrNull() ?: 0, it.optString("title")) }
            .filter { it.name.endsWith(".mp4", true) || it.name.endsWith(".m4v", true) }
        val byEpisode = vids.groupBy { it.name.substringBeforeLast('.').replace(Regex("(?i)(_512kb|\\.ia|_edit)$"), "") }
        return byEpisode.entries.sortedWith(compareBy(naturalOrder<String>()) { it.key.padNumbers() }).map { (base, fs) ->
            val best = fs.filter { it.format.contains("h.264", true) || it.format.contains("MPEG4", true) }.maxByOrNull { it.size }
                ?: fs.maxBy { it.size }
            val raw = best.title.ifBlank { base.substringAfterLast('/') }
            val se = Regex("(?i)s(\\d{1,2})\\s*e(\\d{1,3})").find(raw)
            val folder = base.substringBeforeLast('/', "")
            val season = se?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("(?i)(season|sezon|s)\\s*(\\d{1,2})").find(folder)?.groupValues?.get(2)?.toIntOrNull()
            val title = prettyEpisode(raw, se?.groupValues?.get(2)?.toIntOrNull(), seriesName)
            Channel(
                name = title, group = if (season != null) "$season. Sezon" else seriesName, logo = "https://archive.org/services/img/$id",
                url = "https://archive.org/download/${enc(id)}/" + best.name.split('/').joinToString("/") { enc(it) },
            )
        }
    }

    /** "s01e02 TheLoneRangerFightsOn" -> "2. Bölüm: The Lone Ranger Fights On" */
    fun prettyEpisode(raw: String, ep: Int?, series: String): String {
        var t = raw.replace(Regex("(?i)s\\d{1,2}\\s*e\\d{1,3}"), " ").replace('_', ' ').replace('.', ' ')
        t = t.replace(Regex("([a-zçğıöşü])([A-ZÇĞİÖŞÜ])"), "$1 $2")
        t = t.replace(Regex("(?i)\\(\\s*tv rip\\s*\\)|\\b(512kb|h264|xvid|dvdrip)\\b"), " ")
        t = t.replace(Regex("^\\s*" + Regex.escape(series) + "\\s*[-–:]?\\s*", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("\\s{2,}"), " ").trim().trim('-', '–', ':').trim()
        val num = ep ?: Regex("^(\\d{1,3})\\s*[-–:]\\s*").find(t)?.groupValues?.get(1)?.toIntOrNull()
        if (ep == null && num != null) t = t.replace(Regex("^\\d{1,3}\\s*[-–:]\\s*"), "")
        return when {
            num != null && t.isNotBlank() -> "$num. Bölüm: $t"
            num != null -> "$num. Bölüm"
            else -> t.ifBlank { raw }
        }
    }

    private fun String.padNumbers() = replace(Regex("\\d+")) { it.value.padStart(5, '0') }.lowercase()

    /** "The Lucy Show - Episode 12" -> "The Lucy Show" */
    fun seriesName(title: String): String {
        val t = title.trim()
        val cut = Regex("""\s*[:|]\s+|\s+[-–]\s+|\s+(S\d{1,2}\s*E\d{1,3}|Season\s+\d+|Episode\s+\d+|Ep\.?\s*\d+|#\d+)""", RegexOption.IGNORE_CASE)
            .find(t)?.range?.first
        val name = (if (cut != null && cut > 2) t.substring(0, cut) else t).trim().trimEnd('-', ':', ',').trim()
        return name.ifBlank { "Diğer" }
    }

    /** Arşivin dil alanı -> iki harfli kod ("English", "eng", ["English"] -> "en"). */
    fun languageCode(v: Any?): String? {
        val raw = when (v) {
            is JSONArray -> if (v.length() > 0) v.optString(0) else null
            null -> null
            else -> v.toString()
        }?.trim()?.lowercase() ?: return null
        return LANGS.entries.firstOrNull { (_, names) -> raw in names || names.any { raw.startsWith(it) } }?.key
    }

    private val LANGS = linkedMapOf(
        "tr" to listOf("tr", "tur", "turkish", "türkçe"), "en" to listOf("en", "eng", "english"),
        "fr" to listOf("fr", "fre", "fra", "french"), "de" to listOf("de", "ger", "deu", "german"),
        "it" to listOf("it", "ita", "italian"), "es" to listOf("es", "spa", "spanish"),
        "ru" to listOf("ru", "rus", "russian"), "ja" to listOf("ja", "jpn", "japanese"),
        "zh" to listOf("zh", "chi", "zho", "chinese"), "pt" to listOf("pt", "por", "portuguese"),
        "sv" to listOf("sv", "swe", "swedish"), "nl" to listOf("nl", "dut", "nld", "dutch"),
        "ar" to listOf("ar", "ara", "arabic"), "hi" to listOf("hi", "hin", "hindi"),
    )

    private fun genreOf(c: Any?): String {
        val cols = when (c) {
            is JSONArray -> List(c.length()) { c.optString(it) }
            null -> emptyList()
            else -> listOf(c.toString())
        }
        return GENRES.entries.firstOrNull { it.key in cols }?.value ?: "Klasik Filmler"
    }

    /** archive://kimlik -> oynatılabilir mp4 adresi. */
    fun resolve(url: String): String {
        val id = url.removePrefix(SCHEME)
        return pickFile(id, get("https://archive.org/metadata/${enc(id)}/files"))
    }

    fun pickFile(id: String, json: String): String {
        val files = JSONObject(json).optJSONArray("result") ?: throw IOException("Film bulunamadı.")
        data class F(val name: String, val format: String, val size: Long)
        val list = List(files.length()) { files.getJSONObject(it) }.map {
            F(it.optString("name"), it.optString("format"), it.optString("size").toLongOrNull() ?: 0L)
        }
        val video = list.filter { it.name.endsWith(".mp4", true) || it.name.endsWith(".m4v", true) }
        val best = video.filter { it.format.contains("h.264", true) || it.format.contains("MPEG4", true) }
            .maxByOrNull { it.size }
            ?: video.maxByOrNull { it.size }
            ?: list.filter { it.name.endsWith(".mkv", true) || it.name.endsWith(".webm", true) }.maxByOrNull { it.size }
            ?: throw IOException("Bu filmin oynatılabilir bir video dosyası yok.")
        return "https://archive.org/download/${enc(id)}/" + best.name.split('/').joinToString("/") { enc(it) }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", PlaylistStore.USER_AGENT)
            if (c.responseCode !in 200..299) throw IOException("archive.org hata döndürdü (HTTP ${c.responseCode})")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }
}
