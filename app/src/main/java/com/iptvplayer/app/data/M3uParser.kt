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

    fun parse(text: String): List<Channel> = parse(text.lineSequence())

    /** Büyük listeler dosyadan satır satır okunur (15 MB'lık metin bir de bellekte bütün durmasın). */
    fun parse(lines: Sequence<String>): List<Channel> {
        val result = ArrayList<Channel>()
        var info: ExtInf? = null
        var extGroup: String? = null
        var userAgent: String? = null
        var referrer: String? = null

        val groups = HashMap<String, String>()
        lines.forEach { raw ->
            val line = raw.removePrefix("﻿").trim()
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
                        group = groups.getOrPut(group) { group },
                        tvgId = current?.attrs?.get("tvg-id")?.ifBlank { null },
                        userAgent = ua,
                        referrer = ref,
                        year = current?.attrs?.get("year")?.toIntOrNull(),
                        rating = current?.attrs?.get("rating")?.toDoubleOrNull(),
                        votes = current?.attrs?.get("votes")?.toIntOrNull(),
                        views = current?.attrs?.get("views")?.toLongOrNull(),
                        language = TurkishBrowse.providerLanguage(listOfNotNull(current?.attrs?.get("language"), current?.attrs?.get("audio-language"), current?.attrs?.get("audio_language"), current?.attrs?.get("tvg-language")).filter { it.isNotBlank() }.joinToString(",").ifBlank { null }, name, group),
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
    fun cleanName(name: String): String = if ('(' !in name && '[' !in name) name.trim().ifEmpty { name } else name.replace(qualityRegex, "").trim().ifEmpty { name }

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
        return ExtInf(attributes(attrPart), title)
    }

    /** ad="değer" çiftleri (regex'siz: TV'de on binlerce satırda saniyeler kazandırır). */
    internal fun attributes(s: String): Map<String, String> {
        val out = HashMap<String, String>()
        var i = 0
        while (true) {
            val open = s.indexOf('"', i)
            if (open < 0) break
            // Tırnağın solunda: ad, boşluk*, =, boşluk*
            var k = open - 1
            while (k >= i && s[k].isWhitespace()) k--
            if (k < i || s[k] != '=') { i = open + 1; continue }
            k--
            while (k >= i && s[k].isWhitespace()) k--
            val end = k + 1
            while (k >= i && (s[k] in 'a'..'z' || s[k] in 'A'..'Z' || s[k] in '0'..'9' || s[k] == '-' || s[k] == '_')) k--
            val close = s.indexOf('"', open + 1)
            if (close < 0) break
            if (k + 1 == end) { i = open + 1; continue }
            out[s.substring(k + 1, end).lowercase()] = s.substring(open + 1, close).trim()
            i = close + 1
        }
        return out
    }
}
