package com.iptvplayer.app

import com.iptvplayer.app.data.Channel

/** İBRAHİM (sahip 2026-12-14): Aksiyon sırasının ilk filmi yerine Eşref Rüya dizisi. Geri kalan her şey F TV ile aynı. */
object Brand {
    const val PIN_GENRE = "Aksiyon"
    const val PIN_TITLE = "Eşref Rüya"

    /** Platform paketi yüklenemezse de görünsün diye paketteki kaydın kopyası (Prime Video). */
    val fallback = Channel(
        name = PIN_TITLE, originalName = "Esref Rüya", kind = "show", year = 2025,
        url = "primevideo://ts463519|https://app.primevideo.com/detail?gti=amzn1.dv.gti.f288ef70-1f7e-4345-825d-e034abc0e37a",
        logo = "https://images.justwatch.com/poster/329362036/s332/esref-ruya.jpg",
        backdrop = "https://images.justwatch.com/backdrop/327752482/s1440/esref-ruya.jpg",
        group = "Aksiyon", genres = listOf("Aksiyon", "Suç", "Dram", "Gerilim"), runtime = 142, age = "16+",
        score = 6.7, votes = 9571, cast = listOf("Çağatay Ulusoy", "Demet Özdemir", "Büşra Develi"), directors = listOf("Uluç Bayraktar"),
        seasons = 2, episodes = 47,
        description = "Eşref, çocukken uzaktan aşık olduğu ve \"Rüya\" adını verdiği kızı yıllarca ararken güçlü bir mafya üyesine dönüşür. " +
            "İdealist bir müzisyen olan Nisan, Eşref’in işlettiği otelde gerçekleşen bir düğünde sahne almasıyla kendini büyük bir tehlikenin içinde bulur.",
    )

    // Türkçe harfler sadeleşir: "Esref Ruya" / "EŞREF RÜYA" de eşleşir
    private fun key(n: String) = n.lowercase(java.util.Locale("tr"))
        .map { when (it) { 'ş' -> 's'; 'ü' -> 'u'; 'ğ' -> 'g'; 'ı' -> 'i'; 'ö' -> 'o'; 'ç' -> 'c'; 'â' -> 'a'; 'î' -> 'i'; else -> it } }
        .filter { it.isLetterOrDigit() }.joinToString("")

    /** Uygulama içinde açılan Eşref Rüya (IPTV dizisi, arşiv, YouTube) önce; yoksa platform kaydı (yönlendirme açıksa açılır). */
    fun pick(all: List<Channel>): Channel {
        val k = key(PIN_TITLE)
        val same = all.filter { key(it.name).contains(k) }
        return same.firstOrNull { !com.iptvplayer.app.data.StreamSource.isStream(it.url) && !com.iptvplayer.app.data.FreeSource.isFree(it.url) }
            ?: same.firstOrNull { it.url.startsWith("primevideo://") } ?: same.firstOrNull() ?: fallback
    }

    /**
     * KİLİT (sahip 2026-12-15: "nereye yazarsan yaz bir kilit koy; her ne olursa olsun açılan versiyonu hep Aksiyon'da ilk sırada"):
     * adında "aksiyon" geçen her sırada ilk kart Eşref Rüya'dır (uygulamada açılan IPTV kaydı öncelikli). Zaten ilkse dokunulmaz.
     */
    fun pinRows(rows: List<Pair<String, List<Channel>>>, all: List<Channel>): List<Pair<String, List<Channel>>> {
        if (rows.none { isPinRow(it.first) }) return rows
        val show = pick(all + rows.flatMap { it.second })
        val pinKey = key(PIN_TITLE)
        return rows.map { (g, l) ->
            if (!isPinRow(g)) g to l
            else if (l.firstOrNull()?.url == show.url) g to l
            else {
                val rest = l.filterNot { key(it.name).contains(pinKey) }
                g to (listOf(show) + rest.drop(1))
            }
        }
    }

    fun isPinRow(g: String) = key(g).contains(key(PIN_GENRE))
}
