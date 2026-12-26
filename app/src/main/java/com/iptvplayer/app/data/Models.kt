package com.iptvplayer.app.data

data class Channel(
    val name: String,
    val url: String,
    val logo: String? = null,
    val group: String = M3uParser.NO_GROUP,
    val tvgId: String? = null,
    val userAgent: String? = null,
    val referrer: String? = null,
    /** Aynı kanalın yedek yayın adresleri (ilki açılmazsa sırayla denenir). */
    val alternatives: List<String> = emptyList(),
    // Film/dizi bilgileri (arşiv listelerinde dolu)
    val year: Int? = null,
    val rating: Double? = null,   // 0-5
    val votes: Int? = null,
    val views: Long? = null,
    val language: String? = null, // ör. "en", "tr"
    val description: String? = null,
    /** "live", "movie", "series" (Xtream / arşiv) */
    val kind: String? = null,
    /** Geniş arka plan görseli (TMDB) */
    val backdrop: String? = null,
    /** TMDB puanı (10 üzerinden) */
    val score: Double? = null,
    /** Özgün ad (Türkçe ad gösteriliyorsa) */
    val originalName: String? = null,
    /** Tüm türler (TMDB); group yalnızca ilki. */
    val genres: List<String> = emptyList(),
    /** Süre (dk; dizide bölüm süresi), oyuncular, yönetmen/yaratıcı, yaş sınırı, sezon sayısı, ücretsiz izlenen platformlar */
    val runtime: Int? = null,
    val cast: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val age: String? = null,
    val seasons: Int? = null,
    val platforms: String? = null,
    /** Dizinin toplam bölüm sayısı (platform paketi) */
    val episodes: Int? = null,
    /** Yedek afiş: katalog afişi gelmezse sağlayıcının kendi afişi (sahip 2026-12-26: "içleri boş") */
    val logoAlt: String? = null,
) : java.io.Serializable {
    // Sabit: uygulama güncellense de saklanan katalog okunabilsin
    companion object { private const val serialVersionUID = 1L }
    val isSeries: Boolean get() = url.startsWith("archive-series://") || url.startsWith("xtream-series://") || url.startsWith("iptv-group://")
    val isVod: Boolean get() = kind == "movie" || isSeries || url.startsWith("archive://") || url.startsWith("youtube://") || url.startsWith("free://") || url.startsWith("free-tv://") || url.startsWith("netflix://") || url.startsWith("hbomax://")
    val allUrls: List<String> get() = listOf(url) + alternatives
}

data class Playlist(
    val id: String,
    val name: String,
    /** http(s) adresi ya da content:// dosya adresi */
    val source: String,
    val updatedAt: Long,
    val channelCount: Int,
)
