package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import com.iptvplayer.app.data.PlaylistStore
import com.iptvplayer.app.ui.MainViewModel
import com.iptvplayer.app.ui.Tab
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

/**
 * Ebeveyn denetimi şifresi baştan sona (sahip 2026-12-24: "şifre koyarken sorun oluyor"): kısa, eksik, farklı ve doğru yeni şifre; kilitleme,
 * yanlış ve doğru giriş, şifre değiştirme. kumanda=1 yalnız ok ve orta tuşla gezer, 0 dokunur ve klavyenin İleri/Bitti tuşuna basar.
 */
class PinProbe : Instrumentation() {
    private var suffix = ""
    private var remote = false
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); suffix = arguments?.getString("suffix") ?: ""; remote = arguments?.getString("kumanda") == "1"; start() }
    private fun say(text: String) = sendStatus(2, Bundle().apply { putString("stream", text + "\n") })

    private fun nodes(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) { n ?: return; n.refresh(); out += n; // önbellekteki eski ağaç yazıyı ve odağı yanlış verebiliyor
            for (i in 0 until n.childCount) walk(n.getChild(i)) }
        walk(uiAutomation.rootInActiveWindow)
        return out
    }
    private fun has(text: String) = nodes().any { it.text?.contains(text) == true }
    private fun <T : Any> wait(what: String, ms: Long = 15_000, probe: () -> T?): T {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            probe()?.let { return it }
            // Yeni açılan öykünücüde sistem başlatıcısının kendi donma penceresi uygulamanın önüne geçebilir
            if (has("Pixel Launcher")) nodes().firstOrNull { it.text?.toString() == "Close app" }?.let { n -> generateSequence(n) { it.parent }.firstOrNull { it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            SystemClock.sleep(150)
        }
        error("$what olmadı. Ekran: " + nodes().filter { it.text != null || it.isFocused }.map { "${it.text}${if (it.isFocused) "*" else ""}" }.take(40))
    }
    private fun see(text: String) { wait("\"$text\" yazısı") { if (has(text)) true else null } }
    private fun gone(text: String) { wait("\"$text\" kapanması") { if (!has(text)) true else null } }
    private fun fields() = nodes().filter { it.isEditable }
    /** Kutudaki rakam sayısı (şifre noktaları). */
    private fun length(i: Int) = fields()[i].let { if (it.isShowingHintText) 0 else it.text?.count { c -> c == '•' || c == '\u2022' || c.isDigit() } ?: 0 }
    private fun focusedField() = fields().indexOfFirst { it.isFocused }
    private fun texts(n: AccessibilityNodeInfo): String = buildString { append(n.text ?: ""); for (i in 0 until n.childCount) n.getChild(i)?.let { append(" ").append(texts(it)) } }
    private fun shot(name: String) {
        SystemClock.sleep(500)
        val s = uiAutomation.takeScreenshot() ?: return
        File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")), "ftv-fixture-$name$suffix.png").outputStream().use { s.compress(Bitmap.CompressFormat.PNG, 100, it) }
        s.recycle()
    }

    /** TV'de ekran klavyesi açıkken oklar klavyede gezer; geri tuşu önce klavyeyi kapatır. */
    private fun keyboard() = uiAutomation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    private fun hideKeyboard() {
        SystemClock.sleep(500)
        repeat(3) { if (keyboard()) { sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); SystemClock.sleep(900) } }
        check(!keyboard()) { "Ekran klavyesi kapanmadı" }
    }

    private fun press(text: String) {
        if (!remote) {
            val node = wait("\"$text\" düğmesi") { nodes().lastOrNull { it.text?.toString() == text } }
            var n: AccessibilityNodeInfo? = node
            while (n != null && !n.isClickable) n = n.parent
            check(requireNotNull(n) { "\"$text\" basılamıyor" }.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            return
        }
        hideKeyboard()
        wait("\"$text\" düğmesi") { if (nodes().any { it.text?.toString() == text }) true else null }
        fun on() = nodes().any { it.isFocused && !it.isEditable && it.isClickable && texts(it).contains(text) }
        for (k in listOf(0, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (k != 0) sendKeyDownUpSync(k)
            SystemClock.sleep(450)
            if (keyboard()) hideKeyboard() // öteki kutuya geçince klavye yeniden açılır
            // Ekran okuma ağacı odağı geç bildirebilir: basmadan önce yeniden bakılır
            if (on()) { SystemClock.sleep(700); if (on()) { sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER); return } }
        }
        error("Kumandayla \"$text\" seçilemedi. Seçili: " + nodes().filter { it.isFocused }.map(::texts))
    }

    /** Rakamlar tuş olarak o an yazılan kutuya gider: yanlış kutuya gidiyorsa burada görünür. */
    private fun typeInto(field: Int, digits: String) {
        wait("${field + 1}. kutunun seçilmesi (seçili ${focusedField()})") { if (focusedField() == field) true else null }
        val before = length(field)
        sendStringSync(digits)
        wait("${field + 1}. kutuda ${before + digits.length} rakam") { if (length(field) == before + digits.length) true else null }
    }
    private fun next(arrow: Boolean = false) {
        if (remote && arrow) { hideKeyboard(); sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN) }
        else check(fields().first { it.isFocused }.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) { "Klavyenin İleri/Bitti tuşu çalışmadı" }
        SystemClock.sleep(300)
    }
    private fun fresh(count: Int, why: String) = wait("$why: kutuların boşalıp üsttekinin seçilmesi") {
        val f = fields(); if (f.size == count && f.indices.all { length(it) == 0 } && focusedField() == 0) true else null
    }

    override fun onStart() {
        try {
            uiAutomation.serviceInfo = uiAutomation.serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            val body = ("#EXTM3U\n#EXTINF:-1 group-title=\"Ulusal\",Fixture Haber\nhttp://127.0.0.1:9/live/1.ts\n" +
                "#EXTINF:-1 group-title=\"XXX +18\",Fixture Kilitli\nhttp://127.0.0.1:9/live/2.ts\n").toByteArray()
            val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
            Thread { while (!server.isClosed) runCatching { server.accept().use { s ->
                val r = s.getInputStream().bufferedReader(); while (!r.readLine().isNullOrEmpty()) { }
                s.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
            } } }.apply { isDaemon = true }.start()
            val store = PlaylistStore(targetContext)
            val list = runBlocking { store.add("Fixture", "http://127.0.0.1:${server.localPort}/liste.m3u") }
            check(store.adultPinHash() == null)
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            SystemClock.sleep(3000)
            val vm = ViewModelProvider(activity)[MainViewModel::class.java]
            runOnMainSync { vm.selectTab(Tab.LISTS) }
            SystemClock.sleep(1500)
            // Gerçek yol: Listem'de "Dizi bölümü"ne art arda 5 basış (kumandada aynı sayfa doğrudan açılır)
            if (remote) runOnMainSync { vm.settingsOpen = true; vm.settingsPage = "parental" }
            else {
                var card: AccessibilityNodeInfo? = wait("Dizi bölümü kutusu") { nodes().firstOrNull { it.text?.toString() == "Dizi bölümü" } }
                while (card != null && !card.isClickable) card = card.parent
                val box = requireNotNull(card); repeat(5) { box.performAction(AccessibilityNodeInfo.ACTION_CLICK); SystemClock.sleep(120) }
            }
            see("Ebeveyn denetimi"); see("İlk girişte şifre belirle")

            // 1) Yeni şifre
            press("Özel Kanal"); see("Yeni şifre belirle")
            typeInto(0, "12"); next(arrow = true); typeInto(1, "12"); press("Kaydet ve aç"); see("En az 4 rakam gir."); fresh(2, "Kısa şifre")
            typeInto(0, "1234"); press("Kaydet ve aç"); see("Aynı şifreyi alttaki kutuya da yaz.")
            check(length(0) == 4) { "Alt kutu boşken üstteki şifre silindi" }
            typeInto(1, "1235"); press("Kaydet ve aç"); see("İki şifre aynı değil."); fresh(2, "Farklı şifreler"); shot("sifre-farkli")
            check(store.adultPinHash() == null && !has("yanlış")) { "Hatalı denemede şifre kaydedildi ya da \"yanlış\" yazdı" }
            typeInto(0, "1234"); next(); typeInto(1, "1234"); check(length(0) == 4) { "Alta yazarken üst kutu silindi" }; shot("sifre-yeni")
            next()
            see("Kilitle"); see("Fixture Kilitli"); check(!has("Fixture Haber")); shot("sifre-acildi")
            say("YENİ ŞİFRE TAMAM")

            // 2) Kilitle, yanlış ve doğru şifre
            if (remote) sendKeyDownUpSync(KeyEvent.KEYCODE_BACK) else press("Kilitle")
            see("Şifre ile aç"); check(!vm.adultOpen && vm.adultList == null)
            press("Özel Kanal"); see("Özel Kanal şifresi"); typeInto(0, "9999"); press("Aç"); see("Şifre yanlış."); fresh(1, "Yanlış şifre")
            typeInto(0, "1234"); next(); see("Kilitle")
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); see("Şifre ile aç")
            say("KİLİT VE GİRİŞ TAMAM")

            // 3) Değiştir
            press("Şifreyi değiştir"); see("Mevcut şifre"); typeInto(0, "0000"); press("Devam"); see("Şifre yanlış."); fresh(1, "Yanlış eski şifre")
            typeInto(0, "1234"); press("Devam"); see("Yeni şifre (4-8 rakam)")
            typeInto(0, "567890"); next(); typeInto(1, "567890"); shot("sifre-degistir"); press("Kaydet"); see("Şifre değişti."); press("Tamam"); gone("Şifre değişti.")
            press("Özel Kanal"); see("Özel Kanal şifresi"); typeInto(0, "1234"); press("Aç"); see("Şifre yanlış."); fresh(1, "Eski şifre")
            typeInto(0, "567890"); press("Aç"); see("Kilitle"); sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); see("Şifre ile aç")
            say("ŞİFRE DEĞİŞTİRME TAMAM")

            // 4) Vazgeç ve gizlilik: kilitliyken hiçbir listede yok, ana sayfaya da eklenmez
            press("Özel Kanal"); see("Özel Kanal şifresi"); press("Vazgeç"); gone("Özel Kanal şifresi")
            check(store.channelsNow(list).map { it.name } == listOf("Fixture Haber") && vm.steamyFilms.none { it.name == "Fixture Kilitli" }) { "Kilitli kanal dışarıda görünüyor" }
            // Uygulama yeniden açılınca şifre durur
            check(PlaylistStore(targetContext).adultPinHash() == com.iptvplayer.app.data.Adult.hash("567890"))
            finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "SIFRE DENEMESI TAMAM\n") })
        } catch (error: Throwable) {
            shot("sifre-hata")
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error)) })
        }
    }
}
