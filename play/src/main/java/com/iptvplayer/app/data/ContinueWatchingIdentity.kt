package com.iptvplayer.app.data

import java.net.URI
import java.text.Normalizer
import java.util.Locale

/** Presentation only: keep newest resumable item (actual URL/episode/progress), never delete history. */
internal object ContinueWatchingIdentity {
    private fun title(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .trim().lowercase(Locale.forLanguageTag("tr"))
        .replace(Regex("\\s+"), " ")
        .replace(Regex("\\s*\\(\\d{4}\\)$"), "")

    // Normalize URL host/scheme/default port only. Do not strip query or opaque provider IDs:
    // they can identify different titles/episodes, even when the visible name is equal.
    private fun url(value: String?): String? {
        val v = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val u = URI(v)
            val scheme = u.scheme?.lowercase(Locale.ROOT)
            val host = u.host?.lowercase(Locale.ROOT)
            if (scheme in listOf("http", "https") && host != null) {
                val port = u.port.takeUnless { (scheme == "http" && it == 80) || (scheme == "https" && it == 443) }
                    ?.takeIf { it >= 0 }?.let { ":$it" }.orEmpty()
                val h = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
                "$scheme://${u.rawUserInfo?.let { "$it@" }.orEmpty()}$h$port${u.rawPath.orEmpty()}${u.rawQuery?.let { "?$it" }.orEmpty()}"
            } else v
        }.getOrDefault(v)
    }

    private fun keys(item: Channel, parent: Channel?): Set<String> = buildSet {
        val c = parent ?: item
        val type = if (parent != null) "series" else "film"
        c.allUrls.mapNotNull(::url).forEach { add("$type:url:$it") }
        val name = title(c.name)
        if (name.isBlank()) return@buildSet
        // Matching provider IDs need the title too; avoid generic/colliding IDs.
        c.tvgId?.trim()?.takeIf { it.isNotEmpty() && it !in listOf("0", "-1") }?.let {
            add("$type:id:$it:$name:${c.year ?: ""}")
        }
        // Shared exact poster plus name/year is stronger than title-only and catches
        // equivalent provider records. A missing movie year never merges by appearance.
        if (parent != null || c.year != null) url(c.logo)?.let {
            add("$type:art:$it:$name:${c.year ?: ""}")
        }
    }

    /** Newest first; linked aliases suppress later duplicates without touching resume metadata. */
    fun uniqueNewest(items: List<Channel>, parentsByEpisode: Map<String, Channel>): List<Channel> {
        val seen = hashSetOf<String>()
        return items.filter { item ->
            val ids = keys(item, parentsByEpisode[item.url])
            val duplicate = ids.any { it in seen }
            seen.addAll(ids)
            !duplicate
        }
    }
}
