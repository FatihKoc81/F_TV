package com.iptvplayer.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.iptvplayer.app.ui.App
import com.iptvplayer.app.ui.Background
import com.iptvplayer.app.ui.IptvTheme
import com.iptvplayer.app.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private var lastBackAt = 0L
    private var appStarted = false
    private val idle by lazy { IdleExit.Watcher(this) { false } }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean { IdleExit.touch(); return super.dispatchTouchEvent(ev) }
    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean { IdleExit.touch(); return super.dispatchGenericMotionEvent(ev) }

    /** Geri tuşu her yerde aynı çalışsın (arama kutusu, menüler, TV kumandası): bir önceki ekrana döner. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        IdleExit.touch()
        if (!appStarted) return super.dispatchKeyEvent(event)
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK || event.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
            if (event.action == android.view.KeyEvent.ACTION_UP && !event.isCanceled) {
                if (!vm.back()) {
                    val now = System.currentTimeMillis()
                    if (now - lastBackAt < 2500) finishAndRemoveTask()
                    else {
                        lastBackAt = now
                        android.widget.Toast.makeText(this, "Çıkmak için tekrar Geri'ye bas", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            return true
        }
        // Kumanda (2026-11-30): ekranda hiçbir şey seçili değilken ok/OK tuşu boşa gitmesin;
        // aşağı ok ilk sıranın ilk filmine, diğerleri büyük filmin Oynat düğmesine götürür
        // Üst bardan aşağı ok: her zaman büyük filme (ana sayfa) ya da ilk kanala (Canlı TV) iner
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN &&
            com.iptvplayer.app.ui.TvFocus.navFocused && vm.details == null && !vm.searchOpen && com.iptvplayer.app.ui.TvFocus.navDown()) return true
        if (event.action == android.view.KeyEvent.ACTION_DOWN && !com.iptvplayer.app.ui.TvFocus.anyFocus) {
            val down = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
            val nav = down || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT ||
                event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == android.view.KeyEvent.KEYCODE_ENTER
            if (nav && com.iptvplayer.app.ui.TvFocus.recover(down)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!appStarted) return
        // Pencere odağı gelince (açılış / geri dönüş) seçici büyük filme
        if (hasFocus && vm.details == null && !vm.searchOpen && !vm.settingsOpen)
            window.decorView.postDelayed({ com.iptvplayer.app.ui.TvFocus.recover(false) }, 250)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (appStarted && (keyCode == android.view.KeyEvent.KEYCODE_SEARCH || keyCode == android.view.KeyEvent.KEYCODE_VOICE_ASSIST)) {
            vm.startVoiceSearch()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        idle.pause()
        FreezeWatch.foreground = false
        if (appStarted) vm.onPause()
    }

    override fun onResume() {
        super.onResume()
        IdleExit.touch()
        idle.resume()
        FreezeWatch.foreground = true
        if (appStarted) vm.onResume()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 2026-12-03 (sahip: TV'de güncellemeden sonra "basıyorum, hiçbir şey olmuyor"): Google TV çökmeyi sessizce kapatır.
        // Çökme metni kaydedilir; sonraki açılışta Compose'dan önce düz bir ekranda gösterilir (fotoğrafı çekilebilsin),
        // "Verileri sıfırla" bozuk kayıtlı veriyi temizler.
        val crashPrefs = getSharedPreferences("crash", MODE_PRIVATE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                crashPrefs.edit().putString("last", "Sürüm ${packageManager.getPackageInfo(packageName, 0).versionName}\n" +
                    android.util.Log.getStackTraceString(e).take(6000)).commit()
                // Çökme de alıcıya sıralanır (sonraki açılışta gönderilir)
                getSharedPreferences("reports", MODE_PRIVATE).edit().putString("r" + System.nanoTime(),
                    org.json.JSONObject().put("app", BuildConfig.FLAVOR).put("v", packageManager.getPackageInfo(packageName, 0).versionName)
                        .put("kind", "cokme").put("trace", Reporter.clean(android.util.Log.getStackTraceString(e))).toString()).commit()
            }
            previous?.uncaughtException(t, e)
        }
        // Sırada kalan raporlar (açılışta çökme dahil) hata ekranından önce gönderilir (sahip 2026-12-20: rapor gelmiyordu)
        Reporter.flush(this)
        // Hata ekranı yok (sahip 2026-12-20, TV'de "F TV açılmıyor", ekranda yalnız "1.0.337"): önceki çökme zaten rapor
        // sırasında; kayıt silinir ve uygulama normal açılır (Geri ile çıkılınca ekran her açılışta geri geliyordu)
        if (crashPrefs.getString("last", null) != null) crashPrefs.edit().remove("last").commit()
        // Açılış kaydı (sahip 2026-12-14, TV: "çıkınca tekrar giremiyorum", hata ekranı da çıkmıyor): önceki açılış ilk kareye
        // ulaşamadıysa (donma / sistemin öldürmesi) bir sonraki açılışta aşaması ve bellek durumu gösterilir
        val stuck = crashPrefs.getString("boot", null)
        if (stuck != null) {
            // Ekran yok (sahip 2026-12-20): kayıt rapor olarak gider, uygulama normal açılır
            crashPrefs.edit().remove("boot").commit()
            Reporter.report(this, "donma", "Son açılış ilk ekrana ulaşamadı (donma ya da sistem kapattı).\n$stuck")
        }
        bootStep(crashPrefs, "onCreate")
        startApp()
        window.decorView.viewTreeObserver.addOnDrawListener(object : android.view.ViewTreeObserver.OnDrawListener {
            var done = false
            override fun onDraw() {
                if (done) return
                done = true
                window.decorView.post { crashPrefs.edit().remove("boot").apply(); android.util.Log.i("FTV-acilis", "ilk kare ${memInfo()}") }
            }
        })
    }

    private fun memInfo(): String {
        val r = Runtime.getRuntime(); val mb = 1024 * 1024
        return "bellek ${(r.totalMemory() - r.freeMemory()) / mb}/${r.maxMemory() / mb} MB"
    }

    private fun bootStep(prefs: android.content.SharedPreferences, step: String) {
        val v = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        val text = "Sürüm $v · aşama: $step · ${memInfo()} · ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale("tr")).format(java.util.Date())}"
        prefs.edit().putString("boot", text).commit()
        android.util.Log.i("FTV-acilis", text)
    }

    override fun onDestroy() {
        super.onDestroy()
        // Kapanan ekranın odak bağlantıları bırakılır: yoksa eski ekran ve tüm katalog bellekte kalıp ikinci açılışta TV'nin
        // belleği iki katalog taşıyordu
        com.iptvplayer.app.ui.TvFocus.reset()
        // TV: uygulamadan Geri ile çıkılınca süreç de kapanır; sonraki açılış güncelleme sonrası gibi temiz başlar
        if (isFinishing && !isChangingConfigurations && appStarted) android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun showCrash(text: String, crashPrefs: android.content.SharedPreferences) {
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad); setBackgroundColor(0xFF101418.toInt())
        }
        root.addView(android.widget.TextView(this).apply {
            this.text = "${BuildConfig.APP_NAME} son açılışta hata verdi. Hata kaydı otomatik gönderildi; \"Devam et\" ile açabilirsin."; textSize = 20f; setTextColor(0xFFFFFFFF.toInt())
        })
        fun btn(label: String, action: () -> Unit) = android.widget.Button(this).apply {
            this.text = label; isFocusable = true; setOnClickListener { action() }
        }
        val row = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        val cont = btn("Devam et") { crashPrefs.edit().remove("last").commit(); recreate() }
        row.addView(cont)
        row.addView(btn("Verileri sıfırla ve aç") {
            crashPrefs.edit().remove("last").commit()
            runCatching { java.io.File(filesDir.parentFile, "shared_prefs").listFiles()?.forEach { if (it.name != "crash.xml") it.delete() } }
            runCatching { filesDir.listFiles()?.forEach { it.deleteRecursively() } }
            runCatching { cacheDir.deleteRecursively() }
            val i = packageManager.getLaunchIntentForPackage(packageName)
            finishAffinity(); if (i != null) startActivity(i); Runtime.getRuntime().exit(0)
        })
        root.addView(row)
        root.addView(android.widget.ScrollView(this).apply {
            addView(android.widget.TextView(this@MainActivity).apply {
                this.text = text; textSize = 12f; setTextColor(0xFFFFB86B.toInt()); setTextIsSelectable(true)
            })
        })
        setContentView(root)
        cont.requestFocus()
    }

    private fun startApp() {
        appStarted = true
        FreezeWatch.start(this)
        com.iptvplayer.app.ui.NoPoster.init(this)
        // Eski sürümün kaydettiği donma da (pencere gösterilmeden) gönderilir; sırada kalan raporlar yeniden denenir
        FreezeWatch.takeLast(this)?.let { Reporter.report(this, "donma", it) }
        Reporter.flush(this)
        setContent {
            IptvTheme {
                Surface(Modifier.fillMaxSize(), color = Background) {
                    Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = Background) {
                        App(vm)
                    }
                }
            }
        }
    }
}
