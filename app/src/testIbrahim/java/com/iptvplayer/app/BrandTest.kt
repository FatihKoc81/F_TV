package com.iptvplayer.app

import com.iptvplayer.app.data.Channel
import org.junit.Assert.assertEquals
import org.junit.Test

class BrandTest {
    private fun f(n: String) = Channel(name = n, url = "u://$n", kind = "movie")

    @Test
    fun esrefRuyaReplacesFirstActionFilmOnly() {
        val rows = listOf("Aksiyon" to listOf(f("A"), f("B"), f("C")), "Dram" to listOf(f("D"), f("E")))
        val stream = listOf(Channel(name = "Eşref Rüya", url = "primevideo://ts463519|x", kind = "show"))
        val out = Brand.pinRows(rows, stream)
        assertEquals(listOf("Eşref Rüya", "B", "C"), out[0].second.map { it.name })
        assertEquals("primevideo://ts463519|x", out[0].second[0].url)
        assertEquals(rows[1], out[1])
        // Paket yoksa yedek kayıt
        assertEquals("Eşref Rüya", Brand.pinRows(rows, emptyList())[0].second[0].name)
        assertEquals(listOf("D", "E"), Brand.pinRows(listOf("Dram" to listOf(f("D"), f("E"))), stream)[0].second.map { it.name })
    }

    @Test
    fun inAppEsrefRuyaWinsOverPlatform() {
        val rows = listOf("Aksiyon" to listOf(f("A"), f("B")))
        val all = listOf(Channel(name = "Eşref Rüya", url = "primevideo://ts463519|x", kind = "show"),
            Channel(name = "TR: Eşref Rüya", url = "xtream-series://42"))
        assertEquals("xtream-series://42", Brand.pinRows(rows, all)[0].second[0].url)
    }
}
