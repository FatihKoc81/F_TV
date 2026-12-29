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
    @Volatile private var prefs: android.content.SharedPreferences? = null
    @Volatile private var loaded = false

    fun init(context: android.content.Context) {
        if (loaded) return
        loaded = true
        empty.addAll(com.iptvplayer.app.data.PlaylistStore(context).emptyVod())
        val app = context.applicationContext
        // Açılış koruması (2026-12-20): kayıtlı liste ana iş parçacığını bekletmeden arkada okunur; bozuksa silinir
        Thread({
            runCatching {
                val p = app.getSharedPreferences("posters", android.content.Context.MODE_PRIVATE)
                val saved = runCatching { p.getStringSet("wide", emptySet()).orEmpty() }.getOrElse { p.edit().clear().commit(); emptySet() }
                prefs = p
                if (saved.size > MAX_SAVED) p.edit().remove("wide").commit() else wide.addAll(saved)
                main.post { version++ }
            }
        }, "afis-oranlari").apply { isDaemon = true }.start()
        version++
    }

    fun isWide(c: Channel): Boolean = c.isVod && c.url in wide && !com.iptvplayer.app.data.ArtworkFallback.has(c) && !artOk(c.logoAlt)

    fun isWideArt(w: Int, h: Int) = w > 0 && h > 0 && w.toFloat() / h > 0.8f

    private const val MAX_SAVED = 4000
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    @Volatile private var pending = false

    /**
     * Afiş yüklenince oranına bakılır: genişlik / yükseklik 0,8'den büyükse (dik afiş değilse) kötü afiş sayılır.
     * Açılış koruması (2026-12-20): her resimde tüm sıralar yeniden hesaplanıp liste diske yazılmaz; değişiklikler
     * 3 saniyede bir toplu uygulanır (yüzlerce resim yüklenirken TV donmasın).
     */
    fun measured(c: Channel, w: Int, h: Int) {
        if (!c.isVod || !isWideArt(w, h)) return
        if (wide.add(c.url) && !pending) {
            pending = true
            main.postDelayed({
                pending = false
                version++
                val copy = HashSet(wide)
                if (copy.size <= MAX_SAVED) Thread({ runCatching { prefs?.edit()?.putStringSet("wide", copy)?.commit() } }, "afis-kayit")
                    .apply { isDaemon = true }.start()
            }, 3000)
        }
    }

    fun markEmpty(context: android.content.Context, urls: Collection<String>) {
        com.iptvplayer.app.data.PlaylistStore(context).markEmptyVod(urls)
        if (empty.addAll(urls)) version++
    }
    /** Yüklenemeyen afiş eklendikçe artar: listeler yeniden süzülür. */
    var version by mutableIntStateOf(0)
        private set
    /** Kapalı afiş sunucusu dönünce artar: bekleyen kartlar yeniden ister. */
    var hostEpoch by mutableIntStateOf(0)
        private set

    /** Gelmeyen afiş adresleri; true: afiş yok/bozuk, false: sunucu vermedi (sunucu dönünce yeniden denenir). */
    private val badArt = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /** Bu afiş adresi gösterilebilir mi: bozuk değil; sunucusu kapalıysa cihazda kayıtlı olmalı. */
    fun artOk(url: String?): Boolean = com.iptvplayer.app.data.ArtworkAccessPolicy.allowed(url) && badArt[url] != true

    fun ok(c: Channel): Boolean = c.url !in empty && (!(c.isVod || c.kind == "show") || (c.url !in failed && (artOk(c.logo) || artOk(c.logoAlt) || com.iptvplayer.app.data.ArtworkFallback.sources(c,false).any(::artOk) || listOf(c.logo,c.logoAlt,c.backdrop).any(com.iptvplayer.app.data.ArtworkAccessPolicy::blocked))))
    /** İzlemeye devam et: sunucusu geçici kapalı diye kaldığı film listeden düşmez, afişi gelene kadar adı yazar. */
    fun okSaved(c: Channel): Boolean = c.url !in empty &&
        (!(c.isVod || c.kind == "show") || (c.url !in failed && ((!c.logo.isNullOrBlank() && badArt[c.logo] != true) || artOk(c.logoAlt))))

    fun artFailed(url: String, forGood: Boolean) { badArt[url] = forGood }
    /** Hiçbir afişi gelmeyen kart listeden çıkar; arka arkaya elenenler sıraları bir kez yeniden hesaplatır. */
    fun artGone(c: Channel) {
        if (!(c.isVod || c.kind == "show") || gonePending) return
        gonePending = true
        main.postDelayed({ gonePending = false; version++ }, 400)
    }
    private var gonePending = false
    /** Afiş sunucusu kapandı: yalnız ondan afişi olanlar tek seferde çıkar, yedeği olanlar kalır. */
    fun hostsChanged() { version++ }
    fun hostBack(origin: String) {
        badArt.entries.removeAll { !it.value && it.key.startsWith(origin) }
        version++; hostEpoch++
    }
    /** İlk gösterilebilir resim; ekranda okunur, sunucu kapanınca sıradakine geçer. */
    fun best(vararg urls: String?): String? {
        if(version<0)return null
        return urls.firstOrNull{artOk(it)&&it!=null&&!PosterNet.unreachable(it)}?:urls.firstOrNull(::artOk)
    }

    fun mark(c: Channel) { if (c.isVod && failed.add(c.url)) version++ }
}

fun List<Channel>.withPosters(): List<Channel> = if (all(NoPoster::ok)) this else filter(NoPoster::ok)

/** Ana sayfa: afişi olmayan da, afişi düzgün (dik) olmayan da yok. */
fun List<Channel>.goodPosters(): List<Channel> = withPosters().let { l -> if (l.none(NoPoster::isWide)) l else l.filterNot(NoPoster::isWide) }

/** Sırada gösterilecek en az bir kart var mı ([goodPosters] boş değil mi); ilk uygun kartta durur. */
fun List<Channel>.anyPoster(): Boolean = NoPoster.version >= 0 && any { NoPoster.ok(it) && !NoPoster.isWide(it) } // sürüm okunur: eleme oldukça yeniden bakılsın

/** "Tümü" sayfası: afişi düzgün olmayanlar ilk [n] sıraya girmez, ondan sonra gelir. */
fun List<Channel>.widesAfter(n: Int = 20): List<Channel> {
    if (none(NoPoster::isWide)) return this
    // İlk n düzgün afiş başa; kalanlar (düzgün ve düzgün olmayan) asıl sırasıyla arkaya
    val head = ArrayList<Channel>(n)
    val rest = ArrayList<Channel>(size)
    for (c in this) if (head.size < n && !NoPoster.isWide(c)) head.add(c) else rest.add(c)
    return head + rest
}
