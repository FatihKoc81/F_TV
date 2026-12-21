package com.iptvplayer.app.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Player

/**
 * Diziler için seslendirme ve alt yazı tercihi (sahip 2026-12-20): oynatıcının altında değil, dizi detay sayfasında seçilir;
 * oynatıcı her bölümde bu tercihi uygular.
 */
object TrackPrefs {
    val audioOptions = listOf("" to "Otomatik", "tr" to "Türkçe", "en" to "Orijinal (İngilizce)")
    val textOptions = listOf("" to "Otomatik", "off" to "Kapalı", "tr" to "Türkçe", "en" to "İngilizce")

    private fun prefs(c: Context) = c.getSharedPreferences("tracks", Context.MODE_PRIVATE)
    fun audio(c: Context): String = prefs(c).getString("audio", "") ?: ""
    fun text(c: Context): String = prefs(c).getString("text", "") ?: ""
    fun setAudio(c: Context, v: String) = prefs(c).edit().putString("audio", v).apply()
    fun setText(c: Context, v: String) = prefs(c).edit().putString("text", v).apply()

    fun label(c: Context): String {
        val a = audioOptions.firstOrNull { it.first == audio(c) }?.second ?: "Otomatik"
        val t = textOptions.firstOrNull { it.first == text(c) }?.second ?: "Otomatik"
        return "Ses: $a · Alt yazı: $t"
    }

    fun apply(c: Context, p: Player) {
        val a = audio(c)
        val t = text(c)
        val b = p.trackSelectionParameters.buildUpon()
        b.setPreferredAudioLanguage(a.ifEmpty { null })
        when (t) {
            "" -> {}
            "off" -> b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            else -> b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(t)
        }
        p.trackSelectionParameters = b.build()
    }

    /** Detay sayfasındaki seçim penceresi: önce seslendirme, sonra alt yazı. */
    fun showDialog(c: Context, onDone: () -> Unit = {}) {
        android.app.AlertDialog.Builder(c).setTitle("Seslendirme ve Alt Yazı")
            .setItems(arrayOf("Seslendirme: " + (audioOptions.firstOrNull { it.first == audio(c) }?.second ?: "Otomatik"),
                "Alt yazı: " + (textOptions.firstOrNull { it.first == text(c) }?.second ?: "Otomatik"))) { _, w ->
                val opts = if (w == 0) audioOptions else textOptions
                val cur = if (w == 0) audio(c) else text(c)
                android.app.AlertDialog.Builder(c).setTitle(if (w == 0) "Seslendirme" else "Alt yazı")
                    .setSingleChoiceItems(opts.map { it.second }.toTypedArray(), opts.indexOfFirst { it.first == cur }.coerceAtLeast(0)) { d, i ->
                        if (w == 0) setAudio(c, opts[i].first) else setText(c, opts[i].first)
                        d.dismiss(); onDone()
                    }.show()
            }.show()
    }
}
