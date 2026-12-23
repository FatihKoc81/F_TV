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
        val port = if (u.port > 0) ":${u.port}" else ""
        return encode("${u.scheme}://${u.host}$port", user, pass, httpApproved = u.scheme.equals("http", true))
    }

    fun encode(server: String, user: String, pass: String, httpApproved: Boolean = false): String {
        var s = server.trim()
        if (!s.contains("://")) s = "https://$s"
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

    /** Aynı protokol, sunucu ve port: hesap bilgisi başka adrese taşınmaz. */
    fun sameOrigin(a: String, b: String): Boolean = runCatching {
        val x = URL(a); val y = URL(b)
        x.protocol.equals(y.protocol, true) && x.host.equals(y.host, true) && y.userInfo == null &&
            (if (x.port > 0) x.port else x.defaultPort) == (if (y.port > 0) y.port else y.defaultPort)
    }.getOrDefault(false)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // Bazı paneller tanımadıkları tarayıcı kimliğini engeller: sırayla yaygın IPTV oynatıcılarının kimlikleri denenir
    val AGENTS = listOf("F-TV", PlaylistStore.USER_AGENT)
    /** Sunucunun kabul ettiği son kimlik (oynatıcı da önce bunu kullanır). */
    @Volatile var agent: String? = null

    private fun api(a: Account, action: String? = null, extra: String = ""): String {
        require(a.base.startsWith("https://", true) || a.httpApproved) { "HTTP hesabı onaylanmamış." }
        val url = "${a.base}/player_api.php?username=${enc(a.user)}&password=${enc(a.pass)}" +
            (action?.let { "&action=$it" } ?: "") + extra
        var last: Exception? = null
        for (ua in listOfNotNull(agent) + AGENTS.filter { it != agent }) {
            try {
                val text = get(url, ua)
                if (text.isNotBlank()) { agent = ua; return text }
                last = IOException("Sunucu boş yanıt verdi")
            } catch (e: OtherServer) {
                throw e
            } catch (e: IOException) {
                last = e
                if (e.message?.startsWith("Kullanıcı adı") == true) throw e
            }
        }
        throw last ?: IOException("Sunucuya bağlanılamadı")
    }

    private class OtherServer(message: String) : IOException(message)

    /** GET; yalnız aynı sunucudaki yönlendirme izlenir. */
    private fun get(start: String, ua: String): String {
        var url = start
        repeat(6) {
            if (!sameOrigin(start, url)) {
                val u = URL(url)
                throw OtherServer("Sunucu başka bir adrese yönlendiriyor: ${u.protocol}://${u.host}${if (u.port > 0) ":${u.port}" else ""}. Bilgilerin oraya gönderilmedi; doğru adres buysa girişe bunu yaz.")
            }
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
                if (code == 401) throw IOException("Kullanıcı adı ya da şifre hatalı.")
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
    fun accountStatus(streamUrl: String): String? = runCatching {
        val u = URL(streamUrl)
        val parts = u.path.trim('/').split('/')
        val i = parts.indexOfFirst { it == "movie" || it == "series" || it == "live" }
        if (i < 0 || parts.size < i + 4) return null
        val dec = { v: String -> java.net.URLDecoder.decode(v, "UTF-8") }
        val base = "${u.protocol}://${u.host}${if (u.port > 0) ":${u.port}" else ""}" + parts.take(i).joinToString("") { "/$it" }
        val info = JSONObject(api(Account(base, dec(parts[i + 1]), dec(parts[i + 2]), httpApproved = u.protocol.equals("http", true)))).optJSONObject("user_info") ?: return null
        val active = info.optString("active_cons").ifBlank { "?" }
        val max = info.optString("max_connections").ifBlank { "?" }
        val exp = info.optString("exp_date").toLongOrNull()?.let { java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale("tr")).format(java.util.Date(it * 1000)) }
        buildString {
            append("Hesap: ").append(if (info.optInt("auth", 0) == 1) info.optString("status").ifBlank { "Active" }.let { if (it.equals("active", true)) "Active" else it } else "giriş reddedildi")
            append(" · bağlantı ").append(active).append("/").append(max)
            exp?.let { append(" · bitiş ").append(it) }
            if (active.toIntOrNull() != null && active == max) append("\nBağlantı sınırı dolu: başka bir uygulama/cihaz bu hesabı kullanıyor.")
        }
    }.getOrNull()

    private fun arr(text: String): JSONArray = runCatching { JSONArray(text) }.getOrElse { JSONArray() }

    private fun categories(a: Account, action: String): Map<String, String> {
        val c = arr(api(a, action))
        return (0 until c.length()).associate { c.getJSONObject(it).let { o -> o.optString("category_id") to o.optString("category_name") } }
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
        } catch (e: IOException) {
            throw IOException("${e.message ?: "Bağlantı hatası"} — ${a.base}")
        }
        val info = runCatching { JSONObject(text) }.getOrNull()
            ?: throw IOException("Sunucu IPTV yanıtı vermedi (${text.take(80).replace('\n', ' ')}). Adres ya da port yanlış olabilir.")
        val auth = info.optJSONObject("user_info")?.optInt("auth", 0) ?: 0
        if (auth != 1) throw IOException("Giriş başarısız: kullanıcı adı ya da şifre hatalı veya abonelik bitmiş.")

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
                sb.append("${a.base}/live/${enc(a.user)}/${enc(a.pass)}/$id.ts\n")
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
                rating?.let { attrs.append(" rating=\"$it\"") }
                year?.let { attrs.append(" year=\"$it\"") }
                sb.append("#EXTINF:-1").append(attrs).append(",").append(clean(o.optString("name"))).append('\n')
                sb.append("${a.base}/movie/${enc(a.user)}/${enc(a.pass)}/$id.$ext\n")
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
                    url = "${a.base}/series/${enc(a.user)}/${enc(a.pass)}/${e.optString("id")}.$ext",
                    group = "$season. Sezon",
                    logo = e.optJSONObject("info")?.optString("movie_image")?.ifBlank { null } ?: cover,
                )
            }
        }
        return out
    }
}
