package com.iptvplayer.app.data

import android.content.Context
import coil.Coil
import coil.ImageLoader
import okhttp3.CookieJar
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.URI
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Google Play transport boundary: user/password, signed URLs, headers and saved
 * credentials must never be sent in cleartext. Plain HTTP is reserved for
 * explicitly public unauthenticated URLs (no query, userinfo, auth path or custom headers).
 * All redirects and adaptive-stream segment requests are checked again.
 */
internal object PlayTransport {
    class Denied(message: String) : IOException(message)
    private const val HTTPS_REQUIRED = "Hesap bilgileri yalnız HTTPS üzerinden gönderilir. HTTP adresiyle kullanıcı adı ve şifre gönderilmedi. Sağlayıcından HTTPS adresini iste."
    private const val PUBLIC_HTTP_ONLY = "HTTP yalnız şifresiz, herkese açık M3U ve yayın adresleri için kullanılabilir. Kullanıcı bilgileri, erişim anahtarı, özel başlık ya da sorgu içeren bağlantıyı HTTPS olarak ekle."
    private val publicSegment = Regex("[A-Za-z0-9._~-]{1,64}")
    private val credentialNames = Regex("(?i)(user(name)?|pass(word)?|passwd|token|auth(orization)?|session|secret|api[-_]?key|access[-_]?key|signature|bearer|credential|login)([-_.].*)?")
    private val permittedHeaders = setOf("host", "connection", "user-agent", "accept", "accept-encoding", "range", "cache-control", "pragma", "icy-metadata", "if-modified-since", "if-none-match", "if-range")
    private fun parse(raw: String): URI? = runCatching { URI(raw) }.getOrNull()

    fun isPublicHttp(raw: String): Boolean {
        val u = parse(raw) ?: return false
        if (!u.scheme.equals("http", true) || u.host == null || u.rawUserInfo != null ||
            u.rawQuery != null || u.rawFragment != null || u.port !in -1..65535 || u.port == 0) return false
        val path = u.rawPath.orEmpty()
        if (path.length > 180) return false
        val parts = path.split('/').filter(String::isNotEmpty)
        if (parts.any { !publicSegment.matches(it) || it == "." || it == ".." || credentialNames.matches(it) ||
                it.equals("get.php", true) || it.equals("player_api.php", true) ||
                it.matches(Regex("[0-9a-fA-F]{20,}")) || it.matches(Regex("[A-Za-z0-9_-]{32,}")) }) return false
        // Xtream credentials are embedded in /movie|series|live/user/password/id.
        if (parts.indices.any { i -> parts[i].lowercase() in setOf("movie", "series", "live") && parts.size - i >= 4 }) return false
        return true
    }

    fun requirePublicHttp(url: String) {
        if (!isPublicHttp(url)) throw Denied(PUBLIC_HTTP_ONLY)
    }

    fun requireHttpsAccount(raw: String) {
        val u = parse(raw) ?: throw Denied(HTTPS_REQUIRED)
        if (!u.scheme.equals("https", true) || u.host == null || u.rawUserInfo != null ||
            u.rawQuery != null || u.rawFragment != null || u.port !in -1..65535 || u.port == 0)
            throw Denied(HTTPS_REQUIRED)
    }

    fun requireNetworkUrl(raw: String, publicHttp: Boolean = true) {
        val u = parse(raw) ?: throw Denied("Geçersiz bağlantı. Adresi kontrol et.")
        if (u.host == null || u.rawUserInfo != null || u.rawFragment != null || u.port !in -1..65535 || u.port == 0)
            throw Denied("Geçersiz veya kimlik bilgisi içeren bağlantı. Adresi kontrol et.")
        when {
            u.scheme.equals("https", true) -> Unit
            publicHttp && u.scheme.equals("http", true) -> requirePublicHttp(raw)
            else -> throw Denied(HTTPS_REQUIRED)
        }
    }

    fun sameOrigin(a: String, b: String): Boolean = runCatching {
        val x = URL(a); val y = URL(b)
        x.protocol.equals(y.protocol, true) && x.host.equals(y.host, true) && y.userInfo == null &&
            (if (x.port > 0) x.port else x.defaultPort) == (if (y.port > 0) y.port else y.defaultPort)
    }.getOrDefault(false)

    private fun checkRequest(request: okhttp3.Request, original: String?, forbidHttp: Boolean, protectOrigin: Boolean) {
        val raw = request.url.toString()
        requireNetworkUrl(raw, !forbidHttp)
        if (protectOrigin && original != null && !sameOrigin(original, raw))
            throw Denied("Kimlik bilgili yayın başka sunucuya yönlendirildi; bilgiler aktarılmadı.")
        if (!request.url.isHttps) {
            if (request.method !in setOf("GET","HEAD") || request.body != null ||
                request.headers.names().any { it.lowercase() !in permittedHeaders })
                throw Denied(PUBLIC_HTTP_ONLY)
        }
    }

    /**
     * Interceptors run for initial requests and every actual network hop,
     * including HLS/DASH child requests and redirects. No cookies, no auth retry.
     * Cross-protocol redirects are never followed. HTTPS credentials stay in their origin.
     */
    fun mediaClient(original: String): OkHttpClient {
        requireNetworkUrl(original)
        val initial = parse(original) ?: throw Denied("Geçersiz yayın adresi.")
        val forbidHttp = initial.scheme.equals("https", true)
        val protectOrigin = forbidHttp
        val guard = Interceptor { chain ->
            checkRequest(chain.request(), original, forbidHttp, protectOrigin)
            chain.proceed(chain.request())
        }
        return OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES).followRedirects(true).followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(guard).addNetworkInterceptor(guard).build()
    }

    // Coil is also a network client; old cached logo/backdrop URLs cannot bypass
    // the same public-only HTTP gate. Artwork redirects are not needed to send credentials.
    @Volatile private var installed = false
    @Synchronized fun installImageLoader(context: Context) {
        if (installed) return
        val guard = Interceptor { chain ->
            checkRequest(chain.request(), null, false, false)
            chain.proceed(chain.request())
        }
        val client = OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
            .addInterceptor(guard).addNetworkInterceptor(guard).build()
        Coil.setImageLoader(ImageLoader.Builder(context.applicationContext).okHttpClient(client).build())
        installed = true
    }
}
