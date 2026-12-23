package com.iptvplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingIdentityTest {
    @Test fun seriesEpisodesKeepNewestActualResumeUrlAndOtherTitles() {
        val series = Channel("Adanalı", "iptv-group://series-a", logo = "https://images.invalid/ad.png", kind = "series")
        val newer = Channel("Adanalı · 12. Bölüm", "https://provider.invalid/series/12.mp4", kind = "movie")
        val older = Channel("Adanalı · 8. Bölüm", "https://provider.invalid/series/8.mp4", kind = "movie")
        val other = Channel("Başka dizi", "https://provider.invalid/series/1.mp4", kind = "movie")
        val result = ContinueWatchingIdentity.uniqueNewest(listOf(newer, other, older), mapOf(newer.url to series, older.url to series))
        assertEquals(listOf(newer, other), result)
        assertEquals(newer.url, result.first().url)
    }
    @Test fun matchingAliasesAndArtworkYearDedupButDifferentEditionsStay() {
        val newest = Channel("Film", "HTTPS://EXAMPLE.INVALID:443/movie/a.mp4", logo = "https://art.invalid/a.png", year = 2020, kind = "movie")
        val alias = newest.copy(url = "https://example.invalid/movie/a.mp4")
        val providerCopy = newest.copy(url = "https://other.invalid/film/a.mp4")
        val remake = newest.copy(url = "https://other.invalid/film/b.mp4", year = 1990)
        val differentArt = newest.copy(url = "https://other.invalid/film/c.mp4", logo = "https://art.invalid/c.png")
        val separateEdition = newest.copy(url = "https://other.invalid/film/d.mp4", name = "Film Director's Cut")
        assertEquals(listOf(newest, remake, differentArt, separateEdition),
            ContinueWatchingIdentity.uniqueNewest(listOf(newest, alias, remake, providerCopy, differentArt, separateEdition), emptyMap()))
    }
    @Test fun titleAloneAndDifferentQueryDoNotMerge() {
        val a = Channel("Same", "https://provider.invalid/video?id=1", kind = "movie")
        val b = a.copy(url = "https://provider.invalid/video?id=2")
        assertEquals(listOf(a,b), ContinueWatchingIdentity.uniqueNewest(listOf(a,b), emptyMap()))
    }
}
