package com.iptvplayer.app

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Donma kaydı (sahip 2026-12-19: "asla donmasın"): ana iş parçacığı 5 sn yanıt vermezse o anki yığın kaydedilir;
 * bir sonraki açılışta kısa bir pencerede gösterilir (fotoğrafı çekilip gönderilebilsin, donmanın yeri bulunsun).
 */
object FreezeWatch {
    private const val LIMIT_MS = 5_000L
    @Volatile private var started = false
    @Volatile private var tick = 0L
    /** Ekranlar onResume/onPause'da ayarlar: yalnız uygulama öndeyken donma sayılır. */
    @Volatile var foreground = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        Thread({
            var recorded = false
            while (true) {
                val before = tick
                val t0 = android.os.SystemClock.elapsedRealtime()
                main.post { tick++ }
                try { Thread.sleep(LIMIT_MS) } catch (_: InterruptedException) { return@Thread }
                // Sistem süreci dondurduysa (arka plan, uyku) geçen süre çok uzar: donma sayılmaz
                val slept = android.os.SystemClock.elapsedRealtime() - t0
                if (tick == before && foreground && slept < LIMIT_MS * 2) {
                    if (!recorded) {
                        recorded = true
                        runCatching {
                            val trace = Looper.getMainLooper().thread.stackTrace.take(30).joinToString("\n") { "  at $it" }
                            val v = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
                            val time = java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale("tr")).format(java.util.Date())
                            // Ekranda pencere yok (sahip 2026-12-19): rapor doğrudan alıcıya gider
                            Reporter.report(app, "donma", "Sürüm $v · $time · ${LIMIT_MS / 1000}+ sn donma\n$trace")
                            android.util.Log.w("FTV-donma", "${LIMIT_MS / 1000}+ sn donma\n$trace")
                        }
                    }
                } else recorded = false
            }
        }, "donma-bekcisi").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /** Kayıtlı donma varsa metni döner ve siler. */
    fun takeLast(context: Context): String? {
        val p = context.getSharedPreferences("crash", Context.MODE_PRIVATE)
        val t = p.getString("freeze", null) ?: return null
        p.edit().remove("freeze").apply()
        return t
    }
}
