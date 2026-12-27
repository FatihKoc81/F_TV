package com.iptvplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YoutubeSourceTest {
    @Test
    fun parsesPack() {
        val list = YoutubeSource.parse("""{"v":1,"items":[{"id":"abc123","t":"Hababam Sınıfı","c":"Arzu Film","g":"Yeşilçam","m":95,"v":12000000,"al":"tr","y":"2015","img":"https://i.ytimg.com/vi/abc123/maxresdefault.jpg","d":"Kemal Sunal'lı klasik."}]}""")
        val c = list.single()
        assertEquals("youtube://abc123", c.url)
        assertEquals("Yeşilçam", c.group)
        assertEquals(12000000L, c.views)
        assertEquals("tr-TR", c.language)
        assertTrue(TurkishBrowse.verified(c))
        assertTrue(c.isVod)
        assertTrue(c.description!!.startsWith("Kanal: Arzu Film · 1 sa 35 dk"))
    }

    @Test
    fun oldPackDoesNotClaimUnverifiedTurkishAudio() {
        val items = YoutubeSource.parse("""{"items":[{"id":"1","t":"Türkçe başlık","g":"Aile"},{"id":"2","t":"Film Türkçe Dublaj","g":"Aile"},{"id":"3","t":"Film","al":"en","g":"Aile"}]}""")
        assertEquals(null, items[0].language)
        assertTrue(!TurkishBrowse.verified(items[0]))
        assertTrue(TurkishBrowse.verified(items[1]))
        assertEquals("en", items[2].language)
        assertTrue(!TurkishBrowse.verified(items[2]))
    }

    @Test
    fun cartoonsGoToAnimationOnly() {
        val list = YoutubeSource.parse("""{"v":1,"items":[
            {"id":"a1","t":"Doru I Sinema Filmi","c":"Anibera TV","g":"Aile"},
            {"id":"a2","t":"Tarzan - Çizgi Film (Türkçe Dublaj HD)","c":"X","g":"Aile"},
            {"id":"QiEjw7exWBk","t":"Sindirella - The Cinderella","c":"Sinemood","g":"Aile"},
            {"id":"a3","t":"Şendul Şaban","c":"Gülşah Film","g":"Aile"},
            {"id":"a4","t":"Tarkan","c":"ARZU FİLM","g":"Yeşilçam","d":"çizgi roman kahramanı"}]}""")
        assertEquals(listOf("Animasyon", "Animasyon", "Animasyon", "Aile", "Yeşilçam"), list.map { it.group })
    }
}
