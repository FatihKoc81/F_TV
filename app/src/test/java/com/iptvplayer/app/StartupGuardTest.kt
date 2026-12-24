package com.iptvplayer.app

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Açılış koruması (sahip 2026-12-20): başarısız açılıştan sonra uygulama kendini onarır, hesap verisi silinmez. */
@RunWith(RobolectricTestRunner::class)
class StartupGuardTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()
    private val prefs = ctx.getSharedPreferences("crash", Context.MODE_PRIVATE)

    @Test fun healthyStartCountsNothing() {
        assertEquals(0, StartupGuard.begin(ctx, prefs))
        StartupGuard.healthy(prefs)
        assertEquals(0, StartupGuard.begin(ctx, prefs))
    }

    @Test fun leavingNormallyIsNotAFailure() {
        StartupGuard.begin(ctx, prefs)
        StartupGuard.leftNormally(prefs)
        assertEquals(0, StartupGuard.begin(ctx, prefs))
    }

    @Test fun failedStartCleansCachesButKeepsAccount() {
        val snapshot = File(ctx.filesDir, "home_snapshot.bin").apply { writeText("bozuk") }
        val playlist = File(ctx.filesDir, "playlists/hesap.m3u").apply { parentFile!!.mkdirs(); writeText("#EXTM3U") }
        ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE).edit().putString("playlists", "[]").commit()
        ctx.getSharedPreferences("posters", Context.MODE_PRIVATE).edit().putStringSet("wide", setOf("a")).commit()
        StartupGuard.begin(ctx, prefs)            // açıldı, 25 sn dolmadan öldü ("up" kaldı)
        assertEquals(1, StartupGuard.begin(ctx, prefs))
        assertFalse(snapshot.exists())
        assertTrue(playlist.exists())
        assertEquals("[]", ctx.getSharedPreferences("iptv", Context.MODE_PRIVATE).getString("playlists", null))
        assertTrue(ctx.getSharedPreferences("posters", Context.MODE_PRIVATE).all.isEmpty())
    }

    // Güncelleme açılışın ilk saniyelerinde kurulursa kayıtlı ana sayfa silinmez (sahip 2026-12-24)
    @Test fun updateDuringStartKeepsHomePage() {
        val home = File(ctx.filesDir, "home2.bin").apply { writeText("x") }
        prefs.edit().putString("up", "Sürüm 0.0.1-eski açıldı, ilk kare/25 sn bekleniyor").commit()
        assertEquals(0, StartupGuard.begin(ctx, prefs))
        assertTrue(home.exists())
        // Eski sürüm gerçekten çöktüyse yine başarısız sayılır
        prefs.edit().putString("up", "Sürüm 0.0.1-eski açıldı").putString("last", "Sürüm 0.0.1-eski\nhata").commit()
        assertEquals(1, StartupGuard.begin(ctx, prefs))
        assertFalse(home.exists())
    }

    @Test fun crashRecordCountsAndIsCleared() {
        assertEquals(0, StartupGuard.begin(ctx, prefs)); StartupGuard.healthy(prefs)
        prefs.edit().putString("last", "Sürüm 1\njava.lang.IllegalStateException").commit()
        assertEquals(1, StartupGuard.begin(ctx, prefs))
        assertEquals(null, prefs.getString("last", null))
        File(ctx.filesDir, "stream.json.gz").writeText("bozuk")
        assertEquals(2, StartupGuard.begin(ctx, prefs))  // art arda ikinci: indirilen paketler de silinir
        assertFalse(File(ctx.filesDir, "stream.json.gz").exists())
        assertEquals(3, StartupGuard.begin(ctx, prefs))
        StartupGuard.reset(prefs)
        assertEquals(0, StartupGuard.begin(ctx, prefs))
    }
}
