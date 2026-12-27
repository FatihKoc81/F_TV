package com.iptvplayer.app

import com.iptvplayer.app.data.Channel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandTest {
    private fun f(n: String) = Channel(name=n, url="https://fixture.invalid/movie/$n", kind="movie", language="tr", logo="https://fixture.invalid/poster.png")
    private fun series(name: String, id: String) = Channel(name=name, url="xtream-series://$id", kind="series",language="tr",logo="https://fixture.invalid/poster.png")
    @Test fun absentExactTitleLeavesEveryRowUntouched() {
        val rows=listOf("Aksiyon" to listOf(f("A"),f("Eşref Tek 2"),f("B")),"Dram" to listOf(f("C")))
        assertEquals(rows,Brand.pinRows(rows,listOf(series("Eşref Tek 2","wrong"))))
        assertEquals(rows,Brand.pinRows(rows,emptyList()))
        val old=Channel(name="Eşref Tek",url="primevideo://tmdb337372|https://fixture.invalid/fallback",kind="show",logo="https://fixture.invalid/poster.png")
        val cached=listOf("Aksiyon" to (listOf(old)+rows[0].second),rows[1])
        assertEquals(rows,Brand.pinRows(cached,emptyList()))
    }
    @Test fun promoteOneExactActualTitleWithoutDiscardingOtherFilms() {
        val a=f("A"); val b=f("B"); val c=f("Eşref Tek 2")
        val z=series("TR: EŞREF TEK (2026)","z"); val real=series("Eşref Tek","a")
        val rows=listOf("Aksiyon" to listOf(a,z,b,c),"Dram" to listOf(f("D")),"Action Clips" to listOf(f("E")))
        val out=Brand.pinRows(rows,listOf(z,real,real,f("Eşref Tek")))
        assertEquals(listOf(real,a,b,c),out[0].second)
        assertEquals(rows.drop(1),out.drop(1))
        assertEquals(out,Brand.pinRows(out,listOf(real,z)))
    }
    @Test fun noUnrenderableFallbackAndPreferredRealSeries() {
        val row=listOf("Aksiyon" to listOf(f("A"),f("B")))
        val hidden=series("Eşref Tek","a").copy(logo=null)
        assertEquals(row,Brand.pinRows(row,listOf(hidden)))
        val real=series("Esref Tek","b")
        assertEquals(real,Brand.pinRows(row,listOf(hidden,f("Eşref Tek"),real))[0].second.first())
    }
    @Test fun largeCatalogCacheRemainsFast() {
        val all=List(200_000){f("Film$it")}+series("EŞREF TEK","fixture")
        val rows=listOf("Aksiyon" to listOf(f("A"),f("B")))
        Brand.pinRows(rows,all)
        val t0=System.nanoTime()
        val result=Brand.pinRows(rows,all)
        assertEquals("xtream-series://fixture",result[0].second.first().url)
        assertTrue("cached selection exceeded 300ms", (System.nanoTime()-t0)/1_000_000 < 300)
    }
}
