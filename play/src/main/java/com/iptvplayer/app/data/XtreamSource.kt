package com.iptvplayer.app.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Xtream Codes (player_api.php) hesabı: canlı kanallar, filmler ve diziler.
 * Kaynak biçimi: "xtream:" + base64(sunucu \n kullanıcı \n şifre [\n explicit-http-v1])
 * http:// sunucu yalnız kullanıcı giriş ekranındaki uyarıyı görüp HTTP ile girişi seçtiyse kullanılır (sahip 2026-12-23).
 */
object XtreamSource {
    const val PREFIX = "xtream:"
    const val SERIES_SCHEME = "xtream-series://"

    private const val HTTP_APPROVED = "explicit-http-v1"

    data class Account(val server: String, val user: String, val pass: String, val httpApproved: Boolean = false) {
        val base get() = server.trimEnd('/')
    }

    fun isXtream(source: String) = source.startsWith(PREFIX)

    /** Adresi kullanıcı M3U alanına kendisi yazar; http uyarısı orada gösterilir. "http://sunucu:8080/get.php?username=a&password=b&type=m3u_plus" -> Xtream kaynağı (yoksa null). */
    fun fromM3uUrl(url: String): String? {
        val u = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
        if (u.path?.endsWith("get.php") != true) return null
        val q = (u.rawQuery ?: return null).split('&').associate {
            java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
        }
        val user = q["username"]?.ifBlank { null } ?: return null
        val pass = q["password"]?.ifBlank { null } ?: return null
        if (u.scheme?.lowercase() !in setOf("http", "https") || u.host == null) return null
        val port = if (u.port > 0) ":${u.port}" else ""
        val prefix = u.rawPath.substringBeforeLast("/get.php")
        return encode("${u.scheme}://${u.host}$port$prefix", user, pass, httpApproved = u.scheme.equals("http", true))
    }

    fun encode(server: String, user: String, pass: String, httpApproved: Boolean = false): String {
        var s = server.trim()
        if (!s.contains("://")) s = (if (httpApproved) "http://" else "https://") + s
        // Klavyenin eklediği boşluklar girişi bozuyordu (sahip 2026-12-12)
        val raw = listOf(s.trimEnd('/').substringBefore("/player_api.php").substringBefore("/get.php"), user.trim(), pass.trim())
            .plus(if (httpApproved && s.startsWith("http://", true)) listOf(HTTP_APPROVED) else emptyList()).joinToString("\n")
        return PREFIX + Base64.encodeToString(raw.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
    }

    fun decode(source: String): Account {
        val parts = String(Base64.decode(source.removePrefix(PREFIX), Base64.NO_WRAP or Base64.URL_SAFE)).split("\n")
        val endpoint = java.net.URI(parts[0])
        val httpApproved = endpoint.scheme.equals("http", true) && parts.getOrNull(3) == HTTP_APPROVED
        require((endpoint.scheme.equals("https", true) || httpApproved) && endpoint.host != null && endpoint.userInfo == null && endpoint.rawQuery == null && endpoint.rawFragment == null && endpoint.port in -1..65535 && endpoint.port != 0) {
            "Geçersiz sunucu adresi ya da onaylanmamış HTTP hesabı. HTTPS adresi gir ya da HTTP ile girişi seç."
        }
        return Account(parts[0], parts.getOrElse(1) { "" }, parts.getOrElse(2) { "" }, httpApproved)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // Query encoding and URI path encoding are different: '+' is literal in a path.
    internal fun pathSegment(value: String) = enc(value).replace("+", "%20")
    internal fun decodePathSegment(value: String) = java.net.URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    const val USER_AGENT = "F-TV/1.0 (Android)"
    class AccessDeniedException(message: String) : IOException(message)
    fun isAccessDenied(code: Int) = code in setOf(401, 403, 429, 456, 458, 509)

    private fun api(a: Account, action: String? = null, extra: String = ""): String {
        require(a.base.startsWith("https://", true) || a.httpApproved) { "HTTP hesabı onaylanmamış." }
        val url = "${a.base}/player_api.php?username=${enc(a.user)}&password=${enc(a.pass)}" +
            (action?.let { "&action=$it" } ?: "") + extra
        val text = get(url, USER_AGENT)
        if (text.isBlank()) throw IOException("Sunucu boş yanıt verdi")
        return text
    }

    /** GET; yönlendirmeler izlenir (HttpURLConnection protokol değişince kendisi izlemez). HTTPS hesap şifresiz adrese düşürülmez. */
    private fun get(start: String, ua: String): String {
        var url = start
        repeat(6) {
            if (start.startsWith("https://", true) && !url.startsWith("https://", true))
                throw IOException("Sunucu şifresiz (http) bir adrese yönlendiriyor. HTTP ile girmek istiyorsan adresi http:// ile yaz.")
            val c = URL(url).openConnection() as HttpURLConnection
            if (c is javax.net.ssl.HttpsURLConnection) c.sslSocketFactory = XtreamHttpsEndpoint.modernFactory()
            try {
                c.connectTimeout = 20_000
                c.readTimeout = 120_000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", ua)
                c.setRequestProperty("Accept", "*/*")
                val code = c.responseCode
                if (code in 300..399) {
                    url = URL(URL(url), c.getHeaderField("Location") ?: throw IOException("Yönlendirme adresi yok")).toString()
                    return@repeat
                }
                if (isAccessDenied(code)) throw AccessDeniedException("IPTV sunucusu erişimi reddetti (HTTP $code). Hesabını ve sağlayıcının erişim koşullarını kontrol et.")
                if (code !in 200..299) throw IOException("Sunucu hata döndürdü (HTTP $code)")
                return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Çok fazla yönlendirme")
    }

    /**
     * Film adresinden (…/movie|series|live/kullanıcı/şifre/id.uzantı) hesabın durumu: oynatma reddedilince ekranda gösterilir
     * (sahip 2026-12-14, TV'de HTTP 401). Kullanıcı adı/şifre metne yazılmaz.
     */
    internal fun accountFromStreamUrl(streamUrl: String): Account? = runCatching {
        val u = java.net.URI(streamUrl)
        if (u.scheme?.lowercase() !in setOf("http", "https") || u.host == null) return null
        val parts = u.rawPath.trim('/').split('/')
        val i = parts.size - 4
        if (i < 0 || parts[i] !in setOf("movie", "series", "live")) return null
        val base = "${u.scheme}://${u.host}${if (u.port > 0) ":${u.port}" else ""}" + parts.take(i).joinToString("") { "/$it" }
        Account(base, decodePathSegment(parts[i + 1]), decodePathSegment(parts[i + 2]), httpApproved = u.scheme.equals("http", true))
    }.getOrNull()

    /** Sunucunun hesap için söyledikleri. [accepted] false: kullanıcı adı/şifre tanınmadı. */
    data class AccountInfo(val accepted: Boolean, val status: String = "", val active: Int? = null, val max: Int? = null, val expires: Long? = null) {
        fun expired(now: Long = System.currentTimeMillis()) = status.equals("Expired", true) || (expires != null && expires * 1000 < now)
        val full get() = active != null && max != null && max > 0 && active >= max
        val expiryText get() = expires?.let { java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale("tr")).format(java.util.Date(it * 1000)) }
    }

    /** Hesabın durumu; sunucu hiç yanıt vermezse ya da yanıtı anlaşılmazsa null. */
    fun accountInfo(streamUrl: String): AccountInfo? {
        val a = accountFromStreamUrl(streamUrl) ?: return null
        return runCatching { parseAccount(api(a)) }.getOrNull()
    }

    internal fun parseAccount(json: String): AccountInfo? {
        val o = JSONObject(json).optJSONObject("user_info") ?: return null
        if (!o.has("auth")) return null
        return AccountInfo(o.optInt("auth", 0) == 1, o.optString("status"), o.optString("active_cons").toIntOrNull(),
            o.optString("max_connections").toIntOrNull(), o.optString("exp_date").toLongOrNull()?.takeIf { it > 0 })
    }

    /**
     * Sunucu yayını reddedince (HTTP 401…) ekrana yazılacak sade neden: başlık ve ne yapılacağı (sahip 2026-12-24: TV'de "İzin vermiyor. Neden?").
     * Yalnız sunucunun gerçekten söylediği yazılır. [listName]: bu adresin ait olduğu kayıtlı hesap, null = kayıtlı hesaplarda yok.
     */
    fun explainDenial(info: AccountInfo?, listName: String?, now: Long = System.currentTimeMillis()): Pair<String, String> {
        val which = listName?.let { "“$it” hesabı" } ?: "Bu hesap"
        return when {
            info == null -> "Sunucu bu yayını açmıyor" to "Nedenini de söylemedi. Başka bir film açılıyorsa sorun yalnız bu yayındadır. Hiçbiri açılmıyorsa hesabı sağlayıcına sor."
            !info.accepted && listName == null -> "Bu kart eski bir hesaptan kalma" to "Sunucu o hesabı artık tanımıyor. Filmi aramadan açarsan güncel hesabınla oynar."
            !info.accepted -> "Sunucu bu cihazdaki girişi tanımıyor" to
                "$which kabul edilmedi. Kullanıcı adı ya da şifre değişmiş olabilir. Ayarlar > Listeler ve hesaplar'dan hesabı sil, güncel bilgilerle yeniden ekle."
            info.expired(now) -> "IPTV hesabının süresi dolmuş" to "$which ${info.expiryText?.let { "$it tarihinde" } ?: ""} bitmiş. Sağlayıcından uzat ya da güncel hesabını ekle.".replace("  ", " ")
            info.status.isNotBlank() && !info.status.equals("Active", true) -> "IPTV hesabı kapalı" to "Sunucu $which için “${info.status}” diyor. Sağlayıcına sor."
            info.full -> "Hesap şu an başka yerde açık" to
                "Aynı anda en çok ${info.max} yerde izlenebiliyor, ${info.active} yerde açık. Diğer TV'de ya da telefonda yayını kapat, birkaç dakika sonra tekrar dene."
            else -> "Sunucu bu yayını açmıyor" to "Hesabın geçerli görünüyor ama bu yayına izin verilmedi. Başka bir film açılıyorsa sorun yalnız bu yayındadır."
        }
    }

    /** Aynı hesap mı (sunucu, kullanıcı, şifre). */
    internal fun same(a: Account, b: Account) = a.base.equals(b.base, true) && a.user == b.user && a.pass == b.pass

    /**
     * Hesap yenilenince "İzlemeye devam et", Listem ve kaldığı yer kayıtları eski kullanıcı adı/şifreyi taşımaya devam ediyordu ve
     * sunucu onları reddediyordu (2026-12-24). Adresin hesabı artık kayıtlı değilse ve AYNI sunucuda tek kayıtlı hesap varsa ona çevrilir;
     * başka her durumda adres olduğu gibi kalır.
     */
    fun rebind(url: String, saved: List<Account>): String {
        if (url.startsWith(SERIES_SCHEME)) {
            val rest = url.removePrefix(SERIES_SCHEME)
            val old = runCatching { decode(PREFIX + rest.substringBeforeLast('/')) }.getOrNull() ?: return url
            val now = successor(old, saved) ?: return url
            return SERIES_SCHEME + encode(now.server, now.user, now.pass, httpApproved = now.httpApproved).removePrefix(PREFIX) + "/" + rest.substringAfterLast('/')
        }
        val old = accountFromStreamUrl(url) ?: return url
        val now = successor(old, saved) ?: return url
        val parts = url.substringBefore('?').split('/')
        return "${now.base}/${parts[parts.size - 4]}/${pathSegment(now.user)}/${pathSegment(now.pass)}/${parts.last()}" +
            (if ('?' in url) "?" + url.substringAfter('?') else "")
    }

    private fun successor(old: Account, saved: List<Account>): Account? =
        if (saved.any { same(it, old) }) null else saved.filter { it.base.equals(old.base, true) }.distinct().singleOrNull()

    private fun arr(text: String): JSONArray = runCatching { JSONArray(text) }.getOrElse { JSONArray() }

    private fun categories(a: Account, action: String): Map<String, String> {
        val c = arr(api(a, action))
        return (0 until c.length()).associate { c.getJSONObject(it).let { o -> o.optString("category_id") to o.optString("category_name") } }
    }

    // Only audio/language fields: never infer sound from localized titles, subtitles or country.
    private fun languageValues(value: Any?): List<String> = when (value) {
        is String -> listOf(value)
        is JSONArray -> (0 until value.length()).flatMap { languageValues(value.opt(it)) }
        is JSONObject -> listOf("language", "lang", "code", "iso_639_1", "iso_639_2", "audio_language")
            .flatMap { languageValues(value.opt(it)) } +
            languageValues(value.optJSONObject("tags")?.opt("language"))
        else -> emptyList()
    }

    private fun metadataLanguage(o: JSONObject, group: String): String? {
        val keys = listOf("audio_language", "audio_languages", "audio_tracks", "audio")
        fun fields(names: List<String>) = (names.flatMap { languageValues(o.opt(it)) } +
            names.flatMap { languageValues(o.optJSONObject("info")?.opt(it)) })
            .filter { it.isNotBlank() && it != "null" }
        val fields = fields(keys).ifEmpty { fields(listOf("language")) }
        return TurkishBrowse.providerLanguage(fields.filter { it.isNotBlank() && it != "null" }
            .joinToString(",").ifBlank { null }, o.optString("name"), group)
    }

    /** Audio-specific fields from the provider's detail API, never title/translation/subtitle metadata.
     * Some panels send indexed audio objects or ffprobe-like streams. */
    internal fun explicitDetailAudio(o: JSONObject): String? {
        val found = ArrayList<String>()
        fun tracks(v: Any?, depth: Int = 0) {
            if (depth > 5) return
            when (v) {
                is String -> found += v
                is JSONArray -> for(i in 0 until minOf(v.length(), 128)) tracks(v.opt(i),depth+1)
                is JSONObject -> {
                    val type=v.optString("codec_type").ifBlank{v.optString("type")}
                    if(type.equals("subtitle",true)||type.equals("video",true))return
                    for (key in listOf("language","lang","code","iso_639_1","iso_639_2","audio_language"))
                        if(v.has(key)) found += languageValues(v.opt(key))
                    v.optJSONObject("tags")?.opt("language")?.let { found += languageValues(it) }
                    for(key in v.keys().asSequence().take(128))
                        if(key.all(Char::isDigit) || key in listOf("tracks","languages","streams","audio","audio_tracks"))
                            tracks(v.opt(key),depth+1)
                }
            }
        }
        fun scan(container: JSONObject?) {
            if(container==null)return
            for(k in listOf("audio_language","audio_languages","audio_tracks","audio")) tracks(container.opt(k))
            container.optJSONArray("streams")?.let { streams ->
                for(i in 0 until minOf(streams.length(),128)) streams.optJSONObject(i)?.let { stream ->
                    if(stream.optString("codec_type").equals("audio",true) || stream.optString("type").equals("audio",true))
                        tracks(stream)
                }
            }
        }
        scan(o); for(k in listOf("info","movie_data","metadata","media","media_info","ffprobe")) scan(o.optJSONObject(k))
        if(found.any(TurkishBrowse::isTurkishLanguage)) return "tr"
        val known=found.flatMap{it.split(',',';','|','/','+','‚')}.map{it.trim().lowercase(java.util.Locale.ROOT)}
            .filter { it in setOf("en","eng","english","de","deu","ger","german","fr","fra","fre","french","es","spa","spanish","it","ita","italian","ru","rus","russian","ar","ara","arabic","ja","jpn","ko","kor","zh","zho","chi","pt","por","hi","hin","fa","fas","per","az","aze","nl","nld","dut","pl","pol","el","ell","gre") }
        return known.distinct().joinToString(",").ifBlank { null }
    }

    /** Exact saved account and exact ID; metadata endpoint only. No film URL ever opened. */
    internal data class AudioDetail(val language:String?,val poster:String?,val backdrop:String?)
    internal fun probeAudio(source:String,c:Channel):String? = probeAudioDetail(source,c)?.language
    internal fun probeAudioDetail(source:String,c:Channel):AudioDetail? {
        if (!isXtream(source)) return null
        val a=decode(source)
        val series=c.url.startsWith(SERIES_SCHEME)
        val id:String
        if(series) {
            val rest=c.url.removePrefix(SERIES_SCHEME)
            val owner=runCatching { decode(PREFIX+rest.substringBeforeLast('/')) }.getOrNull()?:return null
            if(!same(owner,a))return null
            id=rest.substringAfterLast('/')
        } else {
            val owner=accountFromStreamUrl(c.url)?:return null
            if(!same(owner,a)||!java.net.URI(c.url).rawPath.contains("/movie/"))return null
            id=java.net.URI(c.url).rawPath.substringAfterLast('/').substringBefore('.')
        }
        if(id.isBlank()||id.length>20||!id.all(Char::isDigit))return null
        val action=if(series)"get_series_info" else "get_vod_info"
        val idKey=if(series)"series_id" else "vod_id"
        val endpoint=URL("${a.base}/player_api.php?username=${enc(a.user)}&password=${enc(a.pass)}&action=$action&$idKey=${enc(id)}")
        val conn=endpoint.openConnection() as HttpURLConnection
        try {
            if(conn is javax.net.ssl.HttpsURLConnection)conn.sslSocketFactory=XtreamHttpsEndpoint.modernFactory()
            conn.instanceFollowRedirects=false;conn.connectTimeout=5_000;conn.readTimeout=7_000
            conn.setRequestProperty("User-Agent",USER_AGENT);conn.setRequestProperty("Accept","application/json")
            val code=conn.responseCode
            if(isAccessDenied(code))throw AccessDeniedException("Ses bilgisi isteği reddedildi")
            if(code !in 200..299)throw IOException("Ses bilgisi yanıtı mevcut değil")
            val out=java.io.ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf=ByteArray(8192)
                while(true){val n=input.read(buf);if(n<0)break;if(out.size()+n>2_000_000)throw IOException("Ses bilgisi yanıtı çok büyük");out.write(buf,0,n)}
            }
            val detail=JSONObject(out.toString("UTF-8"))
            // Only explicit series-level audio or all listed episodes with confirmed Turkish audio.
            var language=explicitDetailAudio(detail)
            if(series && language==null) {
                val episodes=detail.optJSONObject("episodes")?:JSONObject()
                var total=0;var turkish=0
                for(key in episodes.keys().asSequence().take(100)) {
                    val season=episodes.optJSONArray(key)?:continue
                    for(i in 0 until season.length()){total++;if(explicitDetailAudio(season.optJSONObject(i)?:continue)=="tr")turkish++}
                }
                if(total>0&&total==turkish)language="tr"
            }
            // Exact provider artwork for this stream only. No artwork or stream is requested here.
            fun artwork(raw:Any?):String? {
                val value=when(raw){ is String->raw; is JSONArray->raw.optString(0); else->"" }
                val uri=runCatching{java.net.URI(value)}.getOrNull()?:return null
                return value.takeIf{it.length<=2048 && uri.host!=null && uri.userInfo==null &&
                    (uri.scheme.equals("https",true) || (a.base.startsWith("http://",true)&&uri.scheme.equals("http",true)))}
            }
            val info=detail.optJSONObject("info")?:detail
            val poster=listOf("movie_image","cover_big","cover","stream_icon","poster").firstNotNullOfOrNull{artwork(info.opt(it))}
            val backdrop=listOf("backdrop_path","backdrop","fanart").firstNotNullOfOrNull{artwork(info.opt(it))}
            return AudioDetail(language,poster,backdrop)
        } finally { conn.disconnect() }
    }

    private fun clean(s: String) = s.replace('"', '\'').replace(',', '‚').replace('\n', ' ').trim()

    /** Hesabı doğrular, tüm içeriği tek M3U metnine çevirir (kind="live|movie|series"). */
    fun buildM3u(source: String): String {
        val a = decode(source)
        // Gerçek neden gösterilir (sahip 2026-12-12: yalnız "bağlanılamadı" yazıyordu)
        val text = try { api(a) } catch (e: java.net.UnknownHostException) {
            throw IOException("Sunucu adresi bulunamadı: ${a.base}. Adresi kontrol et.")
        } catch (e: java.net.SocketTimeoutException) {
            throw IOException("Sunucu yanıt vermedi (zaman aşımı): ${a.base}")
        } catch (e: java.net.ConnectException) {
            throw IOException("Sunucuya bağlanılamadı: ${a.base} (port kapalı ya da sunucu kapalı)")
        } catch (e: AccessDeniedException) { throw e
        } catch (e: IOException) {
            throw IOException("${e.message ?: "Bağlantı hatası"} — ${a.base}")
        }
        val info = runCatching { JSONObject(text) }.getOrNull()
            ?: throw IOException("Sunucu IPTV yanıtı vermedi (${text.take(80).replace('\n', ' ')}). Adres ya da port yanlış olabilir.")
        val auth = info.optJSONObject("user_info")?.optInt("auth", 0) ?: 0
        if (auth != 1) throw AccessDeniedException("IPTV sunucusu bu hesaba giriş izni vermedi. Kullanıcı bilgilerini ve aboneliğini kontrol et.")

        val sb = StringBuilder("#EXTM3U\n")
        // Canlı kanallar
        runCatching {
            val cats = categories(a, "get_live_categories")
            val live = arr(api(a, "get_live_streams"))
            for (i in 0 until live.length()) {
                val o = live.getJSONObject(i)
                val id = o.optString("stream_id")
                val g = "Canlı • " + (cats[o.optString("category_id")] ?: "Diğer")
                sb.append("#EXTINF:-1 kind=\"live\" tvg-id=\"${clean(o.optString("epg_channel_id"))}\" tvg-logo=\"${clean(o.optString("stream_icon"))}\" group-title=\"${clean(g)}\",${clean(o.optString("name"))}\n")
                sb.append("${a.base}/live/${pathSegment(a.user)}/${pathSegment(a.pass)}/$id.ts\n")
            }
        }
        // Filmler
        runCatching {
            val cats = categories(a, "get_vod_categories")
            val vod = arr(api(a, "get_vod_streams"))
            for (i in 0 until vod.length()) {
                val o = vod.getJSONObject(i)
                val id = o.optString("stream_id")
                val ext = o.optString("container_extension").ifBlank { "mp4" }
                val g = "Film • " + (cats[o.optString("category_id")] ?: "Diğer")
                val rating = o.optString("rating_5based").toDoubleOrNull()?.takeIf { it > 0 }
                val year = Regex("(19|20)\\d{2}").find(o.optString("name"))?.value
                val attrs = StringBuilder(" kind=\"movie\" tvg-logo=\"${clean(o.optString("stream_icon"))}\" group-title=\"${clean(g)}\"")
                metadataLanguage(o, g)?.let { attrs.append(" language=\"${clean(it)}\"") }
                rating?.let { attrs.append(" rating=\"$it\"") }
                year?.let { attrs.append(" year=\"$it\"") }
                sb.append("#EXTINF:-1").append(attrs).append(",").append(clean(o.optString("name"))).append('\n')
                sb.append("${a.base}/movie/${pathSegment(a.user)}/${pathSegment(a.pass)}/$id.$ext\n")
            }
        }
        // Diziler (bölümler detay sayfasında yüklenir)
        runCatching {
            val cats = categories(a, "get_series_categories")
            val ser = arr(api(a, "get_series"))
            for (i in 0 until ser.length()) {
                val o = ser.getJSONObject(i)
                val g = "Dizi • " + (cats[o.optString("category_id")] ?: "Diğer")
                val rating = o.optString("rating_5based").toDoubleOrNull()?.takeIf { it > 0 }
                val year = o.optString("releaseDate").take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
                val attrs = StringBuilder(" kind=\"series\" tvg-logo=\"${clean(o.optString("cover"))}\" group-title=\"${clean(g)}\"")
                metadataLanguage(o, g)?.let { attrs.append(" language=\"${clean(it)}\"") }
                rating?.let { attrs.append(" rating=\"$it\"") }
                year?.let { attrs.append(" year=\"$it\"") }
                o.optString("plot").takeIf { it.length > 10 }?.let { attrs.append(" desc=\"${clean(it).take(240)}\"") }
                sb.append("#EXTINF:-1").append(attrs).append(",").append(clean(o.optString("name"))).append('\n')
                sb.append(SERIES_SCHEME).append(source.removePrefix(PREFIX)).append('/').append(o.optString("series_id")).append('\n')
            }
        }
        if (sb.count { it == '\n' } <= 1) throw IOException("Hesapta içerik bulunamadı.")
        return sb.toString()
    }

    /** xtream-series://<hesap>/<id> -> sezon sezon bölümler */
    fun episodes(url: String, seriesName: String): List<Channel> {
        val rest = url.removePrefix(SERIES_SCHEME)
        val a = decode(PREFIX + rest.substringBeforeLast('/'))
        val id = rest.substringAfterLast('/')
        val o = JSONObject(api(a, "get_series_info", "&series_id=${enc(id)}"))
        val cover = o.optJSONObject("info")?.optString("cover")?.ifBlank { null }
        val out = ArrayList<Channel>()
        // Paneller bölümleri iki biçimde verir: {"1":[...],"2":[...]} ya da [[...],[...]]
        val seasons: List<Pair<String, JSONArray>> = o.optJSONObject("episodes")?.let { eps ->
            eps.keys().asSequence().sortedBy { it.toIntOrNull() ?: 0 }.mapNotNull { k -> eps.optJSONArray(k)?.let { k to it } }.toList()
        } ?: o.optJSONArray("episodes")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val inner = arr.optJSONArray(i) ?: return@mapNotNull null
                (inner.optJSONObject(0)?.optString("season")?.ifBlank { null } ?: "${i + 1}") to inner
            }
        } ?: return emptyList()
        seasons.forEach { (season, list) ->
            // Bölümler numara sırasıyla (bazı paneller sondan başa veriyor; Sonraki bölüm doğru bölümü açsın)
            val order = (0 until list.length()).sortedBy { list.optJSONObject(it)?.optString("episode_num")?.toIntOrNull() ?: (it + 1) }
            for (i in order) {
                val e = list.getJSONObject(i)
                val ext = e.optString("container_extension").ifBlank { "mp4" }
                val num = e.optString("episode_num").ifBlank { "${i + 1}" }
                val title = e.optString("title").ifBlank { "$seriesName $num" }
                val ei = e.optJSONObject("info")
                // Netflix gibi: bölümün özeti ve süresi de gösterilir
                val secs = ei?.optInt("duration_secs", 0)?.takeIf { it > 0 }
                    ?: ei?.optString("duration")?.split(":")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }?.let { it[0] * 3600 + it[1] * 60 + it[2] }
                out += Channel(
                    description = ei?.optString("plot")?.ifBlank { null },
                    runtime = secs?.let { (it + 30) / 60 }?.takeIf { it > 0 },
                    name = "$num. Bölüm: " + title.replace(Regex("(?i)^.*?S\\d+\\s*E\\d+\\s*[-–:]?\\s*"), "").ifBlank { title },
                    url = "${a.base}/series/${pathSegment(a.user)}/${pathSegment(a.pass)}/${e.optString("id")}.$ext",
                    group = "$season. Sezon",
                    logo = e.optJSONObject("info")?.optString("movie_image")?.ifBlank { null } ?: cover,
                )
            }
        }
        return out
    }
}
