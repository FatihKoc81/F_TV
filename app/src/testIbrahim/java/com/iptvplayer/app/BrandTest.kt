package com.iptvplayer.app

import com.iptvplayer.app.data.Channel
import org.junit.Assert.assertEquals
import org.junit.Test

class BrandTest {
    private fun f(n: String) = Channel(name = n, url = "u://$n", kind = "movie")

    @Test
    fun esrefRuyaReplacesFirstActionFilmOnly() {
        val rows = listOf("Aksiyon" to listOf(f("A"), f("B"), f("C")), "Dram" to listOf(f("D"), f("E")))
        val stream = listOf(Channel(name = "Eşref Tek", url = "primevideo://ts463519|x", kind = "show"))
        val out = Brand.pinRows(rows, stream)
        assertEquals(listOf("Eşref Tek", "B", "C"), out[0].second.map { it.name })
        assertEquals("primevideo://ts463519|x", out[0].second[0].url)
        assertEquals(rows[1], out[1])
        // Paket yoksa yedek kayıt
        assertEquals("Eşref Tek", Brand.pinRows(rows, emptyList())[0].second[0].name)
        assertEquals(listOf("D", "E"), Brand.pinRows(listOf("Dram" to listOf(f("D"), f("E"))), stream)[0].second.map { it.name })
    }

    @Test
    fun inAppEsrefRuyaWinsOverPlatform() {
        val rows = listOf("Aksiyon" to listOf(f("A"), f("B")))
        val all = listOf(Channel(name = "Eşref Tek", url = "primevideo://ts463519|x", kind = "show"),
            Channel(name = "TR: Eşref Tek", url = "xtream-series://42"))
        assertEquals("xtream-series://42", Brand.pinRows(rows, all)[0].second[0].url)
    }

    @Test
    fun bigCatalogIsFast() {
        // Donma (2026-12-19): 200 bin adlık katalogda pinRows ana iş parçacığını kilitlemesin
        val all = List(200_000) { f("Film Adı Uzunca Bir Başlık $it") } + Channel(name = "EŞREF TEK", url = "xtream-series://7")
        val rows = listOf("Aksiyon" to listOf(f("A"), f("B")))
        Brand.pinRows(rows, all)
        val t0 = System.nanoTime()
        val out = Brand.pinRows(rows, all)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals("xtream-series://7", out[0].second[0].url)
        org.junit.Assert.assertTrue("pinRows $ms ms sürdü", ms < 300)
    }
}
