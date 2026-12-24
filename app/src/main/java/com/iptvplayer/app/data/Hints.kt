package com.iptvplayer.app.data

/**
 * Düzenli ifadelerden önceki ucuz ön eleme (sahip 2026-12-24: TV'de açılış 20 sn). On binlerce adın her birinde regex
 * çalıştırmak TV işlemcisinde saniyeler sürüyor; bu kelimelerden hiçbiri geçmiyorsa regex zaten eşleşemez.
 * Metin bir kez, soldan sağa taranır.
 */
class Hints(vararg words: String) {
    private val byFirst = HashMap<Char, MutableList<String>>()
    private val ascii = BooleanArray(128)
    private var other = false

    init {
        for (w in words) for (c in setOf(w[0].lowercaseChar(), w[0].uppercaseChar())) {
            byFirst.getOrPut(c) { ArrayList() } += w
            if (c.code < 128) ascii[c.code] = true else other = true
        }
    }

    fun any(s: String?): Boolean {
        if (s.isNullOrEmpty()) return false
        for (i in s.indices) {
            val c = s[i]
            if (if (c.code < 128) !ascii[c.code] else !other) continue
            val l = byFirst[c] ?: continue
            for (w in l) if (s.regionMatches(i, w, 0, w.length, ignoreCase = true)) return true
        }
        return false
    }
}
