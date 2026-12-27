package com.iptvplayer.app.ui

import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.Coil
import coil.network.HttpException
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.iptvplayer.app.data.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** A temporarily unavailable image is not proof that the movie is absent. */
internal sealed interface ArtworkAttempt<out T> {
    data class Ready<T>(val value:T):ArtworkAttempt<T>
    data object Absent:ArtworkAttempt<Nothing>
    data object Temporary:ArtworkAttempt<Nothing>
}
internal fun permanentArtworkHttpStatus(status:Int)=status==404||status==410

/** One bounded request lane for cards. Queue/timeout/network/decode failures
 * remain retryable, and only a definitive absence stops trying that source. */
internal object ArtworkRetryPolicy {
    const val attemptTimeoutMs=8_000L
    val backoffs=listOf(0L,400L,1200L)
    private val permits=Semaphore(4)
    suspend fun <T> load(fetch:suspend()->ArtworkAttempt<T>):ArtworkAttempt<T> = withTimeoutOrNull(30_000L) {
        for (pause in backoffs) {
            if (pause>0) delay(pause)
            val result=permits.withPermit {
                try { withTimeoutOrNull(attemptTimeoutMs) { fetch() } ?: ArtworkAttempt.Temporary }
                catch(e:CancellationException){throw e}
                catch(_:Exception){ArtworkAttempt.Temporary}
            }
            if(result!==ArtworkAttempt.Temporary)return@withTimeoutOrNull result
        }
        ArtworkAttempt.Temporary
    } ?: ArtworkAttempt.Temporary
}

@Composable
internal fun ReliableArtwork(c:Channel, modifier:Modifier=Modifier, urls:List<String?> = listOf(c.logo,c.backdrop),
    title:String=c.name, scale:ContentScale=ContentScale.Fit, shelf:Boolean=false, onArtworkReady:(()->Unit)?=null) {
    val context=LocalContext.current
    val sources=urls.mapNotNull{it?.takeIf(String::isNotBlank)}.distinct()
    val bitmap by produceState<ImageBitmap?>(null,c.url,sources) {
        value=null
        if(sources.isEmpty())return@produceState
        val pending=sources.toMutableList()
        // The second bounded round only retries the still-temporary sources
        // while this actual card remains composed. Never churn the catalogue
        // because an image queued behind another, was slow or went offline.
        repeat(2) { round ->
            for (source in pending.toList()) {
                val got=ArtworkRetryPolicy.load<Drawable> {
                    val request=ImageRequest.Builder(context).data(source).size(if(shelf)512 else 1024,if(shelf)512 else 1024).allowHardware(false).crossfade(false).build()
                    when(val r=Coil.imageLoader(context).execute(request)){
                        is SuccessResult -> ArtworkAttempt.Ready(r.drawable)
                        is ErrorResult -> {
                            val status=(r.throwable as? HttpException)?.response?.code
                            if(status!=null&&permanentArtworkHttpStatus(status))ArtworkAttempt.Absent else ArtworkAttempt.Temporary
                        }
                    }
                }
                when(got){
                    is ArtworkAttempt.Ready -> {
                        val d=got.value
                        // Already decoded: draw the software bitmap immediately,
                        // not a second asynchronous image request/empty frame.
                        val image=runCatching{((d as? BitmapDrawable)?.bitmap?:d.toBitmap()).asImageBitmap()}.getOrNull()
                        if(image!=null){
                            value=image
                            if(source==c.logo)NoPoster.measured(c,d.intrinsicWidth,d.intrinsicHeight)
                            if(shelf)NoPoster.markArtworkReady(c)
                            onArtworkReady?.invoke()
                            return@produceState
                        }
                    }
                    ArtworkAttempt.Absent -> pending.remove(source)
                    ArtworkAttempt.Temporary -> Unit
                }
            }
            if(pending.isEmpty()){
                // Only definitive HTTP 404/410 on every candidate artwork
                // source permits the approved shelf-level hiding policy.
                if(shelf)NoPoster.mark(c)
                return@produceState
            }
            if(round==0)delay(2000L)
        }
        // Keep the readable real item; never turn a provider outage into a
        // catalogue deletion, nor an empty focus target.
    }
    Box(modifier.background(Color(0xFF12141A)),contentAlignment=Alignment.Center) {
        val image=bitmap
        if(image!=null)Image(bitmap=image,contentDescription=null,contentScale=scale,modifier=Modifier.fillMaxSize())
        else Text(title.ifBlank{"Film"},color=Color.White,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center,
            maxLines=4,modifier=Modifier.padding(8.dp))
    }
}
