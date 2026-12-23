package com.iptvplayer.app.data

/**
 * "Tuzlu Kahve 9. bölüm", "tuzlu kahve dokuzuncu bölüm", "Kuruluş Osman 2. sezon 5. bölüm", "Dark S2E5"
 * gibi aramalardan dizi adı, bölüm ve (varsa) sezon çıkarır (sahip 2026-12-19: söylenen bölüm doğrudan açılsın).
 */
data class EpisodeQuery(val title: String, val episode: Int, val season: Int? = null) {
    companion object {
        private val ORD = mapOf(
            "birinci" to 1, "ilk" to 1, "ikinci" to 2, "üçüncü" to 3, "dördüncü" to 4, "beşinci" to 5, "altıncı" to 6,
            "yedinci" to 7, "sekizinci" to 8, "dokuzuncu" to 9, "onuncu" to 10, "yirminci" to 20, "otuzuncu" to 30,
            "kırkıncı" to 40, "ellinci" to 50, "altmışıncı" to 60, "yetmişinci" to 70, "sekseninci" to 80, "doksanıncı" to 90,
            "yüzüncü" to 100,
        )
        private val TENS = mapOf("on" to 10, "yirmi" to 20, "otuz" to 30, "kırk" to 40, "elli" to 50, "altmış" to 60,
            "yetmiş" to 70, "seksen" to 80, "doksan" to 90, "yüz" to 100)
        // \b Türkçe harflerde JVM ile Android'de farklı çalışır; sınır elle yazılır
        private const val B = "(?<![\\p{L}\\d])"
        private const val E = "(?![\\p{L}\\d])"
        private const val NUM = "(\\d{1,4})\\s*\\.?"
        private const val EP = "(?:bölüm|bolum|bölümü|bolumu|bölümünü|bolumunu|episode|ep)"
        private const val SE = "(?:sezon|sezonun|sezonu|season)"
        private val SXE = Regex("(?iu)${B}s(\\d{1,2})\\s*e(\\d{1,4})$E")
        private val NUM_EP = Regex("(?iu)$NUM\\s*$EP$E")
        private val EP_NUM = Regex("(?iu)$B$EP\\s*$NUM(?!\\d)")
        private val NUM_SE = Regex("(?iu)$NUM\\s*$SE$E")
        private val SE_NUM = Regex("(?iu)$B$SE\\s*$NUM(?!\\d)")

        /** Söylenen sıra sayılarını rakama çevirir: "yirmi dokuzuncu bölüm" → "29. bölüm". */
        fun ordinalsToDigits(text: String): String {
            val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
            val out = mutableListOf<String>()
            var i = 0
            while (i < words.size) {
                val w = words[i].lowercase(java.util.Locale("tr"))
                val tens = TENS[w]
                val next = words.getOrNull(i + 1)?.lowercase(java.util.Locale("tr"))
                if (tens != null && next != null && ORD[next] != null && ORD[next]!! < 10) {
                    out += "${tens + ORD[next]!!}."; i += 2; continue
                }
                val o = ORD[w]
                if (o != null && next != null && (next.startsWith("bölüm") || next.startsWith("bolum") || next.startsWith("sezon"))) {
                    out += "$o."; i++; continue
                }
                out += words[i]; i++
            }
            return out.joinToString(" ")
        }

        fun parse(raw: String): EpisodeQuery? {
            val q = ordinalsToDigits(raw.trim())
            var rest = q
            var season: Int? = null
            var episode: Int? = null
            SXE.find(rest)?.let { m ->
                season = m.groupValues[1].toInt(); episode = m.groupValues[2].toInt(); rest = rest.removeRange(m.range)
            }
            if (episode == null) {
                (NUM_SE.find(rest) ?: SE_NUM.find(rest))?.let { m -> season = m.groupValues[1].toInt(); rest = rest.removeRange(m.range) }
                (NUM_EP.find(rest) ?: EP_NUM.find(rest))?.let { m -> episode = m.groupValues[1].toInt(); rest = rest.removeRange(m.range) }
            }
            val ep = episode ?: return null
            if (ep <= 0) return null
            val title = rest.replace(Regex("(?iu)$B(dizisi(nin)?|dizinin|filmi|aç|oynat|izle|izlet|göster)$E"), " ")
                .replace(Regex("[\\-–:,.'’]+"), " ").replace(Regex("\\s+"), " ").trim()
            if (title.length < 2) return null
            return EpisodeQuery(title, ep, season)
        }
    }
}
