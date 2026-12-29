package com.iptvplayer.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel as ResultChannel
import com.iptvplayer.app.data.ArtworkFallback
import com.iptvplayer.app.data.ArtworkAccessPolicy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.iptvplayer.app.data.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Afiş sunucularının durumu (sahip 2026-12-26, TV fotoğrafı: "Fantastik" ve "Suç" kartlarının içi boş). Tür sıralarının afişleri tek bir
 * katalog sunucusundan gelir; o sunucu cevap vermeyince her kart kendi başına bekliyor, elenen kartın yerine gelen de aynı sunucuyu
 * bekliyordu. Üst üste [LIMIT] afişi gelmeyen sunucu "kapalı" sayılır: beklenmez, filmin öteki afişi kullanılır; arada bir yoklanır.
 * Bu açılışta afiş vermiş sunucu anlık bir kesintide kapatılmaz (sıralar gidip gelmesin): [LIMIT_SEEN] afiş ve [QUIET] sessizlik gerekir.
 */
internal class HostHealth(private val now: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    private class Host { var fails = 0; var down = false; var retryAt = 0L; var rest = FIRST_REST; var seenAt: Long? = null }
    private val hosts = HashMap<String, Host>()
    /** Kapalı sunucular ("https://ad/"): sık okunur, seyrek değişir. */
    @Volatile var down: Set<String> = emptySet(); private set

    /** Sunucu afiş verdi; kapalıyken açıldıysa true. */
    @Synchronized fun ok(origin: String): Boolean {
        val h = hosts.getOrPut(origin) { Host() }
        h.fails = 0; h.rest = FIRST_REST; h.seenAt = now()
        if (!h.down) return false
        h.down = false; down = down - origin
        return true
    }

    /** Sunucu cevap vermedi (zaman aşımı, bağlantı, 403/429/5xx); şimdi kapandıysa true. */
    @Synchronized fun fail(origin: String): Boolean {
        val h = hosts.getOrPut(origin) { Host() }
        h.fails++
        if (h.down) { h.retryAt = now() + h.rest; h.rest = (h.rest * 2).coerceAtMost(LONG_REST); return false }
        val seen = h.seenAt
        if (if (seen == null) h.fails < LIMIT else h.fails < LIMIT_SEEN || now() - seen < QUIET) return false
        close(h, origin, h.rest)
        return true
    }

    /** Önceki açılışta kapalıydı: beklemeden kapalı başlar, hemen yoklanır. */
    @Synchronized fun startDown(origin: String) { val h = hosts.getOrPut(origin) { Host() }; if (!h.down) close(h, origin, 0L) }
    private fun close(h: Host, origin: String, wait: Long) { h.down = true; h.retryAt = now() + wait; down = down + origin }

    fun isDown(url: String?): Boolean { val d = down; return d.isNotEmpty() && url != null && d.any { url.startsWith(it) } }
    /** Yoklama zamanı gelen kapalı sunucular. */
    @Synchronized fun due(): List<String> = down.filter { now() >= hosts.getValue(it).retryAt }

    companion object {
        const val LIMIT = 4
        const val LIMIT_SEEN = 8
        const val QUIET = 10_000L
        const val FIRST_REST = 45_000L
        const val LONG_REST = 300_000L
        /** "https://ad:kapı/" ya da adres web adresi değilse null. */
        fun origin(url: String): String? {
            val s = url.indexOf("://"); if (s < 0 || !url.startsWith("http", ignoreCase = true)) return null
            val e = url.indexOf('/', s + 3)
            return if (e < 0) null else url.substring(0, e + 1)
        }
    }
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

/** Afişlerin indirilmesi: kısa bekleme, takılan sunucuyu bırakma, film başına yedek afiş. */
internal object PosterNet {
    val health = HostHealth()
    private const val CATALOG_HOST = "images.justwatch.com"
    private const val PROBE = "ftv-yoklama"
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    @Volatile private var app: Context? = null
    @Volatile private var clients: List<OkHttpClient> = emptyList()
    /** Sunucu başına yoklanacak son adres. */
    private val lastUrl = java.util.concurrent.ConcurrentHashMap<String, String>()
    // Separate host lanes: waiting behind visible cards is not an attempted request.
    private val catalogueSlots=Semaphore(4)
    private val sourceSlots=Semaphore(4)
    private val independentSlots=Semaphore(4)
    internal suspend fun <T> withArtworkSlot(catalogue:Boolean,waitMs:Long,fetch:suspend()->T?):T? =
        (if(catalogue)catalogueSlots else sourceSlots).withPermit{withTimeoutOrNull(waitMs){fetch()}}

    /** Kapalı sunucuya sırada bekleyen istek gönderilmez. */
    private class Resting : IOException("afiş sunucusu cevap vermiyor")
    private class RetiredArtwork:IOException("retired artwork domain")
    private class HtmlArtwork:IOException("non-image HTML response")

    private fun build(): OkHttpClient {
        val base = OkHttpClient.Builder()
            // Respect device system DNS; no alternate DNS or routing.
            .followRedirects(false).followSslRedirects(false)
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).writeTimeout(8, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS)
            // TV uykudan uyanınca kopmuş ama açık görünen bağlantı fark edilir
            .pingInterval(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                var r=chain.request()
                repeat(5){
                    if(ArtworkAccessPolicy.blockedHost(r.url.host))throw RetiredArtwork()
                    if(r.tag(String::class.java)!=PROBE&&health.isDown(r.url.toString()))throw Resting()
                    val response=chain.proceed(r)
                    if(response.isRedirect && r.method in setOf("GET","HEAD")){
                        val next=response.header("Location")?.let{r.url.resolve(it)}
                        response.close()
                        if(next==null||ArtworkAccessPolicy.blockedHost(next.host)||r.url.isHttps&&!next.isHttps)throw RetiredArtwork()
                        val builder=r.newBuilder().url(next)
                        if(next.host!=r.url.host){builder.removeHeader("Authorization");builder.removeHeader("Cookie");builder.removeHeader("Proxy-Authorization");builder.removeHeader("Referer")}
                        r=builder.build()
                    }else{
                        if(response.isSuccessful && response.body?.contentType()?.let{it.type=="text"&&it.subtype=="html"}==true){
                            response.close();throw HtmlArtwork()
                        }
                        return@addInterceptor response
                    }
                }
                throw IOException("Artwork redirect limit")
            }.build()
        // Katalog sunucusunun kendi sırası var: takılınca IPTV afişlerini bekletmez
        val catalog = base.newBuilder().dispatcher(Dispatcher().apply { maxRequestsPerHost = 10 }).build()
        clients = listOf(base, catalog)
        return base
    }

    fun install(context: Context) {
        if (app != null) return
        val ctx = context.applicationContext; app = ctx
        ArtworkFallback.load(ctx)
        coil.Coil.setImageLoader(coil.ImageLoaderFactory {
            coil.ImageLoader.Builder(ctx).components {
                add(object:coil.intercept.Interceptor{
                    override suspend fun intercept(chain:coil.intercept.Interceptor.Chain):coil.request.ImageResult {
                        if(ArtworkAccessPolicy.blocked(chain.request.data.toString()))return coil.request.ErrorResult(null,chain.request,RetiredArtwork())
                        return chain.proceed(chain.request)
                    }
                })
            }.callFactory {
                val base = build(); val catalog = clients[1]
                Call.Factory { r: Request -> (if (r.url.host == CATALOG_HOST) catalog else base).newCall(r) }
            }
                // Afiş adresleri değişmez: cihazda kayıtlı afiş, süresi geçti diye sunucudan yeniden sorulmaz
                .respectCacheHeaders(false).build()
        })
        // A previous offline TV/network session is not evidence that the CDN is down now.
        // Clear only the obsolete temporary host-quarantine marker; retain downloaded posters,
        // playlists, account settings and all other cache data.
        prefs(ctx).edit().remove("kapali").apply()
    }
    private fun prefs(c: Context) = c.getSharedPreferences("poster_net", Context.MODE_PRIVATE)

    /** Cihazın interneti yoksa suç sunucunun değildir: kart elenmez, bağlantı beklenir. */
    fun online(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        if (android.os.Build.VERSION.SDK_INT < 23) @Suppress("DEPRECATION") cm.activeNetworkInfo?.isConnected == true
        else cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    /** Bu açılışta bir sunucudan afiş geldi mi. Hiçbirinden gelmediyse sorun sunucuda değil bağlantıdadır: kartlar elenmez. */
    @Volatile var alive = false; private set
    /** Sunucusu kapalı olup afişi cihazda kayıtlı olanlar. */
    @Volatile private var onDisk: Set<String> = emptySet()
    var shelves: () -> List<String> = { emptyList() }
    fun unreachable(url: String) = alive && resting(url)
    private fun resting(url: String) = health.isDown(url) && url !in onDisk

    /** Sunucu kapalıyken ana sayfadaki hangi afişlerin cihazda kayıtlı olduğuna arka planda bakılır. */
    fun scanDisk() {
        if (app == null || health.down.isEmpty()) return
        main.removeCallbacks(scan); main.postDelayed(scan, 200)
    }
    private val scan = Runnable {
        val ctx = app ?: return@Runnable
        val urls = runCatching { shelves() }.getOrDefault(emptyList())
        Thread({
            val found = HashSet<String>()
            @OptIn(coil.annotation.ExperimentalCoilApi::class)
            coil.Coil.imageLoader(ctx).diskCache?.let { d -> for (u in urls) if (u !in found && health.isDown(u)) runCatching { d.openSnapshot(u)?.use { found += u } } }
            if (found != onDisk) main.post { onDisk = found; NoPoster.hostsChanged() }
        }, "afis-tarama").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    sealed interface Got {
        class Ok(val bitmap: Bitmap, val width: Int, val height: Int) : Got
        /** Afiş yok ya da bozuk: yeniden denenmez. */
        object Gone : Got
        /** Sunucu şimdi vermedi. */
        object Busy : Got
    }

    fun key(url: String, w: Int) = coil.memory.MemoryCache.Key("$url#$w")
    fun cached(context: Context, url: String, w: Int): Bitmap? = coil.Coil.imageLoader(context).memoryCache?.get(key(url, w))?.bitmap

    fun hasDecoded(context:Context,url:String,w:Int)=DecodedArtCache.exists(context,url,w)
    suspend fun fetch(context: Context, url: String, w: Int, h: Int, waitMs: Long): Got {
        if(ArtworkAccessPolicy.blocked(url))return Got.Gone
        // A real already decoded image stays available across process restarts and quarantine.
        cached(context,url,w)?.let{DecodedArtCache.save(context,url,w,it);return Got.Ok(it,it.width,it.height)}
        DecodedArtCache.read(context,url,w)?.let{return Got.Ok(it,it.width,it.height)}
        val origin = HostHealth.origin(url)
        fun request(offline:Boolean)=coil.request.ImageRequest.Builder(context).data(url).size(w,h).scale(coil.size.Scale.FIT)
            .precision(coil.size.Precision.INEXACT).memoryCacheKey(key(url,w)).allowHardware(false).crossfade(false)
            .apply{if(offline){networkCachePolicy(coil.request.CachePolicy.DISABLED);diskCachePolicy(coil.request.CachePolicy.READ_ONLY)}}.build()
        suspend fun diskOnly():coil.request.ImageResult?=withTimeoutOrNull(2500){coil.Coil.imageLoader(context).execute(request(true))}
        // Even a quarantined host may have a genuine previously downloaded image on disk.
        // Read it first without issuing any network request or relying on the shelf scan.
        val disk=if(health.isDown(url))diskOnly()else null
        val result=if(disk is coil.request.SuccessResult)disk else if(health.isDown(url))return Got.Busy else {
            val lane=when {
                origin?.contains(CATALOG_HOST)==true -> catalogueSlots
                origin?.contains("image.tmdb.org")==true -> independentSlots
                else -> sourceSlots
            }
            lane.withPermit{withTimeoutOrNull(waitMs){
                if(health.isDown(url))diskOnly()else coil.Coil.imageLoader(context).execute(request(false))
            }}
        }
        if (result is coil.request.SuccessResult) {
            if (origin != null && !health.isDown(url)) {
                if (result.dataSource == coil.decode.DataSource.NETWORK) up(origin)
                if (!alive) { alive = true; if (health.down.isNotEmpty()) main.post { NoPoster.hostsChanged() } }
            }
            val d = result.drawable
            val b = runCatching { (d as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: d.toBitmap() }.getOrNull() ?: return Got.Gone
            DecodedArtCache.save(context,url,w,b)
            return Got.Ok(b, d.intrinsicWidth, d.intrinsicHeight)
        }
        val error = (result as? coil.request.ErrorResult)?.throwable
        if (error is Resting) return Got.Busy
        if(error is RetiredArtwork||error is HtmlArtwork)return Got.Gone
        val code = (error as? coil.network.HttpException)?.response?.code
        val gone = if (code != null) code in 400..499 && code != 403 && code != 408 && code != 429 else error != null && error !is IOException
        if (gone) { if (origin != null) up(origin); return Got.Gone }
        // Kapanan sunucunun iptal edilen istekleri ayrıca sayılmaz
        // A timeout/cancellation without a completed transport error is not host evidence:
        // it may be an OS/Coil queue or the card scrolling away.
        if (origin != null && error != null && !health.isDown(url) && online(context)) failed(origin, url, error)
        return Got.Busy
    }

    private fun up(origin: String) {
        if (!health.ok(origin)) return
        android.util.Log.i("FTV-afis", "sunucu yeniden açıldı")
        app?.let { prefs(it).edit().remove("kapali").apply() }
        main.post { NoPoster.hostBack(origin) }
    }

    private fun failed(origin: String, url: String, error: Throwable?) {
        lastUrl[origin] = url
        if (!health.fail(origin)) return
        val catalog = CATALOG_HOST in origin
        android.util.Log.i("FTV-afis", "${if (catalog) "katalog" else "liste"} afiş sunucusu cevap vermiyor: ${error?.javaClass?.simpleName ?: "zaman aşımı"}")
        // In-flight requests are bounded by their own deadline. Do not cancel healthy
        // provider requests / shared connection pools or persist a temporary host verdict.

        main.post { NoPoster.hostsChanged(); scanDisk() }
        probeLater(HostHealth.FIRST_REST)
    }

    private val probe = Runnable {
        val due = health.due()
        due.forEach { origin ->
            val url = lastUrl[origin] ?: return@forEach
            val c = clients.lastOrNull() ?: build()
            c.newCall(Request.Builder().url(url).tag(String::class.java, PROBE).build()).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: Call, e: IOException) { health.fail(origin) }
                override fun onResponse(call: Call, response: okhttp3.Response) {
                    // 404 da cevaptır: sunucu açık, yalnız o afiş yok
                    val ok = response.use { r -> if (r.code in 200..299) runCatching { r.body?.bytes()?.isNotEmpty() == true }.getOrDefault(false) else r.code == 404 || r.code == 410 }
                    if (ok) up(origin) else health.fail(origin)
                }
            })
        }
        if (health.down.isNotEmpty()) probeLater(15_000)
    }
    private fun probeLater(ms: Long) { main.removeCallbacks(probe); main.postDelayed(probe, ms) }
}

/**
 * Film/dizi afişi. Kart hiçbir zaman boş durmaz: afiş gecikirse filmin adı yazar; ilk adres vermezse [sources] içindeki sıradaki denenir;
 * hiçbiri gelmezse kart kaldırılır (kalıcı kural, [NoPoster]). Her afiş bir kez indirilir.
 * Yatay/kare afiş ölçümü yalnız asıl afişte yapılır. [wideFirst]: ilk adres geniş resimdir, ötekiler afiş. [fill]: kenar boşluğunu afişin karartılmış hâli doldurur.
 */
@Composable
internal fun PosterArt(
    c: Channel, sources: List<String?>, title: String?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Fit, fill: Boolean = false,
    widthPx: Int = POSTER_W, heightPx: Int = POSTER_H, wideFirst: Boolean = false, alignment: Alignment = Alignment.Center, wideSource: String? = if(wideFirst)sources.firstOrNull()else null,
    onArtworkReady: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val recoveryRevision by ArtworkFallback.revision.collectAsState()
    val urls = remember(c, sources, recoveryRevision) {
        val own=c.logoAlt?.takeIf{it in sources}
        val extra=ArtworkFallback.sources(c,wideFirst)
        // Real stored provider image starts immediately, beside the preferred catalogue image.
        // Independent metadata is used only for the exact film identity.
        (listOfNotNull(if(wideFirst)wideSource else null,own)+sources.filterNotNull()+extra)
            .filter(ArtworkAccessPolicy::allowed).distinct().take(8)
    }
    var art by remember(c.url,widthPx,heightPx) {
        mutableStateOf(urls.firstNotNullOfOrNull { u -> PosterNet.cached(context,u,widthPx)?.let { u to it.asImageBitmap() } })
    }
    var late by remember(urls) { mutableStateOf(false) }
    if (art == null) {
        LaunchedEffect(urls) { delay(TITLE_AFTER_MS); late = true }
        LaunchedEffect(urls, NoPoster.hostEpoch) {
            var round=0
            while(true){
                val candidates=urls.filter{NoPoster.artOk(it)||PosterNet.cached(context,it,widthPx)!=null||PosterNet.hasDecoded(context,it,widthPx)}
                if(candidates.isEmpty()){NoPoster.artGone(c);return@LaunchedEffect}
                // A black shelf is not allowed to wait behind eight sequential dead CDN requests.
                // Independent existing sources race, with bounded per-host lanes and cancellation.
                val winner=coroutineScope{
                    val results=ResultChannel<Pair<String,PosterNet.Got>>(candidates.size)
                    val jobs=candidates.mapIndexed{index,u->launch{
                        if(index>0)delay(minOf(index*180L,720L))
                        val result=try{PosterNet.fetch(context,u,widthPx,heightPx,FULL_WAIT_MS)}
                            catch(e:CancellationException){throw e}catch(_:Exception){PosterNet.Got.Busy}
                        results.send(u to result)
                    }}
                    var found:Pair<String,PosterNet.Got.Ok>?=null
                    repeat(candidates.size){
                        if(found==null){
                            val (u,got)=results.receive()
                            when(got){
                                is PosterNet.Got.Ok -> {
                                    val wideImage=NoPoster.isWideArt(got.width,got.height)
                                    if(wideImage&&!wideFirst)NoPoster.artFailed(u,true)
                                    else found=u to got
                                }
                                PosterNet.Got.Gone -> NoPoster.artFailed(u,true)
                                PosterNet.Got.Busy -> {}
                            }
                        }
                    }
                    jobs.forEach{it.cancel()};results.close();found
                }
                if(winner!=null){
                    val (u,got)=winner
                    art=u to got.bitmap.asImageBitmap()
                    return@LaunchedEffect
                }
                if(urls.none(NoPoster::artOk)){NoPoster.artGone(c);return@LaunchedEffect}
                late=true
                if(!PosterNet.alive||!PosterNet.online(context)){delay(4000);continue}
                if(++round>=ROUNDS){round=0;delay(15000L)}else delay(round*1500L)
            }
        }
    }
    val shown = art
    LaunchedEffect(c.url,shown!=null){
        if(shown!=null){androidx.compose.runtime.withFrameNanos{};onArtworkReady?.invoke()}
    }
    Box(modifier) {
        if (shown != null) {
            val photo = wideFirst && (shown.first == wideSource || shown.second.width.toFloat()/shown.second.height > 0.8f)
            if (fill || (wideFirst && !photo)) Image(shown.second, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f)
            Image(shown.second, null, Modifier.fillMaxSize(), contentScale = if (wideFirst && !photo) ContentScale.Fit else scale, alignment = if (wideFirst && !photo) Alignment.Center else alignment)
        } else if (late && title != null) Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            Text(title, color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
                fontSize = 12.sp, lineHeight = 15.sp)
        }
    }
}

/** Katalog afişinin kendi boyu: küçültülmeden, bir kez açılır. */
internal const val POSTER_W = 332
internal const val POSTER_H = 498
private const val TITLE_AFTER_MS = 700L
private const val SPARE_WAIT_MS = 5_000L
private const val FULL_WAIT_MS = 12_000L
private const val ROUNDS = 3

/** Filmin afişleri, önce asıl olan. */
internal val Channel.posters: List<String?> get() = (listOf(logoAlt,logo)+ArtworkFallback.sources(this,false)).distinct()
/** Geniş resim: yoksa ya da sunucusu kapalıysa afiş. */
internal fun Channel.wideArt(): String? {
    val independent=ArtworkFallback.catalogueArt(this)
    return NoPoster.best(backdrop,independent?.backdrop,logoAlt,logo,independent?.poster,*ArtworkFallback.sources(this,true).toTypedArray())
}
