package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.MutableState
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.ui.MainViewModel
import com.iptvplayer.app.ui.Tab
import com.iptvplayer.app.ui.TvFocus
import com.iptvplayer.app.update.UpdateInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

/**
 * Zıplama ölçümü (sahip 2026-12-23: "diziler bölümünde aşağıya basınca ekran zıplıyor sürekli").
 * Gerçek kumanda tuşuyla arka arkaya aşağı basar, ekrandaki sıra başlıklarının yerini ~40 ms'de bir ölçer. Aşağı inerken içerik
 * geriye (aşağı doğru) kayarsa ya da seçili sıra yukarı dönerse zıplama sayılır. Afişler yerel sunucudan geç gelir, bir kısmı hiç
 * gelmez (kart listeden çıkar), bir kısmı yatay gelir, satırlar gezinirken sonradan eklenir. Yayın ya da gerçek liste içermez.
 * Çalıştır: -PtestRunner=com.iptvplayer.app.DownJumpProbe; "-e strict 1" zıplamada düşer, "-e mode home" yalnız ana sayfa görüntüsü.
 */
class DownJumpProbe : Instrumentation() {
    private var strict = false
    private var mode = "jump"
    private var suffix = ""
    private var baseline = false
    private var offlineCheck = false
    @Volatile private var temporaryOutage = true
    private val temporaryRequests = java.util.concurrent.atomic.AtomicInteger()
    private val restoredRequests = java.util.concurrent.atomic.AtomicInteger()
    private var transientMovies:List<Channel> = emptyList()
    private lateinit var activity: MainActivity
    private val problems = mutableListOf<String>()

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        strict = arguments?.getString("strict") == "1"
        mode = arguments?.getString("mode") ?: "jump"
        suffix = arguments?.getString("suffix") ?: ""
        baseline = arguments?.getString("baseline") == "1"
        offlineCheck = arguments?.getString("offline") == "1"
        start()
    }

    private fun say(text: String) = sendStatus(2, Bundle().apply { putString("stream", text + "\n") })

    // ---- yerel afiş sunucusu
    private val server = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
    private val base get() = "http://127.0.0.1:${server.localPort}"
    private fun art(seed: Int, w: Int, h: Int): ByteArray {
        val palettes = listOf(
            intArrayOf(0xFF0B1A3D.toInt(), 0xFF3B4FA0.toInt(), 0xFFF08A3C.toInt()), intArrayOf(0xFF120822.toInt(), 0xFF6A2C8F.toInt(), 0xFFFF6A4D.toInt()),
            intArrayOf(0xFF04161F.toInt(), 0xFF0F6E7A.toInt(), 0xFFE9C46A.toInt()), intArrayOf(0xFF1A0A0A.toInt(), 0xFF8C1C13.toInt(), 0xFFFFB347.toInt()),
            intArrayOf(0xFF0A1F14.toInt(), 0xFF2E7D4F.toInt(), 0xFFD9ED92.toInt()))
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), palettes[seed % palettes.size], floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        p.color = 0x66FFFFFF; c.drawCircle(w * (0.25f + (seed % 5) * 0.12f), h * 0.35f, h * 0.14f, p)
        p.color = 0xCC0A0A12.toInt(); c.drawOval(w * 0.4f, h * 0.4f, w * 0.7f, h * 1.2f, p)
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it); b.recycle() }.toByteArray()
    }
    private val tall by lazy { List(5) { art(it, 200, 300) } }
    private val wideArt by lazy { List(5) { art(it, 640, 360) } }
    // A unique, completely synthetic recovered image makes actual displayed
    // local HTTP success measurable in a screenshot, not just a request count.
    private val recoveredArt by lazy {
        val b=Bitmap.createBitmap(200,300,Bitmap.Config.ARGB_8888)
        b.eraseColor(0xFF08F1A5.toInt())
        ByteArrayOutputStream().also{b.compress(Bitmap.CompressFormat.PNG,100,it);b.recycle()}.toByteArray()
    }
    private fun serve() = Thread {
        while (!server.isClosed) {
            val socket = try { server.accept() } catch (_: Exception) { break }
            Thread {
                runCatching {
                    socket.use {
                        val path = it.getInputStream().bufferedReader().readLine().orEmpty().split(' ').getOrElse(1) { "/" }
                        val n = path.filter(Char::isDigit).takeLast(6).toIntOrNull() ?: 0
                        val back = path.startsWith("/b")
                        // Geç gelen afişler; 7'de biri yok (404), 7'de biri yatay: ikisi de kartı listeden çıkarır
                        if (!path.startsWith("/s")) SystemClock.sleep(200L + (n * 137L) % 1500L)
                        val out = it.getOutputStream()
                        if (path.startsWith("/temporary")) {
                            temporaryRequests.incrementAndGet()
                            if(temporaryOutage)out.write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            else {
                                restoredRequests.incrementAndGet()
                                val body=recoveredArt
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray());out.write(body)
                            }
                        } else if (path.startsWith("/p") && n % 7 == 3) out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        else {
                            val body = if (back || path.startsWith("/sb") || (path.startsWith("/p") && n % 7 == 5)) wideArt[n % 5] else tall[n % 5]
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(body)
                        }
                        out.flush()
                    }
                }
            }.apply { isDaemon = true }.start()
        }
    }.apply { isDaemon = true }.start()

    // ---- sahte katalog
    private var serial = 0
    private fun cards(title: String, count: Int, kind: String, steady: Boolean = false, edit: (Int, Channel) -> Channel = { _, c -> c }) = List(count) { i ->
        val id = ++serial
        val no = id.toString().padStart(6, '0')
        edit(i, Channel(name = "$title ${i + 1}", url = if (kind == "series") "archive-series://probe/$id" else "https://fixture.invalid/probe/$id.mp4",
            logo = "$base/${if (steady) "s" else "p"}$no.png", backdrop = "$base/${if (steady) "sb" else "b"}$no.png", group = "Dram", genres = listOf("Dram"),
            kind = kind, year = 2024, score = 8.1, votes = 40_000))
    }
    @Suppress("UNCHECKED_CAST")
    private fun <T> set(vm: MainViewModel, name: String, value: T) {
        (MainViewModel::class.java.getDeclaredField("$name\$delegate").apply { isAccessible = true }.get(vm) as MutableState<T>).value = value
    }
    private fun vm() = ViewModelProvider(activity)[MainViewModel::class.java]
    private fun quiet() {
        waitForIdleSync()
        runBlocking { withTimeout(90_000L) { while (true) {
            var pending = emptyList<Job>()
            runOnMainSync { pending = requireNotNull(vm().viewModelScope.coroutineContext[Job]).children.toList(); pending.forEach { it.cancel() } }
            if (pending.isEmpty()) break
            pending.joinAll()
        } } }
    }
    private val sectionNames = listOf("En çok izlenen 100 dizi", "Türk TV dizileri", "Netflix dizileri", "Prime Video dizileri", "HBO Max dizileri",
        "Disney dizileri", "Polisiye dizileri", "Belgesel dizileri", "Karışık diziler")
    private fun sections() = sectionNames.map { it to cards(it, 16, "series") }
    private fun freeShows() = listOf("Dram", "Suç", "Komedi", "Aile").flatMap { g ->
        cards("$g dizisi", 9, "series") { i, c -> c.copy(group = g, language = if (i % 2 == 0) "tr" else "en", year = 2012 + i) } }

    private fun seed() = runOnMainSync {
        val vm = vm()
        vm.message = null
        for (name in listOf("homeLive", "homeMovieChannels", "homeSeries", "youtubeFilms", "freeFilms", "freeSeries", "steamyFilms"))
            set(vm, name, emptyList<Channel>())
        set(vm, "composing", false); set(vm, "catalogTimedOut", false)
        MainViewModel::class.java.getDeclaredField("homeSnapshotShown").apply { isAccessible = true }.setBoolean(vm, true)
        val top = listOf("Gece Yarısı Treni", "Kuzey Işığı", "Son Liman", "Kayıp Harita", "Kırmızı Vadi", "Sessiz Şehir", "Altın Pusula", "Uzak Yıldız",
            "Fırtına Öncesi", "Demir Köprü", "Mavi Orman", "Eski Saat").let { names -> cards("Film", names.size, "movie", steady = true) { i, c -> c.copy(name = names[i]) } }
        val genres = listOf("Aksiyon", "Dram", "Komedi", "Aile", "Gerilim", "Tarih", "Savaş").map { g ->
            if((mode=="artwork"||mode=="artworkPhone")&&g=="Dram"){
                transientMovies=cards("Dram geçici afiş",8,"movie",steady=true){i,c->c.copy(logo="$base/temporary${i+1}.png",backdrop=null)}
                g to transientMovies
            } else g to cards("$g filmi",16,"movie",steady=mode.startsWith("artwork"))
        }
        val shows = sections()
        set(vm, "allFilms", top + genres.flatMap { it.second })
        set(vm, "topFilms", top); set(vm, "homeFilms", top)
        set(vm, "recentChannels", cards("Yarım kalan", 5, "movie", steady = true))
        set(vm, "homeGenresState", genres)
        set(vm, "allSeries", shows.flatMap { it.second }); set(vm, "seriesSections", shows)
        // Ana sayfanın ve Filmler'in diğer sıraları da ölçülsün
        set(vm, "steamyFilms", if(mode.startsWith("artwork"))emptyList<Channel>() else cards("Tutkulu film", 12, "movie"))
        set(vm, "freeFilms", if(mode.startsWith("artwork"))emptyList<Channel>() else cards("Ücretsiz film", 12, "movie"))
        set(vm, "homeMovieChannels", List(8) { Channel(name = "Film Kanalı ${it + 1}", url = "https://fixture.invalid/live/$it", kind = "live") })
        set(vm, "browseLoading", false); set(vm, "catalogReady", true)
    }

    // ---- ekrandan ölçüm
    private fun root(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) root(view.getChildAt(i))?.let { return it }
        return null
    }
    private val titles by lazy { sectionNames + listOf("Yeni diziler", "Türk dizileri", "Dram dizileri", "Suç dizileri", "Komedi dizileri", "Aile dizileri",
        "🔥 En yüksek puanlı 1000 film", "İzlemeye devam et", "Tutkulu filmler", "Ücretsiz platformlarda yeni filmler", "7/24 film kanalları", "Yeni sürüm: v1.0.999",
        "Aksiyon", "Dram", "Komedi", "Aile", "Gerilim", "Tarih", "Savaş") + sectionNames.map { "🔥 $it" } }
    private class Look(val rows: Map<String, Float>, val focus: String?, val focusTop: Float, val hero: Boolean)
    private fun look(): Look {
        var result = Look(emptyMap(), null, 0f, false)
        runOnMainSync {
            val r = root(activity.window.decorView) ?: return@runOnMainSync
            val rows = linkedMapOf<String, Float>()
            var focus: String? = null; var top = 0f; var hero = false
            fun walk(n: SemanticsNode) {
                val own = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                val y = n.positionInWindow.y
                if (n.config.getOrNull(SemanticsProperties.TestTag) == "ftv_tv_hero_frame") rows["<büyük kart>"] = y
                own.firstOrNull { it in titles }?.let { if (it !in rows) rows[it] = y }
                if (n.config.getOrNull(SemanticsProperties.Focused) == true) { focus = own.joinToString(" ").ifBlank { "?" }; top = y; hero = "Oynat" in own }
                n.children.forEach(::walk)
            }
            walk(r.semanticsOwner.rootSemanticsNode)
            result = Look(rows, focus, top, hero || rows["<büyük kart>"]?.let { focus?.contains("Oynat") == true } == true)
        }
        return result
    }
    /** Başlıkların sayfadaki gerçek sırası (sekmelerin hepsi için tek liste). */
    private val order by lazy { listOf("<büyük kart>", "🔥 En yüksek puanlı 1000 film", "Yeni sürüm: v1.0.999", "İzlemeye devam et",
        "Aksiyon", "Dram", "Komedi", "Aile", "Gerilim", "Tarih", "Savaş", "Tutkulu filmler", "Ücretsiz platformlarda yeni filmler", "7/24 film kanalları",
        "Yeni diziler", "Türk dizileri", "Dram dizileri", "Suç dizileri", "Komedi dizileri", "Aile dizileri", "🔥 ${sectionNames[0]}") + sectionNames }
    private fun rowOf(l: Look): String? = l.focus?.let { l.rows.entries.filter { e -> e.value <= l.focusTop + 4f }.maxByOrNull { it.value }?.key }

    private fun walkDown(name: String, presses: Int, interval: Long, code: Int = KeyEvent.KEYCODE_DPAD_DOWN, during: (Int) -> Unit = {}): Int {
        val down = code == KeyEvent.KEYCODE_DPAD_DOWN
        var last = look()
        val path = mutableListOf(rowOf(last) ?: "-")
        var candidate = path.last() as String?; var since = 0L
        var jumps = 0; var worst = 0f; var run = 0f; var lost = 0; var samples = 0
        val notes = mutableListOf<String>()
        fun sample(press: Int) {
            val now = look(); samples++
            val common = now.rows.keys intersect last.rows.keys
            // içerik yönü: aşağı inerken başlıklar yukarı gitmeli (fark negatif)
            val move = if (common.isEmpty()) {
                val a = last.rows.keys.minOfOrNull(order::indexOf); val b = now.rows.keys.minOfOrNull(order::indexOf)
                if (a == null || b == null) 0f else (a - b) * 300f
            } else common.map { now.rows.getValue(it) - last.rows.getValue(it) }.sorted().let { it[it.size / 2] }
            val back = if (down) move else -move
            if (back > 2f) run += back
            else {
                if (run > 14f) { jumps++; worst = maxOf(worst, run); notes += "$press. basış: ${run.toInt()} px geri" }
                run = 0f
            }
            // Seçili kart silinince Android bir iki kare başka karta uğrar; 150 ms'den kısa uğrama sıra değişimi sayılmaz
            val row = rowOf(now)
            if (row != candidate) { candidate = row; since = SystemClock.uptimeMillis() }
            if (row == null) lost++
            else if (row != path.last() && SystemClock.uptimeMillis() - since >= 150) {
                val a = order.indexOf(path.last()); val b = order.indexOf(row)
                if (path.last() != "-" && a >= 0 && (if (down) b < a else b > a)) { jumps++; notes += "$press. basış: seçim ${path.last()} → $row" }
                path += row
            }
            last = now
        }
        for (i in 1..presses) {
            val t = SystemClock.uptimeMillis()
            sendKeyDownUpSync(code)
            during(i)
            while (SystemClock.uptimeMillis() - t < interval) { sample(i); SystemClock.sleep(15) }
        }
        val end = SystemClock.uptimeMillis() + 1600
        while (SystemClock.uptimeMillis() < end) { sample(presses); SystemClock.sleep(15) }
        if (run > 14f) { jumps++; worst = maxOf(worst, run) }
        val steps = path.zipWithNext().size
        say("OLCUM $name basis=$presses aralik=${interval}ms zipla=$jumps enBuyuk=${worst.toInt()}px sira=$steps odaksizOrnek=$lost/$samples son=${path.last()}")
        say("   yol: " + path.joinToString(" > "))
        if (notes.isNotEmpty()) say("   " + notes.take(12).joinToString("; "))
        if (jumps > 0) problems += "$name: $jumps zıplama"
        if (last.focus == null) problems += "$name: sonunda seçim kayboldu"
        return steps
    }

    private fun toHero(tab: Tab) {
        repeat(40) {
            if (look().focus?.contains("Oynat") == true) return
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP); SystemClock.sleep(350)
            if (TvFocus.navFocused) { sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN); SystemClock.sleep(500) }
        }
        say("   büyük karta dönülemedi, sekme yeniden açılıyor (${tab.name})")
        enter(tab)
    }
    private fun enter(tab: Tab) {
        if (tab != Tab.HOME) { // önce öteki sekme: sayfa baştan kurulsun
            runOnMainSync { vm().selectTab(if (tab == Tab.SERIES) Tab.FILMS else Tab.SERIES) }; SystemClock.sleep(900)
            runOnMainSync { vm().selectTab(tab) }
        }
        SystemClock.sleep(2500)
        if (look().focus?.contains("Oynat") != true) { runOnMainSync { runCatching { TvFocus.hero?.requestFocus() } }; SystemClock.sleep(600) }
    }
    private fun shot(name: String) {
        val s = uiAutomation.takeScreenshot() ?: return
        File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")), "ftv-fixture-$name$suffix.png").outputStream().use { s.compress(Bitmap.CompressFormat.PNG, 100, it) }
        s.recycle()
    }

    /** [presses] basış sayfanın son sırasına indirir; [rows] başlığı olan sıra sayısı (ana sayfadaki TOP 1000 şeridinin başlığı yok). */
    private fun measure(tab: Tab, label: String, presses: Int, rows: Int = presses) {
        enter(tab)
        val slow = walkDown("$label yavaş", presses, 1100)
        // Tek tek basışta her basış tam bir sıra indirir
        if (slow != rows) problems += "$label yavaş: $rows yerine $slow sıra"
        shot("$label-asagi".replace(' ', '-'))
        walkDown("$label yukarı", presses, 900, KeyEvent.KEYCODE_DPAD_UP)
        toHero(tab)
        walkDown("$label hızlı", presses + 2, 260)
        toHero(tab)
    }

    private fun artworkHome() {
        val transient=transientMovies
        check(transient.size==8)
        // The exact transient group was seeded before any composition and
        // never directly manipulated during navigation.
        fun seekDrama():Boolean{
            for(i in 0..10){
                val cur=look();say("ARTWORK DOWN $i focus=${cur.focus} row=${rowOf(cur)} rows=${cur.rows.keys}")
                if(rowOf(cur)=="Dram"||cur.focus?.contains("Dram geçici afiş")==true)return true
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);SystemClock.sleep(1000L)
            }
            return false
        }
        toHero(Tab.HOME)
        val reached=seekDrama()
        shot("transient-before")
        val deadline=SystemClock.uptimeMillis()+12000L
        while(temporaryRequests.get()<8&&SystemClock.uptimeMillis()<deadline)SystemClock.sleep(100L)
        if(!reached||(!offlineCheck&&temporaryRequests.get()==0)){
            say("ARTWORK TARGET reached=$reached requests=${temporaryRequests.get()} current=${look().focus}")
            if(baseline){
                say("BASELINE target not reached in this bounded actual-remote run; no artwork omission claimed")
                return
            }
            error("Candidate could not reach real Dram row and exercise temporary local artwork")
        }
        val prior=look()
        SystemClock.sleep(8000L)
        val after=look()
        val retained=transient.count{com.iptvplayer.app.ui.NoPoster.ok(it)}
        val dataCount=vm().allFilms.count{c->transient.any{it.url==c.url}}
        say("ARTWORK TEMPORARY requests=${temporaryRequests.get()} retained=$retained/${transient.size} catalogue=$dataCount priorFocus=${prior.focus} afterFocus=${after.focus} row=${rowOf(after)}")
        shot("transient-outage")
        if(baseline){
            if(retained<transient.size||after.hero) say("REPRODUCED old artwork omission or hero focus reset")
            else say("BASELINE no omission observed in this bounded synthetic run")
            return
        }
        check(retained==transient.size&&dataCount==transient.size){"Transient artwork failure removed valid movie cards"}
        check(!after.hero&&after.focus!=null&&(rowOf(after)=="Dram"||after.focus.contains("Dram geçici afiş"))){"Artwork completion stole deep catalogue focus: ${after.focus} ${rowOf(after)}"}
        if(offlineCheck){
            say("PASS OFFLINE TV valid movie cards retained and Dram focus stable")
            return
        }
        temporaryOutage=false
        // Actual UP then DOWN recompose the same row after local recovery.
        toHero(Tab.HOME)
        check(seekDrama()){"Could not reopen the same Dram row"}
        val healthy=SystemClock.uptimeMillis()+15000L
        while(restoredRequests.get()==0&&SystemClock.uptimeMillis()<healthy)SystemClock.sleep(100L)
        check(restoredRequests.get()>0){"Recovered artwork was not retried after returning to the row"}
        check(transient.all{com.iptvplayer.app.ui.NoPoster.ok(it)})
        shot("transient-recovered")
        say("PASS valid transient-error movies preserved, deep-row focus retained and local artwork retried after recovery")
    }

    private fun labelsContain(value:String):Boolean{
        var found=false
        runOnMainSync {
            val r=root(activity.window.decorView)?:return@runOnMainSync
            fun visit(n:SemanticsNode){
                val texts=n.config.getOrNull(SemanticsProperties.Text).orEmpty().map{it.text}+n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                if(texts.any{it.contains(value)})found=true
                n.children.forEach(::visit)
            }
            visit(r.semanticsOwner.rootSemanticsNode)
        }
        return found
    }
    private fun swipe(up:Boolean){
        val dm=targetContext.resources.displayMetrics
        val x=dm.widthPixels*0.50f
        val low=dm.heightPixels*0.80f;val high=dm.heightPixels*0.28f
        val from=if(up)low else high;val to=if(up)high else low
        val t=SystemClock.uptimeMillis()
        fun send(action:Int,y:Float){val e=android.view.MotionEvent.obtain(t,SystemClock.uptimeMillis(),action,x,y,0);try{sendPointerSync(e)}finally{e.recycle()}}
        send(android.view.MotionEvent.ACTION_DOWN,from)
        for(i in 1..14){SystemClock.sleep(18);send(android.view.MotionEvent.ACTION_MOVE,from+(to-from)*i/14f)}
        send(android.view.MotionEvent.ACTION_UP,to)
        SystemClock.sleep(450)
    }
    private fun reachPhoneDrama():Boolean{
        repeat(12){
            if(labelsContain("Dram geçici afiş"))return true
            swipe(true)
        }
        return labelsContain("Dram geçici afiş")
    }
    private fun phoneArtwork(){
        val transient=transientMovies
        check(transient.size==8)
        check(reachPhoneDrama()){"Actual phone catalogue did not show transient Dram cards"}
        val deadline=SystemClock.uptimeMillis()+25000L
        while(temporaryRequests.get()<8&&SystemClock.uptimeMillis()<deadline)SystemClock.sleep(100L)
        check(temporaryRequests.get()>0){"No real local HTTP503 image requests from the phone catalogue"}
        SystemClock.sleep(6500L)
        check(transient.all{com.iptvplayer.app.ui.NoPoster.ok(it)}){"HTTP503 hid valid movies"}
        check(labelsContain("Dram geçici afiş")){"Real phone catalogue lost the transient row"}
        shot("phone-transient")
        say("PHONE HTTP503 actual artwork requests=${temporaryRequests.get()} all=${transient.size} valid cards remain visible")
        temporaryOutage=false
        // Swipe away and return to the exact existing row; no direct UI click
        // or model replacement, the same records are composed again.
        repeat(6){swipe(false)}
        check(reachPhoneDrama()){"The same existing Dram row could not be reopened"}
        val healthy=SystemClock.uptimeMillis()+20000L
        var pixels=0
        do {
            val b=uiAutomation.takeScreenshot()
            if(b!=null){
                val a=IntArray(b.width*b.height);b.getPixels(a,0,b.width,0,0,b.width,b.height)
                pixels=a.count{android.graphics.Color.red(it)<25&&android.graphics.Color.green(it)>225&&android.graphics.Color.blue(it) in 145..180}
                b.recycle()
            }
            if(restoredRequests.get()>0&&pixels>200)break
            SystemClock.sleep(350)
        }while(SystemClock.uptimeMillis()<healthy)
        check(restoredRequests.get()>0&&pixels>200){"Actual recovered poster did not render: requests=${restoredRequests.get()} pixels=$pixels"}
        check(transient.all{com.iptvplayer.app.ui.NoPoster.ok(it)})
        shot("phone-recovered")
        say("PASS PHONE local HTTP503 kept valid catalogue cards; same local artwork retried and rendered, recovery requests=${restoredRequests.get()} pixels=$pixels")
    }

    override fun onStart() {
        try {
            serve()
            activity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            quiet(); seed()
            SystemClock.sleep(7000)
            shot("ana-sayfa")
            if (mode == "artworkPhone") {
                phoneArtwork()
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream","PHONE ARTWORK COMPLETE\n") })
                return
            }
            if (mode == "artwork") {
                artworkHome()
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "ARTWORK FIXTURE COMPLETE\n") })
                return
            }
            if (mode == "home") {
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN); SystemClock.sleep(900)
                repeat(7) { sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT); SystemClock.sleep(350) }
                shot("sekizinci")
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT); SystemClock.sleep(700)
                shot("kutu")
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "GORUNTU TAMAM\n") })
                return
            }
            measure(Tab.HOME, "Ana sayfa", 12, 11)
            measure(Tab.FILMS, "Filmler", 10)
            measure(Tab.SERIES, "Diziler", 9)
            // Satırlar gezinirken sonradan gelsin (ücretsiz diziler ve yenilenen bölümler)
            enter(Tab.SERIES)
            walkDown("Diziler geç gelen satır", 7, 1100) { i ->
                if (i == 3) runOnMainSync { set(vm(), "freeSeries", freeShows()) }
                if (i == 5) runOnMainSync { set(vm(), "seriesSections", vm().seriesSections.map { (t, l) -> t to l.drop(1) }) }
            }
            measure(Tab.SERIES, "Diziler ücretsizle", 15)
            // Seçili kart ve seçili sıranın tamamı gözümüzün önünde kalksın: seçim yerinde kalmalı, sayfa başa dönmemeli
            runOnMainSync { set(vm(), "freeSeries", emptyList<Channel>()) }
            enter(Tab.SERIES)
            walkDown("Diziler seçili kart silinince", 6, 1100) { i ->
                if (i == 2 || i == 4) { SystemClock.sleep(600); runOnMainSync {
                    set(vm(), "seriesSections", vm().seriesSections.map { (t, l) -> t to l.drop(1) }) } }
            }
            if (rowOf(look()) != sectionNames[5]) problems += "Seçili kart silinince: 6 basış sonunda ${rowOf(look())}"
            enter(Tab.SERIES)
            walkDown("Diziler seçili sıra kalkınca", 5, 1100) { i ->
                if (i == 3) { SystemClock.sleep(600); runOnMainSync { set(vm(), "seriesSections", vm().seriesSections.filterIndexed { n, _ -> n != 2 }) } }
            }
            if (rowOf(look()) !in listOf(sectionNames[5], sectionNames[4])) problems += "Seçili sıra kalkınca: ${rowOf(look())}"
            runOnMainSync { set(vm(), "seriesSections", sections()) }
            // Güncelleme kartı görünürken
            runOnMainSync { set(vm(), "freeSeries", emptyList<Channel>()); set(vm(), "update", UpdateInfo(999, "1.0.999", "https://fixture.invalid/a.apk", "", 1L)) }
            measure(Tab.SERIES, "Diziler güncelleme kartıyla", 9)
            measure(Tab.FILMS, "Filmler güncelleme kartıyla", 11)
            val text = if (problems.isEmpty()) "ZIPLAMA YOK\n" else "SORUN ${problems.size}: ${problems.joinToString(" | ")}\n"
            finish(if (strict && problems.isNotEmpty()) Activity.RESULT_CANCELED else Activity.RESULT_OK, Bundle().apply { putString("stream", text) })
        } catch (error: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error)) })
        } finally { runCatching { server.close() } }
    }
}
