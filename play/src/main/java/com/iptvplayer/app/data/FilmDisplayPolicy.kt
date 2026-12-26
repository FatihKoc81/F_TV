package com.iptvplayer.app.data

import java.security.MessageDigest

/** A terminal, film-specific failure, never a connection/account/device/cancellation event. */
internal object FilmDisplayPolicy {
    fun isMovie(c: Channel) = !c.isSeries && c.kind != "live" && c.kind != "show" &&
        (c.kind == "movie" || c.isVod || c.url.contains("/movie/"))
    fun definitive(http: Int, errorCode:Int): Boolean =
        http == 404 || http == 410 || (http == 0 && errorCode in 3001..3002)
    fun terminal(attempted: Set<String>, all: List<String>) = all.isNotEmpty() && all.all(attempted::contains)
    fun emptyFile(expectedMinutes:Int?, durationMs:Long):Boolean =
        expectedMinutes != null && expectedMinutes >= 5 && durationMs in 1..119999
    private fun digest(value:String):String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
    /** Stable title/year only when known; URL digests handle otherwise. Never persist raw stream credentials here. */
    fun keys(c:Channel,origin:String?=null):Set<String> {
        if (!isMovie(c)) return emptySet()
        val names=listOfNotNull(c.name,c.originalName).map(TitleKey::of).filter{it.length>=2}.distinct()
        return (c.allUrls+listOfNotNull(origin)).map{"u:"+digest(it)}.toSet()+
            (c.year?.takeIf{it in 1880..2100}?.let{year->names.map{"t:"+digest("$it|$year")}}?:emptyList())
    }
    fun hidden(c:Channel,stored:Set<String>)=keys(c).any(stored::contains)
}


/** Local, existing Turkish metadata only; ambiguous remakes fail closed. */
internal fun localizedFilmDetails(c:Channel,candidates:List<Channel>):Channel {
    val unique=candidates.distinctBy{it.year to it.name}
    val matching=if(c.year!=null)unique.filter{it.year==c.year}else unique
    val m=matching.singleOrNull()?:return c
    return c.copy(name=m.name,originalName=m.originalName?:c.originalName?:c.name.takeIf{it!=m.name},
        year=m.year?:c.year,score=m.score?:c.score,genres=m.genres.ifEmpty{c.genres},
        runtime=m.runtime?:c.runtime,description=m.description?:c.description,logo=m.logo?:c.logo,
        backdrop=m.backdrop?:c.backdrop,cast=m.cast.ifEmpty{c.cast},directors=m.directors.ifEmpty{c.directors},age=m.age?:c.age)
}
