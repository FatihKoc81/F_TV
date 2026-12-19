package com.iptvplayer.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.iptvplayer.app.data.Channel

/**
 * KALICI KURAL (sahip 2026-12-19: "bir filmin ekranda resmi yoksa, sadece yazı varsa olmasın, direkt kaldır"):
 * afişi olmayan ya da afişi yüklenemeyen film/dizi kartı hiçbir listede gösterilmez. Canlı kanallar etkilenmez.
 */
object NoPoster {
    private val failed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Sağlayıcıda boş çıkan (birkaç saniyelik) filmler/bölümler: kalıcı olarak gizli (sahip 2026-12-19). */
    private val empty = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /**
     * Sahip 2026-12-20 ("güzelim yerine üzelim yazıyor, adamın kafasının yarısı görünmüyor"): dik afiş yerine yatay / kare resmi olan
     * film-dizi ana sayfada hiç görünmez; "Tümü" sayfasında ilk 20'den sonra gelir. Resmin oranı ilk yüklemede ölçülür, saklanır.
     */
    private val wide = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var prefs: android.content.SharedPreferences? = null
    @Volatile private var loaded = false

    fun init(context: android.content.Context) {
        if (loaded) return
        loaded = true
        empty.addAll(com.iptvplayer.app.data.PlaylistStore(context).emptyVod())
        prefs = context.applicationContext.getSharedPreferences("posters", android.content.Context.MODE_PRIVATE).also {
            wide.addAll(it.getStringSet("wide", emptySet()).orEmpty())
        }
        version++
    }

    fun isWide(c: Channel): Boolean = c.isVod && c.url in wide

    /** Afiş yüklenince oranına bakılır: genişlik / yükseklik 0,8'den büyükse (dik afiş değilse) kötü afiş sayılır. */
    fun measured(c: Channel, w: Int, h: Int) {
        if (!c.isVod || w <= 0 || h <= 0 || w.toFloat() / h <= 0.8f) return
        if (wide.add(c.url)) {
            prefs?.let { p -> p.edit().putStringSet("wide", HashSet(wide)).apply() }
            version++
        }
    }

    fun markEmpty(context: android.content.Context, urls: Collection<String>) {
        com.iptvplayer.app.data.PlaylistStore(context).markEmptyVod(urls)
        if (empty.addAll(urls)) version++
    }
    /** Yüklenemeyen afiş eklendikçe artar: listeler yeniden süzülür. */
    var version by mutableIntStateOf(0)
        private set

    fun ok(c: Channel): Boolean = c.url !in empty && (!c.isVod || (!c.logo.isNullOrBlank() && c.url !in failed))

    fun mark(c: Channel) { if (c.isVod && failed.add(c.url)) version++ }
}

fun List<Channel>.withPosters(): List<Channel> = if (all(NoPoster::ok)) this else filter(NoPoster::ok)

/** Ana sayfa: afişi olmayan da, afişi düzgün (dik) olmayan da yok. */
fun List<Channel>.goodPosters(): List<Channel> = withPosters().let { l -> if (l.none(NoPoster::isWide)) l else l.filterNot(NoPoster::isWide) }

/** "Tümü" sayfası: afişi düzgün olmayanlar ilk [n] sıraya girmez, ondan sonra gelir. */
fun List<Channel>.widesAfter(n: Int = 20): List<Channel> {
    if (none(NoPoster::isWide)) return this
    // İlk n düzgün afiş başa; kalanlar (düzgün ve düzgün olmayan) asıl sırasıyla arkaya
    val head = ArrayList<Channel>(n)
    val rest = ArrayList<Channel>(size)
    for (c in this) if (head.size < n && !NoPoster.isWide(c)) head.add(c) else rest.add(c)
    return head + rest
}
