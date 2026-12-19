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
    private fun key(n: String): String {
        val sb = StringBuilder(n.length)
        for (c0 in n) {
            val c = when (c0) { 'I' -> 'ı'; 'İ' -> 'i'; else -> c0.lowercaseChar() }
            val m = when (c) { 'ş' -> 's'; 'ü' -> 'u'; 'ğ' -> 'g'; 'ı' -> 'i'; 'ö' -> 'o'; 'ç' -> 'c'; 'â' -> 'a'; 'î' -> 'i'; else -> c }
            if (m.isLetterOrDigit()) sb.append(m)
        }
        return sb.toString()
    }
    private val PIN_KEY = key(PIN_TITLE)

    // Donma (sahip 2026-12-19, TV'de 5+ sn): ana sayfa her çizildiğinde 100 binlik katalogdaki her ad harf harf dönüştürülüyordu.
    // Artık önce ucuz ön eleme ("tek" geçmeyen ad atlanır), katalog sonucu da aynı liste için bir kez hesaplanır.
    private fun isPin(c: Channel) = c.name.contains("tek", ignoreCase = true) && key(c.name).contains(PIN_KEY)

    private fun best(same: List<Channel>): Channel? =
        same.firstOrNull { !com.iptvplayer.app.data.StreamSource.isStream(it.url) && !com.iptvplayer.app.data.FreeSource.isFree(it.url) }
            ?: same.firstOrNull { it.url.startsWith("primevideo://") } ?: same.firstOrNull()

    @Volatile private var cacheFor: List<Channel>? = null
    @Volatile private var cacheSame: List<Channel> = emptyList()
    private fun matchesIn(all: List<Channel>): List<Channel> {
        if (all === cacheFor) return cacheSame
        val same = all.filter(::isPin)
        cacheSame = same; cacheFor = all
        return same
    }

    /** Uygulama içinde açılan Eşref Tek (IPTV dizisi, arşiv, YouTube) önce; yoksa platform kaydı (yönlendirme açıksa açılır). */
    fun pick(all: List<Channel>): Channel = best(matchesIn(all)) ?: fallback

    /**
     * KİLİT (sahip 2026-12-15: "nereye yazarsan yaz bir kilit koy; her ne olursa olsun açılan versiyonu hep Aksiyon'da ilk sırada"):
     * adında "aksiyon" geçen her sırada ilk kart Eşref Tek'tir (uygulamada açılan IPTV kaydı öncelikli). Zaten ilkse dokunulmaz.
     */
    fun pinRows(rows: List<Pair<String, List<Channel>>>, all: List<Channel>): List<Pair<String, List<Channel>>> {
        if (rows.none { isPinRow(it.first) }) return rows
        val show = best(matchesIn(all) + rows.flatMap { it.second }.filter(::isPin)) ?: fallback
        return rows.map { (g, l) ->
            if (!isPinRow(g)) g to l
            else if (l.firstOrNull()?.url == show.url) g to l
            else {
                val rest = l.filterNot(::isPin)
                g to (listOf(show) + rest.drop(1))
            }
        }
    }

    fun isPinRow(g: String) = key(g).contains(key(PIN_GENRE))
}
