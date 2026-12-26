package com.iptvplayer.app

import android.content.Context

/**
 * Donma/çökme raporu (sahip 2026-12-19: "fotoğraf çekmek zorunda kalmayayım"): yalnız uygulama, sürüm, saat ve koddaki yer
 * Cloudflare'deki alıcıya gider (ftv-rapor Worker, KV FTV_RAPORLAR). Adresler ve uzun sayılar (hesap bilgisi olabilir) silinir.
 * Gönderilemezse sırada kalır, sonraki açılışta yeniden denenir.
 */
object Reporter {
    private const val URL = "https://ftv-rapor.fatihkoc7.workers.dev/r"
    private val RX_URL = Regex("[a-zA-Z][a-zA-Z0-9+.-]*://\\S+")
    private val RX_NUM = Regex("\\d{6,}")

    internal fun clean(text: String) = text.replace(RX_URL, "[adres]").replace(RX_NUM, "[sayı]").take(7000)

    /** GitHub'daki sanal TV ve telefon denemeleri rapor göndermez: gece bakımı onları gerçek hata sanıyordu (2026-12-26). */
    internal fun virtual(hardware: String, fingerprint: String) = hardware == "ranchu" || hardware == "goldfish" ||
        fingerprint.startsWith("generic") || "/emulator" in fingerprint || "sdk_g" in fingerprint
    private val isVirtual = virtual(android.os.Build.HARDWARE.orEmpty(), android.os.Build.FINGERPRINT.orEmpty())

    /** Yalnız "tv" ya da "telefon" ve Android sürümü; model ve kimlik gönderilmez. */
    internal fun device(context: Context) = (if (context.packageManager.hasSystemFeature("android.software.leanback")) "tv" else "telefon") +
        " api" + android.os.Build.VERSION.SDK_INT

    internal fun now(): String = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())

    fun report(context: Context, kind: String, text: String) {
        val app = context.applicationContext
        if (isVirtual) return
        val body = org.json.JSONObject()
            .put("app", BuildConfig.FLAVOR)
            .put("v", runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "")
            .put("kind", kind)
            .put("at", now()).put("device", device(app))
            .put("trace", clean(text)).toString()
        val q = app.getSharedPreferences("reports", Context.MODE_PRIVATE)
        q.edit().putString("r" + System.nanoTime(), body).commit()
        flush(app)
    }

    /** Sıradakileri arka planda gönderir. */
    fun flush(context: Context) {
        val app = context.applicationContext
        if (isVirtual) return
        Thread({
            val q = app.getSharedPreferences("reports", Context.MODE_PRIVATE)
            for ((k, v) in q.all.toSortedMap()) {
                val body = v as? String ?: continue
                val ok = runCatching {
                    val c = java.net.URL(URL).openConnection() as java.net.HttpURLConnection
                    c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 8000
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray()) }
                    val code = c.responseCode; c.disconnect()
                    code in 200..299 || code in 400..499 // 4xx: biçim hatası, yeniden denemek boşuna
                }.getOrDefault(false)
                if (ok) q.edit().remove(k).commit() else break
            }
        }, "rapor").apply { isDaemon = true }.start()
    }
}
