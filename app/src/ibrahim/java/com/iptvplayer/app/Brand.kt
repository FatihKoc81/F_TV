package com.iptvplayer.app

import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.FreeSource
import com.iptvplayer.app.data.StreamSource
import com.iptvplayer.app.ui.NoPoster
import java.text.Normalizer
import java.util.Locale

/** İBRAHİM differs from F TV only in the Home Aksiyon preview:
 * promote an existing, displayable Eşref Tek entry. Never fabricate a fallback. */
object Brand {
    const val PIN_GENRE = "Aksiyon"
    const val PIN_TITLE = "Eşref Tek"

    private val languagePrefix = Regex("(?i)^(?:TR|TÜRKÇE|TURKCE)\\s*[:|_-]\\s*")
    private val yearSuffix = Regex("\\s*\\((?:19|20)\\d{2}\\)\\s*$")
    private val marks = Regex("\\p{M}+")
    private fun key(n: String): String = Normalizer.normalize(
        n.trim().replace(languagePrefix, "").replace(yearSuffix, "").lowercase(Locale.ROOT),
        Normalizer.Form.NFD
    ).replace(marks, "").replace('ı','i').filter(Char::isLetterOrDigit)
    private val pinKey = key(PIN_TITLE)
    private val genreKey = key(PIN_GENRE)
    private fun matches(n: String?) = !n.isNullOrBlank() && n.contains("tek", ignoreCase = true) && key(n) == pinKey
    private fun isPin(c: Channel) = matches(c.name) || matches(c.originalName)
    fun isPinRow(g: String) = key(g) == genreKey

    // Cache only the title-filtered candidates, not poster eligibility. NoPoster
    // changes asynchronously, so each render can choose another real candidate.
    @Volatile private var cache: Pair<List<Channel>, List<Channel>>? = null
    private fun matchesIn(all: List<Channel>): List<Channel> {
        cache?.takeIf { it.first === all }?.let { return it.second }
        return all.filter(::isPin).also { cache = all to it }
    }
    private fun usable(c: Channel) = c.url.isNotBlank() &&
        (c.isSeries || c.url.startsWith("https://", true) || c.url.startsWith("http://", true) ||
            c.url.startsWith("archive://") || c.url.startsWith("youtube://") ||
            StreamSource.isStream(c.url) || FreeSource.isFree(c.url)) &&
        NoPoster.ok(c) && !NoPoster.isWide(c)
    private fun rank(c: Channel) = when {
        c.isSeries && (c.url.startsWith("xtream-series://") || c.url.startsWith("iptv-group://")) -> 0
        !StreamSource.isStream(c.url) && !FreeSource.isFree(c.url) -> 1
        else -> 2
    }

    fun pinRows(rows: List<Pair<String,List<Channel>>>, all: List<Channel>): List<Pair<String,List<Channel>>> {
        if (rows.none { isPinRow(it.first) }) return rows
        // Only the live catalog can attest the old synthetic fallback or a real
        // matching item, not a previous rendered snapshot. Never persist or invent it.
        val confirmed = matchesIn(all).distinctBy { it.url }.filter { usable(it) && com.iptvplayer.app.data.TurkishBrowse.verified(it) }
        val selected = confirmed.minWithOrNull(compareBy<Channel>({ rank(it) }, { it.url }))
        return rows.map { (name, contents) ->
            if (!isPinRow(name)) name to contents
            else if (selected != null) name to (listOf(selected) + contents.filterNot { it.url == selected.url || isPin(it) })
            else name to contents.filterNot { isPin(it) && it.url.startsWith("primevideo://tmdb337372|") }
        }
    }
}
