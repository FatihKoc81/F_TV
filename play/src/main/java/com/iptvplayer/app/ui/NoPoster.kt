package com.iptvplayer.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.FilmDisplayPolicy

/**
 * KALICI KURAL (sahip 2026-12-19: "bir filmin ekranda resmi yoksa, sadece yazı varsa olmasın, direkt kaldır"):
 * afişi olmayan ya da afişi yüklenemeyen film/dizi kartı hiçbir listede gösterilmez. Canlı kanallar etkilenmez.
 */
object NoPoster {
    private val failed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val filmFailures = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun artworkKey(c:Channel)=c.url+"|"+c.logo.orEmpty()+"|"+c.backdrop.orEmpty()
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
        filmFailures.addAll(context.getSharedPreferences("film_display_failures",android.content.Context.MODE_PRIVATE).getStringSet("hashes",emptySet()).orEmpty())
        val app = context.applicationContext
        // Açılış koruması (2026-12-20): kayıtlı liste ana iş parçacığını bekletmeden arkada okunur; bozuksa silinir
        Thread({
            runCatching {
                val p = app.getSharedPreferences("posters", android.content.Context.MODE_PRIVATE)
                val saved = runCatching { p.getStringSet("wide_v2", emptySet()).orEmpty() }.getOrElse { p.edit().clear().commit(); emptySet() }
                prefs = p
                if (saved.size > MAX_SAVED) p.edit().remove("wide_v2").commit() else wide.addAll(saved)
                main.post { version++ }
            }
        }, "afis-oranlari").apply { isDaemon = true }.start()
        version++
    }

    private val artKeys=java.util.concurrent.ConcurrentHashMap<String,String>()
    private fun ratioKey(c:Channel):String?=c.logo?.takeIf{it.isNotBlank()}?.let{logo->artKeys[logo]?:java.security.MessageDigest.getInstance("SHA-256").digest(logo.toByteArray()).joinToString(""){"%02x".format(it)}.also{if(artKeys.size<25_000)artKeys[logo]=it}}
    fun isWide(c: Channel): Boolean = c.isVod && ratioKey(c)?.let{it in wide}==true && !com.iptvplayer.app.data.ArtworkFallback.has(c)

    private const val MAX_SAVED = 4000
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    @Volatile private var pending = false

    /**
     * Afiş yüklenince oranına bakılır: genişlik / yükseklik 0,8'den büyükse (dik afiş değilse) kötü afiş sayılır.
     * Açılış koruması (2026-12-20): her resimde tüm sıralar yeniden hesaplanıp liste diske yazılmaz; değişiklikler
     * 3 saniyede bir toplu uygulanır (yüzlerce resim yüklenirken TV donmasın).
     */
    fun measured(c: Channel, w: Int, h: Int) {
        if (!c.isVod || w<=0||h<=0)return
        val key=ratioKey(c)?:return
        val changed=if(w.toFloat()/h>0.8f)wide.add(key)else wide.remove(key)
        if (changed && !pending) {
            pending = true
            main.postDelayed({
                pending = false
                version++
                val copy = HashSet(wide)
                if (copy.size <= MAX_SAVED) Thread({ runCatching { prefs?.edit()?.putStringSet("wide_v2", copy)?.commit() } }, "afis-kayit")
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

    private val keyCache=java.util.concurrent.ConcurrentHashMap<String,Set<String>>()
    fun playbackHidden(c:Channel):Boolean {
        if(c.url in empty)return true
        if(filmFailures.isEmpty()||!FilmDisplayPolicy.isMovie(c))return false
        val key=c.url+"|"+c.name+"|"+c.originalName.orEmpty()+"|"+c.year
        val keys=keyCache[key]?:FilmDisplayPolicy.keys(c).also{if(keyCache.size<25_000)keyCache[key]=it}
        return keys.any(filmFailures::contains)
    }
    fun markFilmFailure(context:android.content.Context,c:Channel,origin:String?=null){
        val keys=FilmDisplayPolicy.keys(c,origin)
        if(keys.isNotEmpty()&&filmFailures.addAll(keys)){
            context.getSharedPreferences("film_display_failures",android.content.Context.MODE_PRIVATE).edit().putStringSet("hashes",HashSet(filmFailures)).apply()
            version++
        }
    }
    fun ok(c: Channel): Boolean = !playbackHidden(c) && (!c.isVod || ((!c.logo.isNullOrBlank()||!c.backdrop.isNullOrBlank()||SourceArtwork.has(c.url)||com.iptvplayer.app.data.ArtworkFallback.has(c)) && artworkKey(c) !in failed))

    fun mark(c: Channel) { if (c.isVod && failed.add(artworkKey(c))) {
        version++
        // Transient/offline artwork failures are session-only and recover automatically.
        main.postDelayed({if(failed.remove(artworkKey(c)))version++},120_000L)
    } }
    fun markArtworkReady(c:Channel){if(failed.remove(artworkKey(c)))version++}
    /** New exact source artwork alternatives are a real retry opportunity, not a permanent blacklist. */
    fun sourceArtworkChanged(){main.post{failed.clear();version++}}
}

fun List<Channel>.withPosters(): List<Channel> = if (all(NoPoster::ok)) this else filter(NoPoster::ok)

/** Ana sayfa: afişi olmayan da, afişi düzgün (dik) olmayan da yok. */
fun List<Channel>.goodPosters(): List<Channel> = withPosters().let { l -> val portrait=l.filterNot(NoPoster::isWide); if(portrait.isNotEmpty())portrait else l }

/** Sırada gösterilecek en az bir kart var mı ([goodPosters] boş değil mi); ilk uygun kartta durur. */
fun List<Channel>.anyPoster(): Boolean = NoPoster.version >= 0 && any(NoPoster::ok) // sürüm okunur: eleme oldukça yeniden bakılsın

/** "Tümü" sayfası: afişi düzgün olmayanlar ilk [n] sıraya girmez, ondan sonra gelir. */
fun List<Channel>.widesAfter(n: Int = 20): List<Channel> {
    if (none(NoPoster::isWide)) return this
    // İlk n düzgün afiş başa; kalanlar (düzgün ve düzgün olmayan) asıl sırasıyla arkaya
    val head = ArrayList<Channel>(n)
    val rest = ArrayList<Channel>(size)
    for (c in this) if (head.size < n && !NoPoster.isWide(c)) head.add(c) else rest.add(c)
    return head + rest
}
