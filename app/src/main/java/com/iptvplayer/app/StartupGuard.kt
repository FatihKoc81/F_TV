package com.iptvplayer.app

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/**
 * Açılış koruması (sahip 2026-12-20: "Hiçbir güncellemeden sonra açılmama olayı asla bir daha olmasın").
 *
 * Her açılış "up" olarak işaretlenir; uygulama ilk kareyi çizip [HEALTHY_MS] boyunca ayakta kalınca ya da kullanıcı
 * normal yoldan çıkınca işaret silinir. Bir sonraki açılışta işaret (ya da çökme / donma kaydı) duruyorsa önceki açılış
 * başarısız sayılır ve kullanıcıya hiçbir şey sorulmadan yeniden kurulabilen veriler temizlenir:
 *  1. başarısız açılış: kayıtlı ana sayfa, eski katalog önbelleği, afiş oranları, resim ve güncelleme önbelleği
 *  2. art arda ikinci ve sonrası: ayrıca indirilen platform / ücretsiz / YouTube / TMDB paketleri (yeniden indirilir)
 * Hata ekranı gösterilmez (sahip 2026-12-20); çökme/donma kaydı rapor olarak gider ve uygulama her seferinde normal açılır.
 * Hesap, listeler, Listem, puanlar ve kaldığı yer kayıtları hiçbir aşamada silinmez.
 */
object StartupGuard {
    const val HEALTHY_MS = 25_000L
    private const val KEY_UP = "up"
    private const val KEY_FAILS = "fails"

    /** Bu açılıştan önce art arda kaç açılış başarısız oldu (0 = sorun yok). */
    fun begin(context: Context, prefs: SharedPreferences): Int {
        val crash = prefs.getString("last", null)
        val stuck = prefs.getString("boot", null)
        val up = prefs.getString(KEY_UP, null)
        // Açılışın ilk 25 saniyesinde güncelleme kurulunca sistem uygulamayı kapatır: bu başarısız açılış değildir. Sayılınca kayıtlı ana
        // sayfa ve afişler siliniyor, güncellemeden sonraki ilk açılış en yavaş hâliyle oluyordu (sahip 2026-12-24: 367'de 20 sn).
        val updated = up != null && !up.startsWith("Sürüm ${version(context)} ")
        val failed = crash != null || stuck != null || (up != null && !updated)
        val fails = if (failed) prefs.getInt(KEY_FAILS, 0) + 1 else 0
        val e = prefs.edit().putInt(KEY_FAILS, fails)
        if (failed) {
            // Çökmenin kendisi çökme anında sıraya girdi; donma/sistem kapatması burada raporlanır
            if (crash == null) runCatching {
                Reporter.report(context, "acilis", "Önceki açılış tamamlanamadı (art arda $fails). " + (stuck ?: up ?: ""))
            }
            clean(context, fails)
            e.remove("last").remove("boot")
        }
        e.putString(KEY_UP, "Sürüm ${version(context)} açıldı, ilk kare/25 sn bekleniyor").commit()
        return fails
    }

    /** İlk kare çizildi ve uygulama [HEALTHY_MS] ayakta kaldı: açılış başarılı. */
    fun healthy(prefs: SharedPreferences) { prefs.edit().remove(KEY_UP).putInt(KEY_FAILS, 0).apply() }

    /** Kullanıcı normal yoldan çıktı / uygulama arka plana geçti: başarısız açılış sayılmaz. */
    fun leftNormally(prefs: SharedPreferences) { prefs.edit().remove(KEY_UP).apply() }

    /** Sayaç sıfırlanır, bir sonraki deneme temiz başlar. */
    fun reset(prefs: SharedPreferences) { prefs.edit().remove(KEY_UP).remove("last").remove("boot").putInt(KEY_FAILS, 0).commit() }

    internal fun clean(context: Context, level: Int) {
        val files = context.filesDir
        val names = mutableListOf("home_snapshot.bin", "home2.bin", "iptv_catalog.bin")
        if (level >= 2) names += listOf("stream.json.gz", "stream.bin", "tmdb.json.gz", "youtube.json", "free.json.gz", "free-tv.json.gz")
        names.forEach { runCatching { File(files, it).delete() } }
        runCatching { context.getSharedPreferences("posters", Context.MODE_PRIVATE).edit().clear().commit() }
        runCatching { File(context.cacheDir, "image_cache").deleteRecursively() }
        runCatching { File(context.cacheDir, "updates").deleteRecursively() }
    }

    private fun version(context: Context) =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
}
