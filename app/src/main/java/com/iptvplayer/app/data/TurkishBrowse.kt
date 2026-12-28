package com.iptvplayer.app.data

/** Default catalogue rule: no unverified/non-Turkish entry occupies any of the first 50 positions.
 * Language is evidence, not a guess from a translated title, a country catalogue or an app provider.
 * The original list remains available for exact search and the explicit Tüm diller selection.
 */
object TurkishBrowse {
    const val FIRST = 50
    private val code = Regex("(?i)^(?:tr(?:[-_]TR)?|tur|turkish|türkçe|turkce)$")
    private val audioLabel = Regex("(?iu)(?:türkçe|turkce|turkish|\\btr\\b)[\\s:_|/-]+(?:dublaj(?:lı)?|dub(?:bed)?|ses(?:li)?|audio)\\b|(?:audio|ses|dublaj)[\\s:_|/-]+(?:türkçe|turkce|turkish|\\btr\\b)")
    private val noAudioLabel = Regex("(?iu)(?:dublaj|dub|ses|audio)\\s*(?:yok|değil|degil|not available|unavailable)|dublajsız|dubless")
    fun isTurkishLanguage(value: String?): Boolean =
        value?.split(',', ';', '|', '/', '+', '‚')?.any { code.matches(it.trim().trim('\"', '\'', '[', ']')) } == true
    fun hasAudioLabel(value: String?): Boolean =
        value != null && audioLabel.containsMatchIn(value) && !noAudioLabel.containsMatchIn(value)

    /** Set from the provider's actual language/audio metadata or an explicit sound/dub label.
     * A group merely called TR/yerli or a Turkish-looking title alone does not establish audio.
     */
    fun providerLanguage(explicit: String?, name: String, group: String): String? =
        if (isTurkishLanguage(explicit) || hasAudioLabel(name) || hasAudioLabel(group)) "tr"
        else explicit?.takeIf { it.isNotBlank() }

    /** Existing old YoutubeSource hardcoded 'tr' for every video: only the new audio-evidence
     * marker tr-TR (set by the new parser), or an explicit audio label, is accepted for that source.
     */
    fun verified(c: Channel): Boolean {
        if (c.url.startsWith("youtube://")) {
            return c.language.equals("tr-TR", true) || hasAudioLabel(c.name)
        }
        return isTurkishLanguage(c.language) ||
            ((!c.url.startsWith("archive://") && !c.url.startsWith("free://") &&
                !c.url.startsWith("free-tv://") && !StreamSource.isStream(c.url)) &&
                (hasAudioLabel(c.name) || hasAudioLabel(c.group)))
    }

    // Keep display order stable while taking the latest exact stream metadata.
    fun mergeFresh(old: List<Channel>, fresh: List<Channel>): List<Channel> {
        if (fresh.isEmpty()) return old
        val current = bestVersions(fresh).associateBy { it.url }
        val oldOrder = old.mapNotNull { current[it.url] }
        return bestVersions(oldOrder + fresh)
    }

    fun bestVersions(list: List<Channel>): List<Channel> {
        val entries = LinkedHashMap<String, Channel>()
        for (c in list) {
            val prior = entries[c.url]
            if (prior == null || (!verified(prior) && verified(c))) entries[c.url] = c
        }
        return entries.values.toList()
    }

    fun verifiedOnly(list: List<Channel>): List<Channel> = bestVersions(list).filter(::verified)

    /** The first 50 verified entries are promoted, preserving their previous relative order and
     * the relative order of all other entries. If fewer than 50, hide the remainder by default;
     * explicit all-languages/search still use the original complete source.
     */
    fun defaultOrder(list: List<Channel>): List<Channel> {
        val unique = bestVersions(list)
        val verified = unique.filter(::verified)
        if (verified.size < FIRST) return verified
        return storageOrder(unique)
    }

    /** Used ONLY for full catalogue/snapshot storage and ranking limits, never directly to display
     * a default list: storage retains all other entries even when under 50.
     */
    fun storageOrder(list: List<Channel>): List<Channel> {
        val unique = bestVersions(list)
        val prefix = unique.asSequence().filter(::verified).take(FIRST).toList()
        val picked = prefix.mapTo(HashSet()) { it.url }
        return prefix + unique.filterNot { it.url in picked }
    }
}
