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
    @Volatile private var loaded = false

    fun init(context: android.content.Context) {
        if (loaded) return
        loaded = true
        empty.addAll(com.iptvplayer.app.data.PlaylistStore(context).emptyVod())
        version++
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
