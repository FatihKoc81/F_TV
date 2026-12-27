package com.iptvplayer.app.data

import org.junit.Assert.*
import org.junit.Test

class TurkishBrowseTest {
    private fun c(i:Int, lang:String?, name:String="Synthetic $i", url:String="https://fixture.invalid/$i.mp4", group:String="Aksiyon") =
        Channel(name,url,group=group,language=lang,kind="movie")

    @Test fun first50WithStableTailAndNoDuplicateFill() {
        val items=(0 until 140).map { c(it,if(it%2==0) "en" else "tr") }
        val result=TurkishBrowse.defaultOrder(items+items[1])
        val first=items.filter(TurkishBrowse::verified).take(50)
        assertEquals(first,result.take(50))
        assertEquals(items.filter { it.url !in first.map(Channel::url).toSet() },result.drop(50))
        assertEquals(items.size,result.size)
        assertEquals(items,result.toSet().let { items.filter(it::contains) })
    }

    @Test fun everyShortRowOnlyVerifiedAndStorageKept() {
        val first=(0 until 90).map { c(it,if(it in setOf(22,51,88)) "tr" else null) }
        val second=(200 until 280).map { c(it,if(it in setOf(202,260)) "tur" else "en") }
        for(row in listOf(first,second,listOf(c(999,null)))) {
            val expected=row.filter(TurkishBrowse::verified)
            assertEquals(expected,TurkishBrowse.defaultOrder(row))
            assertEquals(expected,TurkishBrowse.verifiedOnly(row))
            assertEquals(row.toSet(),TurkishBrowse.storageOrder(row).toSet())
        }
    }

    @Test fun explicitAudioAndOldYoutubeNeverAssumeLocalizedTitle() {
        assertTrue(TurkishBrowse.isTurkishLanguage("en; tr-TR"))
        assertTrue(TurkishBrowse.verified(c(1,"tur")))
        assertTrue(TurkishBrowse.verified(c(2,null,"The film | Türkçe Dublaj")))
        assertTrue(TurkishBrowse.verified(c(3,null,group="TR DUB")))
        for(x in listOf(
            c(4,null,"Çok güzel bir Türkçe isim"),
            c(5,null,"Film Türkçe Altyazılı"),
            c(6,null,"Film Türkçe Dublaj Yok"),
            c(7,null,group="TR → Dram"),
            c(8,null,group="Yerli Filmler"),
            c(9,"tr",url="youtube://legacy-default"),
            c(10,null,"Film",url="netflix://localized-title"),
            c(11,"en",name="Türkçe başlık"))) assertFalse(x.toString(),TurkishBrowse.verified(x))
        assertTrue(TurkishBrowse.verified(c(12,"tr-TR",url="youtube://audio-proven")))
        assertTrue(TurkishBrowse.verified(c(13,null,"Film Türkçe Dublaj",url="youtube://explicit-label")))
    }

    @Test fun originAndProviderLabelMetadataBeforeCleanup() {
        assertEquals("tr",TurkishBrowse.providerLanguage(null,"Film | Türkçe Ses","Aksiyon"))
        assertNull(TurkishBrowse.providerLanguage(null,"Türkçe Başlık","TR Aksiyon"))
        assertEquals("tr",TurkishBrowse.providerLanguage("en,tr","Foreign title","Any"))
        assertEquals("en",TurkishBrowse.providerLanguage("en","Türkçe başlık","Aksiyon"))
    }
}
