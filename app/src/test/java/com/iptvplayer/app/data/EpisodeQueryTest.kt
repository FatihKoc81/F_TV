package com.iptvplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeQueryTest {
    @Test fun digits() = assertEquals(EpisodeQuery("Tuzlu Kahve", 9), EpisodeQuery.parse("Tuzlu Kahve 9. bölüm"))
    @Test fun noDot() = assertEquals(EpisodeQuery("tuzlu kahve", 9), EpisodeQuery.parse("tuzlu kahve 9 bölüm"))
    @Test fun upper() = assertEquals(EpisodeQuery("Tuzlu Kahve", 12), EpisodeQuery.parse("Tuzlu Kahve 12.Bölüm"))
    @Test fun spokenOrdinal() = assertEquals(EpisodeQuery("tuzlu kahve", 9), EpisodeQuery.parse("tuzlu kahve dokuzuncu bölüm"))
    @Test fun spokenTwoWords() = assertEquals(EpisodeQuery("tuzlu kahve", 29), EpisodeQuery.parse("tuzlu kahve yirmi dokuzuncu bölümü aç"))
    @Test fun season() = assertEquals(EpisodeQuery("Kuruluş Osman", 5, 2), EpisodeQuery.parse("Kuruluş Osman 2. sezon 5. bölüm"))
    @Test fun sxe() = assertEquals(EpisodeQuery("Dark", 5, 2), EpisodeQuery.parse("Dark S2E5"))
    @Test fun episodeFirst() = assertEquals(EpisodeQuery("Tuzlu Kahve", 9), EpisodeQuery.parse("Tuzlu Kahve bölüm 9"))
    @Test fun dizisinin() = assertEquals(EpisodeQuery("Tuzlu Kahve", 9), EpisodeQuery.parse("Tuzlu Kahve dizisinin 9. bölümü"))
    @Test fun plainTitle() = assertNull(EpisodeQuery.parse("Tuzlu Kahve"))
    @Test fun noTitle() = assertNull(EpisodeQuery.parse("9. bölüm"))
}
