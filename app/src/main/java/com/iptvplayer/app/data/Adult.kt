package com.iptvplayer.app.data

import java.security.MessageDigest

/** Yetişkin içerik algılama ve şifre (PIN) yardımcıları. */
object Adult {
    private val pattern = Regex(
        "(?i)(\\bxxx\\b|\\badults?\\b|for adults|\\+18|18\\+|\\bporn|\\beroti[ck]|yeti[şs]kin|\\bnsfw\\b|\\bplayboy\\b|\\bhustler\\b|\\bbrazzers\\b|\\bpenthouse\\b|\\bredlight\\b|\\bprivate\\s*(tv|gold)\\b)"
    )

    fun isAdult(c: Channel) = pattern.containsMatchIn(c.group) || pattern.containsMatchIn(c.name)

    // Sevişme ağırlıklı filmler (sahip 2026-12-12): kaldırılmaz, sıraların sonuna itilir
    private val steamyText = Regex(
        "(?i)(\\bsex|\\bseks(?!en)|erot|cinsel|sexual|sensual|şehvet|\\blust\\b|seduc|baştan çıkar|fifty shades|grinin elli|365 (days|gün)|nymphomaniac|\\banora\\b|strip(per|tiz)|\\bescort|fahişe|gigolo|jigolo|swinger|kama ?sutra|tutkulu bir ilişki|yasak (aşk|ilişki))"
    )
    private val adultAge = Regex("(?i)^(18\\+?|r18|nc-17|x)$")

    fun isSteamy(c: Channel): Boolean =
        steamyText.containsMatchIn(c.group) || c.genres.any { steamyText.containsMatchIn(it) } ||
        steamyText.containsMatchIn(c.name) || steamyText.containsMatchIn(c.originalName ?: "") || steamyText.containsMatchIn(c.description ?: "") ||
            (adultAge.matches(c.age?.trim() ?: "") && c.genres.any { it.startsWith("Romant", ignoreCase = true) })

    /** Sıralamayı bozmadan sevişme ağırlıklı filmleri listenin sonuna alır. */
    fun demoteSteamy(list: List<Channel>): List<Channel> { val (s, rest) = list.partition(::isSteamy); return rest + s }

    fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest(("f-iptv:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }
}
