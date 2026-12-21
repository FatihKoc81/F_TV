package com.iptvplayer.app.data

/**
 * M3U / M3U8 (IPTV) çalma listesi ayrıştırıcı.
 *
 * Desteklenenler:
 *  - #EXTINF:-1 tvg-id="" tvg-name="" tvg-logo="" group-title="",Kanal Adı
 *  - #EXTGRP:Grup
 *  - #EXTVLCOPT:http-user-agent=... / http-referrer=...
 *  - Kodi tarzı adres başlıkları: http://adres|User-Agent=xxx&Referer=yyy
 *  - #EXTINF olmadan alt alta yazılmış düz adresler
 */
object M3uParser {
    const val NO_GROUP = "Kategorisiz"

    private val attrRegex = Regex("""([A-Za-z0-9_-]+)\s*=\s*"([^"]*)"""")

    fun parse(text: String): List<Channel> {
        val result = ArrayList<Channel>()
        var info: ExtInf? = null
        var extGroup: String? = null
        var userAgent: String? = null
        var referrer: String? = null

        text.removePrefix("﻿").lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF", ignoreCase = true) -> info = parseExtInf(line)
                line.startsWith("#EXTGRP:", ignoreCase = true) ->
                    extGroup = line.substringAfter(':').trim().ifEmpty { null }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':')
                    val key = opt.substringBefore('=').trim().lowercase()
                    val value = opt.substringAfter('=', "").trim().ifEmpty { null }
                    when (key) {
                        "http-user-agent" -> userAgent = value
                        "http-referrer", "http-referer" -> referrer = value
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    var url = line
                    var ua = userAgent
                    var ref = referrer
                    // Kodi biçimi: adres|User-Agent=...&Referer=...
                    if ('|' in url) {
                        val headers = url.substringAfter('|')
                        url = url.substringBefore('|')
                        headers.split('&').forEach { h ->
                            val k = h.substringBefore('=').trim().lowercase()
                            val v = h.substringAfter('=', "").trim().ifEmpty { null }
                            when (k) {
                                "user-agent" -> ua = v ?: ua
                                "referer", "referrer" -> ref = v ?: ref
                            }
                        }
                    }
                    val current = info
                    val name = current?.title?.ifBlank { null }
                        ?: current?.attrs?.get("tvg-name")?.ifBlank { null }
                        ?: url.trimEnd('/').substringAfterLast('/').ifBlank { url }
                    val group = current?.attrs?.get("group-title")?.ifBlank { null }
                        ?: extGroup ?: NO_GROUP
                    result += Channel(
                        name = name,
                        url = url,
                        logo = current?.attrs?.get("tvg-logo")?.ifBlank { null },
                        group = group,
                        tvgId = current?.attrs?.get("tvg-id")?.ifBlank { null },
                        userAgent = ua,
                        referrer = ref,
                        year = current?.attrs?.get("year")?.toIntOrNull(),
                        rating = current?.attrs?.get("rating")?.toDoubleOrNull(),
                        votes = current?.attrs?.get("votes")?.toIntOrNull(),
                        views = current?.attrs?.get("views")?.toLongOrNull(),
                        language = current?.attrs?.get("language")?.ifBlank { null },
                        description = current?.attrs?.get("desc")?.ifBlank { null },
                        kind = current?.attrs?.get("kind")?.ifBlank { null },
                    )
                    info = null
                    extGroup = null
                    userAgent = null
                    referrer = null
                }
            }
        }
        return result
    }

    private val qualityRegex = Regex("""\s*(\((\d{3,4}[pi]|SD|HD|FHD|UHD|4K)\)|\[(Geo-blocked|Not 24/7)\])""", RegexOption.IGNORE_CASE)

    /** "TRT 1 (1080p) [Not 24/7]" -> "TRT 1" */
    fun cleanName(name: String): String = name.replace(qualityRegex, "").trim().ifEmpty { name }

    /**
     * Aynı kanalın farklı kalite/kaynak yayınlarını tek kanalda birleştirir; diğerleri yedek olur.
     * Anahtar: tvg-id (@HD gibi ek atılır) yoksa temizlenmiş ad.
     */
    fun mergeDuplicates(list: List<Channel>): List<Channel> {
        val order = LinkedHashMap<String, Channel>()
        for (c in list) {
            val key = (c.tvgId?.substringBefore('@')?.lowercase()?.ifBlank { null } ?: cleanName(c.name).lowercase()) + "|" + c.group
            val prev = order[key]
            order[key] = if (prev == null) c.copy(name = cleanName(c.name))
            else prev.copy(alternatives = prev.alternatives + c.url, logo = prev.logo ?: c.logo)
        }
        return order.values.toList()
    }

    private class ExtInf(val attrs: Map<String, String>, val title: String)

    private fun parseExtInf(line: String): ExtInf {
        val body = line.substringAfter(':', "")
        // Başlık, tırnak dışındaki ilk virgülden sonra gelir
        var inQuote = false
        var commaAt = -1
        for (i in body.indices) {
            val c = body[i]
            if (c == '"') inQuote = !inQuote
            else if (c == ',' && !inQuote) { commaAt = i; break }
        }
        val attrPart = if (commaAt >= 0) body.substring(0, commaAt) else body
        val title = if (commaAt >= 0) body.substring(commaAt + 1).trim() else ""
        val attrs = attrRegex.findAll(attrPart).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
        return ExtInf(attrs, title)
    }
}
