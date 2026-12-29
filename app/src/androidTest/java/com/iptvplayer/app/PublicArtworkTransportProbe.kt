package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import coil.Coil
import coil.ImageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.request.ErrorResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import com.iptvplayer.app.ui.PosterNet

/** Diagnostic only. Two already-referenced public catalogue artwork files, no IPTV account or media.
 * Results are type/status/pixel counts only; no addresses, payload or credentials are logged. */
class PublicArtworkTransportProbe : Instrumentation() {
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments);start() }
    override fun onStart(){
        val c=targetContext
        val sources=listOf(
            "https://images.justwatch.com/poster/268361018/s332/dovus-kulubu.jpg",
            "https://images.justwatch.com/backdrop/188499499/s1440/vol-i.jpg"
        )
        val out=ArrayList<String>()
        fun measure(b:android.graphics.Bitmap?):String{
            if(b==null)return "bitmap=none"
            val colors=HashSet<Int>()
            val sx=maxOf(1,b.width/16);val sy=maxOf(1,b.height/16)
            for(y in 0 until b.height step sy)for(x in 0 until b.width step sx)colors+=b.getPixel(x,y)
            return "bitmap=${b.width}x${b.height} colors=${colors.size}"
        }
        suspend fun test(loader:ImageLoader,url:String):String{
            val req=ImageRequest.Builder(c).data(url).size(480,480).allowHardware(false)
                .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED)
                .networkCachePolicy(CachePolicy.ENABLED).build()
            val result=withTimeoutOrNull(25_000){loader.execute(req)}
            return when(result){
                is SuccessResult -> "success source=${result.dataSource} "+measure((result.drawable as? BitmapDrawable)?.bitmap)
                is ErrorResult -> "error=${result.throwable.javaClass.simpleName} http=${(result.throwable as? coil.network.HttpException)?.response?.code?:0}"
                else -> "timeout"
            }
        }
        try{
            val system=ImageLoader.Builder(c).build()
            runOnMainSync{PosterNet.install(c)}
            val custom=Coil.imageLoader(c)
            runBlocking {
                for((i,url) in sources.withIndex()){
                    val code=runCatching{
                        val conn=java.net.URL(url).openConnection() as java.net.HttpURLConnection
                        try{conn.requestMethod="HEAD";conn.connectTimeout=8000;conn.readTimeout=8000;conn.responseCode}finally{conn.disconnect()}
                    }.fold({it.toString()},{it.javaClass.simpleName})
                    val dns=runCatching{java.net.InetAddress.getAllByName("images.justwatch.com").let{ips->"v4="+ips.count{it is java.net.Inet4Address}+" v6="+ips.count{it is java.net.Inet6Address}}}.getOrElse{it.javaClass.simpleName}
                    val default=test(system,url)
                    val global=test(custom,url)
                    val prod=when(val got=PosterNet.fetch(c,url,480,480,15000)){
                        is PosterNet.Got.Ok -> "success "+measure(got.bitmap)
                        is PosterNet.Got.Gone -> "gone"
                        else -> "busy"
                    }
                    out+="PUBLIC_ART slot=$i head=$code dns=$dns default=$default global=$global wrapper=$prod"
                }
            }
            finish(Activity.RESULT_OK,Bundle().apply{putString("stream",out.joinToString("\n",postfix="\n"))})
        }catch(e:Throwable){
            finish(Activity.RESULT_CANCELED,Bundle().apply{putString("stream","PUBLIC_ART probe error="+e.javaClass.simpleName+"\n"+out.joinToString("\n"))})
        }
    }
}
