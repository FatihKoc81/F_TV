package com.iptvplayer.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Optional annotation only. No mutation of Channel.language, playlist, ordering, artwork,
 * playback or catalogue visibility. Missing/ambiguous track data is never a negative claim.
 */
object AudioBadgeEvidence {
    const val MISSING="missing"
    const val PRESENT="present"
    const val UNKNOWN="unknown"
    private const val TTL=7L*24*60*60*1000
    private const val WINDOW=15L*60*1000
    private val keys=java.util.concurrent.ConcurrentHashMap<String,String>()
    private var auto=emptyMap<String,String>()
    private var manual=emptyMap<String,String>()
    private val lock=Any()
    private var initialized=false
    private val _states=MutableStateFlow<Map<String,String>>(emptyMap())
    val states=_states.asStateFlow()

    private fun hash(value:String)=MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
    /** Identity includes provider/account and exact content ID; password/URL is never persisted as a key or shared. */
    fun key(url:String):String=keys[url]?:run{
        val a=XtreamSource.accountFromStreamUrl(url)
        val uri=runCatching{URI(url)}.getOrNull()
        val id=uri?.rawPath?.substringAfterLast('/')?.substringBefore('.')
        val type=when{uri?.rawPath?.contains("/movie/")==true->"movie";uri?.rawPath?.contains("/series/")==true->"series";else->null}
        val identity=if(a!=null&&type!=null&&id?.all(Char::isDigit)==true)
            "${a.base.trimEnd('/')}|${a.user}|$type|$id" else url
        hash(identity).also{if(keys.size<25000)keys[url]=it}
    }
    private fun manualPrefs(context:Context)=context.getSharedPreferences("audio_badge_manual_382",0)
    private fun autoPrefs(context:Context)=context.getSharedPreferences("audio_badge_auto_382",0)
    fun initialize(context:Context)=synchronized(lock){
        if(initialized)return@synchronized
        val now=System.currentTimeMillis()
        manual=manualPrefs(context).all.mapNotNull{(k,v)->(v as? String)?.takeIf{it==MISSING||it==PRESENT}?.let{k to it}}.toMap()
        auto=autoPrefs(context).all.mapNotNull{(k,v)->
            val entry=(v as? String)?.split(':')?:return@mapNotNull null
            if(entry.size==2&&now-(entry[1].toLongOrNull()?:0)<TTL&&entry[0] in listOf(MISSING,PRESENT))k to entry[0] else null
        }.toMap()
        initialized=true
        _states.value=auto+manual
    }
    fun manualVerdict(context:Context,c:Channel):String? {initialize(context);return synchronized(lock){manual[key(c.url)]}}
    fun setManual(context:Context,c:Channel,value:String){
        require(value==MISSING||value==PRESENT)
        initialize(context)
        synchronized(lock){
            val k=key(c.url)
            manualPrefs(context).edit().putString(k,value).apply()
            manual=manual+(k to value)
            _states.value=auto+manual
        }
    }

    private val turkish=setOf("tr","tr-tr","tr_tr","tur","turkish","türkçe","turkce")
    // Restrict a negative claim to explicitly supported ISO language names/codes.
    private val known=setOf("en","en-us","en-gb","eng","english","de","deu","ger","german","fr","fra","fre","french",
        "es","spa","spanish","it","ita","italian","ru","rus","russian","ar","ara","arabic","ja","jpn","japanese",
        "ko","kor","korean","zh","zho","chi","chinese","pt","por","portuguese","hi","hin","hindi","fa","fas","per","persian",
        "az","aze","azerbaijani","nl","nld","dut","dutch","pl","pol","polish","el","ell","gre","greek","sv","swe","swedish",
        "uk","ukr","ukrainian","he","heb","hebrew","ro","ron","rum","romanian","cs","ces","cze","czech")
    private fun code(v:Any?):String?=(v as? String)?.trim()?.lowercase(java.util.Locale.ROOT)?.takeIf{it in turkish||it in known}
    private fun track(v:Any?):String?=when(v){
        is String->code(v)
        is JSONObject->if(v.optString("codec_type").lowercase() in setOf("subtitle","video")||v.optString("type").lowercase() in setOf("subtitle","video"))null
            else code(v.opt("language"))?:code(v.opt("lang"))?:code(v.opt("code"))?:code(v.optJSONObject("tags")?.opt("language"))
        else->null
    }
    /** All explicit audio tracks must have known languages. Subtitle/original/title fields are ignored. */
    internal fun verdict(detail:JSONObject):String {
        val sets=ArrayList<List<String?>>()
        fun trackList(v:Any?):List<String?>?=when(v){
            is JSONArray->if(v.length() in 1..128)(0 until v.length()).map{track(v.opt(it))}else null
            is JSONObject->{
                val indexed=v.keys().asSequence().toList()
                if(indexed.isNotEmpty()&&indexed.size<=128&&indexed.all{k->k.all(Char::isDigit)}) indexed.map{track(v.opt(it))}else null
            }
            else->null
        }
        fun scan(o:JSONObject?){
            if(o==null)return
            // A singular Turkish audio field is positive evidence only; it is never enough to claim absence.
            for(k in listOf("audio_language","audio"))if(code(o.opt(k)) in turkish)sets+=listOf("tr")
            for(k in listOf("audio_tracks","audio_languages","audio")){
                val v=o.opt(k)
                if(v is JSONArray||v is JSONObject)sets+=trackList(v)?:listOf(null)
            }
            o.optJSONArray("streams")?.let{streams->
                if(streams.length() in 1..128){
                    val all=(0 until streams.length()).map{streams.optJSONObject(it)}
                    val audio=all.filterNotNull().filter{it.optString("codec_type").equals("audio",true)||it.optString("type").equals("audio",true)}
                    val incomplete=all.any{it==null||it.optString("codec_type").ifBlank{it.optString("type")}.lowercase() !in setOf("audio","video","subtitle","data","attachment")}
                    if(audio.isNotEmpty())sets+=audio.map(::track)+(if(incomplete)listOf(null)else emptyList())
                }
            }
        }
        scan(detail)
        for(k in listOf("info","movie_data","metadata","media","media_info","ffprobe"))scan(detail.optJSONObject(k))
        if(sets.any{group->group.any{it in turkish}})return PRESENT
        if(sets.isEmpty()||sets.any{group->group.isEmpty()||group.any{it==null}})return UNKNOWN
        // A provider-supplied explicit enumeration of audio tracks, not a single default language.
        return MISSING
    }
    private fun matches(source:String,c:Channel):Boolean = runCatching{
        if(!XtreamSource.isXtream(source)||c.isSeries||!c.isVod)return false
        val a=XtreamSource.decode(source); val owner=XtreamSource.accountFromStreamUrl(c.url)?:return false
        XtreamSource.same(a,owner)&&URI(c.url).rawPath.contains("/movie/")
    }.getOrDefault(false)
    private fun probe(source:String,c:Channel):String {
        if(!matches(source,c))return UNKNOWN
        val a=XtreamSource.decode(source)
        val id=URI(c.url).rawPath.substringAfterLast('/').substringBefore('.')
        if(id.isBlank()||id.length>20||!id.all(Char::isDigit))return UNKNOWN
        fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
        val endpoint=URL("${a.base}/player_api.php?username=${enc(a.user)}&password=${enc(a.pass)}&action=get_vod_info&vod_id=${enc(id)}")
        val conn=endpoint.openConnection() as HttpURLConnection
        try{
            if(conn is javax.net.ssl.HttpsURLConnection)conn.sslSocketFactory=XtreamHttpsEndpoint.modernFactory()
            conn.instanceFollowRedirects=false;conn.connectTimeout=3500;conn.readTimeout=4500
            conn.setRequestProperty("User-Agent",XtreamSource.USER_AGENT);conn.setRequestProperty("Accept","application/json")
            val status=conn.responseCode
            if(XtreamSource.isAccessDenied(status))throw XtreamSource.AccessDeniedException("Metadata unavailable")
            if(status !in 200..299)throw java.io.IOException("Metadata unavailable")
            val out=java.io.ByteArrayOutputStream()
            conn.inputStream.use{input->val b=ByteArray(8192);while(true){val n=input.read(b);if(n<0)break;if(out.size()+n>1_000_000)throw java.io.IOException("Metadata too large");out.write(b,0,n)}}
            val detail=JSONObject(out.toString("UTF-8"))
            ArtworkFallback.observeProvider(c,detail)
            return verdict(detail)
        }finally{conn.disconnect()}
    }
    /** Delayed single metadata request at a time; maximum 24/account per 15 minutes. No media requests. */
    suspend fun scan(context:Context,lists:List<Playlist>,candidates:List<Channel>)=withContext(Dispatchers.IO){
        initialize(context)
        val prefs=autoPrefs(context)
        for(p in lists.filter{XtreamSource.isXtream(it.source)}){
            val label="budget-385-"+hash(p.id+":"+p.updatedAt)
            val now=System.currentTimeMillis()
            if(now-prefs.getLong("$label-time",0)>=WINDOW)prefs.edit().putLong("$label-time",now).putInt("$label-count",0).apply()
            var used=prefs.getInt("$label-count",0)
            if(used>=24)continue
            var errors=0
            for(c in candidates.distinctBy{it.url}.asSequence().filter{matches(p.source,it)}){
                if(used>=24||errors>=3)break
                val k=key(c.url)
                val previous=prefs.getString(k,null)?.substringAfter(':')?.toLongOrNull()?:0
                if(now-previous<TTL&&ArtworkFallback.has(c))continue
                if(!PlaylistStore(context).playlists().any{it.id==p.id&&it.updatedAt==p.updatedAt})break
                used++;prefs.edit().putInt("$label-count",used).apply()
                val result=try{probe(p.source,c)}
                catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(e:XtreamSource.AccessDeniedException){break}
                catch(_:Exception){errors++;delay(500);continue}
                prefs.edit().putString(k,"$result:$now").apply()
                synchronized(lock){
                    auto=if(result==UNKNOWN)auto-k else auto+(k to result)
                    _states.value=auto+manual
                }
                delay(350)
            }
        }
    }
}
