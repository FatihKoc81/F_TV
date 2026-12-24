package com.iptvplayer.app.data

import java.security.MessageDigest

/** Yetişkin içerik algılama ve şifre (PIN) yardımcıları. */
object Adult {
    private val pattern = Regex(
        "(?i)(\\bxxx\\b|\\badults?\\b|for adults|\\+18|18\\+|\\bporn|\\beroti[ck]|yeti[şs]kin|\\bnsfw\\b|\\bplayboy\\b|\\bhustler\\b|\\bbrazzers\\b|\\bpenthouse\\b|\\bredlight\\b|\\bprivate\\s*(tv|gold)\\b)"
    )

    // Ön eleme: bu parçalardan hiçbiri yoksa yukarıdaki ifade eşleşemez
    private val adultHints = Hints("xxx", "adult", "18", "porn", "eroti", "yeti", "nsfw", "playboy", "hustler", "brazzers", "penthouse", "redlight", "private")
    private fun adultText(s: String) = adultHints.any(s) && pattern.containsMatchIn(s)

    fun isAdult(c: Channel) = adultText(c.group) || adultText(c.name)

    // Sevişme ağırlıklı filmler (sahip 2026-12-12): kaldırılmaz, sıraların sonuna itilir
    private val steamyText = Regex(
        "(?i)(\\bsex|\\bseks(?!en)|erot|cinsel|sexual|sensual|şehvet|\\blust\\b|seduc|baştan çıkar|fifty shades|grinin elli|365 (days|gün)|nymphomaniac|\\banora\\b|strip(per|tiz)|\\bescort|fahişe|gigolo|jigolo|swinger|kama ?sutra|tutkulu bir ilişki|yasak (aşk|ilişki))"
    )
    private val steamyHints = Hints("sex", "seks", "erot", "cinsel", "sensual", "şehvet", "lust", "seduc", "baştan", "fifty", "grinin", "365",
        "nympho", "anora", "strip", "escort", "fahişe", "gigolo", "jigolo", "swinger", "kama", "tutkulu", "yasak")
    private fun steamy(s: String?) = steamyHints.any(s) && steamyText.containsMatchIn(s!!)
    private val adultAge = Regex("(?i)^(18\\+?|r18|nc-17|x)$")

    fun isSteamy(c: Channel): Boolean =
        steamy(c.group) || c.genres.any(::steamy) || steamy(c.name) || steamy(c.originalName) || steamy(c.description) ||
            (c.age != null && adultAge.matches(c.age.trim()) && c.genres.any { it.startsWith("Romant", ignoreCase = true) })

    /** Sıralamayı bozmadan sevişme ağırlıklı filmleri listenin sonuna alır. */
    fun demoteSteamy(list: List<Channel>): List<Channel> { val (s, rest) = list.partition(::isSteamy); return rest + s }

    fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest(("f-iptv:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }
}
