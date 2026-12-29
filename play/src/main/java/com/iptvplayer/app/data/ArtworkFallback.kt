package com.iptvplayer.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.net.URI
import java.util.zip.GZIPInputStream

/** Independent artwork from the existing repository metadata, or the exact provider film record.
 * No film playback, title guessing, public proxy, credentials or new provider API call. */
object ArtworkFallback {
    data class Art(val poster:String?,val backdrop:String?)
    private val _revision=MutableStateFlow(0)
    val revision=_revision.asStateFlow()
    @Volatile private var catalogue:Map<String,Art> = emptyMap()
    private val provider=java.util.concurrent.ConcurrentHashMap<String,List<String>>()
    private val started=java.util.concurrent.atomic.AtomicBoolean()
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private fun notifyChanged(){main.post{_revision.value++;com.iptvplayer.app.ui.NoPoster.sourceArtworkChanged()}}
    private fun identity(title:String,year:Int)=TitleKey.of(title)+"|"+year
    fun load(context:Context){
        if(!started.compareAndSet(false,true))return
        val ctx=context.applicationContext
        Thread({
            val packs=listOf("tmdb-independent-artwork.json.pack","tmdb.json.pack").map{s->
                runCatching{GZIPInputStream(ctx.assets.open(s)).use{TmdbPack.parse(it.readBytes().toString(Charsets.UTF_8))}}.getOrDefault(emptyMap())
            }
            val fresh=uniqueIndex(packs[0].values)
            val legacy=uniqueIndex(packs[1].values)
            // Official current exact pack wins; legacy only fills identities it does not contain.
            catalogue=legacy+fresh
            notifyChanged()
        },"ftv-independent-art").apply{isDaemon=true;priority=Thread.MIN_PRIORITY}.start()
    }
    fun uniqueIndex(values:Collection<TmdbPack.Meta>):Map<String,Art>{
        val groups=HashMap<String,MutableSet<Art>>()
        for(v in values){
            val title=v.title?:continue
            val year=v.year?:continue
            val art=Art(v.poster?.let(::valid),v.backdrop?.let(::valid))
            if(art.poster==null&&art.backdrop==null)continue
            val k=identity(title,year)
            if(k.substringBefore('|').length<2)continue
            groups.getOrPut(k){HashSet()}.add(art)
        }
        return groups.mapNotNull{(k,v)->v.singleOrNull()?.let{k to it}}.toMap()
    }
    internal fun valid(value:String):String?=runCatching{
        val v=value.trim()
        if(ArtworkAccessPolicy.blocked(v))return@runCatching null
        val u=URI(v)
        val path=u.path.orEmpty().lowercase(java.util.Locale.ROOT)
        if(u.scheme?.lowercase() !in setOf("http","https")||u.host.isNullOrBlank()||u.userInfo!=null||
            path.contains("/movie/")||path.contains("/series/")||path.contains("/live/")||
            path.endsWith(".mp4")||path.endsWith(".m3u8")||path.endsWith(".mkv")||path.endsWith(".ts"))null else v
    }.getOrNull()
    /** Metadata returned for the already verified provider account and exact movie ID.
     * Only explicit image fields, never a playback URI. Keep in memory, don't persist URLs. */
    fun observeProvider(c:Channel,detail:JSONObject){
        val info=detail.optJSONObject("info")?:detail
        val urls=ArrayList<String>()
        for(k in listOf("movie_image","cover_big","cover","poster","stream_icon")){
            (info.opt(k) as? String)?.let(::valid)?.let(urls::add)
        }
        val backs=info.optJSONArray("backdrop_path")
        if(backs!=null)for(i in 0 until minOf(backs.length(),3))(backs.opt(i) as? String)?.let(::valid)?.let(urls::add)
        val fresh=urls.distinct().take(6)
        if(fresh.isNotEmpty()&&provider.put(c.url,fresh)!=fresh)notifyChanged()
    }
    fun catalogueArt(c:Channel):Art? {
        val year=c.year?:return null
        return listOfNotNull(c.name,c.originalName).mapNotNull{catalogue[identity(it,year)]}.distinct().singleOrNull()
    }
    fun sources(c:Channel,wide:Boolean):List<String>{
        val exact=catalogueArt(c)
        return (provider[c.url].orEmpty()+listOfNotNull(if(wide)exact?.backdrop else null,exact?.poster)).filter(ArtworkAccessPolicy::allowed).distinct()
    }
    fun has(c:Channel)=provider[c.url]?.isNotEmpty()==true||catalogueArt(c)?.poster!=null
}
