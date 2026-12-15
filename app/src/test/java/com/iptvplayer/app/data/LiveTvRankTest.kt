package com.iptvplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveTvRankTest {

    @Test
    fun putsTurkishMovieChannelsFirst() {
        val m3u = """#EXTM3U
#EXTINF:-1 group-title="General",ATV (Turkiye)
http://a/1.m3u8
#EXTINF:-1 group-title="Movies",MovieSmart Turk
http://a/2.m3u8
#EXTINF:-1 group-title="Movies",Cine 1
http://a/3.m3u8
#EXTINF:-1 group-title="News",A Haber
http://a/4.m3u8
"""
        val channels = LiveTv.channels(m3u)
        // sahibin sırası (ATV) önde, akabinde film kanalları
        assertEquals(listOf("Genel", "Film", "Film", "Haber"), channels.map { it.group })
        assertEquals(listOf("ATV (Turkiye)", "Cine 1", "MovieSmart Turk", "A Haber"), channels.map { it.name })
    }

    @Test
    fun sortsByViewership() {
        val m3u = """#EXTM3U
#EXTINF:-1 group-title="General",24 TV (720p)
http://a/1.m3u8
#EXTINF:-1 group-title="News",A Haber (1080p)
http://a/2.m3u8
#EXTINF:-1 group-title="General",Show TV (1080p) [Geo-blocked]
http://a/3.m3u8
#EXTINF:-1 group-title="General",ATV (Turkiye) (1080p)
http://a/4.m3u8
#EXTINF:-1 group-title="General",Aksu TV (720p)
http://a/5.m3u8
"""
        val names = LiveTv.channels(m3u).map { LiveTv.rankKey(it.name) }
        assertEquals(listOf("atv", "showtv", "ahaber", "24tv", "aksutv"), names)
    }

    @Test
    fun ownerOrderFirstThenMovies() {
        val m3u = """#EXTM3U
#EXTINF:-1 group-title="Movies",Cine 1
http://a/0.m3u8
#EXTINF:-1 group-title="Documentary",TRT Belgesel
http://a/1.m3u8
#EXTINF:-1 group-title="General",Beyaz TV
http://a/2.m3u8
#EXTINF:-1 group-title="General",Kanal D
http://a/3.m3u8
#EXTINF:-1 group-title="General",Star TV
http://a/4.m3u8
#EXTINF:-1 group-title="General",Show TV
http://a/5.m3u8
#EXTINF:-1 group-title="General",ATV
http://a/6.m3u8
#EXTINF:-1 group-title="General",TRT 1
http://a/7.m3u8
"""
        assertEquals(listOf("TRT 1", "ATV", "Show TV", "Star TV", "Kanal D", "Beyaz TV", "TRT Belgesel", "Cine 1"),
            LiveTv.channels(m3u).map { it.name })
    }
}
