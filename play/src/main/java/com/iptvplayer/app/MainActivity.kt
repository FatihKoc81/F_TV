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
        // An empty hero is a real remote focus destination even when no movie card exists.
        // Handle its CTA before the generic lazy-row recovery can redirect to the top menu.
        if(!vm.searchOpen&&!vm.settingsOpen&&vm.details==null&&!vm.showStudio&&vm.message==null&&vm.updateMessage==null&&
            com.iptvplayer.app.ui.TvFocus.emptyHeroKey?.invoke(event)==true)return true
        if (event.action == android.view.KeyEvent.ACTION_DOWN &&
            (event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP) &&
            (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
                android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) {
            val down = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
            deferTvFocusRecovery(down)
            if (down && !vm.searchOpen && !vm.settingsOpen && vm.details == null && !vm.showStudio &&
                vm.message == null && vm.updateMessage == null && !com.iptvplayer.app.ui.TvFocus.navFocused &&
                com.iptvplayer.app.ui.TvFocus.populatedHeroDown?.invoke() == true) return true
        }
        // Kumanda (2026-11-30): ekranda hiçbir şey seçili değilken ok/OK tuşu boşa gitmesin;
        // aşağı ok ilk sıranın ilk filmine, diğerleri büyük filmin Oynat düğmesine götürür
        // Üst bardan aşağı ok: her zaman büyük filme (ana sayfa) ya da ilk kanala (Canlı TV) iner
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN &&
            com.iptvplayer.app.ui.TvFocus.navFocused && vm.details == null && !vm.searchOpen && !vm.settingsOpen && com.iptvplayer.app.ui.TvFocus.navDown()) return true
        if (event.action == android.view.KeyEvent.ACTION_DOWN && !com.iptvplayer.app.ui.TvFocus.anyFocus) {
            val down = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
            val nav = down || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT ||
                event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT || event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == android.view.KeyEvent.KEYCODE_ENTER
            if (nav && com.iptvplayer.app.ui.TvFocus.recover(down)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private var tvRecovery: Runnable? = null
    private fun deferTvFocusRecovery(down: Boolean) {
        val view = window.decorView
        tvRecovery?.let(view::removeCallbacks)
        val task = Runnable {
            if (!isFinishing && !isDestroyed && appStarted && hasWindowFocus() &&
                !vm.searchOpen && !vm.settingsOpen && vm.details == null && !vm.showStudio &&
                vm.message == null && vm.updateMessage == null) {
                com.iptvplayer.app.ui.TvFocus.recoverAfterVertical(down)
            }
        }
        tvRecovery = task
        // Native and Compose focus can both be unsettled during the lazy scroll.
        view.postDelayed(task, 300)
        view.postDelayed(task, 650)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!appStarted) return
        // Pencere odağı gelince (açılış / geri dönüş) seçici büyük filme
        if (hasFocus && vm.details == null && !vm.searchOpen && !vm.settingsOpen)
            window.decorView.postDelayed({
                if (!com.iptvplayer.app.ui.TvFocus.anyFocus && vm.details == null && !vm.searchOpen && !vm.settingsOpen)
                    com.iptvplayer.app.ui.TvFocus.recover(false)
            }, 250)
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

    override fun onStop() {
        super.onStop()
        // Arka plana geçti / çıkıldı: sonraki açılışta başarısız açılış sayılmaz
        if (appStarted && !isChangingConfigurations) StartupGuard.leftNormally(getSharedPreferences("crash", MODE_PRIVATE))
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
        startApp()
    }

    override fun onDestroy() {
        tvRecovery?.let(window.decorView::removeCallbacks)
        tvRecovery = null
        super.onDestroy()
        // Kapanan ekranın odak bağlantıları bırakılır: yoksa eski ekran ve tüm katalog bellekte kalıp ikinci açılışta TV'nin
        // belleği iki katalog taşıyordu
        com.iptvplayer.app.ui.TvFocus.reset()
        // TV: uygulamadan Geri ile çıkılınca süreç de kapanır; sonraki açılış güncelleme sonrası gibi temiz başlar
        if (isFinishing && !isChangingConfigurations && appStarted) android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun startApp() {
        appStarted = true
        com.iptvplayer.app.ui.NoPoster.init(this)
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
