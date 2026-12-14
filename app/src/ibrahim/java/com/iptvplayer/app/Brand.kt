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

    fun pick(stream: List<Channel>): Channel =
        stream.firstOrNull { it.name == PIN_TITLE && it.kind == "show" && it.url.startsWith("primevideo://") }
            ?: stream.firstOrNull { it.name == PIN_TITLE && it.kind == "show" } ?: fallback

    /** Aksiyon sırasında yalnız ilk film Eşref Rüya ile yer değiştirir. */
    fun pinRows(rows: List<Pair<String, List<Channel>>>, stream: List<Channel>): List<Pair<String, List<Channel>>> {
        val i = rows.indexOfFirst { it.first == PIN_GENRE }
        if (i < 0) return rows
        val show = pick(stream)
        val rest = rows[i].second.filterNot { it.name == PIN_TITLE }
        val list = listOf(show) + rest.drop(1)
        return rows.toMutableList().also { it[i] = PIN_GENRE to list }
    }
}
