package com.iptvplayer.app.data

import com.iptvplayer.app.ui.ArtworkRetryPolicy
import com.iptvplayer.app.ui.ArtworkAttempt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FilmDisplayPolicyTest {
    private val film=Channel("Original Title","https://fixture.invalid/movie/one.mp4",kind="movie",year=2022,alternatives=listOf("https://fixture.invalid/movie/two.mp4"))
    @Test fun onlyDefinitiveTerminalMovieErrorsHide(){
        for(code in listOf(401,403,429,500,503,509,0))assertFalse(FilmDisplayPolicy.definitive(code,2001))
        assertTrue(FilmDisplayPolicy.definitive(404,2004));assertTrue(FilmDisplayPolicy.definitive(410,2004))
        assertTrue(FilmDisplayPolicy.definitive(0,3001));assertFalse(FilmDisplayPolicy.definitive(0,4001))
        assertFalse(FilmDisplayPolicy.terminal(setOf(film.url),film.allUrls))
        assertTrue(FilmDisplayPolicy.terminal(film.allUrls.toSet(),film.allUrls))
        assertFalse(FilmDisplayPolicy.emptyFile(null,3000));assertFalse(FilmDisplayPolicy.emptyFile(1,3000));assertTrue(FilmDisplayPolicy.emptyFile(90,3000))
    }
    @Test fun identityPersistentHashWithoutAccountUrlsOrOtherRemakes(){
        val keys=FilmDisplayPolicy.keys(film)
        assertTrue(FilmDisplayPolicy.hidden(film,keys))
        assertFalse(keys.toString().contains("fixture.invalid"))
        assertFalse(FilmDisplayPolicy.hidden(film.copy(url="https://fixture.invalid/movie/remake",alternatives=emptyList(),year=2024),keys))
        assertFalse(FilmDisplayPolicy.hidden(film.copy(kind="live"),keys))
    }
    @Test fun originalLocalizedAndUnknownMetadataAreHonest(){
        val tr=film.copy(name="Türkçe Film",originalName="Original Title",description="Türkçe konu özeti.",genres=listOf("Fantastik"),runtime=91,score=8.0)
        val result=localizedFilmDetails(film,listOf(tr,tr.copy(year=2025,name="Başka Film")))
        assertEquals("Türkçe Film",result.name);assertEquals("Original Title",result.originalName);assertEquals(91,result.runtime)
        assertEquals("Türkçe konu özeti.",result.description);assertEquals(film.url,result.url)
        assertEquals(film,localizedFilmDetails(film,emptyList()))
        val unknown=film.copy(year=null)
        assertEquals(unknown,localizedFilmDetails(unknown,listOf(tr,tr.copy(year=2025,name="Başka Film"))))
    }
    @Test fun artworkRetryPartialRecoveryAndTerminalFailure()=runBlocking{
        var attempts=0
        assertEquals(ArtworkAttempt.Ready("ok"),ArtworkRetryPolicy.load<String>{attempts++;if(attempts==2)ArtworkAttempt.Ready("ok") else ArtworkAttempt.Temporary});assertEquals(2,attempts)
        attempts=0;assertSame(ArtworkAttempt.Temporary,ArtworkRetryPolicy.load<String>{attempts++;ArtworkAttempt.Temporary});assertEquals(3,attempts)
    }
}
