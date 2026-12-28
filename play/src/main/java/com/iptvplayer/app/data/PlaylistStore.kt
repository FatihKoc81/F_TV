package com.iptvplayer.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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
        val channels = M3uParser.parse(text)
        if (channels.isEmpty()) throw IOException("Listede hiç kanal bulunamadı. Adresin bir M3U listesi olduğundan emin olun.")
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
        val f = file(p.id)
        if (!f.exists()) rawText(p)
        val cached = f.bufferedReader(Charsets.UTF_8, 1 shl 16).use { M3uParser.parse(it.lineSequence()) }
            .mapNotNull { permittedChannel(it, http) }
        val evidence = readAudioEvidence(p)
        if (evidence.length() == 0) return cached
        return cached.map { c ->
            val entry=evidence.opt(audioKey(c.url))
            if(entry is JSONObject) c.copy(
                language=entry.optString("language").takeIf{it.isNotBlank()}?:c.language,
                logo=entry.optString("poster").takeIf{it.isNotBlank()}?:c.logo,
                backdrop=entry.optString("backdrop").takeIf{it.isNotBlank()}?:c.backdrop)
            else (entry as? String)?.takeIf{it.isNotBlank()}?.let{c.copy(language=it)}?:c
        }
    }

    private fun audioKey(url: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(url.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun audioFile(p: Playlist) = File(dir, "${p.id}-audio-${p.updatedAt}.json")
    private fun readAudioEvidence(p: Playlist): JSONObject = runCatching {
        JSONObject(audioFile(p).readText())
    }.getOrElse { JSONObject() }

    /** Metadata-only progressive check with a durable per-account, per-exact-stream ledger.
     * Each 15-minute window resolves at most 72 detail requests (three concurrent), each unknown at most
     * once per seven days; access denial halts the account immediately. No media or secret logging.
     */
    suspend fun recoverAudioEvidence(p: Playlist, onBatch: suspend (Boolean,String)->Unit = {_,_->}) {
        val isXtream = XtreamSource.isXtream(p.source)
        if (!isXtream && !p.source.startsWith("http://") && !p.source.startsWith("https://")) {
            onBatch(false,"Yerel liste; sağlayıcı ses bilgisi sorgusu yok.");return
        }
        val attempt = "audio381-window-${p.id}-${p.updatedAt}"
        val counter = "$attempt-count"
        val now=System.currentTimeMillis()
        if(now-prefs.getLong(attempt,0)>=900_000L) prefs.edit().putLong(attempt,now).putInt(counter,0).apply()
        var used=prefs.getInt(counter,0)
        if(used>=72){onBatch(false,"Denetim sınırı tamamlandı; 15 dakika sonra devam edilebilir.");return}
        onBatch(false,"Kayıtlı katalog ve sağlayıcı ses bilgisi hazırlanıyor…")
        val cached=withContext(Dispatchers.IO){channelsNow(p)}
        val candidates=cached.filter { (it.isVod||it.isSeries||it.kind=="movie"||it.url.contains("/movie/")) && (!TurkishBrowse.verified(it)||it.logo.isNullOrBlank()&&it.backdrop.isNullOrBlank()) }
        val evidence=readAudioEvidence(p)
        val ledger=File(dir,"${p.id}-audio381-check-${p.updatedAt}.json")
        val checked=runCatching { JSONObject(ledger.readText()) }.getOrElse{JSONObject()}
        var changed=false
        fun alive()=playlists().any{it.id==p.id&&it.updatedAt==p.updatedAt}
        fun persist():Boolean {
            if(!alive())return false
            val target=audioFile(p);val temp=File(target.path+".tmp")
            temp.writeText(evidence.toString());if(!temp.renameTo(target)){temp.delete();return false}
            val lt=File(ledger.path+".tmp");lt.writeText(checked.toString());if(!lt.renameTo(ledger))lt.delete()
            return true
        }
        // Existing cached metadata is shown immediately. Refresh M3U metadata only once daily.
        val bulk="audio380-bulk-${p.id}-${p.updatedAt}"
        var bulkStatus=""
        if(!isXtream && candidates.isNotEmpty() && now-prefs.getLong(bulk,0)>86_400_000L) {
            prefs.edit().putLong(bulk,now).apply()
            try {
                val fresh=withContext(Dispatchers.IO){M3uParser.parse(fetch(p.source)).mapNotNull{permittedChannel(it,allowsHttp(p.source))}}
                val urls=cached.mapTo(HashSet()){it.url}
                for(c in fresh){if(c.url !in urls)continue;val lang=c.language?.takeIf{it.isNotBlank()}?:continue
                    val k=audioKey(c.url);if(evidence.optString(k)!=lang){evidence.put(k,lang);changed=true}}
                if(changed&&persist()){onBatch(true,"Liste ses bilgisi güncellendi.");changed=false}
            } catch(e:kotlinx.coroutines.CancellationException){throw e}
              catch(e:XtreamSource.AccessDeniedException){onBatch(false,"Sağlayıcı erişimi reddetti; kayıtlar korundu.");return}
              catch(e:Exception){bulkStatus="Liste yenilenemedi; eski kayıtlar korundu. "}
        }
        if(!isXtream){onBatch(changed,bulkStatus+"M3U listesindeki açık ses bilgileri kullanıldı.");return}
        val hints=Regex("(?iu)(?:\\btr\\b|türk|turk|yerli|dublaj)")
        // Language labels only prioritize probes; they are never a verification signal.
        val remaining=candidates.filter{c->now-checked.optLong(audioKey(c.url),0)>604_800_000L}
        val priority=remaining.sortedWith(compareByDescending<Channel>{hints.containsMatchIn(it.group)||hints.containsMatchIn(it.name)}
            .thenByDescending{it.logo!=null||it.backdrop!=null}.thenByDescending{it.score?:it.rating?:0.0})
        val batch=priority.take(72-used)

        if(batch.isEmpty()){onBatch(changed,bulkStatus+"Yeni denetlenebilir kayıt yok.");return}
        var done=0;var known=0;var turkish=0;var artwork=0;var errors=0;var denied=false
        onBatch(false,"Ses bilgisi: 0/${batch.size} denetleniyor · ${remaining.size} bekleyen aday")
        for(chunk in batch.chunked(3)){
            if(!alive())return
            used+=chunk.size
            prefs.edit().putInt(counter,used).apply()
            val result=kotlinx.coroutines.coroutineScope {
                chunk.map { c -> async(Dispatchers.IO) {
                    try { Triple(c,XtreamSource.probeAudioDetail(p.source,c),"") }
                    catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(e:XtreamSource.AccessDeniedException){Triple(c,null,"denied")}
                    catch(e:Exception){Triple(c,null,"error")}
                } }.map{it.await()}
            }
            for((c,detail,error) in result){
                done++;val k=audioKey(c.url)
                if(error=="denied"){denied=true;continue};if(error=="error"){errors++;continue}
                checked.put(k,now)
                if(detail!=null){
                    val lang=detail.language
                    if(lang!=null)known++
                    if(TurkishBrowse.isTurkishLanguage(lang))turkish++
                    val prior=evidence.opt(k)
                    val entry=if(prior is JSONObject)JSONObject(prior.toString()) else JSONObject().put("language",prior as? String ?: "")
                    if(lang!=null)entry.put("language",lang)
                    if(!detail.poster.isNullOrBlank())entry.put("poster",detail.poster)
                    if(!detail.backdrop.isNullOrBlank())entry.put("backdrop",detail.backdrop)
                    if(!detail.poster.isNullOrBlank()||!detail.backdrop.isNullOrBlank())artwork++
                    if(entry.toString()!=prior?.toString() && (lang!=null||!detail.poster.isNullOrBlank()||!detail.backdrop.isNullOrBlank())){evidence.put(k,entry);changed=true}
                }
            }
            val persisted=withContext(Dispatchers.IO){persist()}
            onBatch(persisted&&changed,bulkStatus+"Ses bilgisi: $done/${batch.size} denetlendi · $turkish Türkçe · $known açık bilgi · $artwork afiş bilgisi · $errors yanıt hatası"+if(denied)" · erişim reddedildi" else "")
            changed=false
            if(denied||errors>=6)break
            kotlinx.coroutines.delay(180)
        }
    }

    /** HTTP yayın ve afiş (sahip 2026-12-23): HTTP ile girişi seçilen hesapta ve kullanıcının eklediği M3U listelerinde. HTTPS hesapta yalnız HTTPS. */
    private fun allowsHttp(source: String): Boolean =
        if (XtreamSource.isXtream(source)) runCatching { XtreamSource.decode(source).httpApproved }.getOrDefault(false) else true

    private fun permittedChannel(c: Channel, http: Boolean): Channel? = if (Adult.isAdult(c)) null else permitted(c, http)

    private fun permitted(c: Channel, http: Boolean): Channel? {
        fun ok(url: String) = url.startsWith("https://", true) || (http && url.startsWith("http://", true))
        val series = c.url.startsWith(XtreamSource.SERIES_SCHEME)
        if (!series && !ok(c.url)) return null
        return c.copy(logo = c.logo?.takeIf(::ok),
            backdrop = c.backdrop?.takeIf(::ok))
    }

    private fun rawText(p: Playlist): String {
        val f = file(p.id)
        return if (f.exists()) f.readText() else fetch(p.source).also { f.writeText(it) }
    }

    /** Yalnızca Özel Kanallar ekranı için: tüm listelerdeki yetişkin içerik. */
    suspend fun adultChannels(): List<Channel> = withContext(Dispatchers.IO) {
        playlists().filterNot { it.source.startsWith("archive:") }.flatMap { p ->
            val http = allowsHttp(p.source)
            // Diziler burada açılamaz (oynatıcı bölüm ister); yayın kuralı öteki kanallarla aynı
            runCatching { M3uParser.parse(rawText(p)).filter { Adult.isAdult(it) && !it.isSeries }.mapNotNull { permitted(it, http) } }.getOrDefault(emptyList())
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
        val channels = M3uParser.parse(text)
        if (channels.isEmpty()) throw IOException("Güncel listede kanal bulunamadı.")
        file(p.id).writeText(text)
        val updated = p.copy(updatedAt = System.currentTimeMillis(), channelCount = channels.size)
        savePlaylists(playlists().map { if (it.id == p.id) updated else it })
        updated to channels.mapNotNull { permittedChannel(it, allowsHttp(updated.source)) }
    }

    fun delete(p: Playlist) {
        file(p.id).delete()
        savePlaylists(playlists().filterNot { it.id == p.id })
    }

    // ---- Kayıtlı hesaplar ve eski adresler (2026-12-24)
    private fun accountOf(p: Playlist): XtreamSource.Account? =
        (if (XtreamSource.isXtream(p.source)) p.source else XtreamSource.fromM3uUrl(p.source))?.let { runCatching { XtreamSource.decode(it) }.getOrNull() }

    /** Yayın adresinin ait olduğu kayıtlı hesabın adı; adres artık kayıtlı olmayan bir hesaptansa null. */
    fun accountNameOf(streamUrl: String): String? {
        val a = XtreamSource.accountFromStreamUrl(streamUrl) ?: return null
        return playlists().firstOrNull { p -> accountOf(p)?.let { XtreamSource.same(it, a) } == true }?.name
    }

    /**
     * Hesap yenilendiyse (aynı sunucu, yeni kullanıcı adı/şifre) "İzlemeye devam et", Listem, favoriler ve kaldığı yer kayıtları
     * yeni girişe çevrilir ([XtreamSource.rebind]). Hesaplar değişmedikçe hiçbir şey okunmaz. Değişiklik olduysa true.
     */
    fun adoptRenewedAccounts(): Boolean {
        val saved = playlists().mapNotNull(::accountOf).distinct()
        val key = saved.hashCode()
        if (saved.isEmpty() || prefs.getInt("adopted_for", 0) == key) return false
        var changed = false
        fun r(u: String) = XtreamSource.rebind(u, saved).also { if (it != u) changed = true }
        fun fix(o: JSONObject) {
            for (k in listOf("u", "su")) o.optString(k).takeIf { it.isNotBlank() }?.let { o.put(k, r(it)) }
            for (k in listOf("alt", "sa")) o.optJSONArray(k)?.let { a -> o.put(k, JSONArray(List(a.length()) { r(a.getString(it)) })) }
        }
        val e = prefs.edit().putInt("adopted_for", key)
        runCatching {
            for (k in listOf("recent_ch", "my_list")) prefs.getString(k, null)?.let { t ->
                val arr = JSONArray(t); for (i in 0 until arr.length()) fix(arr.getJSONObject(i)); e.putString(k, arr.toString())
            }
            e.putString("recent", recent().map(::r).distinct().joinToString("\n")).putStringSet(KEY_FAVORITES, favorites().map(::r).toSet())
            val old = positions(); val now = JSONObject()
            old.keys().forEach { k -> val n = r(k); if (n == k || !old.has(n)) now.put(n, old.get(k)) }
            if (changed) posPrefs.edit().putString("watch_pos", now.toString()).apply()
        }.onFailure { return false }
        e.apply()
        return changed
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
    }.getOrDefault(emptyList()).filterNot { Adult.isAdult(it) }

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
        var url = start
        repeat(6) {
            // HTTPS ile eklenen liste şifresiz adrese düşürülmez
            if (!URL(url).protocol.equals("https", true) && !start.startsWith("http://", true)) throw IOException("Liste adresi şifresiz (http) bir adrese yönlendiriyor. Bağlantı açılmadı.")
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", USER_AGENT)
            val code = c.responseCode
            if (code in 300..399) {
                val location = c.getHeaderField("Location") ?: throw IOException("Yönlendirme hatası")
                url = URL(URL(url), location).toString()
                c.disconnect()
            } else if (code in 200..299) {
                return c.inputStream
            } else {
                c.disconnect()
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
