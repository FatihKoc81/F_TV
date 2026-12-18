package com.iptvplayer.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.iptvplayer.app.MainActivity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Uygulama ekranlarının görüntüsünü app/build/shots/ klasörüne PNG olarak kaydeder.
 * Çalıştır:  ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
abstract class ScreenshotBase {

    @get:Rule
    val rule = createEmptyComposeRule()

    protected var activity: MainActivity? = null

    /** Açıklamalı film + dizi kataloğu (ağ gerekmeden). */
    protected fun seedCatalog() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        File(ctx.filesDir, "playlists").mkdirs()
        val genres = listOf("Kara Film", "Komedi", "Bilim Kurgu & Korku", "Sessiz Film", "Klasik Filmler")
        val films = buildString {
            append("#EXTM3U\n")
            for (i in 1..16) append("#EXTINF:-1 group-title=\"${genres[i % genres.size]}\" year=\"${1930 + i * 2}\" views=\"${300000 * (17 - i)}\" rating=\"4.${i % 9}\" votes=\"40\" language=\"en\" desc=\"Küçük bir kasabada geçen gizemli bir hikâye: genç bir dedektif‚ kimsenin çözemediği bir vakanın peşine düşer.\",Klasik Film $i (${1930 + i * 2})\narchive://f$i\n")
        }
        val series = buildString {
            append("#EXTM3U\n")
            for (i in 1..12) append("#EXTINF:-1 group-title=\"${if (i % 2 == 0) "1950'ler" else "1960'lar"}\" views=\"${200000 * (13 - i)}\" desc=\"Bir ailenin çiftlikteki komik maceralarını anlatan klasik dizi.\",Klasik Dizi $i\narchive-series://s$i\n")
        }
        // Filmler: Türkiye'de ücretsiz platform filmleri paketi (taze; indirilmeye çalışılmaz)
        val img = drawArt(ctx)
        val items = JSONArray()
        for (i in 1..16) items.put(JSONObject().put("id", 1000 + i).put("t", "Ücretsiz Film $i").put("y", 2000 + i)
            .put("p", "/p$i.png").put("b", "/b${i % 4}.png")
            .put("d", "Küçük bir kasabada geçen gizemli bir hikâye: genç bir dedektif, kimsenin çözemediği bir vakanın peşine düşer.")
            .put("v", 6.5).put("n", 120).put("g", JSONArray().put(genres[i % genres.size].let { if (it == "Komedi") it else "Gerilim" }))
            .put("w", JSONObject().put("Filmzie", "free")))
        java.util.zip.GZIPOutputStream(File(ctx.filesDir, "free.json.gz").outputStream()).use {
            it.write(JSONObject().put("img", img).put("items", items).toString().toByteArray())
        }
        val shows = JSONArray()
        for (i in 1..12) shows.put(JSONObject().put("id", 2000 + i).put("t", "Ücretsiz Dizi $i").put("y", 2016 + i % 8)
            .put("d", "İstanbul'da geçen bir aile dizisi.").put("v", 7.5).put("n", 300).put("l", if (i % 2 == 0) "tr" else "ja")
            .put("g", JSONArray().put(if (i % 2 == 0) "Dram" else "Animasyon")).put("w", JSONObject().put("puhutv", "ads")))
        java.util.zip.GZIPOutputStream(File(ctx.filesDir, "free-tv.json.gz").outputStream()).use {
            it.write(JSONObject().put("items", shows).toString().toByteArray())
        }
        File(ctx.filesDir, "playlists/f1.m3u").writeText(films)
        File(ctx.filesDir, "playlists/s1.m3u").writeText(series)
        val arr = JSONArray()
            .put(JSONObject().put("id", "f1").put("name", "Filmler").put("source", "archive:films").put("updatedAt", 1795000000000).put("count", 16))
            .put(JSONObject().put("id", "s1").put("name", "Diziler").put("source", "archive:series").put("updatedAt", 1795000000000).put("count", 12))
        ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE).edit().putString("playlists", arr.toString())
            .putInt("catver_archive:films", 99).putInt("catver_archive:series", 99).commit()
    }

    /** Ağsız ekran görüntüsü için çizilmiş afiş (w342/pN) ve geniş resimler (w1280/bN); döndürülen kök "img" önekidir. */
    private fun drawArt(ctx: Context): String {
        val root = File(ctx.filesDir, "art").apply { File(this, "w342").mkdirs(); File(this, "w1280").mkdirs() }
        fun png(f: File, w: Int, h: Int, draw: (android.graphics.Canvas) -> Unit) {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); draw(Canvas(b))
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val skies = listOf(intArrayOf(0xFF0B1A3D.toInt(), 0xFF3B4FA0.toInt(), 0xFFF08A3C.toInt()), intArrayOf(0xFF120822.toInt(), 0xFF6A2C8F.toInt(), 0xFFFF6A4D.toInt()),
            intArrayOf(0xFF04161F.toInt(), 0xFF0F6E7A.toInt(), 0xFFE9C46A.toInt()), intArrayOf(0xFF1A0A0A.toInt(), 0xFF8C1C13.toInt(), 0xFFFFB347.toInt()))
        skies.forEachIndexed { k, c ->
            png(File(root, "w1280/b$k.png"), 1280, 720) { cv ->
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                p.shader = android.graphics.LinearGradient(0f, 0f, 0f, 720f, c, floatArrayOf(0f, 0.55f, 0.85f), android.graphics.Shader.TileMode.CLAMP)
                cv.drawRect(0f, 0f, 1280f, 720f, p); p.shader = null
                p.color = 0x55FFFFFF; p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 34f
                cv.drawCircle(700f, 330f, 210f, p); p.style = android.graphics.Paint.Style.FILL
                p.color = 0xFF0A0A12.toInt()
                val m = android.graphics.Path().apply { moveTo(0f, 720f); lineTo(0f, 560f); lineTo(220f, 470f); lineTo(420f, 590f); lineTo(640f, 500f)
                    lineTo(880f, 610f); lineTo(1040f, 420f); lineTo(1280f, 560f); lineTo(1280f, 720f); close() }
                cv.drawPath(m, p)
                p.color = 0xFF1C1C2A.toInt(); cv.drawOval(860f, 170f, 1240f, 760f, p)
                p.color = 0xFFE7B58F.toInt(); cv.drawOval(960f, 190f, 1140f, 420f, p)
            }
        }
        for (i in 1..16) png(File(root, "w342/p$i.png"), 342, 513) { cv ->
            val c = skies[i % 4]
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.shader = android.graphics.LinearGradient(0f, 0f, 0f, 513f, c[1], c[2], android.graphics.Shader.TileMode.CLAMP)
            cv.drawRect(0f, 0f, 342f, 513f, p); p.shader = null
            p.color = 0xFF0A0A12.toInt(); cv.drawOval(100f, 160f, 240f, 520f, p)
            p.color = android.graphics.Color.WHITE; p.textSize = 40f; p.isFakeBoldText = true; p.textAlign = android.graphics.Paint.Align.CENTER
            cv.drawText("FİLM $i", 171f, 470f, p)
        }
        return "file://" + root.absolutePath + "/"
    }

    protected fun vm() = androidx.lifecycle.ViewModelProvider(activity!!)[MainViewModel::class.java]

    protected fun goTab(t: Tab) {
        vm().selectTab(t)
        rule.waitForIdle()
    }

    protected fun launch() {
        ActivityScenario.launch(MainActivity::class.java).onActivity { activity = it }
        rule.waitForIdle()
    }

    /** Ekranı (ya da açık iletişim kutusunu) yazılımla çizip PNG kaydeder. */
    protected fun save(@Suppress("UNUSED_PARAMETER") node: SemanticsNodeInteraction?, name: String, dialog: Boolean = false) {
        rule.mainClock.advanceTimeBy(1000)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
        val view: View = if (dialog) topWindow() else activity!!.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply { drawColor(android.graphics.Color.BLACK) }
        view.draw(Canvas(bmp))
        val dir = File("build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** En üstteki pencere (açık iletişim kutusu). */
    @Suppress("UNCHECKED_CAST")
    protected fun topWindow(): View {
        val cls = Class.forName("android.view.WindowManagerGlobal")
        val wmg = cls.getMethod("getInstance").invoke(null)
        val f = cls.getDeclaredField("mViews").apply { isAccessible = true }
        return (f.get(wmg) as List<View>).last()
    }

    @Suppress("UNCHECKED_CAST")
    protected fun topWindowCount(): String {
        val cls = Class.forName("android.view.WindowManagerGlobal")
        val wmg = cls.getMethod("getInstance").invoke(null)
        val f = cls.getDeclaredField("mViews").apply { isAccessible = true }
        return (f.get(wmg) as List<View>).joinToString { it.javaClass.simpleName + "@" + it.context.javaClass.simpleName }
    }

    private fun SemanticsNodeInteraction.assertExistsCompat() = fetchSemanticsNode()

    protected fun seed() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val m3u = buildString {
            append("#EXTM3U\n")
            val names = listOf(
                "TRT 1" to "Ulusal", "Haber Global" to "Haber", "Belgesel TV" to "Belgesel", "Spor Arena" to "Spor",
                "Çocuk Kanalı" to "Çocuk", "Müzik Kutusu" to "Müzik", "Sinema 1" to "Film", "Anadolu Haber" to "Haber",
                "Doğa Belgesel" to "Belgesel", "Gündem 24" to "Haber", "Film Plus" to "Film", "Yerel TV" to "Ulusal",
            )
            names.forEachIndexed { i, (n, g) ->
                append("#EXTINF:-1 group-title=\"$g\",$n\nhttp://example.invalid/$i.m3u8\n")
            }
        }
        File(ctx.filesDir, "playlists").mkdirs()
        File(ctx.filesDir, "playlists/p1.m3u").writeText(m3u)
        File(ctx.filesDir, "playlists/p2.m3u").writeText(m3u)
        val arr = JSONArray()
            .put(JSONObject().put("id", "p1").put("name", "Ulusal Kanallar").put("source", "http://x/tr.m3u").put("updatedAt", 1795000000000).put("count", 12))
            .put(JSONObject().put("id", "p2").put("name", "Filmler ve Diziler").put("source", "http://x/vod.m3u").put("updatedAt", 1795000000000).put("count", 1840))
        ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE).edit()
            .putString("playlists", arr.toString())
            .putStringSet("favorites", setOf("http://example.invalid/2.m3u8"))
            .commit()
        val n = com.iptvplayer.app.data.PlaylistStore(ctx).playlists().size
        check(n == 2) { "seed failed: $n -> " + ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE).all }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class PhoneEmptyShot : ScreenshotBase() {
    @Test
    fun phoneEmpty() {
        launch()
        save(rule.onRoot(), "1-telefon-bos")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class PhoneListsShot : ScreenshotBase() {
    @Test
    fun phoneLists() {
        seed()
        launch()
        save(rule.onRoot(), "2-telefon-listeler")
        goTab(Tab.LISTS)
        save(rule.onRoot(), "listelerim-" + (if (activity!!.resources.configuration.screenWidthDp > 700) "tv" else "telefon"))
        rule.onNodeWithText("Ulusal Kanallar", useUnmergedTree = true).performClick()
        rule.waitUntil(5000) { runCatching { rule.onAllNodesWithText("TRT 1", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty().also { check(it) } }.isSuccess }
        save(rule.onRoot(), "3-telefon-kanallar")
        rule.onNodeWithText("Belgesel TV", useUnmergedTree = true).performTouchInput { longClick() }
        save(null, "4-telefon-kanal-menusu", dialog = true)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class TvListsShot : ScreenshotBase() {
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun tvLists() {
        seed()
        launch()
        save(rule.onRoot(), "5-tv-listeler")
        goTab(Tab.LISTS)
        save(rule.onRoot(), "listelerim-" + (if (activity!!.resources.configuration.screenWidthDp > 700) "tv" else "telefon"))
        rule.onNodeWithText("Ulusal Kanallar", useUnmergedTree = true).performClick()
        rule.waitUntil(5000) { runCatching { rule.onAllNodesWithText("TRT 1", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty().also { check(it) } }.isSuccess }
        save(rule.onRoot(), "6-tv-kanallar")
    }
}


/** Yerelde çalışan sahte F-STUDIO sunucusu varsa (STUDIO_TEST_URL) Ses Stüdyosu ekranını çeker. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class StudioShot : ScreenshotBase() {
    @Test
    fun studio() {
        val url = System.getenv("STUDIO_TEST_URL")
        org.junit.Assume.assumeTrue(url != null)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE).edit()
            .putString("dub_url", url).putString("dub_pass", "gizli123").putString("dub_voice", "benim-sesim").commit()
        launch()
        vm().openStudio()
        rule.waitUntil(15000) { rule.onAllNodesWithText("Kayıtların", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        save(rule.onRoot(), "8-ses-studyosu")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class LiveShot : ScreenshotBase() {
    @Test
    fun live() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        File(ctx.filesDir, "playlists").mkdirs()
        val m3u = buildString {
            append("#EXTM3U\n")
            listOf("TRT 1" to "General", "TRT Haber" to "News", "A Spor" to "Sports", "TRT Belgesel" to "Documentary",
                "TRT Çocuk" to "Kids", "Kral Pop" to "Music", "Show TV" to "Entertainment", "Halk TV" to "News",
                "TRT 1" to "General", "Yerel TV" to "Undefined").forEachIndexed { i, (n, g) ->
                append("#EXTINF:-1 tvg-id=\"${n.replace(" ", "")}.tr@SD\" group-title=\"$g\",$n (720p)\nhttp://example.invalid/$i.m3u8\n")
            }
        }
        File(ctx.filesDir, "playlists/live_tr.m3u").writeText(m3u)
        ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE).edit()
            .putString("recent", "http://example.invalid/1.m3u8")
            .putString("broken", "http://example.invalid/9.m3u8 " + System.currentTimeMillis()).commit()
        launch()
        save(rule.onRoot(), "9-ana-ekran")
        goTab(Tab.LIVE)
        rule.waitUntil(8000) { rule.onAllNodesWithText("Türkiye", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        save(rule.onRoot(), "10-canli-tv")
    }
}


@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class FilmsShot : ScreenshotBase() {
    @Test
    fun films() {
        seedCatalog()
        launch()
        vm().loadCatalog()
        rule.waitUntil(8000) { rule.onAllNodesWithText("Oynat", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        save(rule.onRoot(), "12-ana-sayfa")
        goTab(Tab.FILMS)
        save(rule.onRoot(), "11-filmler")
        vm().showDetails(vm().allFilms.first())
        rule.waitForIdle()
        save(rule.onRoot(), "15-detay")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class TvHomeShot : ScreenshotBase() {
    @Test
    fun tvHome() {
        seedCatalog()
        launch()
        vm().loadCatalog()
        rule.waitUntil(8000) { rule.onAllNodesWithText("Oynat", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        save(rule.onRoot(), "13-tv-ana-sayfa")
        rule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().indices.firstNotNullOfOrNull { i -> runCatching { rule.onAllNodes(hasScrollToNodeAction())[i].performScrollToNode(hasText("En yüksek puanlı 1000 film")) }.getOrNull() }
        save(rule.onRoot(), "21-tumu-dugmesi")
        vm().openAll("Filmler", vm().allFilms, group = "Komedi"); rule.waitForIdle()
        save(rule.onRoot(), "22-kategori-tumu")
        check(vm().visibleChannels().zipWithNext().all { (a, b) -> (a.views ?: 0) >= (b.views ?: 0) }) { "izlenme sırası yanlış" }
        vm().back(); rule.waitForIdle(); check(vm().tab == Tab.HOME && vm().openPlaylist == null)
        goTab(Tab.SERIES)
        save(rule.onRoot(), "14-tv-diziler")
        goTab(Tab.HOME)
        rule.onNodeWithContentDescription("Menü", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        save(rule.onRoot(), "17-logo-menusu", dialog = true)
    }
}

/** Oynatıcı kontrolleri (tek başına çizilir). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class PlayerControlsShot {
    @get:Rule
    val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun controls() {
        val st = com.iptvplayer.app.player.ControlsState().apply {
            title = "Güldür Güldür Show - 453. Bölüm"; subtitle = "Komedi • 2026 • 3 / 12"
            chips = listOf("🎙 Türkçe dublaj", "🇬🇧 EN", "★ 4.3"); position = 3_000; duration = 8_291_000
            playing = true; hasPrev = true; hasNext = true; seekSide = 1; seekText = "15 saniye"
        }
        val act = object : com.iptvplayer.app.player.ControlsActions {
            override fun playPause() {}; override fun seekBy(ms: Long) {}; override fun seekTo(ms: Long) {}
            override fun prev() {}; override fun next() {}; override fun cycleSpeed() {}; override fun toggleZoom() {}
            override fun back() {}; override fun rate(r: Int) {}; override fun tracks() {}; override fun setBrightness(f: Float) {}
        }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF203040))) {
                com.iptvplayer.app.player.PlayerControls(st, act)
            }
        }
        rule.mainClock.advanceTimeBy(500)
        val bmp = rule.onRoot().captureToImageCompat()
        File("build/shots").mkdirs()
        File("build/shots/16-oynatici.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Kumanda (sahip 2026-12-18): aşağı → Hız, 3 kez sağ → Sonraki, aşağı → önerilen filmler; aşağı inince 3 sıra ekrana sığar. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun remoteAndSuggestions() {
        val st = com.iptvplayer.app.player.ControlsState().apply {
            title = "Esaretin Bedeli"; position = 600_000; duration = 8_291_000; playing = false; hasNext = true
            suggest.items = listOf("Önerilen videolar", "En yüksek puanlı filmler", "Dram", "Suç").map { t ->
                t to (1..8).map { com.iptvplayer.app.data.Channel(name = "$t film $it (2001)", url = "http://x/$t/$it", year = 2001, score = 8.5, group = "Dram") }
            }
            focusZone = com.iptvplayer.app.player.Zone.BOTTOM
        }
        runCatching { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false) }
        var nexts = 0
        val act = object : com.iptvplayer.app.player.ControlsActions {
            override fun playPause() {}; override fun seekBy(ms: Long) {}; override fun seekTo(ms: Long) {}
            override fun prev() {}; override fun next() { nexts++ }; override fun cycleSpeed() {}; override fun toggleZoom() {}
            override fun back() {}; override fun rate(r: Int) {}; override fun tracks() {}; override fun setBrightness(f: Float) {}
        }
        rule.setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF203040))) {
                com.iptvplayer.app.player.PlayerControls(st, act)
            }
        }
        rule.waitForIdle()
        // Robolectric pencereye odak vermez (TV'de pencere odaklıdır): pencere odağı verilip seçici yeniden istenir
        rule.runOnUiThread {
            rule.activity.window.decorView.dispatchWindowFocusChanged(true)
            rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)?.let { it.isFocusableInTouchMode = true; it.requestFocus() }
            st.focus(com.iptvplayer.app.player.Zone.BOTTOM)
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        val hiz = androidx.compose.ui.test.hasText("Hız (1x)")
        rule.onNode(hiz and androidx.compose.ui.test.isFocused()).assertExists()
        org.junit.Assert.assertTrue("öneriler alt seçeneklerde görünür", st.suggest.shown)
        shot("16b-oynatici-alt-secenekler")
        fun key(k: androidx.compose.ui.input.key.Key) { rule.onRoot().performKeyInput { pressKey(k) }; rule.waitForIdle() }
        repeat(3) { key(androidx.compose.ui.input.key.Key.DirectionRight) }
        rule.onNode(androidx.compose.ui.test.hasText("Sonraki") and androidx.compose.ui.test.isFocused()).assertExists()
        key(androidx.compose.ui.input.key.Key.Enter)
        org.junit.Assert.assertEquals(1, nexts)
        key(androidx.compose.ui.input.key.Key.DirectionUp)
        org.junit.Assert.assertFalse("yukarı çıkınca öneriler kapanır", st.suggest.shown)
        key(androidx.compose.ui.input.key.Key.DirectionDown)
        key(androidx.compose.ui.input.key.Key.DirectionDown)
        org.junit.Assert.assertTrue("ikinci aşağı önerilere girer", st.suggest.focused)
        key(androidx.compose.ui.input.key.Key.DirectionDown)
        rule.mainClock.advanceTimeBy(1000); rule.waitForIdle()
        shot("16c-oynatici-oneri-siralari")
    }

    private fun shot(name: String) {
        val bmp = rule.onRoot().captureToImageCompat()
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.captureToImageCompat(): Bitmap {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300))
        val view = (androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>().let { null } ?: run {
            val cls = Class.forName("android.view.WindowManagerGlobal")
            val wmg = cls.getMethod("getInstance").invoke(null)
            val f = cls.getDeclaredField("mViews").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST") (f.get(wmg) as List<View>).last()
        })
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        return b
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class SettingsShot : ScreenshotBase() {
    @Test
    fun settings() {
        launch()
        vm().settingsOpen = true
        rule.waitForIdle()
        save(rule.onRoot(), "18-ayarlar")
        vm().settingsPage = "parental"
        rule.waitForIdle()
        save(rule.onRoot(), "19-ebeveyn")
        // Kilit mantığı: ilk şifre belirlenir, yanlış şifre açmaz, çıkınca kilitlenir
        check(vm().unlockAdult("1234", newPin = true))
        check(vm().adultOpen)
        vm().lockAdult()
        check(!vm().adultOpen)
        check(!vm().unlockAdult("9999", newPin = false))
        check(vm().unlockAdult("1234", newPin = false))
        rule.waitForIdle()
        save(rule.onRoot(), "20-ozel-kanal")
        check(vm().back()); check(!vm().adultOpen)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class BackKeyTest : ScreenshotBase() {
    private fun pressBack() {
        val a = activity!!
        a.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
        a.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        rule.waitForIdle()
    }

    @Test
    fun backNavigatesEverywhere() {
        launch()
        // Arama açık + metin kutusu odaklı -> geri aramayı kapatır
        vm().searchOpen = true; rule.waitForIdle()
        pressBack(); check(!vm().searchOpen) { "arama kapanmadı" }
        // Ayarlar alt sayfası -> ayarlar -> ana ekran
        vm().settingsOpen = true; vm().settingsPage = "parental"; rule.waitForIdle()
        pressBack(); check(vm().settingsPage == null)
        pressBack(); check(!vm().settingsOpen)
        // Sekme -> ana sayfa
        vm().selectTab(Tab.LISTS); rule.waitForIdle()
        pressBack(); check(vm().tab == Tab.HOME)
        // Ana sayfada ilk geri uygulamayı kapatmaz
        pressBack(); check(!activity!!.isFinishing) { "tek basışta kapandı" }
        pressBack(); check(activity!!.isFinishing) { "iki basışta kapanmadı" }
    }
}
