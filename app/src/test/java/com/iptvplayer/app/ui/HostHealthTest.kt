package com.iptvplayer.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Afiş sunucusu cevap vermeyince (sahip 2026-12-26: "içleri boş") ne zaman kapalı sayılır, ne zaman yoklanır, ne zaman döner. */
class HostHealthTest {
    private var now = 1_000L
    private val h = HostHealth { now }
    private val catalog = "https://images.justwatch.com/"
    private val poster = "https://images.justwatch.com/poster/1/s332/a.jpg"

    @Test fun origin() {
        assertEquals(catalog, HostHealth.origin(poster))
        assertEquals("http://iptv.example:8080/", HostHealth.origin("http://iptv.example:8080/images/1.png"))
        assertNull(HostHealth.origin("file:///data/a.png"))
        assertNull(HostHealth.origin("https://adres-yolsuz"))
    }

    @Test fun kapanir() {
        repeat(HostHealth.LIMIT - 1) { assertFalse(h.fail(catalog)) }
        assertFalse(h.isDown(poster))
        assertTrue(h.fail(catalog))
        assertTrue(h.isDown(poster))
        assertFalse("öteki sunucu etkilenmez", h.isDown("http://iptv.example/1.png"))
        assertFalse("bir kez haber verilir", h.fail(catalog))
    }

    @Test fun aradaGelenAfisSayaciSifirlar() {
        repeat(10) { repeat(HostHealth.LIMIT - 1) { h.fail(catalog) }; assertFalse(h.ok(catalog)) }
        assertFalse(h.isDown(poster))
    }

    /** Afiş veren sunucu bir anlık takılmayla kapanırsa sıralar kaybolup geri geliyor, kumandayla inerken seçim kayıyordu. */
    @Test fun calisanSunucuAnlikKesintideKapanmaz() {
        h.ok(catalog)
        repeat(HostHealth.LIMIT_SEEN * 2) { assertFalse(h.fail(catalog)) }
        now += HostHealth.QUIET
        assertTrue("uzun sessizlikte kapanır", h.fail(catalog))
        assertTrue(h.isDown(poster))
    }

    @Test fun calisanSunucuAzHatadaKapanmaz() {
        h.ok(catalog); now += HostHealth.QUIET * 6
        repeat(HostHealth.LIMIT_SEEN - 1) { assertFalse(h.fail(catalog)) }
        assertTrue(h.fail(catalog))
    }

    @Test fun yoklanirVeDoner() {
        repeat(HostHealth.LIMIT) { h.fail(catalog) }
        assertTrue(h.due().isEmpty())
        now += HostHealth.FIRST_REST
        assertEquals(listOf(catalog), h.due())
        h.fail(catalog)
        assertTrue("başarısız yoklamadan sonra yine beklenir", h.due().isEmpty())
        now += HostHealth.LONG_REST
        assertEquals(listOf(catalog), h.due())
        assertTrue(h.ok(catalog))
        assertFalse(h.isDown(poster)); assertTrue(h.due().isEmpty())
    }

    @Test fun oncekiAcilistaKapali() {
        h.startDown(catalog)
        assertTrue(h.isDown(poster)); assertEquals(listOf(catalog), h.due())
    }
}
