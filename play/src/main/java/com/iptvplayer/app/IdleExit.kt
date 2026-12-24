package com.iptvplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager

/**
 * Netflix gibi otomatik kapanma (sahip 2026-12-19): film oynarken DEĞİL; menüde ya da film durdurulmuşken
 * 30 dakika hiçbir tuşa basılmazsa "Hâlâ izliyor musun?" sorulur, 60 sn içinde cevap gelmezse uygulama kapanır.
 * Ekranı açık tutma bayrağı kaldırılır; televizyonun kendi uyku ayarı ekranı kapatabilir.
 */
object IdleExit {
    const val IDLE_MS = 30 * 60_000L
    const val WARN_SEC = 60

    @Volatile var lastInput = System.currentTimeMillis()
        private set

    fun touch(now: Long = System.currentTimeMillis()) { lastInput = now }

    /** Oynatma sürüyorsa süre işlemez; durmuşsa son tuştan bu yana 30 dk geçti mi? */
    fun idleExpired(now: Long, playing: Boolean): Boolean {
        if (playing) { touch(now); return false }
        return now - lastInput >= IDLE_MS
    }

    /** Her ekran (ana sayfa, oynatıcılar) kendi gözcüsünü onResume/onPause'da açıp kapatır. */
    class Watcher(private val activity: Activity, private val playing: () -> Boolean) {
        private val handler = Handler(Looper.getMainLooper())
        private var dialog: AlertDialog? = null
        private var left = WARN_SEC
        private var running = false

        private val check = object : Runnable {
            override fun run() {
                if (!running) return
                if (dialog == null && idleExpired(System.currentTimeMillis(), runCatching(playing).getOrDefault(false))) warn()
                handler.postDelayed(this, 15_000)
            }
        }

        private val countdown = object : Runnable {
            override fun run() {
                val d = dialog ?: return
                left--
                if (left <= 0) { exit(); return }
                d.setMessage(message())
                handler.postDelayed(this, 1000)
            }
        }

        private fun message() = "Uzun süredir hiçbir tuşa basılmadı. $left saniye içinde ${BuildConfig.APP_NAME} kapanacak."

        private fun warn() {
            if (activity.isFinishing) return
            left = WARN_SEC
            dialog = AlertDialog.Builder(activity)
                .setTitle("Hâlâ izliyor musun?")
                .setMessage(message())
                .setPositiveButton("İzlemeye devam et") { _, _ -> keep() }
                .setNegativeButton("Çık") { _, _ -> exit() }
                .setOnCancelListener { keep() }
                .setOnKeyListener { _, _, e -> if (e.action == KeyEvent.ACTION_DOWN) touch(); false }
                .create().also { it.show() }
            handler.postDelayed(countdown, 1000)
        }

        private fun keep() {
            handler.removeCallbacks(countdown)
            dialog?.let { runCatching { it.dismiss() } }
            dialog = null
            touch()
        }

        private fun exit() {
            handler.removeCallbacks(countdown)
            dialog?.let { runCatching { it.dismiss() } }
            dialog = null
            touch()
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.window.decorView.keepScreenOn = false
            activity.finishAndRemoveTask()
        }

        fun resume() {
            if (running) return
            running = true
            handler.postDelayed(check, 15_000)
        }

        fun pause() {
            running = false
            handler.removeCallbacks(check)
            handler.removeCallbacks(countdown)
            dialog?.let { runCatching { it.dismiss() } }
            dialog = null
        }
    }
}
