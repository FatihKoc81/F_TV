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
import androidx.compose.ui.graphics.asImageBitmap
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keep exact, already-permitted artwork URLs from the user's source as alternatives to
 * enriched catalogue art. No title matching, stream requests, external relay or preference change.
 * Rebuilt from the existing cached M3U after each catalogue refresh, never persisted/logged.
 */
internal object SourceArtwork {
    private val _sources=MutableStateFlow<Map<String,List<String>>>(emptyMap())
    val sources=_sources.asStateFlow()
    fun replace(values:Map<String,List<String>>) {
        // A fresh map is published once, not once per film, so a TV row does not repeatedly recompose.
        if(_sources.value != values) {
            _sources.value=values
            NoPoster.sourceArtworkChanged()
        }
    }
    fun has(url:String)=!_sources.value[url].isNullOrEmpty()
    fun urls(c:Channel)=listOfNotNull(c.logo?.takeIf(String::isNotBlank),c.backdrop?.takeIf(String::isNotBlank)).distinct()
}

/** Bounded concurrent network/decode lane. Timeouts are for real attempts, not the permit queue. */
internal object ArtworkRetryPolicy {
    const val attemptTimeoutMs=8_000L
    private val backoffs=listOf(0L,400L,1200L)
    private val permits=Semaphore(4)

    private fun host(url:String)=runCatching{java.net.URI(url).host?.lowercase()}.getOrNull()
    // Preserve the preferred image. If it fails, try an already-supplied independent host
    // before a second image on the same failed CDN. Never fabricate/modify image URLs.
    fun order(sources:List<String>):List<String>{
        val list=sources.distinct()
        val first=list.firstOrNull()?:return emptyList()
        val origin=host(first)?:return list
        val rest=list.drop(1)
        return listOf(first)+rest.filter{host(it)!=null&&host(it)!=origin}+rest.filter{host(it)==null||host(it)==origin}
    }

    suspend fun <T> load(sources:List<String>,fetch:suspend(String)->T?):Pair<String,T>? {
        val ordered=order(sources)
        if(ordered.isEmpty())return null
        for(pause in backoffs){
            if(pause>0)delay(pause)
            for(source in ordered){
                val result=permits.withPermit{
                    try{withTimeoutOrNull(attemptTimeoutMs){fetch(source)}}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){null}
                }
                if(result!=null)return source to result
            }
        }
        return null
    }
}

@Composable
internal fun ReliableArtwork(c:Channel, modifier:Modifier=Modifier, urls:List<String?> = listOf(c.logo,c.backdrop),
    title:String=c.name, scale:ContentScale=ContentScale.Fit, shelf:Boolean=false, onArtworkReady:(()->Unit)?=null) {
    val context=LocalContext.current
    val originals by SourceArtwork.sources.collectAsState()
    val sources=remember(urls,originals[c.url]){(urls.filterNotNull()+originals[c.url].orEmpty()).filter(String::isNotBlank).distinct()}
    // Retain an already painted, valid image when metadata arrives or a focused card expands.
    // Identity change gets a fresh state; this never paints the previous film on another card.
    var loaded by remember(c.url){mutableStateOf<Pair<String,Drawable>?>(null)}
    val ready by rememberUpdatedState(onArtworkReady)
    LaunchedEffect(c.url,sources,shelf) {
        val prior=loaded?.first
        if(prior!=null&&prior !in sources)loaded=null
        if(loaded!=null&&loaded?.first==sources.firstOrNull())return@LaunchedEffect
        val got=ArtworkRetryPolicy.load(sources){source->
            val request=ImageRequest.Builder(context).data(source).size(if(shelf)512 else 1024,if(shelf)512 else 1024)
                .allowHardware(false).crossfade(false).build()
            (Coil.imageLoader(context).execute(request) as? SuccessResult)?.drawable
        }
        if(got!=null){
            loaded=got
            if(got.first==c.logo)NoPoster.measured(c,got.second.intrinsicWidth,got.second.intrinsicHeight)
            NoPoster.markArtworkReady(c)
            ready?.invoke()
        }else if(loaded==null){
            if(shelf)NoPoster.mark(c)
            else if(sources.isNotEmpty()){
                // A still-visible grid card gets one bounded recovery cycle after temporary failure.
                delay(15_000L)
                val retry=ArtworkRetryPolicy.load(sources){source->
                    val request=ImageRequest.Builder(context).data(source).size(1024,1024).allowHardware(false).crossfade(false).build()
                    (Coil.imageLoader(context).execute(request) as? SuccessResult)?.drawable
                }
                if(retry!=null){
                    loaded=retry
                    if(retry.first==c.logo)NoPoster.measured(c,retry.second.intrinsicWidth,retry.second.intrinsicHeight)
                    NoPoster.markArtworkReady(c);ready?.invoke()
                }
            }
        }
    }
    Box(modifier.background(Color(0xFF12141A)),contentAlignment=Alignment.Center) {
        val drawable=loaded?.second
        if(drawable is BitmapDrawable){
            // Coil already fetched, decoded and cached the actual bitmap. Draw it directly;
            // do not send the decoded Drawable through a second asynchronous image request.
            val bitmap=remember(drawable){drawable.bitmap.asImageBitmap()}
            Image(bitmap,contentDescription=null,contentScale=scale,modifier=Modifier.fillMaxSize())
        }else if(drawable!=null)AsyncImage(model=drawable,contentDescription=null,contentScale=scale,modifier=Modifier.fillMaxSize())
        else Text(title,color=Color.White,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center,
            maxLines=4,modifier=Modifier.padding(8.dp))
    }
}
