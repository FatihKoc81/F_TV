package com.iptvplayer.app.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.iptvplayer.app.data.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** One bounded request lane for cards, including failure/backoff; no duplicate crop+fit loads. */
internal object ArtworkRetryPolicy {
    const val attemptTimeoutMs=8_000L
    val backoffs=listOf(0L,400L,1200L)
    private val permits=Semaphore(4)
    suspend fun <T> load(fetch:suspend()->T?):T? = withTimeoutOrNull(30_000L) {
        for (pause in backoffs) {
            if (pause>0) delay(pause)
            val result=permits.withPermit {
                try { withTimeoutOrNull(attemptTimeoutMs) { fetch() } }
                catch(e:CancellationException){throw e}
                catch(_:Exception){null}
            }
            if(result!=null)return@withTimeoutOrNull result
        }
        null
    }
}

@Composable
internal fun ReliableArtwork(c:Channel, modifier:Modifier=Modifier, urls:List<String?> = listOf(c.logo,c.backdrop),
    title:String=c.name, scale:ContentScale=ContentScale.Fit, shelf:Boolean=false, onArtworkReady:(()->Unit)?=null) {
    val context=LocalContext.current
    val sources=urls.mapNotNull{it?.takeIf(String::isNotBlank)}.distinct()
    val drawable by produceState<Drawable?>(null,c.url,sources) {
        value=null
        for (source in sources) {
            val got=ArtworkRetryPolicy.load {
                val request=ImageRequest.Builder(context).data(source).size(if(shelf)512 else 1024,if(shelf)512 else 1024).allowHardware(false).crossfade(false).build()
                (Coil.imageLoader(context).execute(request) as? SuccessResult)?.drawable
            }
            if(got!=null){
                value=got
                if(source==c.logo)NoPoster.measured(c,got.intrinsicWidth,got.intrinsicHeight)
                // A different, already-running card may complete after a failure.\n                // Keep exhausted artwork in its bounded cooldown; the next retry is a new request.\n                onArtworkReady?.invoke()
                return@produceState
            }
        }
        if(shelf)NoPoster.mark(c)
    }
    Box(modifier.background(Color(0xFF12141A)),contentAlignment=Alignment.Center) {
        if(drawable!=null)AsyncImage(model=drawable,contentDescription=null,contentScale=scale,modifier=Modifier.fillMaxSize())
        else Text(title,color=Color.White,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center,
            maxLines=4,modifier=Modifier.padding(8.dp))
    }
}
