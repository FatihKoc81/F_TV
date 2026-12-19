package com.iptvplayer.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** Rapor adres ve hesap bilgisi taşımaz (sahip 2026-12-19). */
class ReporterTest {
    @Test fun removesAddressesAndNumbers() = assertEquals(
        "Hata [adres] kullanıcı [sayı]\n  at a.b(C.kt:24)",
        Reporter.clean("Hata http://ornek.tv:8080/movie/ali/sifre/123.mkv kullanıcı 905551234567\n  at a.b(C.kt:24)"))
}
