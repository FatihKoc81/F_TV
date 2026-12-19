package com.iptvplayer.app.data

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** İzlemeye devam et (sahip 2026-12-19): kaldığı yer saklanır, bölüm dizisiyle birlikte geçmişte kalır. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchPositionTest {
    private val store get() = PlaylistStore(ApplicationProvider.getApplicationContext())

    @Test
    fun positionSavedAndCleared() {
        val s = store
        assertEquals(0L, s.resumePosition("http://x/ep9.mp4"))
        s.savePosition("http://x/ep9.mp4", 754_000, 2_700_000)
        assertEquals(754_000L, s.resumePosition("http://x/ep9.mp4"))
        s.markFinished("http://x/ep9.mp4")
        assertEquals(0L, s.resumePosition("http://x/ep9.mp4"))
        assertEquals(1f, s.watchedFraction("http://x/ep9.mp4"))
    }

    @Test
    fun episodeKeepsSeries() {
        val s = store
        val series = Channel("Tuzlu Kahve", "iptv-group://tuzlukahve", logo = "poster", kind = "series")
        val ep = Channel("9. Bölüm", "http://x/tk9.mp4", group = "Bölümler", kind = "movie")
        s.addRecentChannel(ep, series)
        s.addRecentChannel(Channel("Film", "http://x/film.mp4", kind = "movie"))
        val r = s.recentChannels().first { it.url == ep.url }
        assertEquals("Tuzlu Kahve · 9. Bölüm", r.name)
        assertEquals("movie", r.kind)
        assertEquals("iptv-group://tuzlukahve", s.recentSeries(ep.url)?.url)
        // Yeniden izlenince (dizi bilinmese de) dizi bilgisi ve ad kaybolmaz
        s.addRecentChannel(ep)
        assertEquals("Tuzlu Kahve · 9. Bölüm", s.recentChannels().first().name)
        assertEquals("Tuzlu Kahve", s.recentSeries(ep.url)?.name)
        assertNull(s.recentSeries("http://x/film.mp4"))
    }
}
