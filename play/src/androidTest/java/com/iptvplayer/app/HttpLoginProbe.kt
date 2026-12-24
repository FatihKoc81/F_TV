package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.exoplayer.ExoPlayer
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.PlaylistStore
import com.iptvplayer.app.data.XtreamSource
import com.iptvplayer.app.player.PlayerActivity
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.URLDecoder
import java.security.KeyStore
import java.util.concurrent.ConcurrentLinkedQueue
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/** Synthetic loopback transport integration. All accounts/media are invented.
 * Debug-only CA permits Android/OkHttp TLS verification; no trust bypass in release. */
class HttpLoginProbe : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    private fun say(text: String) = sendStatus(2, Bundle().apply { putString("stream", text + "\n") })
    private data class Request(val target: String, val headers: List<String>)
    private data class Response(val status: String, val type: String, val body: ByteArray, val location: String? = null)
    private val plainRequests = ConcurrentLinkedQueue<Request>()
    private val tlsRequests = ConcurrentLinkedQueue<Request>()
    private val user = "fixture +user"
    private val password = "fixture /+?pass"
    private val userPath = "fixture%20%2Buser"
    private val passwordPath = "fixture%20%2F%2B%3Fpass"
    private val urlUser = "fixture+%2Buser"
    private val urlPassword = "fixture+%2F%2B%3Fpass"
    private val media by lazy { context.assets.open("fixture-silent.mp4").use { it.readBytes() } }
    private val local = InetAddress.getByName("127.0.0.1")
    private fun decode(s: String) = URLDecoder.decode(s, "UTF-8")
    private fun query(target: String) = URI(target).rawQuery.orEmpty().split('&').filter { it.contains('=') }
        .associate { decode(it.substringBefore('=')) to decode(it.substringAfter('=')) }
    private fun json(body: String) = Response("200 OK", "application/json", body.toByteArray())
    private fun forbidden() = Response("401 Unauthorized", "text/plain", ByteArray(0))
    private fun serve(server: ServerSocket, history: ConcurrentLinkedQueue<Request>, response: (Request) -> Response) = Thread {
        while (!server.isClosed) {
            val socket = try { server.accept() } catch (_: Exception) { break }
            Thread { runCatching { socket.use {
                socket.soTimeout = 10000
                val reader = socket.getInputStream().bufferedReader()
                val line = reader.readLine() ?: return@use
                if (!line.startsWith("GET ") && !line.startsWith("HEAD ")) return@use
                val target = line.split(' ').getOrNull(1) ?: return@use
                val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                val req = Request(target, headers)
                history.add(req)
                val reply = response(req)
                val range = headers.firstOrNull { it.startsWith("Range: bytes=", true) }
                    ?.substringAfter('=')
                val from = range?.substringBefore('-')?.toIntOrNull()
                val to = range?.substringAfter('-')?.toIntOrNull() ?: (reply.body.size - 1)
                val ranged = reply.status == "200 OK" && reply.type == "video/mp4" && from != null &&
                    from >= 0 && from < reply.body.size && to >= from
                val body = if (ranged) reply.body.copyOfRange(from!!, minOf(to + 1, reply.body.size)) else reply.body
                val status = if (ranged) "206 Partial Content" else reply.status
                val contentRange = if (ranged) "Content-Range: bytes $from-${from!!+body.size-1}/${reply.body.size}\r\n" else ""
                val location = reply.location?.let { "Location: $it\r\n" } ?: ""
                socket.getOutputStream().apply {
                    write("HTTP/1.1 $status\r\nContent-Type: ${reply.type}\r\nAccept-Ranges: bytes\r\n$contentRange${location}Content-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    if (!line.startsWith("HEAD ")) write(body)
                    flush()
                }
            } } }.apply { isDaemon = true }.start()
        }
    }.apply { isDaemon = true; start() }

    private fun <T: Any> wait(what: String, ms: Long = 30_000, probe: () -> T?): T {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            probe()?.let { return it }
            SystemClock.sleep(200)
        }
        error("$what did not complete")
    }
    private fun shot(name: String) {
        val s = uiAutomation.takeScreenshot() ?: return
        File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")), "ftv-fixture-$name.png").outputStream().use {
            s.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        s.recycle()
    }
    private fun launch(activity: MainActivity, ch: Channel): Activity {
        val monitor = addMonitor(PlayerActivity::class.java.name, null, false)
        runOnMainSync { PlayerActivity.start(activity, listOf(ch), 0) }
        val screen = requireNotNull(waitForMonitorWithTimeout(monitor, 12_000)) { "Player did not launch" }
        removeMonitor(monitor)
        return screen
    }
    private val playerField = PlayerActivity::class.java.getDeclaredField("player").apply { isAccessible = true }
    private val infoField = PlayerActivity::class.java.getDeclaredField("info").apply { isAccessible = true }
    private fun play(activity: MainActivity, ch: Channel) {
        val screen = launch(activity, ch)
        var state = ""
        try {
            wait("real local MP4 played", 45_000) {
                var ok = false
                runOnMainSync {
                    val player = playerField.get(screen) as? ExoPlayer
                    state = "state=${player?.playbackState}, position=${player?.currentPosition}, error=${player?.playerError?.errorCodeName}"
                    ok = player?.isPlaying == true && player.currentPosition > 500
                }
                if (ok) true else null
            }
        } catch (e: Exception) { error("Local media not playable: $state") }
        finally { runOnMainSync { screen.finish() }; waitForIdleSync(); SystemClock.sleep(400) }
    }
    private fun denyMedia(activity: MainActivity, ch: Channel, expected: String? = null) {
        val screen = launch(activity, ch)
        try {
            wait("media denial displayed", 20_000) {
                var shown = false
                runOnMainSync {
                    val p = playerField.get(screen) as? ExoPlayer
                    val info = (infoField.get(screen) as? android.widget.TextView)?.text?.toString().orEmpty()
                    shown = (p?.playerError != null || info.isNotBlank()) && p?.isPlaying != true &&
                        (expected == null || info.contains(expected) || p?.playerError?.cause?.message.orEmpty().contains(expected))
                }
                if (shown) true else null
            }
            SystemClock.sleep(22000) // prior watchdog/retry used 15 and 20 seconds
            runOnMainSync { check((playerField.get(screen) as? ExoPlayer)?.isPlaying != true) }
        } finally { runOnMainSync { screen.finish() }; waitForIdleSync(); SystemClock.sleep(400) }
    }

    override fun onStart() {
        val plain = ServerSocket(0, 16, local)
        val fixturePassword = "fixture-only-password".toCharArray()
        val ks = KeyStore.getInstance("PKCS12")
        context.assets.open("fixture-tls.p12").use { ks.load(it, fixturePassword) }
        val km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, fixturePassword) }
        val trust = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null); setCertificateEntry("fixture", ks.getCertificate("fixture")) }
        val tm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trust) }
        val tls = SSLContext.getInstance("TLSv1.2").apply { init(km.keyManagers, tm.trustManagers, null) }
        val client = SSLContext.getInstance("TLSv1.2").apply { init(null, tm.trustManagers, null) }
        val tlsServer = tls.serverSocketFactory.createServerSocket(0, 16, local)
        val http = "http://127.0.0.1:${plain.localPort}"
        val https = "https://localhost:${tlsServer.localPort}/provider"
        val original = HttpsURLConnection.getDefaultSSLSocketFactory()
        HttpsURLConnection.setDefaultSSLSocketFactory(client.socketFactory)
        val route = "/provider/movie/$userPath/$passwordPath"
        val pThread = serve(plain, plainRequests) { req ->
            when (URI(req.target).rawPath) {
                "/public/list.m3u" -> Response("200 OK", "audio/x-mpegurl",
                    "#EXTM3U\n#EXTINF:-1,Fixture Public\n$http/public/video.mp4\n".toByteArray())
                "/public/video.mp4" -> Response("200 OK", "video/mp4", media)
                else -> forbidden()
            }
        }
        val tThread = serve(tlsServer, tlsRequests) { req ->
            val path = URI(req.target).rawPath
            when {
                path == "$route/7.mp4" -> Response("200 OK", "video/mp4", media)
                path == "$route/8.mp4" -> forbidden()
                path == "$route/9.mp4" -> Response("200 OK", "video/mp4", media) // would succeed if denied request were wrongly retried against alternate
                path == "$route/10.mp4" -> Response("302 Found", "text/plain", ByteArray(0), "$http/public/video.mp4")
                path == "/provider/player_api.php" -> {
                    val q = query(req.target)
                    if (q["username"] == null) json("""{"user_info":{"auth":0}}""")
                    else if (q["username"] != user || q["password"] != password) forbidden()
                    else when(q["action"]) {
                        "get_live_streams" -> json("""[{"stream_id":"1","name":"Fixture Live","category_id":"1"}]""")
                        "get_vod_streams" -> json("""[{"stream_id":"7","name":"Fixture Secure","category_id":"1","container_extension":"mp4"}]""")
                        "get_vod_categories" -> json("""[{"category_id":"1","category_name":"Fixture"}]""")
                        "get_series" -> json("""[{"series_id":"3","name":"Fixture Series","category_id":"1"}]""")
                        "get_series_info" -> json("""{"episodes":{"1":[{"id":"11","episode_num":"1","title":"Episode","container_extension":"mp4"}]}}""")
                        null -> json("""{"user_info":{"auth":1,"status":"Active","active_cons":"0","max_connections":"2"}}""")
                        else -> json("[]")
                    }
                }
                else -> forbidden()
            }
        }
        try {
            val store = PlaylistStore(targetContext)
            val legacy = "xtream:" + android.util.Base64.encodeToString(
                "$http/provider\n$user\n$password\nexplicit-http-v1".toByteArray(),
                android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE)
            check(runCatching { runBlocking { store.add("legacy",legacy) } }.isFailure)
            check(runCatching { XtreamSource.buildM3u(XtreamSource.encode("$http/provider",user,password,httpApproved=true)) }.isFailure)
            listOf(
                "$http/provider/get.php?username=$urlUser&password=$urlPassword",
                "$http/public/list.m3u?token=fixture-secret",
                "http://fixture-user:fixture-pass@127.0.0.1:${plain.localPort}/public/list.m3u",
                "$http/provider/movie/$userPath/$passwordPath/7.mp4"
            ).forEach { url -> check(runCatching { runBlocking { store.add("forbidden",url) } }.isFailure) }
            check(plainRequests.isEmpty()) { "Unsafe plaintext account/URL reached transport" }
            val secureM3u = requireNotNull(XtreamSource.fromM3uUrl("$https/get.php?username=$urlUser&password=$urlPassword"))
            check(XtreamSource.decode(secureM3u).server == https) { "Server subpath lost" }
            val expected = "$https/movie/$userPath/$passwordPath/7.mp4"
            val source = XtreamSource.encode(https,user,password)
            val plist = runBlocking { store.add("fixture-https",source) }
            val entries = runBlocking { store.channels(plist) }
            val film = entries.first { it.kind == "movie" }
            check(film.url == expected) { "Incorrect RFC path segment encoding" }
            check(entries.any { it.url == "$https/live/$userPath/$passwordPath/1.ts" })
            check(XtreamSource.episodes(entries.first { it.isSeries }.url, "Fixture Series").single().url == "$https/series/$userPath/$passwordPath/11.mp4")
            val beforeWrong = tlsRequests.size
            check(runCatching { XtreamSource.buildM3u(XtreamSource.encode(https,user,"wrong")) }.isFailure)
            check(tlsRequests.size == beforeWrong + 1) { "Denied account was retried" }
            check(plainRequests.isEmpty()) { "HTTPS credentials were transmitted over HTTP" }
            say("HTTPS Xtream valid authentication, path encoding for live/movie/series, subpath and wrong-password denial verified; HTTP credentials refused before request.")
            val publicList = runBlocking { store.add("fixture-public", "$http/public/list.m3u") }
            val publicFilm = runBlocking { store.channels(publicList).single() }
            check(publicFilm.url == "$http/public/video.mp4")
            check(plainRequests.size == 1 && plainRequests.first().target == "/public/list.m3u")
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            SystemClock.sleep(1500)
            play(activity, film)
            say("HTTPS real authorized synthetic MP4 played.")
            val beforeDeny = tlsRequests.count { URI(it.target).rawPath == "$route/8.mp4" }
            denyMedia(activity, film.copy(url="$https/movie/$userPath/$passwordPath/8.mp4", alternatives=listOf("$https/movie/$userPath/$passwordPath/9.mp4")), "401")
            check(tlsRequests.count { URI(it.target).rawPath == "$route/8.mp4" } == beforeDeny + 1)
            check(tlsRequests.none { URI(it.target).rawPath == "$route/9.mp4" }) { "401 fallback bypass attempted" }
            say("HTTPS real denial 401 remained denied: no retry or alternate identity/URL.")
            val plainBeforeRedirect = plainRequests.size
            denyMedia(activity, film.copy(url="$https/movie/$userPath/$passwordPath/10.mp4", alternatives=emptyList()))
            check(plainRequests.size == plainBeforeRedirect) { "Authenticated media downgraded to HTTP" }
            say("HTTPS authenticated media redirect to HTTP refused before plaintext connection.")
            play(activity, publicFilm)
            check(plainRequests.any { it.target == "/public/video.mp4" })
            check(plainRequests.all { it.target == "/public/list.m3u" || it.target == "/public/video.mp4" })
            check(plainRequests.none { request -> request.headers.any { h -> h.startsWith("Authorization:",true) || h.startsWith("Cookie:",true) || h.startsWith("Referer:",true) } })
            say("Public unauthenticated HTTP list and real MP4 played; no query/userinfo/auth header or credentials in plaintext requests.")
            shot("play-transport-policy")
            finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "HTTP DENEMESI TAMAM\nPLAY SECURE TRANSPORT PASSED\n") })
        } catch (error: Throwable) {
            shot("play-transport-failed")
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error) + "\n") })
        } finally {
            HttpsURLConnection.setDefaultSSLSocketFactory(original)
            runCatching { plain.close(); tlsServer.close(); pThread.join(2000); tThread.join(2000) }
        }
    }
}
