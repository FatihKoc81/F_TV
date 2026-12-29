package com.iptvplayer.app.data

import java.net.URI
import java.util.Locale

/** The catalogue's previous artwork domain is inaccessible under the observed regional restriction.
 * Do not contact it, redirect to it, show a cached copy, proxy, mirror, or rewrite its URLs. */
object ArtworkAccessPolicy {
    fun blockedHost(host:String?):Boolean{
        val h=host?.trim()?.trimEnd('.')?.lowercase(Locale.ROOT)?:return false
        return h=="justwatch.com"||h.endsWith(".justwatch.com")
    }
    fun blocked(url:String?):Boolean{
        if(url.isNullOrBlank())return false
        return runCatching{blockedHost(URI(url.trim()).host)}.getOrDefault(false)
    }
    fun allowed(url:String?):Boolean=!url.isNullOrBlank()&&!blocked(url)
}
