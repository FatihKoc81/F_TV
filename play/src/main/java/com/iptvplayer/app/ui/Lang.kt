package com.iptvplayer.app.ui

/** Dil kodu -> bayrak + kısa etiket. */
object Lang {
    private val FLAGS = mapOf(
        "tr" to "🇹🇷", "en" to "🇬🇧", "fr" to "🇫🇷", "de" to "🇩🇪", "it" to "🇮🇹", "es" to "🇪🇸", "ru" to "🇷🇺",
        "ja" to "🇯🇵", "zh" to "🇨🇳", "pt" to "🇵🇹", "sv" to "🇸🇪", "nl" to "🇳🇱", "ar" to "🇸🇦", "hi" to "🇮🇳",
    )
    fun badge(code: String) = "${FLAGS[code] ?: "🌐"} ${code.uppercase(java.util.Locale.forLanguageTag("tr"))}"
    fun isForeign(code: String?) = code != null && code != "tr"
}

enum class SortMode(val label: String) {
    POPULAR("En çok izlenen"), RATING("En yüksek puan"), NEWEST("En yeni"), OLDEST("En eski"), NAME("A-Z")
}

fun formatViews(v: Long): String = when {
    v >= 1_000_000 -> "%.1fM".format(v / 1_000_000.0)
    v >= 1_000 -> "%.0fB".format(v / 1_000.0)
    else -> v.toString()
} + " izlenme"
