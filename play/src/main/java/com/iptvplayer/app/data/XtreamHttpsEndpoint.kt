package com.iptvplayer.app.data

import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.SSLSocket
import java.net.Socket
import java.net.InetAddress
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Resolve only HTTPS at the explicitly supplied host and port. Never rewrite
 * the user-entered address, never drop an explicit port, and never probe with credentials. */
internal object XtreamHttpsEndpoint {
    fun candidates(input: String): List<String> {
        val trimmed = input.trim()
        require(trimmed.isNotEmpty()) { "Sunucu adresi gerekli." }
        val parsed = runCatching { URI(if (trimmed.contains("://")) trimmed else "https://$trimmed") }.getOrNull()
        require(parsed != null && (parsed.scheme.equals("https", true) || parsed.scheme.equals("http", true))
            && parsed.host != null && parsed.userInfo == null && parsed.rawQuery == null && parsed.rawFragment == null
            && parsed.port in -1..65535 && parsed.port != 0) {
            "Sunucu adresini kullanıcı adı veya şifre eklemeden gir."
        }
        val path = parsed.rawPath.orEmpty().trimEnd('/').removeSuffix("/player_api.php").removeSuffix("/get.php")
        val host = parsed.host
        val authority = if (host.contains(':') && !host.startsWith('[')) "[$host]" else host
        // Even explicit :443 is preserved. A typed :8080 can never silently become :443.
        val port = if (parsed.port > 0) ":${parsed.port}" else ""
        return listOf("https://$authority$port$path")
    }

    enum class ApiStatus { CONFIRMED, AUTH_REQUIRED_UNKNOWN, NOT_XTREAM }
    data class Verification(val endpoint: String, val status: ApiStatus, val alternate: Boolean)

    /** A distinct default-port alternative may be suggested only after a real
     * Xtream response. The user must explicitly approve it; the entered URL stays untouched. */
    fun inspect(input: String, probe: (String) -> ApiStatus = ::probeXtreamApi): Verification? {
        val original = candidates(input).single()
        val status = probe(original)
        if (status != ApiStatus.NOT_XTREAM) return Verification(original, status, false)
        val supplied = URI(if (input.trim().contains("://")) input.trim() else "https://${input.trim()}")
        if (supplied.scheme.equals("http", true) && supplied.port > 0 && supplied.port != 443) {
            val parsed = URI(original)
            val other = URI("https", null, parsed.host, 443, parsed.path, null, null).toString()
            if (probe(other) == ApiStatus.CONFIRMED) return Verification(other, ApiStatus.CONFIRMED, true)
        }
        return null
    }

    fun find(input: String, apiProbe: (String) -> Boolean = { probeXtreamApi(it) == ApiStatus.CONFIRMED }): String? =
        candidates(input).firstOrNull(apiProbe)

    /** Keep Android trust/hostname verification while permitting only TLS1.2+. */
    internal fun modernFactory(): SSLSocketFactory {
        val delegate = HttpsURLConnection.getDefaultSSLSocketFactory()
        fun modern(socket: Socket): Socket {
            val ssl = socket as SSLSocket
            ssl.enabledProtocols = ssl.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
            return ssl
        }
        return object : SSLSocketFactory() {
            override fun getDefaultCipherSuites() = delegate.defaultCipherSuites
            override fun getSupportedCipherSuites() = delegate.supportedCipherSuites
            override fun createSocket() = modern(delegate.createSocket())
            override fun createSocket(s: Socket, host: String, port: Int, close: Boolean) = modern(delegate.createSocket(s, host, port, close))
            override fun createSocket(host: String, port: Int) = modern(delegate.createSocket(host, port))
            override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int) = modern(delegate.createSocket(host, port, local, localPort))
            override fun createSocket(host: InetAddress, port: Int) = modern(delegate.createSocket(host, port))
            override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int) = modern(delegate.createSocket(host, port, local, localPort))
        }
    }

    /** TLS certificate + hostname validation is provided by Android's default
     * HttpsURLConnection. Reject redirects and generic web pages; only accept
     * an anonymous Xtream-shaped response. Auth is still not validated here. */
    private fun probeXtreamApi(endpoint: String): ApiStatus = runCatching {
        val c = URL(endpoint.trimEnd('/') + "/player_api.php").openConnection() as HttpsURLConnection
        try {
            c.sslSocketFactory = modernFactory()
            c.instanceFollowRedirects = false
            c.connectTimeout = 5_000
            c.readTimeout = 5_000
            c.requestMethod = "GET"
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("User-Agent", "F-TV")
            val status = c.responseCode
            if (status !in 200..299 && status != 401 && status != 403) return ApiStatus.NOT_XTREAM
            val needsAuth = status == 401 || status == 403
            val stream = if (status in 200..299) c.inputStream else c.errorStream ?: return ApiStatus.AUTH_REQUIRED_UNKNOWN
            val output = ByteArrayOutputStream()
            stream.use { input ->
                val buffer = ByteArray(4096)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (output.size() + n > 65536) return ApiStatus.NOT_XTREAM
                    output.write(buffer, 0, n)
                }
            }
            val user = runCatching { JSONObject(output.toString("UTF-8")).optJSONObject("user_info") }.getOrNull()
            if (user == null) return if (needsAuth) ApiStatus.AUTH_REQUIRED_UNKNOWN else ApiStatus.NOT_XTREAM
            // Missing, unrelated or malformed JSON is not an Xtream API.
            if (user.optInt("auth", -1) in 0..1) ApiStatus.CONFIRMED else ApiStatus.NOT_XTREAM
        } finally { c.disconnect() }
    }.getOrDefault(ApiStatus.NOT_XTREAM)
}
