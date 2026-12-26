package com.iptvplayer.app.data

/** Aynı filmin farklı yazılışlarını eşleştiren anahtar: yıl, dil ve kalite etiketleri atılır, Türkçe küçük harf, yalnız harf/rakam. */
object TitleKey {
    private val TAGS = arrayOf("tr", "türkçe", "dublaj", "altyazı", "altyazılı", "hd", "fhd", "uhd", "4k", "1080p", "720p")

    fun of(name: String): String {
        val n = if ('(' in name || '[' in name) M3uParser.cleanName(name) else name
        val out = StringBuilder(n.length)
        var i = 0
        while (i < n.length) {
            if (!word(n[i])) { i++; continue }
            var j = i + 1
            while (j < n.length && word(n[j])) j++
            if (!year(n, i, j) && !tag(n, i, j)) for (k in i until j) {
                val c = n[k]
                val m = when (c) { 'I' -> 'ı'; 'İ' -> 'i'; else -> c.lowercaseChar() }
                if (m.isLetterOrDigit()) out.append(m)
            }
            i = j
        }
        return out.toString()
    }

    private fun word(c: Char) = c.isLetterOrDigit() || c == '_'
    private fun year(s: String, a: Int, b: Int) = b - a == 4 && ((s[a] == '1' && s[a + 1] == '9') || (s[a] == '2' && s[a + 1] == '0')) &&
        s[a + 2] in '0'..'9' && s[a + 3] in '0'..'9'
    private fun tag(s: String, a: Int, b: Int): Boolean {
        val n = b - a
        if (n > 9 || n < 2) return false
        for (t in TAGS) if (t.length == n && s.regionMatches(a, t, 0, n, ignoreCase = true)) return true
        return false
    }
}
