package com.iptvplayer.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.zip.GZIPInputStream

/** Listeleri, indirilmiş içeriklerini ve favorileri cihazda saklar. */
class PlaylistStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("iptv", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "playlists").apply { mkdirs() }

    fun playlists(): List<Playlist> {
        val json = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Playlist(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    source = o.getString("source"),
                    updatedAt = o.optLong("updatedAt"),
                    channelCount = o.optInt("count"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun savePlaylists(list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id).put("name", it.name).put("source", it.source)
                    .put("updatedAt", it.updatedAt).put("count", it.channelCount)
            )
        }
        prefs.edit().putString(KEY_PLAYLISTS, arr.toString()).apply()
    }

    suspend fun add(name: String, source: String): Playlist = withContext(Dispatchers.IO) {
        val text = fetch(source)
        val channels = M3uParser.parse(text).mapNotNull { permittedChannel(it, allowsHttp(source)) }
        if (channels.isEmpty()) throw IOException("Listede güvenli veya herkese açık oynatılabilir kanal bulunamadı. Özel yayınlar HTTPS gerektirir.")
        val p = Playlist(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { guessName(source) },
            source = source.trim(),
            updatedAt = System.currentTimeMillis(),
            channelCount = channels.size,
        )
        file(p.id).writeText(text)
        savePlaylists(playlists() + p)
        p
    }

    suspend fun channels(p: Playlist): List<Channel> = withContext(Dispatchers.IO) {
        channelsNow(p)
    }

    /** Çağıranın iş parçacığında okur (katalog düşük öncelikli iş parçacığında işlenir). */
    fun channelsNow(p: Playlist): List<Channel> {
        val http = allowsHttp(p.source)
        return M3uParser.parse(rawText(p)).mapNotNull { permittedChannel(it, http) }
    }

    /** Cached legacy HTTP accounts may remain listed for the user, but their credentials
     * and media URLs are never sent. The user must provide their own HTTPS address. */
    private fun validateSource(source: String) {
        if (XtreamSource.isXtream(source)) { XtreamSource.decode(source); return }
        if (source.startsWith("http://", true) || source.startsWith("https://", true))
            PlayTransport.requireNetworkUrl(source)
    }
    private fun allowsHttp(source: String): Boolean {
        validateSource(source)
        return !XtreamSource.isXtream(source) && !(source.startsWith("https://", true) && runCatching { java.net.URI(source).rawQuery != null }.getOrDefault(true))
    }

    private fun permittedChannel(c: Channel, http: Boolean): Channel? {
        fun ok(url: String) = runCatching { PlayTransport.requireNetworkUrl(url, http); true }.getOrDefault(false)
        if (Adult.isAdult(c)) return null
        val series = c.url.startsWith(XtreamSource.SERIES_SCHEME)
        if (series) {
            val account = c.url.removePrefix(XtreamSource.SERIES_SCHEME).substringBeforeLast('/')
            if (runCatching { XtreamSource.decode(XtreamSource.PREFIX + account) }.isFailure) return null
        } else if (!ok(c.url)) return null
        if (c.url.startsWith("http://", true) && (!c.userAgent.isNullOrBlank() || !c.referrer.isNullOrBlank())) return null
        return c.copy(logo = c.logo?.takeIf(::ok), backdrop = c.backdrop?.takeIf(::ok),
            alternatives = c.alternatives.filter { ok(it) &&
                (!it.startsWith("http://",true) || (c.userAgent.isNullOrBlank() && c.referrer.isNullOrBlank())) })
    }

    private fun rawText(p: Playlist): String {
        validateSource(p.source)
        val f = file(p.id)
        return if (f.exists()) f.readText() else fetch(p.source).also { f.writeText(it) }
    }

    /** Yalnızca Özel Kanallar ekranı için: tüm listelerdeki yetişkin içerik. */
    suspend fun adultChannels(): List<Channel> = withContext(Dispatchers.IO) {
        playlists().filterNot { it.source.startsWith("archive:") }.flatMap { p ->
            runCatching { M3uParser.parse(rawText(p)).filter { Adult.isAdult(it) } }.getOrDefault(emptyList())
        }.distinctBy { it.url }.let(::rotateOrder)
    }

    /**
     * Sıra 6 saatte bir 1000 basamak kayar (sahip 2026-12-13): 100. kanal 6 saat sonra 1100. olur; sona gelen başa döner.
     * Saate bağlı olduğu için her açılışta aynı 6 saatlik dilimde aynı sırada görünür.
     */
    private fun rotateOrder(list: List<Channel>): List<Channel> {
        if (list.size < 2) return list
        val step = (System.currentTimeMillis() / (6 * 3600_000L)) * 1000
        val k = (step % list.size).toInt()
        return list.takeLast(k) + list.dropLast(k)
    }

    fun adultPinHash(): String? = prefs.getString("adult_pin", null)
    fun setAdultPin(pin: String) = prefs.edit().putString("adult_pin", Adult.hash(pin)).apply()

    suspend fun refresh(p: Playlist): Pair<Playlist, List<Channel>> = withContext(Dispatchers.IO) {
        val text = fetch(p.source)
        val channels = M3uParser.parse(text).mapNotNull { permittedChannel(it, allowsHttp(p.source)) }
        if (channels.isEmpty()) throw IOException("Güncel listede izin verilen yayın bulunamadı. Özel yayınlar HTTPS gerektirir.")
        file(p.id).writeText(text)
        val updated = p.copy(updatedAt = System.currentTimeMillis(), channelCount = channels.size)
        savePlaylists(playlists().map { if (it.id == p.id) updated else it })
        updated to channels
    }

    fun delete(p: Playlist) {
        file(p.id).delete()
        savePlaylists(playlists().filterNot { it.id == p.id })
    }

    fun favorites(): Set<String> = prefs.getStringSet(KEY_FAVORITES, emptySet())!!.toSet()

    fun setFavorites(urls: Set<String>) {
        prefs.edit().putStringSet(KEY_FAVORITES, urls).apply()
    }

    // ---- Canlı TV (iptv-org) — 12 saat önbellek
    suspend fun liveChannels(code: String, force: Boolean = false): List<Channel> = withContext(Dispatchers.IO) {
        val f = File(dir, "live_${code.lowercase()}.m3u")
        val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < 12 * 3600_000L
        val text = if (fresh && !force) f.readText() else try {
            LiveTv.get(LiveTv.playlistUrl(code)).also { f.writeText(it) }
        } catch (e: IOException) {
            if (f.exists()) f.readText() else throw e
        }
        LiveTv.channels(text).filterNot { Adult.isAdult(it) }
    }

    /** iptv-org kategori listesi (12 saat önbellek), ör. 7/24 film kanalları. */
    suspend fun categoryChannels(cat: String): List<Channel> = withContext(Dispatchers.IO) {
        val f = File(dir, "cat_$cat.m3u")
        val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < 12 * 3600_000L
        val text = if (fresh) f.readText() else try {
            LiveTv.get(LiveTv.categoryUrl(cat)).also { f.writeText(it) }
        } catch (e: IOException) {
            if (f.exists()) f.readText() else throw e
        }
        M3uParser.mergeDuplicates(M3uParser.parse(text)).filterNot { Adult.isAdult(it) }
    }

    suspend fun countries(): List<Country> = withContext(Dispatchers.IO) {
        val f = File(dir, "countries.json")
        runCatching {
            if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 7 * 86400_000L) {
                f.writeText(LiveTv.get("https://iptv-org.github.io/api/countries.json"))
            }
            val arr = JSONArray(f.readText())
            val popular = LiveTv.POPULAR.map { it.code }.toSet()
            LiveTv.POPULAR + (0 until arr.length()).map { arr.getJSONObject(it) }
                .map { Country(it.optString("code"), it.optString("name"), it.optString("flag")) }
                .filter { it.code.isNotBlank() && it.code !in popular }
                .sortedBy { it.name }
        }.getOrDefault(LiveTv.POPULAR)
    }

    /** Üyeliği açık platformlar (Netflix / HBO Max); ilk açılışta uygulaması kurulu olanlar açık sayılır. */
    /** Hazır filmler/diziler (platformlar, ücretsiz siteler, YouTube) gösterilsin mi; kapalıysa yalnız IPTV hesaplarının içeriği. */
    fun builtInCatalog(): Boolean = false
    fun setBuiltInCatalog(v: Boolean) = prefs.edit().putBoolean("builtin_catalog", v).apply()
    /** Başka siteye / platform uygulamasına yönlendiren filmler (Netflix, Prime, ücretsiz siteler…) */
    fun redirectCatalog(): Boolean = false
    fun setRedirectCatalog(v: Boolean) = prefs.edit().putBoolean("redirect_catalog", v).apply()
    fun memberships(): Set<String>? = prefs.getStringSet("memberships", null)?.toSet()
    fun setMemberships(keys: Set<String>) = prefs.edit().putStringSet("memberships", keys).apply()
    fun knownPlatforms(): Set<String>? = prefs.getStringSet("known_platforms", null)?.toSet()
    fun setKnownPlatforms(keys: Set<String>) = prefs.edit().putStringSet("known_platforms", keys).apply()

    fun liveCountry(): String = prefs.getString("live_country", "TR")!!
    fun setLiveCountry(code: String) = prefs.edit().putString("live_country", code).apply()

    // ---- Son izlenenler (en yeni başta, en fazla 40)
    fun recent(): List<String> = prefs.getString("recent", "")!!.split('\n').filter { it.isNotBlank() }
    fun addRecent(url: String) {
        val list = (listOf(url) + recent().filter { it != url }).take(40)
        prefs.edit().putString("recent", list.joinToString("\n")).apply()
    }

    // ---- Son izlenen kanal/filmler (ana sayfa sırası için tam bilgiyle)
    fun recentChannels(): List<Channel> = runCatching {
        val arr = JSONArray(prefs.getString("recent_ch", "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Channel(
                name = o.getString("n"), url = o.getString("u"), logo = o.optString("l").ifBlank { null },
                group = o.optString("g"), userAgent = o.optString("ua").ifBlank { null },
                referrer = o.optString("r").ifBlank { null }, language = o.optString("lang").ifBlank { null },
                year = o.optInt("y", 0).takeIf { it > 0 },
                alternatives = o.optJSONArray("alt")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
                kind = o.optString("k").ifBlank { null },
                tvgId = o.optString("tid").ifBlank { null }, originalName = o.optString("on").ifBlank { null },
                runtime = o.optInt("rt", 0).takeIf { it > 0 },
            )
        }
    }.getOrDefault(emptyList()).mapNotNull { permittedChannel(it, true) }

    /** Son izlenen bölümün dizisi (İzlemeye devam et'ten açınca bölüm listesi yeniden yüklenir). */
    fun recentSeries(url: String): Channel? = recentSeriesByUrl()[url]

    /** Stored parent identity for each played episode, newest first. Existing history is never rewritten for dedup. */
    fun recentSeriesByUrl(): Map<String, Channel> = runCatching {
        val arr = JSONArray(prefs.getString("recent_ch", "[]"))
        val owners = linkedMapOf<String, Channel>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val url = o.optString("u")
            val seriesUrl = o.optString("su")
            if (url.isBlank() || seriesUrl.isBlank() || url in owners) continue
            owners[url] = Channel(name = o.optString("sn"), url = seriesUrl, logo = o.optString("sl").ifBlank { null },
                kind = "series", language = o.optString("lang").ifBlank { null },
                year = o.optInt("sy", 0).takeIf { it > 0 }, tvgId = o.optString("sid").ifBlank { null },
                originalName = o.optString("son").ifBlank { null },
                alternatives = o.optJSONArray("sa")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty())
        }
        owners
    }.getOrDefault(emptyMap())

    /** series: bölümse ait olduğu dizi; kartta "Dizi · 9. Bölüm" ve dizinin afişi görünür (sahip 2026-12-19). */
    fun addRecentChannel(c: Channel, series: Channel? = null) {
        if (Adult.isAdult(c)) return // özel kanallar geçmişe yazılmaz
        addRecent(c.url)
        val old = runCatching { JSONArray(prefs.getString("recent_ch", "[]")) }.getOrDefault(JSONArray())
        val oldObjs = (0 until old.length()).map { old.getJSONObject(it) }
        val prevSeries = oldObjs.firstOrNull { it.optString("u") == c.url && it.optString("su").isNotBlank() }
        val shown = if (series != null && !c.name.startsWith(series.name)) c.copy(name = "${series.name} · ${c.name}", logo = c.logo ?: series.logo) else c
        val head = JSONObject().put("n", shown.name).put("u", c.url).put("l", shown.logo ?: "").put("g", c.group)
            .put("ua", c.userAgent ?: "").put("r", c.referrer ?: "").put("lang", c.language ?: "")
            .put("y", c.year ?: 0).put("alt", JSONArray(c.alternatives)).put("k", c.kind ?: "")
            .put("tid", c.tvgId ?: "").put("on", c.originalName ?: "").put("rt", c.runtime ?: 0)
        if (series != null) head.put("su", series.url).put("sn", series.name).put("sl", series.logo ?: "")
            .put("sy", series.year ?: 0).put("sid", series.tvgId ?: "").put("son", series.originalName ?: "")
            .put("sa", JSONArray(series.alternatives))
        else if (prevSeries != null) {
            for (key in listOf("su", "sn", "sl", "sy", "sid", "son", "sa"))
                if (prevSeries.has(key)) head.put(key, prevSeries.get(key))
            head.put("n", prevSeries.optString("n")).put("l", prevSeries.optString("l"))
        }
        val arr = JSONArray().put(head)
        oldObjs.filter { it.optString("u") != c.url }.take(19).forEach { arr.put(it) }
        prefs.edit().putString("recent_ch", arr.toString()).apply()
    }

    // ---- Boş filmler (sahip 2026-12-19: film birkaç saniyede bitiyor, sağlayıcıda dosya boş): kalıcı olarak gizlenir
    private val emptyPrefs = context.getSharedPreferences("empty_vod", Context.MODE_PRIVATE)
    fun emptyVod(): Set<String> = emptyPrefs.getStringSet("u", emptySet())!!.toSet()
    fun markEmptyVod(urls: Collection<String>) { emptyPrefs.edit().putStringSet("u", emptyVod() + urls).apply() }

    // ---- İzleme konumu (sahip 2026-12-19: "İzlemeye devam et" baştan açıyordu): kaldığı saniyeden devam
    // Ayrı küçük dosya (2026-12-19): sık yazılan konum büyük ayar dosyasını her seferinde yeniden yazdırmasın
    private val posPrefs = context.getSharedPreferences("watch_pos", Context.MODE_PRIVATE)
    private fun positions(): JSONObject = runCatching { JSONObject(posPrefs.getString("watch_pos", "{}")!!) }.getOrDefault(JSONObject())

    fun savePosition(url: String, posMs: Long, durMs: Long) {
        val all = positions()
        all.put(url, JSONArray().put(posMs).put(durMs).put(System.currentTimeMillis()))
        if (all.length() > 300) {
            val keys = all.keys().asSequence().toList().sortedBy { all.optJSONArray(it)?.optLong(2) ?: 0L }
            keys.take(all.length() - 300).forEach { all.remove(it) }
        }
        posPrefs.edit().putString("watch_pos", all.toString()).apply()
    }

    /** Film/bölüm bitti: bir dahakine baştan başlar. */
    fun markFinished(url: String) {
        val all = positions()
        all.put(url, JSONArray().put(-1L).put(0L).put(System.currentTimeMillis()))
        posPrefs.edit().putString("watch_pos", all.toString()).apply()
    }

    /** Kaldığı yer (ms); kayıt yoksa ya da bittiyse 0. */
    fun resumePosition(url: String): Long = positions().optJSONArray(url)?.optLong(0)?.takeIf { it > 0 } ?: 0L

    /** İzlenme oranı 0..1 (bitti 1, kayıt yok null). */
    fun watchedFraction(url: String): Float? = positions().optJSONArray(url)?.let { a ->
        val pos = a.optLong(0); val dur = a.optLong(1)
        when { pos < 0 -> 1f; dur > 0 -> (pos.toFloat() / dur).coerceIn(0f, 1f); else -> null }
    }

    // ---- Listem (favori film/dizi/kanallar, tam bilgiyle)
    fun myList(): List<Channel> = runCatching {
        val arr = JSONArray(prefs.getString("my_list", "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Channel(name = o.getString("n"), url = o.getString("u"), logo = o.optString("l").ifBlank { null },
                group = o.optString("g"), language = o.optString("lang").ifBlank { null },
                year = o.optInt("y", 0).takeIf { it > 0 }, description = o.optString("d").ifBlank { null },
                rating = o.optDouble("r").takeIf { !it.isNaN() && it > 0 })
        }
    }.getOrDefault(emptyList())

    fun setMyList(list: List<Channel>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("n", it.name).put("u", it.url).put("l", it.logo ?: "").put("g", it.group)
                .put("lang", it.language ?: "").put("y", it.year ?: 0).put("d", it.description ?: "").put("r", it.rating ?: 0.0))
        }
        prefs.edit().putString("my_list", arr.toString()).apply()
    }

    // ---- Bozuk yayınlar: adres -> son hata zamanı (12 saat sonra tekrar denenir)
    fun broken(): Map<String, Long> {
        val now = System.currentTimeMillis()
        return prefs.getString("broken", "")!!.split('\n').mapNotNull {
            val i = it.lastIndexOf(' ')
            if (i <= 0) null else it.substring(0, i) to (it.substring(i + 1).toLongOrNull() ?: 0L)
        }.filter { now - it.second < 12 * 3600_000L }.toMap()
    }
    fun isBroken(url: String): Boolean = url in broken()

    fun markBroken(url: String, isBroken: Boolean) {
        val m = broken().toMutableMap()
        if (isBroken) m[url] = System.currentTimeMillis() else m.remove(url)
        prefs.edit().putString("broken", m.entries.joinToString("\n") { "${it.key} ${it.value}" }).apply()
    }

    // Katalog biçimi değişince bir kez yeniden indirilir
    fun catalogVersionOk(source: String) = prefs.getInt("catver_$source", 0) >= CATALOG_VERSION
    fun markCatalogVersion(source: String) = prefs.edit().putInt("catver_$source", CATALOG_VERSION).apply()

    fun autoDub(): Boolean = prefs.getBoolean("auto_dub", true)
    /** Türkçe dublaj düğmeleri ve otomatik dublaj (sahip 2026-12-12: varsayılan kapalı, Ayarlar'dan açılır) */
    fun dubEnabled(): Boolean = prefs.getBoolean("dub_enabled", false)
    fun setDubEnabled(v: Boolean) = prefs.edit().putBoolean("dub_enabled", v).apply()
    fun setAutoDub(v: Boolean) = prefs.edit().putBoolean("auto_dub", v).apply()

    /** Proje 2026-11-30'da GitLab'dan GitHub'a taşındı: eski GitLab kaynağı ayarlıysa yok sayılır (varsayılan GitHub). */
    fun updateSource(): String = prefs.getString("update_source", "")!!.takeUnless { it.contains("gitlab.com") }.orEmpty()
    fun setUpdateSource(v: String) = prefs.edit().putString("update_source", v.trim()).apply()

    fun dubConfig() = DubConfig(
        pairCode = prefs.getString("dub_pair", "")!!,
        url = prefs.getString("dub_url", "")!!,
        password = prefs.getString("dub_pass", "")!!,
        voice = prefs.getString("dub_voice", "")!!,
        kaggleUser = prefs.getString("dub_kaggle_user", "")!!,
        kaggleKey = prefs.getString("dub_kaggle_key", "")!!,
        elevenKey = prefs.getString("dub_eleven_key", "")!!,
    )

    fun setDubConfig(c: DubConfig) {
        prefs.edit().putString("dub_pair", c.pairCode.trim()).putString("dub_url", c.url.trim())
            .putString("dub_pass", c.password).putString("dub_voice", c.voice.trim())
            .putString("dub_kaggle_user", c.kaggleUser.trim()).putString("dub_kaggle_key", c.kaggleKey.trim())
            .putString("dub_eleven_key", c.elevenKey.trim()).apply()
    }

    private fun file(id: String) = File(dir, "$id.m3u")

    private fun fetch(source: String): String {
        val src = source.trim()
        if (XtreamSource.isXtream(src)) return XtreamSource.buildM3u(src)
        val input: InputStream = when {
            src.startsWith("https://", true) || src.startsWith("http://", true) -> openHttp(src)
            src.startsWith("content://") ->
                context.contentResolver.openInputStream(Uri.parse(src))
                    ?: throw IOException("Dosya açılamadı")
            else -> throw IOException("Geçersiz adres. http:// ya da https:// ile başlayan bağlantı veya seçilmiş M3U dosyası kullan.")
        }
        return input.use { stream ->
            val buffered = BufferedInputStream(stream)
            buffered.mark(2)
            val b1 = buffered.read()
            val b2 = buffered.read()
            buffered.reset()
            // .m3u.gz gibi sıkıştırılmış listeler
            val real = if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(buffered) else buffered
            real.readBytes().toString(Charsets.UTF_8)
        }
    }

    private fun openHttp(start: String): InputStream {
        PlayTransport.requireNetworkUrl(start)
        var url = start
        repeat(6) {
            // No change of origin or security protocol for an explicitly entered list.
            // Every redirect is validated before opening a network connection.
            if (!PlayTransport.sameOrigin(start, url)) throw PlayTransport.Denied("Liste başka sunucuya veya farklı güvenlik protokolüne yönlendiriyor. Sağlayıcının doğru liste adresini gir.")
            PlayTransport.requireNetworkUrl(url, start.startsWith("http://", true))
            val c = URL(url).openConnection() as HttpURLConnection
            if (c is javax.net.ssl.HttpsURLConnection) c.sslSocketFactory = XtreamHttpsEndpoint.modernFactory()
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", XtreamSource.USER_AGENT)
            val code = c.responseCode
            if (code in 300..399) {
                val location = c.getHeaderField("Location") ?: throw IOException("Yönlendirme hatası")
                url = URL(URL(url), location).toString()
                c.disconnect()
            } else if (code in 200..299) {
                return c.inputStream
            } else {
                c.disconnect()
                if (XtreamSource.isAccessDenied(code)) throw XtreamSource.AccessDeniedException("Liste sunucusu erişimi reddetti (HTTP $code).")
                throw IOException("Sunucu hata döndürdü (HTTP $code)")
            }
        }
        throw IOException("Çok fazla yönlendirme")
    }

    private fun guessName(source: String): String {
        if (XtreamSource.isXtream(source)) return "IPTV hesabım"
        if (source == ArchiveSource.SOURCE) return "Filmler"
        if (source == ArchiveSource.SOURCE_SERIES) return "Diziler"
        val last = Uri.parse(source).lastPathSegment?.substringAfterLast('/')
        return last?.substringBeforeLast('.')?.ifBlank { null } ?: Uri.parse(source).host ?: "Liste"
    }

    companion object {
        const val CATALOG_VERSION = 3
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10) IPTVPlayer/1.0"
        private const val KEY_PLAYLISTS = "playlists"
        private const val KEY_FAVORITES = "favorites"
    }
}
