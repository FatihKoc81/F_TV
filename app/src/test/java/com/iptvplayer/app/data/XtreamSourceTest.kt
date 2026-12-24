package com.iptvplayer.app.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** Sahte bir Xtream sunucusuyla uçtan uca test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class XtreamSourceTest {
    private lateinit var server: ServerSocket
    private val base get() = "http://127.0.0.1:${server.localPort}"

    @Before
    fun start() {
        server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { so ->
                    val line = so.getInputStream().bufferedReader().readLine() ?: return@use
                    val q = line.split(" ")[1].substringAfter('?', "")
                    val bytes = respond(q).toByteArray()
                    val out = so.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes)
                    out.flush()
                }
            }
        }
    }

    private fun respond(q: String): String {
            val ok = q.contains("username=ali") && q.contains("password=s%C3%BCper")
            val action = Regex("action=([a-z_]+)").find(q)?.groupValues?.get(1)
            return when {
                !ok -> """{"user_info":{"auth":0}}"""
                action == null -> """{"user_info":{"auth":1,"status":"Active"}}"""
                action == "get_live_categories" -> """[{"category_id":"1","category_name":"Ulusal"}]"""
                action == "get_live_streams" -> """[{"stream_id":10,"name":"Kanal 1","stream_icon":"http://l/k1.png","category_id":"1","epg_channel_id":"k1"}]"""
                action == "get_vod_categories" -> """[{"category_id":"5","category_name":"Aksiyon"}]"""
                action == "get_vod_streams" -> """[{"stream_id":20,"name":"Film, Adı (2021)","stream_icon":"http://l/f.jpg","category_id":"5","container_extension":"mkv","rating_5based":4.2}]"""
                action == "get_series_categories" -> """[{"category_id":"7","category_name":"Dram"}]"""
                action == "get_series" -> """[{"series_id":30,"name":"Dizi","cover":"http://l/d.jpg","category_id":"7","plot":"Bir ailenin uzun hikayesi anlatılıyor.","releaseDate":"2019-05-01","rating_5based":"3.5"}]"""
                action == "get_series_info" -> """{"info":{"cover":"http://l/d.jpg"},"episodes":{"2":[{"id":"301","episode_num":1,"title":"Dizi - S02E01 - Dönüş","container_extension":"mp4"}],"1":[{"id":"201","episode_num":1,"title":"Başlangıç","container_extension":"mp4"},{"id":"202","episode_num":2,"title":"","container_extension":"mkv"}]}}"""
                else -> "[]"
            }
    }

    @After
    fun stop() = server.close()

    @Test
    fun loginAndContent() {
        val src = XtreamSource.encode(base, "ali", "süper")
        assertEquals("ali", XtreamSource.decode(src).user)
        val ch = M3uParser.parse(XtreamSource.buildM3u(src))
        assertEquals(3, ch.size)
        val live = ch.first { it.kind == "live" }
        assertEquals("Canlı • Ulusal", live.group)
        assertEquals("$base/live/ali/s%C3%BCper/10.ts", live.url)
        val film = ch.first { it.kind == "movie" }
        assertEquals("Film • Aksiyon", film.group)
        assertEquals("$base/movie/ali/s%C3%BCper/20.mkv", film.url)
        assertEquals(2021, film.year)
        assertEquals(4.2, film.rating!!, 0.01)
        assertTrue(film.isVod)
        val dizi = ch.first { it.kind == "series" }
        assertTrue(dizi.isSeries)
        assertEquals(2019, dizi.year)
        val eps = XtreamSource.episodes(dizi.url, dizi.name)
        assertEquals(listOf("1. Sezon", "1. Sezon", "2. Sezon"), eps.map { it.group })
        assertEquals("1. Bölüm: Başlangıç", eps[0].name)
        assertEquals("1. Bölüm: Dönüş", eps[2].name)
        assertEquals("$base/series/ali/s%C3%BCper/202.mkv", eps[1].url)
    }

    @Test
    fun m3uUrlBecomesXtream() {
        val x = XtreamSource.fromM3uUrl("http://tv.ornek.com:8080/get.php?username=ali&password=s%C3%BCper&type=m3u_plus&output=ts")!!
        val a = XtreamSource.decode(x)
        assertEquals("http://tv.ornek.com:8080", a.server)
        assertEquals("ali", a.user)
        assertEquals("süper", a.pass)
        assertEquals(null, XtreamSource.fromM3uUrl("https://iptv-org.github.io/iptv/countries/tr.m3u"))
    }

    @Test(expected = java.io.IOException::class)
    fun wrongPassword() {
        XtreamSource.buildM3u(XtreamSource.encode(base, "ali", "yanlis"))
    }

    // Sahip 2026-12-24, TV'de HTTP 401: neden ancak sunucunun söylediği kadar yazılır
    @Test
    fun denialReasons() {
        fun t(json: String?, list: String? = "Ev") = XtreamSource.explainDenial(json?.let { XtreamSource.parseAccount(it) }, list, now = 1_798_000_000_000L).first
        assertEquals("Sunucu bu cihazdaki girişi tanımıyor", t("""{"user_info":{"auth":0}}"""))
        assertEquals("Bu kart eski bir hesaptan kalma", t("""{"user_info":{"auth":0}}""", null))
        assertEquals("IPTV hesabının süresi dolmuş", t("""{"user_info":{"auth":1,"status":"Expired","exp_date":"1790000000","active_cons":"0","max_connections":"1"}}"""))
        assertEquals("IPTV hesabının süresi dolmuş", t("""{"user_info":{"auth":1,"status":"Active","exp_date":"1790000000"}}"""))
        assertEquals("IPTV hesabı kapalı", t("""{"user_info":{"auth":1,"status":"Banned","exp_date":null}}"""))
        assertEquals("Hesap şu an başka yerde açık", t("""{"user_info":{"auth":1,"status":"Active","exp_date":"1890000000","active_cons":"1","max_connections":"1"}}"""))
        assertEquals("Sunucu bu yayını açmıyor", t("""{"user_info":{"auth":1,"status":"Active","active_cons":"0","max_connections":"1"}}"""))
        assertEquals("Sunucu bu yayını açmıyor", t(null))
    }

    // Hesap yenilenince eski kartlar yeni girişle açılır; başka sunucuya ya da belirsiz hesaba asla çevrilmez
    @Test
    fun oldCardsFollowTheRenewedAccount() {
        val now = XtreamSource.Account("http://tv.ornek.com:8080", "yeni", "şif re")
        val old = "http://tv.ornek.com:8080/movie/eski/123/77.mkv"
        assertEquals("http://tv.ornek.com:8080/movie/yeni/%C5%9Fif%20re/77.mkv", XtreamSource.rebind(old, listOf(now)))
        assertEquals("http://baska.com/movie/eski/123/77.mkv", XtreamSource.rebind("http://baska.com/movie/eski/123/77.mkv", listOf(now)))
        assertEquals(old, XtreamSource.rebind(old, emptyList()))
        assertEquals(old, XtreamSource.rebind(old, listOf(now, now.copy(user = "ikinci"))))
        assertEquals(old, XtreamSource.rebind(old, listOf(now, XtreamSource.Account("http://tv.ornek.com:8080", "eski", "123"))))
        assertEquals("youtube://abc", XtreamSource.rebind("youtube://abc", listOf(now)))
        fun series(u: String, p: String) = XtreamSource.SERIES_SCHEME + XtreamSource.encode("http://tv.ornek.com:8080", u, p).removePrefix(XtreamSource.PREFIX) + "/30"
        assertEquals(series("yeni", "şif re"), XtreamSource.rebind(series("eski", "123"), listOf(now)))
    }
}
