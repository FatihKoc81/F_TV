package com.iptvplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rapor adres ve hesap bilgisi taşımaz (sahip 2026-12-19). */
class ReporterTest {
    @Test fun removesAddressesAndNumbers() = assertEquals(
        "Hata [adres] kullanıcı [sayı]\n  at a.b(C.kt:24)",
        Reporter.clean("Hata http://ornek.tv:8080/movie/ali/sifre/123.mkv kullanıcı 905551234567\n  at a.b(C.kt:24)"))

    /** GitHub'daki sanal TV'nin raporu gece bakımına gerçek hata gibi gitmez; gerçek TV ve telefon gönderir. */
    @Test fun virtualDevicesDoNotReport() {
        assertTrue(Reporter.virtual("ranchu", "google/atv_x86/generic_x86:11/RTU1.200607.001/1:userdebug/dev-keys"))
        assertTrue(Reporter.virtual("ranchu", "google/sdk_gphone64_x86_64/emulator64_x86_64_arm64:14/UE1A/1:userdebug/dev-keys"))
        assertFalse(Reporter.virtual("qcom", "HONOR/DNP-NX9/HNDNP-Q:15/HONORDNP-N49/9.0:user/release-keys"))
        assertFalse(Reporter.virtual("mt5887", "TCL/BeyondTV/BeyondTV:11/RTM6.230109/1:user/release-keys"))
    }
}
