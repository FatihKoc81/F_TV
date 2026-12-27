package com.iptvplayer.app.ui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ArtworkRecovery372Test {
    @Test fun onlyDefinitiveHttpAbsenceCanRemoveArtwork() {
        for(code in listOf(401,403,408,429,500,502,503,504))assertFalse(permanentArtworkHttpStatus(code))
        assertTrue(permanentArtworkHttpStatus(404))
        assertTrue(permanentArtworkHttpStatus(410))
    }
    @Test fun boundedTemporaryRetriesNeverBecomeAbsence()=runBlocking {
        var calls=0
        val result=ArtworkRetryPolicy.load<String>{calls++;ArtworkAttempt.Temporary}
        assertEquals(3,calls)
        assertSame(ArtworkAttempt.Temporary,result)
    }
    @Test fun definitiveAbsenceStopsThatSourceAndTemporaryCanRecover()=runBlocking {
        var calls=0
        assertSame(ArtworkAttempt.Absent,ArtworkRetryPolicy.load<String>{calls++;ArtworkAttempt.Absent})
        assertEquals(1,calls)
        calls=0
        val result=ArtworkRetryPolicy.load<String>{calls++;if(calls<2)ArtworkAttempt.Temporary else ArtworkAttempt.Ready("poster")}
        assertEquals(ArtworkAttempt.Ready("poster"),result)
        assertEquals(2,calls)
    }
}
