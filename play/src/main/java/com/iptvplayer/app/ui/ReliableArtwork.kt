package com.iptvplayer.app.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.content.Context
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel as ResultChannel
import com.iptvplayer.app.data.ArtworkFallback
import com.iptvplayer.app.data.ArtworkAccessPolicy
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

/** A verified decoded image cache independent of temporary transport quarantine.
 * File names are SHA-256 of exact artwork URL+decode size, never account credentials.
 * The existing Coil cache is untouched and remains a second cache source. */
private object DecodedArtCache {
    private const val LIMIT=64L*1024*1024
    private val writes=java.util.concurrent.atomic.AtomicInteger()
    private fun file(context:Context,url:String,w:Int):java.io.File{
        val hash=java.security.MessageDigest.getInstance("SHA-256").digest("$url#$w".toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
        return java.io.File(java.io.File(context.cacheDir,"ftv-decoded-art-v1"),hash+".png")
    }
    fun exists(context:Context,url:String,w:Int)=runCatching{file(context,url,w).isFile}.getOrDefault(false)
    suspend fun read(context:Context,url:String,w:Int):Bitmap?=withContext(Dispatchers.IO){
        runCatching{
            val f=file(context,url,w)
            if(!f.isFile||f.length()>8L*1024*1024)return@runCatching null
            android.graphics.BitmapFactory.decodeFile(f.path)?.also{f.setLastModified(System.currentTimeMillis())}
        }.getOrNull()
    }
    suspend fun save(context:Context,url:String,w:Int,bitmap:Bitmap)=withContext(Dispatchers.IO){
        runCatching{
            if(bitmap.width<=0||bitmap.height<=0||bitmap.width.toLong()*bitmap.height>4_000_000L)return@runCatching
            val f=file(context,url,w)
            if(f.isFile)return@runCatching
            val dir=requireNotNull(f.parentFile);dir.mkdirs()
            val tmp=java.io.File.createTempFile("art-", ".tmp",dir)
            try{
                val ok=tmp.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
                if(ok&&tmp.length() in 1L..8L*1024*1024)tmp.renameTo(f)
            }finally{tmp.delete()}
            if(writes.incrementAndGet()%16==0){
                val files=dir.listFiles()?.filter{it.name.endsWith(".png")}?.sortedBy{it.lastModified()}.orEmpty()
                var bytes=files.sumOf{it.length()}
                for(old in files){if(bytes<=LIMIT)break;val n=old.length();if(old.delete())bytes-=n}
            }
        }
        Unit
    }
}

/** Enforce the artwork-host decision before Coil reads any cache or network data.
 * No alternative resolver/routing; redirects are checked before they can be contacted. */
internal object ArtworkTransport {
    @Volatile private var installed=false
    private class RejectedArtwork:java.io.IOException("Artwork source rejected")
    @Synchronized fun install(context:Context){
        if(installed)return
        installed=true
        val ctx=context.applicationContext
        Coil.setImageLoader(coil.ImageLoaderFactory {
            coil.ImageLoader.Builder(ctx).components{
                add(object:coil.intercept.Interceptor{
                    override suspend fun intercept(chain:coil.intercept.Interceptor.Chain):coil.request.ImageResult{
                        if(ArtworkAccessPolicy.blocked(chain.request.data.toString()))return coil.request.ErrorResult(null,chain.request,RejectedArtwork())
                        return chain.proceed(chain.request)
                    }
                })
            }.callFactory{
                okhttp3.OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                    .connectTimeout(5,java.util.concurrent.TimeUnit.SECONDS).readTimeout(6,java.util.concurrent.TimeUnit.SECONDS)
                    .callTimeout(20,java.util.concurrent.TimeUnit.SECONDS)
                    .addInterceptor{chain->
                        var r=chain.request()
                        repeat(5){
                            if(ArtworkAccessPolicy.blockedHost(r.url.host))throw RejectedArtwork()
                            val response=chain.proceed(r)
                            if(response.isRedirect&&r.method in setOf("GET","HEAD")){
                                val next=response.header("Location")?.let{r.url.resolve(it)}
                                response.close()
                                if(next==null||ArtworkAccessPolicy.blockedHost(next.host)||r.url.isHttps&&!next.isHttps)throw RejectedArtwork()
                                val builder=r.newBuilder().url(next)
                                if(next.host!=r.url.host){builder.removeHeader("Authorization");builder.removeHeader("Cookie");builder.removeHeader("Proxy-Authorization");builder.removeHeader("Referer")}
                                r=builder.build()
                            }else{
                                if(response.isSuccessful&&response.body?.contentType()?.let{it.type=="text"&&it.subtype=="html"}==true){response.close();throw RejectedArtwork()}
                                return@addInterceptor response
                            }
                        }
                        throw java.io.IOException("Artwork redirect limit")
                    }.build()
            }.respectCacheHeaders(false).build()
        })
    }
}

/** Bounded concurrent network/decode lane. Timeouts are for real attempts, not the permit queue. */
internal object ArtworkRetryPolicy {
    const val attemptTimeoutMs=8_000L
    private val backoffs=listOf(0L,400L,1200L)
    private val originalSlots=Semaphore(4)
    private val independentSlots=Semaphore(4)

    private fun host(url:String)=runCatching{java.net.URI(url).host?.lowercase()}.getOrNull()
    // Preserve the preferred image. If it fails, try an already-supplied independent host
    // before a second image on the same failed CDN. Never fabricate/modify image URLs.
    fun order(sources:List<String>):List<String>{
        val list=sources.filterNot(ArtworkAccessPolicy::blocked).distinct()
        val first=list.firstOrNull()?:return emptyList()
        val origin=host(first)?:return list
        val rest=list.drop(1)
        return listOf(first)+rest.filter{host(it)!=null&&host(it)!=origin}+rest.filter{host(it)==null||host(it)==origin}
    }

    suspend fun <T> load(sources:List<String>,fetch:suspend(String)->T?):Pair<String,T>? {
        val ordered=order(sources).take(8)
        if(ordered.isEmpty())return null
        for(pause in backoffs){
            if(pause>0)delay(pause)
            val winner=coroutineScope{
                val results=ResultChannel<Pair<String,T?>>(ordered.size)
                val jobs=ordered.mapIndexed{index,source->launch{
                    if(index>0)delay(minOf(index*180L,720L))
                    val lane=when(host(source)){
                        "image.tmdb.org" -> independentSlots
                        else -> originalSlots
                    }
                    val result=lane.withPermit{
                        try{withTimeoutOrNull(attemptTimeoutMs){fetch(source)}}
                        catch(e:CancellationException){throw e}catch(_:Exception){null}
                    }
                    results.send(source to result)
                }}
                var found:Pair<String,T>?=null
                repeat(ordered.size){if(found==null){val (u,value)=results.receive();if(value!=null)found=u to value}}
                jobs.forEach{it.cancel()};results.close();found
            }
            if(winner!=null)return winner
        }
        return null
    }
    /** Offline-only read of already downloaded real artwork; no network requests. */
    suspend fun cached(context:android.content.Context,source:String,size:Int):Drawable? {
        if(ArtworkAccessPolicy.blocked(source))return null
        DecodedArtCache.read(context,source,size)?.let{return BitmapDrawable(context.resources,it)}
        val request=ImageRequest.Builder(context).data(source).size(size,size).allowHardware(false).crossfade(false)
            .diskCachePolicy(coil.request.CachePolicy.READ_ONLY).networkCachePolicy(coil.request.CachePolicy.DISABLED).build()
        val art=(Coil.imageLoader(context).execute(request) as? SuccessResult)?.drawable
        if(art is BitmapDrawable)DecodedArtCache.save(context,source,size,art.bitmap)
        return art
    }
    suspend fun fetch(context:android.content.Context,source:String,size:Int):Drawable? {
        if(ArtworkAccessPolicy.blocked(source))return null
        cached(context,source,size)?.let{return it}
        val request=ImageRequest.Builder(context).data(source).size(size,size).allowHardware(false).crossfade(false).build()
        val art=(Coil.imageLoader(context).execute(request) as? SuccessResult)?.drawable
        if(art is BitmapDrawable)DecodedArtCache.save(context,source,size,art.bitmap)
        return art
    }

}

@Composable
internal fun ReliableArtwork(c:Channel, modifier:Modifier=Modifier, urls:List<String?> = listOf(c.logo,c.backdrop),
    title:String=c.name, scale:ContentScale=ContentScale.Fit, shelf:Boolean=false, onArtworkReady:(()->Unit)?=null, wideFirst:Boolean=false) {
    val context=LocalContext.current
    val originals by SourceArtwork.sources.collectAsState()
    val revision by ArtworkFallback.revision.collectAsState()
    val sources=remember(c,urls,originals[c.url],revision,wideFirst){
        val official=ArtworkFallback.sources(c,wideFirst)
        (if(wideFirst)listOfNotNull(ArtworkFallback.catalogueArt(c)?.backdrop)+urls.filterNotNull()+official+originals[c.url].orEmpty() else urls.filterNotNull()+official+originals[c.url].orEmpty()).filter(ArtworkAccessPolicy::allowed).distinct()
    }
    // Retain an already painted, valid image when metadata arrives or a focused card expands.
    // Identity change gets a fresh state; this never paints the previous film on another card.
    var loaded by remember(c.url){mutableStateOf<Pair<String,Drawable>?>(null)}
    val ready by rememberUpdatedState(onArtworkReady)
    LaunchedEffect(c.url,sources,shelf) {
        val prior=loaded?.first
        if(prior!=null&&prior !in sources)loaded=null
        if(loaded!=null){ready?.invoke();return@LaunchedEffect}
        while(loaded==null&&sources.isNotEmpty()){
            val got=ArtworkRetryPolicy.load(sources){source->ArtworkRetryPolicy.fetch(context,source,if(shelf)512 else 1024)}
            if(got!=null){
                loaded=got
                if(got.first==c.logo)NoPoster.measured(c,got.second.intrinsicWidth,got.second.intrinsicHeight)
                NoPoster.markArtworkReady(c);ready?.invoke()
            }else delay(15_000L) // transient outage must not hide real films or discard genuine cache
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
