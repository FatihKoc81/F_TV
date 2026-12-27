package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.media3.exoplayer.ExoPlayer
import com.iptvplayer.app.data.PlaylistStore
import com.iptvplayer.app.player.PlayerActivity
import com.iptvplayer.app.ui.MainViewModel
import com.iptvplayer.app.ui.Tab
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * HTTP ile giriş baştan sona (sahip 2026-12-23: "Ben HTTP ile giriş yapmak istiyorum"): ekrandaki forma http:// sunucu yazılır, uyarı ve
 * düğme görünür, basılmadan hiçbir şey gönderilmez, basınca hesap ve liste gelir, yayın başka porta yönlendiren HTTP sunucudan oynar.
 * Sunucular yalnız 127.0.0.1'de ve uydurmadır.
 */
class HttpLoginProbe : Instrumentation() {
    private var suffix = ""
    private var known = true
    private var bare = false
    private var again = false
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); suffix = arguments?.getString("suffix") ?: ""; known = arguments?.getString("adlar") != "bilinmeyen"; bare = arguments?.getString("yalin") == "1"; again = arguments?.getString("mode") == "yeniden"; start() }
    private fun say(text: String) = sendStatus(2, Bundle().apply { putString("stream", text + "\n") })

    private val requests = ConcurrentLinkedQueue<String>()
    private val media = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    private val api = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    private val base = "http://127.0.0.1:${api.localPort}"

    /** 20 dakikalık ses (çok kısa film boş sayılıp kapanır): görüntü çözücüsü olmayan öykünücüde de oynar. */
    private val sound: ByteArray by lazy {
        val n = 8000 * 60 * 20
        fun le(v: Int, bytes: Int) = ByteArray(bytes) { (v shr (8 * it)).toByte() }
        ByteArrayOutputStream().apply {
            write("RIFF".toByteArray()); write(le(36 + n, 4)); write("WAVEfmt ".toByteArray()); write(le(16, 4)); write(le(1, 2)); write(le(1, 2))
            write(le(8000, 4)); write(le(8000, 4)); write(le(1, 2)); write(le(8, 2)); write("data".toByteArray()); write(le(n, 4)); write(ByteArray(n) { -128 })
        }.toByteArray()
    }
    private val poster: ByteArray by lazy {
        val b = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2E7D4F.toInt()) }
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** Bilinen adlar film bilgisi listesiyle (puan, yatay resim) eşleşir; bilinmeyenler yalnız sağlayıcının afişi ve puanıyla kalır. */
    private val names by lazy {
        (if (known) listOf("The Matrix (1999)", "The Prestige (2006)", "Shutter Island (2010)", "Dune (2021)", "Sinners (2025)", "The Holiday (2006)",
            "Suicide Squad (2016)", "Spider-Man: Homecoming (2017)", "Constantine (2005)", "Anora (2024)") else emptyList()).let { l -> l + (l.size + 1..12).map { "HTTP Film $it" } }
    }

    private fun serve(server: ServerSocket, answer: (String) -> Triple<String, String, ByteArray>) = Thread {
        while (!server.isClosed) {
            val socket = try { server.accept() } catch (_: Exception) { break }
            Thread { runCatching { socket.use {
                val reader = it.getInputStream().bufferedReader()
                val line = reader.readLine() ?: return@use
                while (!reader.readLine().isNullOrEmpty()) { }
                val (status, headers, body) = answer(line)
                it.getOutputStream().apply {
                    write("HTTP/1.1 $status\r\n${headers}Content-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush()
                }
            } } }.apply { isDaemon = true }.start()
        }
    }.apply { isDaemon = true }.start()

    private fun servers() {
        serve(media) { line -> requests.add("MEDYA $line"); Triple("200 OK", "Content-Type: audio/wav\r\n", sound) }
        serve(api) { line ->
            requests.add(line)
            val ok = line.contains("username=fixture-user") && line.contains("password=fixture-pass")
            when {
                line.contains("/poster") -> Triple("200 OK", "Content-Type: image/png\r\n", poster)
                line.contains("/movie/fixture-user/fixture-pass/") -> Triple("302 Found", "Location: http://127.0.0.1:${media.localPort}/yayin\r\n", ByteArray(0))
                !line.contains("/player_api.php") -> Triple("404 Not Found", "", ByteArray(0))
                else -> Triple("200 OK", "Content-Type: application/json\r\n", when {
                    !ok -> """{"user_info":{"auth":0}}"""
                    line.contains("get_vod_streams") -> (1..12).joinToString(",", "[", "]") { """{"stream_id":"$it","name":"${names[it - 1]}","category_id":"1","container_extension":"wav","audio_language":"tr","stream_icon":"$base/poster$it.png","rating_5based":"4"}""" }
                    line.contains("get_vod_categories") -> """[{"category_id":"1","category_name":"Aksiyon"}]"""
                    line.contains("action=") -> "[]"
                    else -> """{"user_info":{"auth":1,"status":"Active","active_cons":"0","max_connections":"1"}}"""
                }.toByteArray())
            }
        }
    }

    // ---- ekran
    private fun nodes(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) { n ?: return; out += n; for (i in 0 until n.childCount) walk(n.getChild(i)) }
        walk(uiAutomation.rootInActiveWindow)
        return out
    }
    private fun has(text: String) = nodes().any { it.text?.contains(text) == true }
    private fun <T : Any> wait(what: String, ms: Long = 30_000, note: () -> String = { "" }, probe: () -> T?): T {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { probe()?.let { return it }; SystemClock.sleep(200) }
        error("$what olmadı ${note()}. Ekran: " + nodes().mapNotNull { it.text }.take(40))
    }
    private fun press(text: String) {
        val node = wait("\"$text\" düğmesi") { nodes().lastOrNull { it.text?.toString() == text } }
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        check(requireNotNull(n) { "\"$text\" basılamıyor" }.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }
    private fun type(field: Int, text: String) {
        val box = wait("$field. alan") { nodes().filter { it.isEditable }.getOrNull(field) }
        check(box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })) { "$field. alana yazılamadı" }
        SystemClock.sleep(400)
    }
    private fun shot(name: String) {
        val s = uiAutomation.takeScreenshot() ?: return
        File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")), "ftv-fixture-$name$suffix.png").outputStream().use { s.compress(Bitmap.CompressFormat.PNG, 100, it) }
        s.recycle()
    }

    private val snapshot by lazy { File(targetContext.filesDir, "home2.bin") }

    /** İkinci açılış: hesap durur, kayıtlı ana sayfa gelir (1.0.367 ile aynı), sunucu kapalıyken de filmler görünür. */
    private fun reopen() {
        check(snapshot.exists()) { "Kayıtlı ana sayfa yok" }
        val start = SystemClock.uptimeMillis()
        val activity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MainViewModel::class.java]
        wait("İkinci açılışta ana sayfa", 60_000) { if (vm.catalogReady && vm.topFilms.size >= 10) true else null }
        val ms = SystemClock.uptimeMillis() - start
        wait("Listenin arkada işlenmesi", 60_000) { if (!vm.browseLoading && vm.allFilms.size == 12) true else null }
        SystemClock.sleep(2500)
        // Bilgi listesi yoksa kapalı deneme sunucusunun afişleri yüklenemez; büyük kart o zaman boş kalır
        check((!has("KENDİ YAYINLARIN") || !File(targetContext.filesDir, "stream.json.gz").exists()) && vm.topFilms.size >= 10 && vm.topFilms.map { it.url }.distinct().size == vm.topFilms.size) { "İkinci açılışta ana sayfa bozuk" }
        check(vm.topFilms.all(com.iptvplayer.app.data.TurkishBrowse::verified)) { "Kayıtlı Türkçe ses kanıtı kayboldu" }
        if (has("TÜRKÇE İÇERİKLER")) {
            check(has("Tümünü Gör")) { "Kayıtlı katalog için Tümünü Gör yok" }
            say("ÇEVRİMDIŞI KATALOG: afişler yoksa kayıtlı Türkçe içerik ve Tümünü Gör erişimi korunuyor")
        }
        shot("http-ikinci-acilis")
        finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "IKINCI ACILIS TAMAM ($ms ms)\n") })
    }

    override fun onStart() {
        try {
            if (again) return reopen()
            servers()
            // Film bilgisi listesi internetten iner; koşucunun ağı reddederse birkaç kez beklenir, hiç gelmezse eşleşme aranmaz
            val pack = File(targetContext.filesDir, "stream.json.gz")
            for (n in 1..6) { if (!known || pack.exists()) break; com.iptvplayer.app.data.StreamSource.load(targetContext); if (!pack.exists()) SystemClock.sleep(20_000) }
            if (known && !pack.exists()) { known = false; say("Film bilgisi listesi indirilemedi, eşleşme denenmiyor") }
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            SystemClock.sleep(3000)
            runOnMainSync { ViewModelProvider(activity)[MainViewModel::class.java].selectTab(Tab.LISTS) }
            press("M3U listesi ekle")
            type(0, "fixture-user"); type(1, "fixture-pass"); type(2, if (bare) base.removePrefix("http://") else base)
            wait("HTTP uyarısı") { if (has("HTTP bağlantısı şifrelenmez")) true else null }
            wait("HTTP düğmesi") { if (has("HTTP ile giriş yap")) true else null }
            SystemClock.sleep(2500)
            check(requests.isEmpty()) { "Düğmeye basılmadan istek gitti: ${requests.toList()}" }
            shot("http-giris")
            press("HTTP ile giriş yap")
            val store = PlaylistStore(targetContext)
            val list = wait("Hesabın eklenmesi", 60_000) { store.playlists().firstOrNull() }
            check(requests.any { it.contains("username=fixture-user") && it.contains("password=fixture-pass") })
            val films = runBlocking { store.channels(list) }.filter { it.kind == "movie" }
            check(films.size == 12 && films.all { it.url.startsWith("$base/movie/") && it.logo?.startsWith("$base/poster") == true }) { "Filmler: ${films.take(2)}" }
            say("HTTP GİRİŞ TAMAM: hesap ve ${films.size} film geldi")
            val vm = ViewModelProvider(activity)[MainViewModel::class.java]
            wait("Kataloğun hazırlanması", 90_000) { if (!vm.browseLoading && vm.allFilms.size == 12) true else null }
            wait("Ana sayfanın sonraki açılış için kaydı") { if (snapshot.exists()) true else null }
            runOnMainSync { vm.message = null; vm.selectTab(Tab.HOME) }
            SystemClock.sleep(4000)
            val matched = vm.topFilms.count { it.votes != null && it.backdrop != null }
            check(vm.topFilms.size >= 10 && (if (known) matched >= 8 else matched == 0)) { "TOP listesi: ${vm.topFilms.size} film, $matched eşleşme" }
            check(!has("KENDİ YAYINLARIN")) { "Hesap ekliyken ana sayfa boş" }
            if (activity.resources.configuration.screenWidthDp >= 840) wait("8 filmlik şerit") {
                val texts = nodes().mapNotNull { it.text?.toString() }
                if ((1..8).all { "$it" in texts }) true else null
            }
            say("ANA SAYFA TAMAM: ${vm.topFilms.size} film, $matched bilgi eşleşmesi")
            // Bilinen adların resmi film bilgisi listesinden gelir; sağlayıcının HTTP afişi bilinmeyen adlarda görünür
            if (!known) wait("HTTP afişlerin yüklenmesi") { requests.firstOrNull { it.contains("/poster") } }
            SystemClock.sleep(3000)
            shot("http-ana-sayfa")
            val monitor = addMonitor(PlayerActivity::class.java.name, null, false)
            runOnMainSync { PlayerActivity.start(activity, films, 0) }
            val screen = requireNotNull(waitForMonitorWithTimeout(monitor, 15_000)) { "Oynatıcı açılmadı" }
            val field = PlayerActivity::class.java.getDeclaredField("player").apply { isAccessible = true }
            var state = ""
            wait("HTTP yayının oynaması", 40_000, { state }) {
                var ok = false
                runOnMainSync { (field.get(screen) as ExoPlayer?)?.let { p -> state = "durum ${p.playbackState} konum ${p.currentPosition} oynuyor ${p.isPlaying} hata ${p.playerError}"; ok = p.isPlaying && p.currentPosition > 1500 } }
                if (ok) true else null
            }
            check(requests.any { it.startsWith("MEDYA") }) { "Yönlendirilen HTTP yayın açılmadı" }
            say("HTTP YAYIN TAMAM: yönlendirilen yayın oynuyor")
            finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "HTTP DENEMESI TAMAM\n") })
        } catch (error: Throwable) {
            shot("http-hata")
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error) + "\nistekler: " + requests.toList().takeLast(12).map { it.take(60) }) })
        } finally { runCatching { api.close(); media.close() } }
    }
}
