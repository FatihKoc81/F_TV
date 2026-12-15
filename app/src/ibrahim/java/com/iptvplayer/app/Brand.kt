package com.iptvplayer.app

import com.iptvplayer.app.data.Channel

/** İBRAHİM (sahip 2026-12-14): Aksiyon sırasının ilk filmi yerine Eşref Tek dizisi (sahip 2026-12-15, önce Eşref Rüya idi). Geri kalan her şey F TV ile aynı. */
object Brand {
    const val PIN_GENRE = "Aksiyon"
    const val PIN_TITLE = "Eşref Tek"

    /** Platform paketi yüklenemezse de görünsün diye Prime Video kaydı (TMDB 337372). */
    val fallback = Channel(
        name = PIN_TITLE, originalName = "Esref Tek", kind = "show", year = 2026,
        url = "primevideo://tmdb337372|https://www.primevideo.com/search?phrase=E%C5%9Fref%20Tek",
        logo = "https://image.tmdb.org/t/p/w342/e1hj14Ry0CnYeZfcheKbpt2LXXz.jpg",
        backdrop = "https://image.tmdb.org/t/p/w1280/5cVCYkEhGyRCO7VuBttPY1q8BVl.jpg",
        group = "Aksiyon", genres = listOf("Aksiyon", "Suç"), runtime = 120, age = "16+",
        score = 8.3, votes = 6, cast = listOf("Çağatay Ulusoy", "Aybüke Pusat", "Görkem Sevindik"), directors = listOf("Ethem Özışık"),
        seasons = 1, episodes = 8,
        description = "Eşref Rüya evreninde geçen Eşref Tek, Eşref’in suç dünyasına adım attığı ilk yıllara ve Kadir’le kurduğu ittifaka odaklanır. " +
            "Dizi, Eşref’i gelecekteki hâline dönüştüren geçmişini, seçimlerini ve ilişkilerini anlatır.",
    )

    // Türkçe harfler sadeleşir: "Esref Tek" / "EŞREF TEK" de eşleşir
    private fun key(n: String) = n.lowercase(java.util.Locale("tr"))
        .map { when (it) { 'ş' -> 's'; 'ü' -> 'u'; 'ğ' -> 'g'; 'ı' -> 'i'; 'ö' -> 'o'; 'ç' -> 'c'; 'â' -> 'a'; 'î' -> 'i'; else -> it } }
        .filter { it.isLetterOrDigit() }.joinToString("")

    /** Uygulama içinde açılan Eşref Tek (IPTV dizisi, arşiv, YouTube) önce; yoksa platform kaydı (yönlendirme açıksa açılır). */
    fun pick(all: List<Channel>): Channel {
        val k = key(PIN_TITLE)
        val same = all.filter { key(it.name).contains(k) }
        return same.firstOrNull { !com.iptvplayer.app.data.StreamSource.isStream(it.url) && !com.iptvplayer.app.data.FreeSource.isFree(it.url) }
            ?: same.firstOrNull { it.url.startsWith("primevideo://") } ?: same.firstOrNull() ?: fallback
    }

    /**
     * KİLİT (sahip 2026-12-15: "nereye yazarsan yaz bir kilit koy; her ne olursa olsun açılan versiyonu hep Aksiyon'da ilk sırada"):
     * adında "aksiyon" geçen her sırada ilk kart Eşref Tek'tir (uygulamada açılan IPTV kaydı öncelikli). Zaten ilkse dokunulmaz.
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
