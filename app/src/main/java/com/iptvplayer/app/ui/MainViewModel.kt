package com.iptvplayer.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.TurkishBrowse
import com.iptvplayer.app.data.Country
import com.iptvplayer.app.data.ArchiveSource
import com.iptvplayer.app.data.LiveTv
import com.iptvplayer.app.data.DubClient
import com.iptvplayer.app.data.DubConfig
import com.iptvplayer.app.data.DubVoice
import com.iptvplayer.app.data.VoiceProfile
import java.io.File
import com.iptvplayer.app.update.UpdateInfo
import com.iptvplayer.app.update.Updater
import com.iptvplayer.app.data.Playlist
import com.iptvplayer.app.data.PlaylistStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = PlaylistStore(app).also { s -> runCatching { s.adoptRenewedAccounts() } }

    var playlists by mutableStateOf(store.playlists()); private set
    var openPlaylist by mutableStateOf<Playlist?>(null); private set
    var topStripReturnPending by mutableStateOf(false)
    var channels by mutableStateOf<List<Channel>>(emptyList()); private set
    var favorites by mutableStateOf(store.favorites()); private set
    var loading by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)

    var dubConfig by mutableStateOf(store.dubConfig()); private set
    var dubVoices by mutableStateOf<List<DubVoice>?>(null); private set
    var dubTestMessage by mutableStateOf<String?>(null); private set

    // ---- Uygulama güncelleme
    var update by mutableStateOf<UpdateInfo?>(null); private set
    var updateProgress by mutableStateOf<Float?>(null); private set
    var updateMessage by mutableStateOf<String?>(null)
    var updateChecking by mutableStateOf(false); private set
    /** APEX'teki gibi güncelleme kartı (elle denetleyince her sekmede açılır; sahip 2026-12-12) */
    var updateDialog by mutableStateOf(false)
    private var downloaded: File? = null

    var updateSource by mutableStateOf(store.updateSource()); private set

    private var installAfterPermission = false

    /** Uygulama öne geldiğinde: izin ekranından dönüldüyse kuruluma devam et. */
    private var pausedAt = 0L
    fun onPause() { pausedAt = System.currentTimeMillis(); audioRecoveryJob?.cancel(); autoAudioKey="" }

    fun onResume() {
        // Uygulamadan 5 dk'dan uzun çıkıldıysa Özel Kanal kilitlenir
        if (adultOpen && pausedAt > 0 && System.currentTimeMillis() - pausedAt > 5 * 60_000) lockAdult()
        refreshWatchState()
        if (tab == Tab.HOME) loadHome()
        scheduleAudioRecovery()
        if (installAfterPermission && Updater.canInstall(getApplication())) {
            installAfterPermission = false
            downloadAndInstall()
        }
    }

    init {
        com.iptvplayer.app.player.PlayerActivity.iptvMatch = { c -> iptvVersionOf(c) }
        // Afiş sunucusu kapalıyken cihazda kayıtlı afişler aranır: yalnız ana sayfada görünebilecek kartlar
        PosterNet.shelves = {
            (homeGenres.flatMap { it.second.take(60) } + topFilms.take(100) + steamyFilms.take(40) + seriesSections.flatMap { it.second.take(100) } + freeSeries.take(200))
                .flatMap { listOfNotNull(it.logo, it.backdrop) }
        }
        // Oynatıcıda "Önerilen videolar" (sahip 2026-12-16): aynı türden en iyi filmler, yetmezse en yüksek puanlılar.
        // Yalnız uygulama içinde oynayanlar (IPTV ya da YouTube); animasyon kuralı: animasyon filmine yalnız animasyon önerilir
        val suggestFn: (Channel) -> List<Pair<String, List<Channel>>> = { c ->
            fun playable(x: Channel) = TurkishBrowse.verified(x) && !x.isSeries && x.kind != "live" && x.url != c.url &&
                (x.url.startsWith("http") || x.url.startsWith("youtube://")) && !com.iptvplayer.app.data.StreamSource.isStream(x.url) &&
                !com.iptvplayer.app.data.FreeSource.isFree(x.url) && !com.iptvplayer.app.data.Adult.isSteamy(x)
            val anim = "Animasyon" in c.genres
            val base = runCatching { similarTo(c) }.getOrDefault(emptyList()).filter(::playable)
            val fill = topFilms.asSequence().filter { playable(it) && ("Animasyon" in it.genres) == anim }.take(40).toList()
            val first = (base + fill).distinctBy { it.url }.take(24)
            // Altında başka sıralar (sahip 2026-12-16: "aşağı bi daha basınca altta başka videolar da olsun"):
            // en yüksek puanlılar, sonra ana sayfanın tür sıraları; animasyon filminde yalnız Animasyon sırası
            val seen = HashSet(first.map { it.url })
            fun row(title: String, list: Sequence<Channel>): Pair<String, List<Channel>>? =
                list.filter { playable(it) && seen.add(it.url) }.take(20).toList().takeIf { it.size >= 4 }?.let { title to it }
            val rows = mutableListOf<Pair<String, List<Channel>>>()
            if (first.isNotEmpty()) rows += "Önerilen videolar" to first
            row("En yüksek puanlı filmler", topFilms.asSequence().filter { ("Animasyon" in it.genres) == anim })?.let { rows += it }
            for ((g, list) in homeGenres) {
                if (rows.size >= 8) break
                if ((g == "Animasyon") != anim) continue
                row(genreLabel(g), list.asSequence().filter { ("Animasyon" in it.genres) == anim })?.let { rows += it }
            }
            rows
        }
        com.iptvplayer.app.player.PlayerActivity.suggest = suggestFn
        // Oynatıcıda "Sonraki bölüm" (sahip 2026-12-18): bölüm tek başına açıldıysa dizinin bölüm listesi buradan bulunur
        com.iptvplayer.app.player.PlayerActivity.seriesOf = { ep ->
            episodeOwner[ep.url] ?: details?.takeIf { d -> d.isSeries && episodes?.any { it.url == ep.url } == true }
                ?: groupKeyOf[ep.url]?.let { groupSeries[it] }
        }
        com.iptvplayer.app.player.PlayerActivity.episodeList = { ep ->
            episodes?.takeIf { l -> l.any { it.url == ep.url } }
                ?: groupKeyOf[ep.url]?.let { groupEpisodes[it] }
        }
        Updater.onError = { msg -> viewModelScope.launch { updateMessage = msg } }
        Updater.customRepo = updateSource
        checkUpdate(silent = true)
    }

    fun saveUpdateSource(v: String) {
        updateSource = v.trim()
        store.setUpdateSource(updateSource)
        Updater.customRepo = updateSource
        update = null
        if (updateSource.isNotBlank()) checkUpdate()
    }

    fun checkUpdate(silent: Boolean = false) {
        if (!silent) updateDialog = true
        if (updateChecking) return
        updateChecking = true
        viewModelScope.launch {
            try {
                update = withContext(Dispatchers.IO) { Updater.check() }
            } catch (e: Exception) {
                if (!silent) { updateDialog = false; updateMessage = e.message }
            } finally {
                updateChecking = false
            }
        }
    }

    /** İndirir ve sistemin kurulum ekranını açar. */
    fun downloadAndInstall() {
        val info = update ?: return
        val ctx = getApplication<Application>()
        if (!Updater.canInstall(ctx)) {
            installAfterPermission = true
            Updater.openInstallPermission(ctx)
            return
        }
        if (updateProgress != null) return
        viewModelScope.launch {
            try {
                val file = downloaded?.takeIf { it.exists() && it.name.contains("${info.versionCode}") }
                    ?: withContext(Dispatchers.IO) {
                        Updater.download(ctx, info) { p -> updateProgress = p }
                    }.also { downloaded = it }
                updateProgress = 1f
                withContext(Dispatchers.IO) { Updater.install(ctx, file) }
            } catch (e: Exception) {
                updateMessage = "Güncelleme başarısız: ${e.message}"
            } finally {
                updateProgress = null
            }
        }
    }

    // ---- Ses stüdyosu
    var showStudio by mutableStateOf(false)
    var studioVoices by mutableStateOf<List<DubVoice>?>(null); private set
    var studioProfile by mutableStateOf<VoiceProfile?>(null); private set
    var studioBusy by mutableStateOf(false); private set
    var studioError by mutableStateOf<String?>(null)

    val studioConnected get() = dubConfig.canConnect
    var studioProgress by mutableStateOf<String?>(null); private set
    private val voiceCache by lazy { com.iptvplayer.app.data.VoiceCache(getApplication()) }

    fun studioClient() = DubClient(dubConfig)

    fun openStudio() {
        showStudio = true
        loadStudio()
    }

    fun loadStudio() {
        if (!studioConnected) {
            studioError = null
            return
        }
        studio {
            val c = com.iptvplayer.app.data.DubServer.ensure(getApplication(), dubConfig) { studioProgress = it }
            studioProgress = null
            dubConfig = store.dubConfig()
            val voices = c.voices()
            studioVoices = voices
            val slug = dubConfig.voice.ifBlank { voices.singleOrNull()?.slug ?: "" }
            studioProfile = if (voices.any { it.slug == slug }) c.profile(slug).also { selectVoiceLocal(slug) } else null
        }
    }

    fun createVoice(name: String) = studio {
        val p = studioClient().createProfile(name)
        selectVoiceLocal(p.slug)
        studioProfile = p
        studioVoices = studioClient().voices()
    }

    fun chooseVoice(slug: String) = studio {
        selectVoiceLocal(slug)
        studioProfile = studioClient().profile(slug)
    }

    fun uploadSample(file: File, note: String, done: () -> Unit) {
        val profile = studioProfile ?: return
        studio {
            val p = studioClient().uploadSample(profile.slug, file, note)
            p.added?.let { voiceCache.add(profile.slug, profile.name, file, note, it.id) }
            p.referenceId?.let { voiceCache.setReference(profile.slug, it) }
            studioProfile = p
            done()
        }
    }

    /** Telefondaki bir ses dosyasını (wav/m4a/mp3) kayıt olarak ekler. */
    fun importSample(uri: android.net.Uri, done: () -> Unit) {
        val ctx = getApplication<Application>()
        val name = runCatching {
            ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: "kayit.wav"
        val ext = name.substringAfterLast('.', "wav").lowercase().filter { it.isLetterOrDigit() }.take(5).ifBlank { "wav" }
        val file = File(ctx.cacheDir, "ice-aktar.$ext")
        runCatching { ctx.contentResolver.openInputStream(uri)?.use { i -> file.outputStream().use { i.copyTo(it) } } }
            .onFailure { studioError = "Dosya okunamadı: ${it.message}"; return }
        uploadSample(file, name.substringBeforeLast('.'), done)
    }

    fun deleteSample(id: String) {
        val slug = studioProfile?.slug ?: return
        studio { studioProfile = studioClient().deleteSample(slug, id); voiceCache.remove(slug, id) }
    }

    fun makeReference(id: String) {
        val slug = studioProfile?.slug ?: return
        studio { studioProfile = studioClient().setReference(slug, id); voiceCache.setReference(slug, id) }
    }

    /** Kaggle sunucusunu açar (ya da açıksa bağlanır). */
    fun startServer() {
        saveDubConfig(dubConfig.withGeneratedSecrets())
        loadStudio()
    }

    /** Sunucuyu kapatır: Kaggle GPU süresi boşa gitmesin. */
    fun stopServer() = studio {
        studioClient().stop()
        studioVoices = null
        studioProfile = null
        studioProgress = "Sunucu kapatıldı."
    }

    private fun selectVoiceLocal(slug: String) {
        if (dubConfig.voice != slug) saveDubConfig(dubConfig.copy(voice = slug))
    }

    private fun studio(block: suspend () -> Unit) {
        if (studioBusy) return
        studioBusy = true
        studioError = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                studioError = e.message ?: e.javaClass.simpleName
                studioProgress = null
            } finally {
                studioBusy = false
            }
        }
    }

    // ---- Canlı TV, son izlenenler, bozuk yayınlar
    var countries by mutableStateOf(LiveTv.POPULAR); private set
    var recent by mutableStateOf(store.recent()); private set
    var broken by mutableStateOf(store.broken()); private set

    val isLive get() = openPlaylist?.source?.startsWith(LiveTv.PREFIX) == true
    val liveCountry: Country? get() = openPlaylist?.source?.takeIf { it.startsWith(LiveTv.PREFIX) }?.let { src ->
        val code = LiveTv.codeOf(src)
        countries.firstOrNull { it.code.equals(code, true) } ?: Country(code, code, "")
    }

    fun openLive(code: String = store.liveCountry(), force: Boolean = false) = work {
        if (countries.size <= LiveTv.POPULAR.size) countries = store.countries()
        val country = countries.firstOrNull { it.code.equals(code, true) } ?: Country(code, code, "")
        val list = store.liveChannels(country.code, force)
        store.setLiveCountry(country.code)
        channels = list
        selectedGroup = ALL
        query = ""
        openPlaylist = Playlist("live", "Canlı TV", LiveTv.source(country.code), System.currentTimeMillis(), list.size)
    }

    /** Oynatıcıdan dönünce son izlenenleri ve bozuk listesini tazele. */
    fun refreshWatchState() {
        cwFor = null
        recentChannels = store.recentChannels().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) }
        recent = store.recent()
        broken = store.broken()
    }

    fun isBroken(c: Channel) = c.allUrls.all { it in broken }

    // ---- Film / dizi arşivi
    var sortMode by mutableStateOf(SortMode.POPULAR)
    var autoDub by mutableStateOf(store.autoDub()); private set
    fun setAutoDubPref(v: Boolean) { autoDub = v; store.setAutoDub(v) }

    val isArchive get() = openPlaylist?.source?.let { it.startsWith("archive:") || it.startsWith("youtube:") } == true

    /** Filmler / Diziler: yoksa listeyi ekler, varsa açar. */
    fun openArchive(source: String, name: String) {
        val existing = playlists.firstOrNull { it.source == source }
        if (existing != null) work {
            sortMode = SortMode.POPULAR
            var list = store.channels(existing)
            var p = existing
            // Eski biçimde (izlenme/puan bilgisi olmadan) indirilmişse yenile
            if (list.none { it.views != null }) store.refresh(existing).let { p = it.first; list = it.second; playlists = store.playlists() }
            channels = list
            selectedGroup = ALL
            query = ""
            openPlaylist = p
        } else work {
            val p = store.add(name, source)
            playlists = store.playlists()
            channels = store.channels(p)
            selectedGroup = ALL
            query = ""
            sortMode = SortMode.POPULAR
            openPlaylist = p
        }
    }

    /** Dublaj kuruluysa ve film Türkçe değilse otomatik dublajlı açılsın mı? */
    fun shouldAutoDub(c: Channel) = dubEnabled && autoDub && dubConfig.isComplete && Lang.isForeign(c.language)

    var dubEnabled by mutableStateOf(store.dubEnabled()); private set
    fun toggleDub() { dubEnabled = !dubEnabled; store.setDubEnabled(dubEnabled) }

    /** Ağırlıklı puan (IMDb Top 250 formülü): v/(v+m)·R + m/(v+m)·C; m = 50 oy, C = 6,0. */
    /**
     * En yüksek puanlı 1000 film (sahip 2026-12-12: "sıralama gerçekten önemli"): yalnız teyitli IMDb puanı ve oy sayısı
     * (JustWatch/IMDb) kullanılır; IPTV sağlayıcısının kendi puanı sayılmaz. IMDb Top 250 formülü:
     * ağırlıklı puan = v/(v+m)·R + m/(v+m)·C (m = 25.000 oy, C = 6,9). 10.000 oydan azı listeye girmez; aynı film bir kez.
     */
    private fun topRated(list: List<Channel>, limit: Int = 1000): List<Channel> {
        val m = 25_000.0; val avg = 6.9
        return list.filter { it.score != null && (it.votes ?: 0) >= 10_000 && (it.year ?: MIN_YEAR) >= MIN_YEAR }
            .sortedByDescending { c -> val v = (c.votes ?: 0).toDouble(); v / (v + m) * c.score!! + m / (v + m) * avg }
            .sortedByDescending { TurkishBrowse.verified(it) }
            .distinctBy { normTitle(it.originalName ?: it.name) + "|" + (it.year ?: 0) }
            .let { ranked ->
                val have=ranked.mapTo(HashSet()){it.url}
                val fallback=list.filter{it.url !in have && (!it.logo.isNullOrBlank()||!it.backdrop.isNullOrBlank())}
                    .sortedWith(compareByDescending<Channel>{TurkishBrowse.verified(it)}.thenByDescending{it.rating?:0.0})
                    .take(limit)
                TurkishBrowse.storageOrder(ranked+fallback).take(limit)
            }
    }

    private fun bayesRating(c: Channel): Double {
        c.score?.let { return it / 2 }
        val r = c.rating ?: return 0.0
        val v = (c.votes ?: 1).toDouble()
        return v / (v + 5) * r + 5 / (v + 5) * 3.0
    }

    // ---- Sekmeler ve ana sayfa
    var tab by mutableStateOf(Tab.HOME); private set
    var homeLive by mutableStateOf<List<Channel>>(emptyList()); private set
    var homeFilms by mutableStateOf<List<Channel>>(emptyList()); private set
    var homeSeries by mutableStateOf<List<Channel>>(emptyList()); private set
    var homeMovieChannels by mutableStateOf<List<Channel>>(emptyList()); private set
    var youtubeFilms by mutableStateOf<List<Channel>>(emptyList()); private set
    /** Türkiye'de ücretsiz izlenebilen filmler (TMDB/JustWatch), platformun kendi sitesinde açılır. */
    var freeFilms by mutableStateOf<List<Channel>>(emptyList()); private set
    /** Türkiye'de ücretsiz izlenebilen diziler (puhutv, JustWatch TV, Crunchyroll, Shahid…). */
    var freeSeries by mutableStateOf<List<Channel>>(emptyList()); private set
    /** Ana sayfa tür sıraları. Her atamada sahibin kalıcı kuralları uygulanır (sahip 2026-12-15: "ne olursa olsun değişmesin"):
     *  animasyon yalnız Animasyon sırasında; İBRAHİM'de Aksiyon sırasının ilk kartı Eşref Tek (kayıtlı ana sayfa dahil). */
    private var homeGenresState by mutableStateOf<List<Pair<String, List<Channel>>>>(emptyList())
    var homeGenres: List<Pair<String, List<Channel>>>
        get() = homeGenresState
        private set(v) { homeGenresState = homeRows(v); PosterNet.scanDisk() }
    private fun homeRows(v: List<Pair<String, List<Channel>>>) =
        animationOnly(v.map { (g, l) -> g to l.filter { filmRecentEnough(it) && !blocked(it) } }.filter { it.second.isNotEmpty() })
    /** İBRAHİM kilidinin aradığı katalog; arka planda bir kez hazırlanır (ana iş parçacığı 50 bin adı taramasın). */
    private var pinSource: Triple<List<Channel>, List<Channel>, List<Channel>>? = null
    fun pinCatalog(): List<Channel> = pinSource?.takeIf { it.first === allSeries && it.second === allFilms }?.third ?: (allSeries + allFilms)
    /** Sevişme ağırlıklı filmler: yalnız kendi sıralarında (ana sayfada üstten 20. kategori, sahip 2026-12-12). */
    var steamyFilms by mutableStateOf<List<Channel>>(emptyList()); private set
    private var steamyBase: List<Channel> = emptyList()
    /**
     * IPTV hesabındaki yetişkin (+18) filmler (sahip 2026-12-13: "Tutkulu filmlerde göster"): yalnız Özel Kanallar şifresi
     * girildikten sonra, uygulama kapanana kadar Tutkulu filmlerin sonunda görünür; şifresiz hiçbir yerde görünmez.
     */
    private var adultVod: List<Channel> = emptyList()
    /** Netflix / HBO Max / Prime Video / Disney+ kataloğu (tümü); gösterilen yalnız üyeliği açık platformlar. */
    var streamAll: List<Channel> = emptyList(); private set
    var memberships by mutableStateOf(initialMemberships()); private set

    /** Sonradan eklenen platformlar (Prime Video, Disney+ — 2026-12-12) ilk açılışta açık gelir; sahip Ayarlar'dan kapatabilir. */
    private fun initialMemberships(): Set<String> {
        val all = com.iptvplayer.app.data.StreamSource.Platform.values().map { it.key }.toSet()
        val saved = store.memberships()
        val known = store.knownPlatforms() ?: setOf("netflix", "hbomax")
        val result = if (saved == null) all else saved + (all - known)
        store.setMemberships(result)
        store.setKnownPlatforms(all)
        return result
    }

    fun isMember(p: com.iptvplayer.app.data.StreamSource.Platform) = p.key in memberships
    /** Üyelik kapanınca o platformun içerikleri her yerden kalkar; açılınca geri gelir. */
    fun setMember(p: com.iptvplayer.app.data.StreamSource.Platform, on: Boolean) {
        memberships = if (on) memberships + p.key else memberships - p.key
        store.setMemberships(memberships)
        applyStream()
        myList = store.myList().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) }
        recentChannels = store.recentChannels().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) }
        if (details?.let(::hiddenStream) == true) details = null
    }

    // 2026-12-12 (sahip): platform başına üyelik düğmeleri kaldırıldı (sayfa donuyordu); yönlendiren filmler tek düğmeyle açılıp kapanır
    private fun hiddenStream(c: Channel) = !redirectCatalog && com.iptvplayer.app.data.StreamSource.isStream(c.url)

    private fun applyStream() = composeCatalog()

    /** Netflix / HBO Max ayrı sıra değil: normal tür sıralarına ve en yüksek puanlı 1000 filme karışır (sahip 2026-12-03). */
    // İçerik kaynağı (sahip 2026-12-12): hazır filmler Ayarlar'dan kapatılabilir; IPTV (Xtream/M3U) hesaplarının
    // filmleri ve dizileri her zaman katalogdadır. Kapalıyken yalnız IPTV içeriği görünür.
    /** Uygulama içinde açılan hazır filmler/diziler (YouTube filmleri, arşiv dizileri) */
    var builtInCatalog by mutableStateOf(store.builtInCatalog()); private set
    /** Başka siteye / platform uygulamasına yönlendiren filmler ve diziler */
    var redirectCatalog by mutableStateOf(store.redirectCatalog()); private set
    var iptvFilms by mutableStateOf<List<Channel>>(emptyList()); private set
    var iptvSeries by mutableStateOf<List<Channel>>(emptyList()); private set
    private var archiveSeries: List<Channel> = emptyList()

    fun chooseBuiltInCatalog(v: Boolean) {
        store.setBuiltInCatalog(v)
        builtInCatalog = v
        composeCatalog()
    }

    fun chooseRedirectCatalog(v: Boolean) {
        store.setRedirectCatalog(v)
        redirectCatalog = v
        composeCatalog()
        viewModelScope.launch {
            val (ml, rc) = withContext(Dispatchers.IO) {
                store.myList().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) } to
                    store.recentChannels().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) }
            }
            myList = ml; recentChannels = rc
            if (details?.let(::hiddenStream) == true) details = null
        }
    }

    private fun iptvLists() = playlists.filterNot { it.source.startsWith("archive:") || it.source.startsWith(LiveTv.PREFIX) }
    /** Kayıtlı listelerin ham içeriği (dosyadan okunur ve ayrıştırılır). */
    private fun readIptvLists(): List<Channel> = iptvLists().flatMap { p -> runCatching { store.channelsNow(p) }.getOrDefault(emptyList()) }

    private suspend fun loadIptvCatalog(read: suspend () -> List<Channel> = { readIptvLists() }) {
        if (metaIndex.isEmpty() && streamAll.isNotEmpty()) metaIndex = HashMap<String, MutableList<Channel>>().also { m ->
            // Teyit kaynakları: platform kataloğu + IMDb puanlı teyit listesi
            for (c in streamAll.filter { it.kind != "show" } + com.iptvplayer.app.data.StreamSource.meta) {
                if (c.score == null) continue
                for (key in setOfNotNull(normTitle(c.name), c.originalName?.let(::normTitle))) {
                    val l = m.getOrPut(key) { ArrayList() }
                    if (l.none { it.year == c.year }) l += c
                }
            }
            m.values.forEach { l -> l.sortByDescending { it.votes ?: 0 } }
        }
        val all = TurkishBrowse.bestVersions(read())
        // M3U ile eklenen hesaplarda "kind" yoktur: adresten anlaşılır (/movie/, /series/, .mp4/.mkv…)
        val vod = all.filter { !it.isSeries && (it.kind == "movie" || (it.kind == null && looksVod(it.url))) }.distinctBy { it.url }
            .map { enrichIptv(tidyIptv(it)) }
        // Sağlayıcı dizi bölümlerini film olarak veriyorsa ("Mehmed | 94. Bölüm") bölümler tek dizide toplanır (sahip 2026-12-12)
        val (eps, films) = vod.partition { episodeHints.any(it.name) && EPISODE.containsMatchIn(it.name) }
        val groups = eps.groupBy { seriesName(it.name) }.filterKeys { it.isNotBlank() }
        val virtual = groups.map { (name, list) ->
            val sorted = list.sortedBy { episodeNo(it.name) }
            val key = "iptv-group://" + name.lowercase(java.util.Locale("tr")).filter { it.isLetterOrDigit() }
            groupEpisodes[key] = sorted.map { it.copy(name = episodeNo(it.name).let { n -> if (n > 0) "$n. Bölüm" else it.name }, group = "Bölümler") }
            sorted.forEach { groupKeyOf[it.url] = key }
            sorted.last().copy(name = name, url = key, kind = "series", group = sorted.last().group).also { groupSeries[key] = it }
        }
        iptvFilms = films
        iptvSeries = (all.filter { it.isSeries }.map(::tidyIptv) + virtual).distinctBy { it.url }
    }

    // Eski "hızlı açılış" önbelleği (Java serileştirme, tüm katalog tek dosyada) kaldırıldı: TV'de ikinci açılışı engelliyordu.
    // Yeniden yapılacaksa Room/SQLite ile sayfalı okunmalı; tüm Channel nesneleri birden belleğe alınmamalı.
    private fun iptvCacheFile() = java.io.File(getApplication<android.app.Application>().filesDir, "iptv_catalog.bin")

    /** Kayıtlı ana sayfa ekranda ve IPTV kataloğu henüz işlenmedi. */
    private var homeSnapshotShown = false
    /** Bu oturumda kayıtlı ana sayfa gösterildi: görünen sıralar yerinde kalır. */
    private var keepHomeRows = false
    /** Son hesaplanan (birleştirilmemiş) ana sayfa: bir sonraki açılış için kaydedilir. */
    private var freshHome: HomeSnapshot? = null
    /** IPTV kataloğu tek iş parçacığında, ekrandan biraz düşük öncelikle işlenir: ekran ve kumanda donmaz.
     *  THREAD_PRIORITY_BACKGROUND (10) kullanılmaz: Android onu arka plan grubuna alıp CPU'yu kısıyor, liste hiç bitmiyordu. */
    private val lowPrio = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread({ android.os.Process.setThreadPriority(3); r.run() }, "ftv-katalog").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private fun homeSnapshotFile() = java.io.File(getApplication<android.app.Application>().filesDir, "home_snapshot.bin")
    /** Hesap listesi değişince kayıtlı ana sayfa kullanılmaz (güncelleme sonrası da kullanılır; okunamazsa silinir). */
    private fun homeSnapshotKey() = "turkish-first-50-v1|" +
        playlists.filterNot { it.source.startsWith("archive:") }.map { it.id + ":" + it.updatedAt }.sorted().joinToString(",")

    private class HomeSnapshot(
        val key: String, val top: List<Channel>, val home: List<Channel>, val genres: List<Pair<String, List<Channel>>>,
        val steamy: List<Channel>, val series: List<Channel>, val freeSeries: List<Channel>,
    ) : java.io.Serializable { companion object { private const val serialVersionUID = 1L } }

    private fun fastHomeFile() = java.io.File(getApplication<android.app.Application>().filesDir, "home2.bin")

    private suspend fun saveHomeSnapshot() {
        val h = freshHome ?: return
        if (h.top.isEmpty()) return
        val key = homeSnapshotKey()
        withContext(Dispatchers.IO) {
            val f = fastHomeFile(); val tmp = java.io.File(f.path + ".tmp")
            runCatching {
                java.io.DataOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(tmp), 1 shl 16)).use { o ->
                    val w = com.iptvplayer.app.data.ChannelCodec.Writer(o)
                    o.writeInt(com.iptvplayer.app.data.ChannelCodec.VERSION); w.text(key)
                    w.list(TurkishBrowse.storageOrder(h.top).take(1000)); w.list(TurkishBrowse.storageOrder(h.home).take(30)); w.list(TurkishBrowse.storageOrder(h.steamy).take(50)); w.list(TurkishBrowse.storageOrder(h.series).take(50)); w.list(TurkishBrowse.storageOrder(h.freeSeries).take(200))
                    o.writeInt(h.genres.size)
                    h.genres.forEach { (g, l) -> w.text(g); w.list(TurkishBrowse.storageOrder(l).take(50)) }
                }
                if (tmp.renameTo(f)) homeSnapshotFile().delete() else tmp.delete()
            }.onFailure { tmp.delete(); f.delete() }
        }
    }

    /** Hızlı biçim; yoksa 1.0.367 ve öncesinin kaydı (güncellemeden sonraki ilk açılış da hızlı olsun). */
    private fun readHomeSnapshot(key: String): HomeSnapshot? {
        val f = fastHomeFile()
        if (f.exists()) runCatching {
            java.io.DataInputStream(java.io.BufferedInputStream(java.io.FileInputStream(f), 1 shl 16)).use { i ->
                if (i.readInt() != com.iptvplayer.app.data.ChannelCodec.VERSION) return@runCatching null
                val r = com.iptvplayer.app.data.ChannelCodec.Reader(i)
                if (r.text() != key) return@runCatching null
                val top = r.list(); val home = r.list(); val steamy = r.list(); val series = r.list(); val free = r.list()
                val genres = List(r.count()) { r.text() to r.list() }
                HomeSnapshot(key, top, home, genres, steamy, series, free)
            }
        }.getOrElse { f.delete(); null }?.takeIf { it.top.isNotEmpty() }?.let { return it }
        return runCatching {
            val old = homeSnapshotFile()
            if (!old.exists() || old.length() > 12L * 1024 * 1024) { old.delete(); return@runCatching null }
            (java.io.ObjectInputStream(java.io.BufferedInputStream(java.io.FileInputStream(old), 1 shl 16)).use { it.readObject() } as HomeSnapshot)
                .takeIf { it.key == key && it.top.isNotEmpty() }
        }.getOrElse { homeSnapshotFile().delete(); null }
    }

    private suspend fun loadHomeSnapshot(): Boolean {
        if (topFilms.isNotEmpty()) return false
        val key = homeSnapshotKey()
        // Süzme ve sıra kuralları da arka iş parçacığında: ana iş parçacığı yalnız hazır listeyi gösterir
        val snap = withContext(Dispatchers.Default) {
            readHomeSnapshot(key)?.let { s ->
                val rows = homeRows(s.genres)
                HomeSnapshot(key, s.top.filter { filmRecentEnough(it) && !blocked(it) }, s.home.filter { filmRecentEnough(it) && !blocked(it) }, rows,
                    s.steamy.filter(::filmRecentEnough), s.series.filterNot(::blocked), s.freeSeries.filterNot(::blocked))
            }
        } ?: return false
        topFilms = snap.top; homeFilms = snap.home; homeGenresState = snap.genres
        steamyFilms = snap.steamy; homeSeries = snap.series; freeSeries = snap.freeSeries
        homeSnapshotShown = true; keepHomeRows = true
        PosterNet.scanDisk()
        return true
    }

    /**
     * IPTV adları ve kategorileri sadeleşir (sahip 2026-12-12): "Backrooms | 2026 | 6.7 | NF" -> "Backrooms" (yıl 2026, puan 6.7);
     * "Film • TR ⇒ Aksiyon Filmleri" -> "Aksiyon Filmleri".
     */
    private fun is3d(c: Channel) = listOfNotNull(c.name, c.originalName, c.group).any { RX_3D.containsMatchIn(it) }
    /** Aynı filmin 2D kaydı varsa 3D (SBS) kopyası düşer; yalnız 3D varsa kalır (oynatıcı sol yarıyı yayar). */
    private fun drop3d(list: List<Channel>): List<Channel> {
        if (list.none(::is3d)) return list
        val twoD = list.filterNot(::is3d).mapTo(HashSet()) { normTitle(it.name) }
        return list.filterNot { is3d(it) && normTitle(it.name.replace(RX_3D, " ")) in twoD }
    }

    private fun tidyIptv(c: Channel): Channel {
        val parts = c.name.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        var year = c.year; var score = c.score; val rest = ArrayList<String>()
        parts.forEachIndexed { i, p ->
            when {
                i > 0 && RX_YEAR.matches(p) -> year = year ?: p.toInt()
                i > 0 && RX_SCORE.matches(p) -> p.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.1..10.0 }?.let { score = score ?: it }
                i > 0 && p.length <= 4 -> {} // NF, TR, HD gibi etiketler
                else -> rest += p
            }
        }
        val name = rest.joinToString(" - ").ifBlank { c.name }.let { if (it.trimEnd().endsWith(')')) it.replace(RX_YEAR_SUFFIX, "") else it }.trim()
        val group = c.group.substringAfterLast('⇒').substringAfterLast("=>").substringAfter("• ").trim().ifBlank { c.group }
        // Sağlayıcının puanı yalnız bilgi olarak (5'lik) tutulur; sıralamaya girmez
        return c.copy(name = name, year = year, rating = c.rating ?: score?.let { it / 2 }, group = group,
            language = TurkishBrowse.providerLanguage(c.language, c.name, c.group),
            genres = c.genres.ifEmpty { canonicalGenres(group) })
    }

    /** "TR Aksiyon Filmleri", "Korku Gerilim" gibi IPTV kategorileri normal türlere katılır (sahip 2026-12-12: birleştir) */
    private fun canonicalGenres(group: String): List<String> {
        val g = group.lowercase(java.util.Locale("tr"))
        return listOfNotNull(
            "Aksiyon".takeIf { "aksiyon" in g || "action" in g }, "Dram".takeIf { "dram" in g || "drama" in g },
            "Komedi".takeIf { "komedi" in g || "comedy" in g }, "Aile".takeIf { "aile" in g || "family" in g },
            "Animasyon".takeIf { "animasyon" in g || "çizgi" in g || "anime" in g || "animation" in g },
            "Gerilim".takeIf { "gerilim" in g || "thriller" in g }, "Korku".takeIf { "korku" in g || "horror" in g },
            "Bilim-Kurgu".takeIf { "bilim" in g || "sci-fi" in g || "scifi" in g }, "Tarih".takeIf { "tarih" in g || "history" in g },
            "Belgesel".takeIf { "belgesel" in g || "documentary" in g }, "Savaş".takeIf { "savaş" in g || "war" == g },
            "Suç".takeIf { "suç" in g || "crime" in g }, "Fantastik".takeIf { "fantastik" in g || "fantasy" in g },
            "Romantik".takeIf { "romantik" in g || "romance" in g }, "Müzik".takeIf { "müzik" in g || "music" in g },
            "Vahşi Batı".takeIf { "western" in g || "kovboy" in g }, "Spor".takeIf { "spor" in g },
        )
    }

    private fun looksVod(u: String): Boolean {
        val l = u.lowercase().substringBefore('?')
        return "/movie/" in l || "/series/" in l || l.endsWith(".mp4") || l.endsWith(".mkv") || l.endsWith(".avi") || l.endsWith(".m4v")
    }

    /** IPTV filmine hazır katalogdaki aynı filmin puanı, türleri, afişi ve özeti eklenir (kategoriler ve 1000 film listesi için). */
    /** Sahip 2026-12-15: bu içerikler hiçbir sırada gösterilmez; yalnız adı aramaya yazılınca çıkar. */
    private val BLOCKED_TITLES = listOf("kimlergeldi", "americanhorror", "ciplak", "alternativetherapy", "familyguy", "gilmoregirls",
        "belaliasiklar", "loveoverboard", "kardashian", "ilizashlesinger")
    private fun foldKey(n: String) = n.lowercase(java.util.Locale("tr")).map { when (it) { 'ş' -> 's'; 'ı' -> 'i'; 'ğ' -> 'g'; 'ü' -> 'u'; 'ö' -> 'o'; 'ç' -> 'c'; 'â' -> 'a'; 'î' -> 'i'; else -> it } }
        .filter { it.isLetterOrDigit() }.joinToString("")
    // Hızlı ön eleme (100 bin adlık katalogda ana iş parçacığını tutmaz): yalnız aday adlar harf harf denetlenir
    private val RX_BLOCKED_HINT = Regex("kimler|horror|plak|alternative|family ?guy|gilmore|belal|overboard|kardashian|shlesinger", RegexOption.IGNORE_CASE)
    private val blockedHints = com.iptvplayer.app.data.Hints("kimler", "horror", "plak", "alternative", "family", "gilmore", "belal", "overboard", "kardashian", "shlesinger")
    private fun blocked(c: Channel) = blockedHints.any(c.name) && RX_BLOCKED_HINT.containsMatchIn(c.name) && foldKey(c.name).let { n -> BLOCKED_TITLES.any { it in n } }
    /** Sıralardan çıkarılan içerikler: yalnız aramada, adıyla bulunur. */
    @Volatile private var hiddenTitles: List<Channel> = emptyList()
    /** Bizim IPTV filmleri ada göre (YouTube/platform kaydı yerine bunlar oynatılır). */
    @Volatile private var iptvFilmIndex: Map<String, Channel> = emptyMap()
    fun iptvVersionOf(c: Channel): Channel? = if (c.kind == "show") null
        else iptvFilmIndex[normTitle(c.name)] ?: c.originalName?.let { iptvFilmIndex[normTitle(it)] }
    private fun normTitle(n: String) = com.iptvplayer.app.data.TitleKey.of(n)
    @Volatile private var metaIndex: Map<String, List<Channel>> = emptyMap()
    private fun enrichIptv(c: Channel): Channel {
        val cands = metaIndex[normTitle(c.name)] ?: return c
        // Aynı adlı farklı filmler (Gladyatör 1992 / 2000): yıl biliniyorsa ±1 yıl tutmalı; yoksa en çok oylu
        val m = (if (c.year != null) cands.firstOrNull { it.year != null && kotlin.math.abs(it.year - c.year) <= 1 }
            else cands.maxByOrNull { it.votes ?: 0 }) ?: return c
        // Aynı ad ve yıl: katalogda tek kart kalır, IPTV kopyası (uygulama içinde oynar) önde
        return c.copy(
            name = m.name, originalName = m.originalName ?: c.name, year = m.year ?: c.year,
            score = m.score, votes = m.votes, genres = m.genres.ifEmpty { c.genres },
            backdrop = m.backdrop ?: c.backdrop, description = m.description ?: c.description,
            // Sağlayıcının kendi afişi yedek kalır: katalog sunucusu cevap vermeyince kart boş kalıyordu (sahip 2026-12-26)
            logo = m.logo ?: c.logo, logoAlt = c.logo?.takeIf { m.logo != null && it.isNotBlank() && it != m.logo }, cast = m.cast.ifEmpty { c.cast }, directors = m.directors.ifEmpty { c.directors }, runtime = m.runtime ?: c.runtime,
        )
    }

    private val groupEpisodes = java.util.concurrent.ConcurrentHashMap<String, List<Channel>>()
    private val groupSeries = java.util.concurrent.ConcurrentHashMap<String, Channel>()
    /** Bölüm adresi → dizinin anahtarı (oynatıcıda ana iş parçacığında tüm bölümleri taramamak için). */
    private val groupKeyOf = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Bölüm adresi → dizisi (bölüm listesi yüklendikçe dolar). */
    private val episodeOwner = java.util.concurrent.ConcurrentHashMap<String, Channel>()
    private val EPISODE = Regex("(?i)(\\d+)\\s*\\.?\\s*bölüm|\\bS\\d{1,2}\\s*E(\\d{1,4})\\b|\\bepisode\\s*(\\d+)")
    // "S01E02" de rakam ister: rakamsız ad bölüm olamaz
    private val episodeHints = com.iptvplayer.app.data.Hints("0", "1", "2", "3", "4", "5", "6", "7", "8", "9")
    private fun episodeNo(n: String) = EPISODE.find(n)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.toIntOrNull() ?: 0
    private fun seriesName(n: String) = n.substring(0, EPISODE.find(n)?.range?.first ?: n.length)
        .replace(RX_SEASON_TAIL, "").trim().trimEnd('|', '-', '–', ':', '.', ' ').trim()

    private fun reloadIptvCatalog() {
        scheduleAudioRecovery()
        viewModelScope.launch { runCatching { withContext(Dispatchers.Default) { loadIptvCatalog() } }; composeCatalog() }
    }

    private var composeJob: kotlinx.coroutines.Job? = null

    /** Katalog arka planda hesaplanır (14 bin içerik; ana iş parçacığında uygulama donuyordu). */
    private fun composeCatalog() {
        composeJob?.cancel()
        composeJob = viewModelScope.launch {
            try { composeCatalogNow() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { message = "Katalog hazırlanamadı: ${e.message}" }
        }
    }

    private class Built(
        val streamFilms: List<Channel>, val streamSeries: List<Channel>, val allFilms: List<Channel>, val allSeries: List<Channel>,
        val steamy: List<Channel>, val top: List<Channel>, val home: List<Channel>, val genres: List<Pair<String, List<Channel>>>,
        val freeSeries: List<Channel>, val seriesGenres: List<Pair<String, List<Channel>>>,
        val iptvCats: List<Pair<String, List<Channel>>>,
    )

    /** IPTV hesabının kendi kategorileri (Film • Aksiyon, Dizi • Yerli…): Kategoriler sekmesinin en üstünde (sahip 2026-12-12) */
    var iptvCategories by mutableStateOf<List<Pair<String, List<Channel>>>>(emptyList()); private set
    var composing by mutableStateOf(false); private set

    private suspend fun composeCatalogNow() {
        composing = true
        try { composeCatalogInner() } finally { composing = false }
    }

    private suspend fun composeCatalogInner() {
        // Kayıtlı ana sayfa gösterilirken IPTV gelmeden yarım katalogla üzerine yazılmaz
        if (homeSnapshotShown) return
        val inApp = builtInCatalog; val redirect = redirectCatalog
        // Gizli içerikler arka iş parçacığında ayrılır (2026-12-15: ana iş parçacığında açılışı donduruyordu)
        val rawStream = streamAll; val rawYt = youtubeFilms; val rawF = iptvFilms; val rawS = iptvSeries
        // Girdiler son hesaptakiyle aynıysa yeniden hesaplanmaz (açılışta aynı katalog üst üste üç kez hesaplanıyordu)
        val inputs = listOf<Any>(rawStream, rawYt, rawF, rawS); val flags = listOf<Any>(inApp, redirect, adultVod.size, broken)
        if (composedFlags == flags && composedFor.size == inputs.size && composedFor.indices.all { composedFor[it] === inputs[it] }) return
        val (stream, yt, iF, iS) = withContext(lowPrio) {
            val parts = listOf(rawStream, rawYt, rawF, rawS).map { l -> l.partition(::blocked) }
            hiddenTitles = parts.flatMap { it.first }
            parts.map { it.second }
        }
        val arch = archiveSeries
        val b = withContext(lowPrio) {
            // Aynı film birden çok platformda olabilir: bir kez gösterilir (sahip 2026-12-04)
            val shown = if (redirect) stream.distinctBy(::titleKey) else emptyList()
            val sF = shown.filter { it.kind != "show" }
            val sS = shown.filter { it.kind == "show" }
            // Sevişme ağırlıklı filmler tür sıralarında ve en yüksek puanlılarda en sona (sahip 2026-12-12)
            val ready = interleave(if (inApp) yt.filter { !isBroken(it) && filmRecentEnough(it) } else emptyList(), sF.filter { recentEnough(it) && filmRecentEnough(it) })
            // 3D yan yana kopyası olan film 2D hâliyle gösterilir (sahip 2026-12-19, Aquaman ekranda iki kez)
            val iF = drop3d(iF)
            val iFr = iF.filter(::filmRecentEnough)
            // Sahip 2026-12-15: bizim IPTV'de olan film YouTube/platform kaydıyla gösterilmez, IPTV'den açılır
            val idx = HashMap<String, Channel>()
            for (c in iF) for (n in listOfNotNull(normTitle(c.name), c.originalName?.let(::normTitle))) if (n.length >= 2) idx.putIfAbsent(n, c)
            iptvFilmIndex = idx
            val readyOwn = if (idx.isEmpty()) ready else ready.filterNot { c -> normTitle(c.name) in idx || c.originalName?.let { normTitle(it) in idx } == true }
            val films = com.iptvplayer.app.data.Adult.demoteSteamy(if (iFr.isEmpty()) readyOwn else interleave(iFr, readyOwn))
            val (steamy, clean) = films.partition(com.iptvplayer.app.data.Adult::isSteamy)
            val fS = com.iptvplayer.app.data.Adult.demoteSteamy(sS.filter { recentEnough(it) })
            Built(sF, sS, films, iS /* klasik arşiv dizileri kaldırıldı (sahip 2026-12-15) */, steamy, topRated(clean), TurkishBrowse.storageOrder(clean).take(30), spreadRows(genreRows(clean)),
                fS, genreRows(fS + iS),
                (iF.groupBy { it.group } + iS.groupBy { "Dizi • " + it.group }).filterKeys { it.isNotBlank() && it != "Dizi • " }.toList()
                    .sortedBy { (g, _) -> (if (g.startsWith("Dizi • ")) "1" else "0") + g })
        }
        streamFilms = b.streamFilms; streamSeries = b.streamSeries
        allFilms = b.allFilms; allSeries = b.allSeries; if (!keepHomeRows) homeSeries = b.allSeries.take(30)
        // Kayda Eşref'li sıra yazılır: sonraki açılışta katalog gelmeden de Aksiyon'un ilk kartı odur (İBRAHİM; F TV'de değişmez)
        val (genres, savedGenres) = withContext(lowPrio) {
            val all = b.allSeries + b.allFilms
            pinSource = Triple(b.allSeries, b.allFilms, all)
            val g = animationOnly(b.genres)
            g to com.iptvplayer.app.Brand.pinRows(g, all)
        }
        freshHome = HomeSnapshot("", b.top, b.home, savedGenres, b.steamy + adultVod, b.allSeries.take(30), b.freeSeries)
        steamyBase = b.steamy; seriesGenres = b.seriesGenres
        if (keepHomeRows) {
            // Kayıtlı ana sayfa açıkken (sahip 2026-12-14: "donuyor", sıralar yenilenince en başa atlıyordu) görünen kartlar
            // değişmez: her sıranın kayıtlı kartları önde kalır, yeni gelenler arkaya eklenir ("Tümü" tam listeyi açar)
            // Aynı kartın yeni kaydı kullanılır: eski kayıtta yedek afiş yoktur (1.0.377)
            fun keep(old: List<Channel>, new: List<Channel>) = TurkishBrowse.mergeFresh(old,new)
            topFilms = keep(topFilms, b.top)
            homeFilms = keep(homeFilms, b.home)
            homeSeries = keep(homeSeries, b.allSeries.take(30))
            val byName = genres.toMap()
            homeGenres = homeGenres.map { (g, l) ->
                // Prior İBRAHİM builds put a synthetic fallback in the cached action row,
                // sometimes discarding its original first entry. Use the real catalog order
                // for that old pinned row when data arrives; the new Home pin is visual only.
                val oldPin = com.iptvplayer.app.BuildConfig.FLAVOR == "ibrahim" && g == "Aksiyon" && l.firstOrNull()?.let { c ->
                    c.url.startsWith("primevideo://tmdb337372|") || c.name.replace(" ", "").lowercase(java.util.Locale("tr")) in setOf("eşreftek", "esreftek")
                } == true
                g to (if (oldPin) byName[g]?.takeIf { it.isNotEmpty() } ?: l else keep(l, byName[g].orEmpty()))
            } + genres.filter { (g, _) -> homeGenres.none { it.first == g } }
            steamyFilms = keep(steamyFilms, steamyBase + adultVod); freeSeries = keep(freeSeries, b.freeSeries)
        } else {
            steamyFilms = steamyBase + adultVod; topFilms = b.top; homeFilms = b.home; homeGenres = genres; freeSeries = b.freeSeries
        }
        iptvCategories = b.iptvCats
        seriesSections = withContext(lowPrio) { buildSeriesSections(b.allSeries, stream) }
        PosterNet.scanDisk()
        composedFor = inputs; composedFlags = flags
    }
    private var composedFor: List<Any> = emptyList()
    private var composedFlags: List<Any> = emptyList()

    /** İki listeyi sırayla karıştırır (a1, b1, a2, b2…), kalanlar sona. */
    private fun interleave(a: List<Channel>, b: List<Channel>): List<Channel> {
        val out = ArrayList<Channel>(a.size + b.size)
        for (i in 0 until maxOf(a.size, b.size)) { a.getOrNull(i)?.let(out::add); b.getOrNull(i)?.let(out::add) }
        val best = LinkedHashMap<String, Channel>()
        for (c in out) {
            val key = titleKey(c); val old = best[key]
            if (old == null || (!TurkishBrowse.verified(old) && TurkishBrowse.verified(c))) best[key] = c
        }
        return best.values.toList()
    }

    /** Aynı içerik farklı kaynaklarda: ad (küçük harf, yalnız harf/rakam) + yıl + film/dizi. */
    private fun titleKey(c: Channel) = c.name.lowercase(java.util.Locale("tr")).filter { it.isLetterOrDigit() } + "|" + (c.year ?: 0) + "|" + (c.kind == "show")
    var streamFilms by mutableStateOf<List<Channel>>(emptyList()); private set
    var streamSeries by mutableStateOf<List<Channel>>(emptyList()); private set

    var recentChannels by mutableStateOf(store.recentChannels().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) }); private set

    // ---- Netflix tarzı göz atma
    var allFilms by mutableStateOf<List<Channel>>(emptyList()); private set
    /** En yüksek puanlı 1000 film (TMDB puanı, oy sayısıyla ağırlıklı: az oylu 10/10'lar öne geçmez). */
    var topFilms by mutableStateOf<List<Channel>>(emptyList()); private set
    var allSeries by mutableStateOf<List<Channel>>(emptyList()); private set
    /** Diziler sayfası (sahip 2026-12-15): en çok izlenen 100, Türk TV dizileri, Netflix, Amazon Prime, HBO Max, Disney+, TV+, aksiyon, çizgi film. */
    var seriesSections by mutableStateOf<List<Pair<String, List<Channel>>>>(emptyList()); private set

    private val RX_TV_GROUP = Regex("yerli|türk|turk|tv dizi|kanal ?d|star ?tv|show ?tv|\\batv\\b|trt|now ?tv|fox|tv ?8|ulusal")
    /** IPTV dizileri platformlara ayrılır: önce sağlayıcının kategori adı, sonra platform kataloğunda aynı adlı dizi. */
    private fun buildSeriesSections(series: List<Channel>, stream: List<Channel>): List<Pair<String, List<Channel>>> {
        val tr = java.util.Locale("tr")
        val onPlatform = HashMap<String, MutableSet<String>>()
        for (c in stream) {
            if (c.kind != "show") continue
            val key = com.iptvplayer.app.data.StreamSource.platformOf(c.url)?.key ?: continue
            for (n in setOfNotNull(normTitle(c.name), c.originalName?.let(::normTitle))) if (n.isNotEmpty()) onPlatform.getOrPut(n) { HashSet() } += key
        }
        val tv = ArrayList<Channel>(); val nf = ArrayList<Channel>(); val pr = ArrayList<Channel>(); val hb = ArrayList<Channel>()
        val dn = ArrayList<Channel>(); val tp = ArrayList<Channel>(); val ak = ArrayList<Channel>(); val cz = ArrayList<Channel>()
        val extra = HashMap<String, ArrayList<Channel>>()
        for (c in series) {
            val g = c.group.lowercase(tr)
            val keys = HashSet<String>()
            if ("netflix" in g) keys += "netflix"
            if ("amazon" in g || "prime" in g) keys += "prime"
            if ("disney" in g) keys += "disney"
            if ("tv+" in g || "tvplus" in g || "tv plus" in g || "turkcell" in g) keys += "tvplus"
            if ("hbo" in g || "blutv" in g || "blu tv" in g || Regex("\\bmax\\b").containsMatchIn(g)) keys += "hbomax"
            if (keys.isEmpty()) {
                normTitle(c.name).let { n -> onPlatform[n]?.let(keys::addAll) }
                c.originalName?.let { o -> onPlatform[normTitle(o)]?.let(keys::addAll) }
            }
            if ("netflix" in keys) nf += c
            if ("prime" in keys) pr += c
            if ("hbomax" in keys) hb += c
            if ("disney" in keys) dn += c
            if ("tvplus" in keys) tp += c
            val gen = c.genres.joinToString(" ").lowercase(tr) + " " + g
            if ("animasyon" in gen || "çizgi" in gen || "anime" in gen || "animation" in gen) cz += c
            else if ("aksiyon" in gen || "action" in gen) ak += c
            val jw = "justwatch" in g || "just watch" in g || "jwtv" in keys
            for ((name, words) in EXTRA_ROWS) if (words.any { it in gen }) extra.getOrPut(name) { ArrayList() } += c
            if (jw) extra.getOrPut("JustWatch dizileri") { ArrayList() } += c
            if ("crime video" in g || "crimevideo" in g || "crime+" in g) extra.getOrPut("Crime Video dizileri") { ArrayList() } += c
            // Yalnız Türkiye'de televizyonda yayınlanan Türk dizileri (sahip 2026-12-15): Türkçe/yerli olmalı, dijital platform dizisi olmamalı
            val digital = keys.any { it in setOf("netflix", "prime", "hbomax", "disney", "appletv", "exxen", "gain", "tod", "tabii", "tvplus",
                "puhutv", "blutv", "dsmart", "tivibu", "mubi", "paramount", "viki", "shahid", "crunchyroll", "youtube") } ||
                Regex("exxen|\\bgain\\b|blu ?tv|puhu|tabii|\\btod\\b|dijital|netflix|amazon|prime|disney|hbo|tv\\+|yabanc|foreign").containsMatchIn(g)
            val turkish = TurkishBrowse.verified(c)
            if (!digital && turkish && (RX_TV_GROUP.containsMatchIn(g) || c.language == "tr")) tv += c
        }
        return (listOf("En çok izlenen 100 dizi" to TurkishBrowse.storageOrder(series).take(100), "Televizyon dizileri" to tv, "Aksiyon dizileri" to ak,
            "Netflix dizileri" to nf, "HBO Max dizileri" to hb, "Amazon Prime dizileri" to pr, "Disney+ dizileri" to dn, "Turkcell TV+ dizileri" to tp,
            "Çizgi film dizileri" to cz,
            // geri kalan bütün diziler tek karışık sırada (sahip 2026-12-15); sıra her gün değişir
            "Karışık diziler" to run {
                val used = HashSet<String>(); listOf(tv, nf, pr, hb, dn, tp, ak, cz).forEach { l -> l.forEach { used += it.url } }
                series.filterNot { it.url in used }.shuffled(java.util.Random(System.currentTimeMillis() / 86_400_000L))
            },
            // Karışık dizilerin altında (sahip 2026-12-15)
            "Yeni diziler" to series.filter { (it.year ?: 0) > 0 }.sortedByDescending { it.year ?: 0 }.let(TurkishBrowse::storageOrder).take(200)) +
            EXTRA_ORDER.map { it to extra[it].orEmpty() }).filter { it.second.isNotEmpty() }
    }
    private val EXTRA_ROWS = listOf(
        "Dram dizileri" to listOf("dram", "drama"), "Suç dizileri" to listOf("suç", "crime"),
        "Animasyon dizileri" to listOf("animasyon", "animation", "anime"), "Belgesel dizileri" to listOf("belgesel", "documentary"),
        "Gerçeklik dizileri" to listOf("gerçeklik", "reality", "realite"), "Romantik diziler" to listOf("romantik", "romance", "romans"),
        "Aile dizileri" to listOf("aile", "family"), "Korku dizileri" to listOf("korku", "horror"),
        "Fantastik diziler" to listOf("fantastik", "fantazi", "fantasy"), "Bilim kurgu dizileri" to listOf("bilim kurgu", "bilim-kurgu", "sci-fi", "science fiction"))
    private val EXTRA_ORDER = listOf("Dram dizileri", "Suç dizileri", "Animasyon dizileri", "Belgesel dizileri", "Gerçeklik dizileri",
        "Romantik diziler", "Aile dizileri", "JustWatch dizileri", "Korku dizileri", "Crime Video dizileri", "Fantastik diziler", "Bilim kurgu dizileri")
    var myList by mutableStateOf(store.myList().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) }); private set
    var details by mutableStateOf<Channel?>(null)
    var episodes by mutableStateOf<List<Channel>?>(null); private set
    var episodesError by mutableStateOf<String?>(null); private set
    var searchOpen by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    /** Artınca arama ekranı sesli aramayı başlatır (kumandadaki mikrofon tuşu, 🎤 düğmesi). */
    var voiceTick by mutableStateOf(0)
    fun startVoiceSearch() { searchOpen = true; voiceTick++ }
    var browseLoading by mutableStateOf(false); private set
    /** Katalog bir kez yüklendi (başarılı ya da değil): ana sayfa ondan önce ara görüntü göstermez. */
    var catalogReady by mutableStateOf(false); private set
    /** IPTV kataloğu 90 sn'de yüklenemedi (ana sayfa hata ve seçenek gösterir). */
    var catalogTimedOut by mutableStateOf(false)
    /** Kullanıcı TOP 1000 olmadan ana sayfayı açmayı seçti. */
    var showPartialHome by mutableStateOf(false)

    fun inMyList(c: Channel) = myList.any { it.url == c.url }
    fun toggleMyList(c: Channel) {
        myList = if (inMyList(c)) myList.filterNot { it.url == c.url } else listOf(c) + myList
        store.setMyList(myList)
        favorites = if (c.url in favorites) favorites - c.url else favorites + c.url
        store.setFavorites(favorites)
    }

    /** Film/dizi detayını açar; diziyse bölümleri getirir. */
    fun showDetails(c: Channel) {
        details = c
        episodes = null
        episodesError = null
        if (c.isSeries) viewModelScope.launch {
            try {
                episodes = loadEpisodes(c)
                if (episodes.isNullOrEmpty()) episodesError = "Bu dizide oynatılabilir bölüm bulunamadı."
            } catch (e: Exception) {
                episodesError = "Bölümler alınamadı: ${e.message}"
            }
        }
    }

    private suspend fun loadEpisodes(c: Channel): List<Channel> = withContext(Dispatchers.IO) {
        if (c.url.startsWith("iptv-group://")) groupEpisodes[c.url].orEmpty()
        else if (c.url.startsWith(com.iptvplayer.app.data.XtreamSource.SERIES_SCHEME)) com.iptvplayer.app.data.XtreamSource.episodes(c.url, c.name)
        else ArchiveSource.episodes(c.url.removePrefix(ArchiveSource.SERIES_SCHEME), c.name)
    }.map { it.copy(language = c.language) }.also { l -> l.forEach { episodeOwner[it.url] = c } }

    /** "İzlemeye devam et" (sahip 2026-12-19): yarım kalan filmler ve dizi bölümleri; bitenler düşer. */
    private var cwFor: List<Channel>? = null
    private var cwList: List<Channel> = emptyList()
    fun continueWatching(): List<Channel> {
        val rc = recentChannels
        if (rc === cwFor) return cwList
        cwFor = rc
        val owners = store.recentSeriesByUrl()
        val eligible = rc.filter { c ->
            !c.isSeries && c.kind != "live" && !c.url.startsWith(ArchiveSource.SCHEME) &&
                (c.isVod || c.kind == "movie" || looksVod(c.url) || owners[c.url] != null) &&
                (store.watchedFraction(c.url) ?: 0f) < 1f
        }
        // Keep the newest actual resumable episode/movie object and its URL,
        // so ContinueQueue and the saved playback position remain untouched.
        cwList = com.iptvplayer.app.data.ContinueWatchingIdentity.uniqueNewest(eligible, owners)
        return cwList
    }

    /** Kaldığı yerden açılacak kuyruk: bölümse dizinin bölümleri (Sonraki bölüm çalışsın), değilse tek film. */
    suspend fun continueQueue(c: Channel): Pair<List<Channel>, Int> {
        val s = store.recentSeries(c.url) ?: return listOf(c) to 0
        val eps = runCatching { groupEpisodes[s.url]?.takeIf { it.isNotEmpty() } ?: loadEpisodes(s) }.getOrNull().orEmpty()
        val i = eps.indexOfFirst { it.url == c.url }
        return if (i >= 0) eps to i else listOf(c) to 0
    }

    /**
     * "Tuzlu Kahve 9. bölüm" (sesli ya da yazılı, sahip 2026-12-19): dizinin o bölümü doğrudan açılsın.
     * Bulunursa oynatma kuyruğu (dizinin bölümleri) ve bölümün sırası döner; arama bölüm istemiyorsa ya da bulunamazsa null.
     */
    suspend fun findEpisode(query: String): Pair<List<Channel>, Int>? = withContext(Dispatchers.Default) { findEpisodeIn(query) }

    private suspend fun findEpisodeIn(query: String): Pair<List<Channel>, Int>? {
        val eq = com.iptvplayer.app.data.EpisodeQuery.parse(query) ?: return null
        val key = foldKey(eq.title)
        if (key.length < 2) return null
        val pool = (streamSeries + freeSeries + allSeries + homeSeries + streamFilms + youtubeFilms + freeFilms + allFilms)
        fun rank(c: Channel): Int { val n = foldKey(c.name); return when { n == key -> 0; n.startsWith(key) -> 1; n.contains(key) -> 2; else -> 9 } }
        // 1) Bölümü kendi kaydı olan dizi (IPTV / arşiv): bölüm listesi yüklenip o bölüm seçilir
        val series = pool.filter { it.isSeries && rank(it) < 9 }.distinctBy { it.url }
            .sortedWith(compareBy<Channel>({ rank(it) }, { -(it.views ?: 0L) })).take(4)
        for (s in series) {
            val eps = runCatching { loadEpisodes(s) }.getOrNull().orEmpty()
            if (eps.isEmpty()) continue
            fun seasonOf(e: Channel) = Regex("(\\d+)").find(e.group)?.groupValues?.get(1)?.toIntOrNull()
            val inSeason = if (eq.season != null) eps.withIndex().filter { seasonOf(it.value) == eq.season }
                else eps.withIndex().toList()
            val byName = inSeason.firstOrNull { episodeNo(it.value.name) == eq.episode }
            val idx = byName?.index ?: inSeason.getOrNull(eq.episode - 1)?.takeIf { eq.season != null || eps.map { it.group }.distinct().size == 1 }?.index
            if (idx != null) return eps to idx
        }
        // 2) Bölüm tek başına film gibi kayıtlıysa ("Tuzlu Kahve 9. Bölüm")
        pool.firstOrNull { !it.isSeries && episodeNo(it.name) == eq.episode && foldKey(seriesName(it.name)).let { n -> n == key || n.startsWith(key) } }
            ?.let { ep -> return (com.iptvplayer.app.player.PlayerActivity.episodeList?.invoke(ep) ?: listOf(ep)).let { l -> l to l.indexOfFirst { it.url == ep.url }.coerceAtLeast(0) } }
        return null
    }

    private fun mark(step: String) = android.util.Log.i("FTV-acilis", "$step ${android.os.SystemClock.elapsedRealtime() - BORN} ms")

    /** Filmler ve diziler katalogunu (önbellekten, gerekirse internetten) yükler. */
    fun loadCatalog() {
        if (browseLoading) return
        browseLoading = true
        viewModelScope.launch {
            try {
                // Kayıtlı ana sayfa her şeyden önce (sahip 2026-12-24: açılış 20 sn): 15 MB'lık film paketi ve IPTV listesi aynı anda
                // okunduğu için TV'nin işlemcisi bölünüyor, ana sayfa geç geliyordu. Ağır işler ilk ekran çizildikten sonra başlar.
                val quick = loadHomeSnapshot()
                if (quick) { catalogReady = true; mark("kayıtlı ana sayfa"); delay(1500) }
                // Archive.org eski film arşivi kaldırıldı (sahip isteği 2026-11-30); filmler = Türkiye'de ücretsiz platform filmleri
                playlists.filter { it.source == ArchiveSource.SOURCE }.forEach { runCatching { store.delete(it) } }
                playlists = store.playlists()
                // IPTV listesinin dosyası film paketiyle aynı anda okunur; işlenmesi paketi bekler
                val hasIptv = iptvLists().isNotEmpty()
                val lists = if (hasIptv) async(lowPrio) { readIptvLists() } else null
                // 1980 öncesi filmler uygulamada yok (sahip isteği 2026-12-01)
                // 2026-12-03 (sahip: "tıklayınca başka siteye yönlendiriyor, iptal et; uygulama içinden açıyorsa açsın"):
                // TMDB/JustWatch platform filmleri ve dizileri kaldırıldı; filmler = uygulama içinde oynayan YouTube filmleri
                // Açılış hızı (sahip 2026-12-12): iki film kaynağı aynı anda yüklenir; ana sayfa diziler beklenmeden açılır
                val yt: kotlinx.coroutines.Deferred<List<Channel>>? = if (youtubeFilms.isEmpty()) async(Dispatchers.IO) { runCatching { com.iptvplayer.app.data.YoutubeSource.load(getApplication()) }.getOrDefault(emptyList()) } else null
                val st: kotlinx.coroutines.Deferred<List<Channel>>? = if (streamAll.isEmpty()) async(Dispatchers.IO) { runCatching { com.iptvplayer.app.data.StreamSource.load(getApplication()) }.getOrDefault(emptyList()) } else null
                // TV açılışı (sahip 2026-12-14: "XP hemen açılıyor, bizimki Yükleniyor'da"): telefonda saklanan IPTV kataloğu
                // YouTube/platform listeleri beklenmeden hemen gösterilir; onlar en çok 8 sn beklenir, gelmezse arkadan eklenir
                // Saklanan katalog kapalı (sahip 2026-12-14: "güncelleyince açılıyor, çıkınca giremiyorum"): on binlerce filmi
                // diskten tek seferde okumak TV'nin belleğini aşıyordu. Eski dosya silinir.
                withContext(Dispatchers.IO) { runCatching { iptvCacheFile().delete(); java.io.File(iptvCacheFile().path + ".tmp").delete() } }
                // Açılış hızı (sahip 2026-12-14: "açılış hâlâ çok uzun"): son açılışın ana sayfası (yalnız görünen sıralar, birkaç bin
                // film; tüm katalog değil) hemen gösterilir, IPTV listesi arkada işlenip yerine konur
                // (kayıtlı ana sayfa yukarıda, en başta yüklenir)
                yt?.let { d -> kotlinx.coroutines.withTimeoutOrNull(8_000) { d.await() }?.let { youtubeFilms = it }
                    ?: launch { youtubeFilms = d.await(); composeCatalogNow() } }
                st?.let { d -> kotlinx.coroutines.withTimeoutOrNull(8_000) { d.await() }?.let { streamAll = it }
                    ?: launch { streamAll = d.await(); composeCatalogNow() } }
                freeFilms = emptyList()
                // IPTV hesabı yoksa hazır katalog hemen gösterilir; varsa ana sayfa zaten IPTV'yi bekler, yarım katalog boşuna hesaplanmaz
                if (!hasIptv) composeCatalogNow()
                // Ana sayfa doğrudan son hâliyle açılsın (sahip 2026-12-14: önce eksik sıralar, birkaç sn sonra TOP 1000 geliyordu):
                // IPTV hesabı yüklenene kadar (en çok 90 sn; sahip 2026-12-14: yarım ana sayfa hiç görünmesin) "Yükleniyor..." kalır
                // IPTV filmlerinin IMDb puanları platform listesinden gelir: o gelmeden katalog işlenmez 
                st?.let { if (streamAll.isEmpty()) streamAll = it.await() }
                val iptv = async { runCatching { withContext(lowPrio) { if (lists != null) loadIptvCatalog { lists.await() } else loadIptvCatalog() } } }
                val inTime = kotlinx.coroutines.withTimeoutOrNull(90_000) { iptv.await() } != null
                if (inTime) { homeSnapshotShown = false; composeCatalogNow(); saveHomeSnapshot(); keepHomeRows = true }
                if (homeSnapshotShown) { iptv.await(); homeSnapshotShown = false; composeCatalogNow(); saveHomeSnapshot() }
                if (!inTime) composeCatalogNow() // "yine de aç" için hazır katalog
                mark("tam katalog")
                // 90 sn'de gelmediyse ana sayfa hata + seçenek gösterir (sonsuz "Yükleniyor" yok); yükleme arkada sürer
                catalogTimedOut = !inTime
                catalogReady = true
                if (!inTime) { iptv.await(); composeCatalogNow(); saveHomeSnapshot(); catalogTimedOut = false; keepHomeRows = true }
                composeCatalogNow()
                scheduleAudioRecovery()
            } catch (e: Exception) {
                message = "Katalog yüklenemedi: ${e.message}"
            } finally {
                if (homeSnapshotShown) { homeSnapshotShown = false; runCatching { composeCatalogNow() } }
                browseLoading = false
                catalogReady = true
                scheduleAudioRecovery()
            }
        }
    }

    var audioDiagnostic by mutableStateOf("Otomatik ses denetimi hazırlanıyor…"); private set
    var audioChecking by mutableStateOf(false); private set
    private var audioRecoveryJob: kotlinx.coroutines.Job? = null
    private var autoAudioKey=""
    private fun scheduleAudioRecovery() {
        val key=iptvLists().joinToString("|"){it.id+":"+it.updatedAt}
        if(key.isEmpty()||key==autoAudioKey||audioRecoveryJob?.isActive==true)return
        autoAudioKey=key
        startAudioRecovery()
    }
    fun startAudioRecovery() {
        if(audioRecoveryJob?.isActive==true) {
            audioDiagnostic="Ses denetimi zaten çalışıyor; sonuçlar otomatik gösterilecek."
            return
        }
        val recovery=iptvLists().toList()
        if(recovery.isEmpty()){audioDiagnostic="Ses denetimi için kayıtlı IPTV hesabı yok.";return}
        audioChecking=true
        audioDiagnostic="Sağlayıcı ses bilgisi denetleniyor…"
        audioRecoveryJob=viewModelScope.launch {
            try {
                for(p in recovery) {
                    var lastRefresh=0L
                    var dirty=false
                    withContext(Dispatchers.IO) {
                        store.recoverAudioEvidence(p){changed,status->
                            withContext(Dispatchers.Main) {
                                dirty=dirty||changed
                                audioDiagnostic=status+" · "+java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())
                                val now=android.os.SystemClock.elapsedRealtime()
                                if(dirty&&!browseLoading&&!composing&&now-lastRefresh>=3_000&&playlists.any{it.id==p.id&&it.updatedAt==p.updatedAt}){
                                    // Never cancel the initial catalogue or synchronously wait for a job we own.
                                    keepHomeRows=false;homeSnapshotShown=false
                                    withContext(lowPrio){loadIptvCatalog()};composeCatalogNow();saveHomeSnapshot()
                                    lastRefresh=now;dirty=false
                                }
                            }
                        }
                    }
                    if(dirty&&playlists.any{it.id==p.id&&it.updatedAt==p.updatedAt}){
                        kotlinx.coroutines.withTimeoutOrNull(90_000){while(browseLoading||composing)kotlinx.coroutines.delay(100)}
                                    keepHomeRows=false;homeSnapshotShown=false
                                    withContext(lowPrio){loadIptvCatalog()};composeCatalogNow();saveHomeSnapshot()
                    }
                }
            } catch(e:kotlinx.coroutines.CancellationException){throw e}
              catch(e:Exception){audioDiagnostic="Ses bilgisi denetlenemedi; kayıtlı katalog korundu."}
            finally{audioChecking=false}
        }
    }

    private suspend fun catalog(source: String, name: String): List<Channel> {
        var p = playlists.firstOrNull { it.source == source } ?: store.add(name, source).also { playlists = store.playlists() }
        var list = store.channels(p)
        // Eski biçimde indirilmişse (izlenme/açıklama yok) bir kez yenile
        val stale = !store.catalogVersionOk(source)
        if (stale || list.none { it.description != null } || list.none { it.views != null }) {
            runCatching { store.refresh(p) }.onSuccess { p = it.first; list = it.second; playlists = store.playlists(); store.markCatalogVersion(source) }
        }
        val pack = withContext(Dispatchers.IO) { com.iptvplayer.app.data.TmdbPack.load(getApplication()) }
        return list.filterNot { isBroken(it) }.map { com.iptvplayer.app.data.TmdbPack.enrich(it, pack) }
            .sortedByDescending { it.views ?: 0 }
    }

    /** Tür kutusuna basınca: Filmler ızgarası o türle açılır. */
    /** "Tümü": bir kategorinin tamamını izlenme sırasına göre ızgarada açar. */
    var explicitAllLanguages by mutableStateOf(false); private set
    fun openUnrestrictedCatalogue(title:String,list:List<Channel>,inTab:Tab){ openAll(title,list,inTab=inTab);explicitAllLanguages=true }
    fun openAll(title: String, list: List<Channel>, group: String = ALL, inTab: Tab = Tab.FILMS) {
        explicitAllLanguages=false
        tab = inTab
        channels = list
        sortMode = SortMode.POPULAR
        query = ""
        selectedGroup = group
        openPlaylist = Playlist("all_$title", title, "youtube:" + title, System.currentTimeMillis(), list.size)
    }

    /**
     * Oynatıcıda Önceki / Sonraki (sahip 2026-12-12): filmin bulunduğu liste (açık kategori ya da tüm filmler) sırayla oynar.
     * Yalnız uygulama içinde doğrudan oynayan filmler; platforma yönlendirenler ve YouTube araya girmez.
     */
    fun playQueue(c: Channel): Pair<List<Channel>, Int> {
        fun direct(x: Channel) = !x.isSeries && x.kind != "live" && !com.iptvplayer.app.data.StreamSource.isStream(x.url) &&
            !x.url.startsWith("youtube://") && !com.iptvplayer.app.data.FreeSource.isFree(x.url) && x.url.startsWith("http")
        if (!direct(c)) return listOf(c) to 0
        val src = (if (openPlaylist != null && channels.any { it.url == c.url }) channels else allFilms).filter(::direct)
        val i = src.indexOfFirst { it.url == c.url }
        if (i < 0) return listOf(c) to 0
        val from = maxOf(0, i - 100); val to = minOf(src.size, i + 101)
        return src.subList(from, to) to (i - from)
    }

    fun openGenre(genre: String, inTab: Tab = Tab.FILMS) = openAll(genreLabel(genre), homeGenres.firstOrNull { it.first == genre }?.second ?: emptyList(), inTab = inTab)

    /** Kategoriler sekmesi için: katalogdan doğrudan (sahip 2026-12-12: sayfa boş kalıyordu) */
    fun categoryRows(list: List<Channel>) = genreRows(list)

    /** Dizi türleri (Kategoriler sayfası). */
    var seriesGenres by mutableStateOf<List<Pair<String, List<Channel>>>>(emptyList()); private set

    /**
     * Aynı film üst üste her sırada görünmesin (sahip 2026-12-12: Coco Komedi, Aile ve Animasyon'un başında): her sıranın
     * görünen ilk 20 kartı önceki sıralarda gösterilmemiş filmlerden seçilir; "Tümü" yine türün tamamını açar.
     */
    private fun spreadRows(rows: List<Pair<String, List<Channel>>>): List<Pair<String, List<Channel>>> {
        val shown = HashSet<String>()
        return rows.map { (g, list) ->
            val (fresh, seen) = list.partition { it.url !in shown }
            val ordered = TurkishBrowse.storageOrder(fresh + seen)
            TurkishBrowse.verifiedOnly(ordered).take(20).forEach { shown += it.url }
            g to ordered
        }
    }

    /** Benzerleri (film sayfası): aynı asıl türden, en yüksek puanlılar önde */
    fun similarTo(c: Channel): List<Channel> {
        val pool = if (c.isSeries || c.kind == "show") (freeSeries + allSeries) else allFilms
        val g = primaryGenre(c)
        return pool.asSequence().filter { TurkishBrowse.verified(it) && it.url != c.url && primaryGenre(it) == g && !com.iptvplayer.app.data.Adult.isSteamy(it) }
            .sortedByDescending { (it.score ?: 0.0) * kotlin.math.ln(10.0 + (it.votes ?: 0)) }.distinctBy { it.name }.take(18).toList()
    }

    /** Filmin asıl türü: animasyon ve belgesel her zaman kendi türü; komedi-dram karışığında komedi; yoksa ilk tür. */
    private fun primaryGenre(c: Channel): String {
        val g = c.genres.ifEmpty { return c.group }
        return listOf("Animasyon", "Belgesel", "Korku", "Komedi", "Bilim-Kurgu", "Savaş", "Aksiyon").firstOrNull { it in g } ?: g.first()
    }

    /** Tür sıraları: önce sahibin sırası (2026-11-30), sonra kalanlar büyükten küçüğe. Film birden çok türde yer alabilir. */
    private fun genreRows(list: List<Channel>): List<Pair<String, List<Channel>>> {
        // Tek geçişte gruplanır (IPTV hesabıyla on binlerce içerik ve yüzlerce kategori olabiliyor)
        val buckets = LinkedHashMap<String, MutableList<Channel>>()
        // Animasyon yalnız Animasyon sırasında/kategorisinde (sahip 2026-12-14: Aile sırasında çizgi film çıkıyordu)
        for (c in list) {
            val gs = c.genres.ifEmpty { listOf(c.group) }.distinct()
            for (g in if ("Animasyon" in gs) listOf("Animasyon") else gs) buckets.getOrPut(g) { ArrayList() }.add(c)
        }
        // Asıl türü bu olanlar önde (sahip 2026-12-13: Aksiyon'da animasyon, Dram'da komedi görünüyordu):
        // Coco'nun türleri arasında macera da olsa önce Animasyon sırasında, diğer sıralarda en arkada
        return buckets.keys.sortedWith(compareBy<String>({ GENRE_ORDER.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }, { -(buckets[it]?.size ?: 0) }))
            .filter { it.isNotBlank() && it != "Diğer" }
            .map { g -> g to buckets.getValue(g).sortedBy { if (primaryGenre(it) == g) 0 else 1 } }
            .let(::animationOnly)
    }

    /** Animasyon mu: türü, IPTV kategorisi, adı/özgün adı, açıklaması ya da aynı adlı katalog kaydının türü. */
    private val RX_CARTOON = Regex("(?iu)animasyon|çizgi ?film|animation|animated|cartoon|\\banime\\b|pixar|dreamworks anim|illumination")
    private val cartoonHints = com.iptvplayer.app.data.Hints("anim", "çizgi", "cartoon", "pixar", "illumination")
    private fun cartoon(t: String?) = cartoonHints.any(t) && RX_CARTOON.containsMatchIn(t!!)
    private fun isAnimation(c: Channel, animTitles: Set<String>): Boolean =
        c.genres.any(::cartoon) || cartoon(c.group) || cartoon(c.description) ||
            normTitle(c.name) in animTitles || (c.originalName?.let { normTitle(it) in animTitles } ?: false)

    /**
     * KALICI KURAL (sahip 2026-12-14/15, F TV ve İBRAHİM): animasyon filmi YALNIZ Animasyon sırasında ve kategorisinde.
     * Diğer tüm sıralardan çıkarılır, Animasyon sırasına eklenir. Tüm sıra atamalarında (kayıtlı ana sayfa dahil) çalışır.
     */
    private val animCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    @Volatile private var metaAnimFor: Any? = null
    @Volatile private var metaAnim: Set<String> = emptySet()
    private fun metaAnimTitles(): Set<String> {
        val idx = metaIndex
        if (metaAnimFor !== idx) {
            metaAnim = HashSet<String>().also { t -> for (l in idx.values) for (m in l) if (m.genres.any { it == "Animasyon" }) {
                t += normTitle(m.name); m.originalName?.let { t += normTitle(it) } } }
            metaAnimFor = idx; animCache.clear()
        }
        return metaAnim
    }

    internal fun animationOnly(rows: List<Pair<String, List<Channel>>>): List<Pair<String, List<Channel>>> {
        if (rows.isEmpty()) return rows
        val animTitles = HashSet<String>(metaAnimTitles())
        rows.firstOrNull { it.first == "Animasyon" }?.second?.forEach { animTitles += normTitle(it.name); it.originalName?.let { o -> animTitles += normTitle(o) } }
        val moved = ArrayList<Channel>()
        val out = rows.map { (g, l) ->
            if (g == "Animasyon") g to l
            else { val (a, keep) = l.partition { c -> animCache.getOrPut(c.url) { isAnimation(c, animTitles) } }; moved += a; g to keep }
        }.toMutableList()
        if (moved.isNotEmpty()) {
            val i = out.indexOfFirst { it.first == "Animasyon" }
            if (i >= 0) out[i] = "Animasyon" to (out[i].second + moved).distinctBy { it.url }
            else out += "Animasyon" to moved.distinctBy { it.url }
        }
        return out.filter { it.second.isNotEmpty() }
    }

    fun searchResults(): List<Channel> {
        // "Tuzlu Kahve 9. bölüm": sonuçlarda dizinin kendisi görünsün
        val q = searchQuery.trim().let { t -> com.iptvplayer.app.data.EpisodeQuery.parse(t)?.title ?: t }
        if (q.length < 2) return emptyList()
        return (streamFilms + streamSeries + freeSeries + youtubeFilms + freeFilms + allFilms + allSeries + homeLive + homeMovieChannels)
            .filter { it.name.contains(q, true) || it.group.contains(q, true) }
            .plus(foldKey(q).let { k -> if (k.length < 3) emptyList() else hiddenTitles.filter { foldKey(it.name).contains(k) } })
            .distinctBy { it.url }.take(60)
    }

    // ---- Ayarlar ve Özel Kanallar (şifreli)
    var settingsOpen by mutableStateOf(false)
    var settingsPage by mutableStateOf<String?>(null)
    var adultOpen by mutableStateOf(false); private set
    var adultList by mutableStateOf<List<Channel>?>(null); private set
    val hasAdultPin get() = store.adultPinHash() != null

    /** PIN doğruysa (ya da ilk kez belirleniyorsa) Özel Kanallar'ı açar. */
    fun unlockAdult(pin: String, newPin: Boolean): Boolean {
        if (newPin) store.setAdultPin(pin)
        else if (store.adultPinHash() != com.iptvplayer.app.data.Adult.hash(pin)) return false
        adultOpen = true
        adultList = null
        viewModelScope.launch {
            val all = store.adultChannels()
            adultList = all
            adultVod = all.filter { it.kind == "movie" || (it.kind == null && looksVod(it.url)) }
            steamyFilms = steamyBase + adultVod
        }
        return true
    }

    /** Çıkınca kilitlenir ve liste bellekten silinir. */
    fun lockAdult() { adultOpen = false; adultList = null }

    fun changeAdultPin(old: String, new: String): Boolean {
        if (hasAdultPin && store.adultPinHash() != com.iptvplayer.app.data.Adult.hash(old)) return false
        store.setAdultPin(new); return true
    }

    fun selectTab(t: Tab) {
        if (t != Tab.HOME) topStripReturnPending = false
        if (t == tab && openPlaylist != null && t != Tab.LISTS) return
        tab = t
        when (t) {
            Tab.HOME -> { close(); loadHome() }
            Tab.LIVE -> openLive()
            Tab.FILMS, Tab.SERIES -> { close(); if (allFilms.isEmpty() || allSeries.isEmpty()) loadCatalog() }
            Tab.LISTS, Tab.CATEGORIES -> { close(); if (tab == Tab.CATEGORIES && allFilms.isEmpty()) loadCatalog() }
        }
    }

    /** Geri: açık listeden listelere, sekmeden ana sayfaya. */
    fun back(): Boolean {
        if (showStudio) { showStudio = false; return true }
        if (adultOpen) { lockAdult(); return true }
        if (settingsPage != null) { settingsPage = null; return true }
        if (settingsOpen) { settingsOpen = false; return true }
        if (details != null) { details = null; return true }
        if (searchOpen) { searchOpen = false; return true }
        if (tab == Tab.FILMS && openPlaylist != null) { selectTab(Tab.HOME); return true }
        if ((tab == Tab.LISTS || tab == Tab.SERIES) && openPlaylist != null) { close(); return true }
        if (tab != Tab.HOME) { selectTab(Tab.HOME); return true }
        return false
    }

    /** Ana sayfa sıraları: önbellekteki canlı TV, filmler, diziler. */
    fun loadHome() {
        scheduleAudioRecovery()
        recentChannels = store.recentChannels().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) }
        if (allFilms.isEmpty() || allSeries.isEmpty()) loadCatalog()
        viewModelScope.launch {
            runCatching { homeLive = store.liveChannels(store.liveCountry()).filterNot { isBroken(it) }.take(24) }
            runCatching {
                youtubeFilms = withContext(Dispatchers.IO) { com.iptvplayer.app.data.YoutubeSource.load(getApplication()) }
            }
            runCatching {
                homeMovieChannels = store.categoryChannels("movies").filterNot { isBroken(it) }
                    .let(TurkishBrowse::verifiedOnly).take(30)
            }
            if (builtInCatalog) playlists.firstOrNull { it.source == ArchiveSource.SOURCE_SERIES }?.let { p ->
                runCatching {
                    // Her diziden bir bölüm (en çok izlenen), en popüler diziler önde
                    homeSeries = store.channels(p).filterNot(::blocked).groupBy { it.group }.values
                        .map { eps -> eps.maxBy { it.views ?: 0 } }.sortedByDescending { it.views ?: 0 }.take(24)
                }
            }
        }
    }

    var selectedGroup by mutableStateOf(ALL)
    var query by mutableStateOf("")

    fun addPlaylist(name: String, source: String) = work {
        // Xtream biçimli M3U adresi: filmler/diziler için Xtream olarak eklemeyi dene, olmazsa M3U olarak devam et
        val x = com.iptvplayer.app.data.XtreamSource.fromM3uUrl(source)
        if (x != null) {
            val ok = try { store.add(name.ifBlank { "IPTV hesabım" }, x) }
                catch (denied: com.iptvplayer.app.data.XtreamSource.AccessDeniedException) { throw denied }
                catch (_: Exception) { null }
            if (ok != null) {
                playlists = store.playlists()
                adoptAccounts()
                reloadIptvCatalog()
                message = "\"${ok.name}\" IPTV hesabı olarak eklendi: ${ok.channelCount} içerik (kanallar, filmler ve diziler)."
                return@work
            }
        }
        val p = store.add(name, source)
        playlists = store.playlists()
        adoptAccounts()
        reloadIptvCatalog()
        message = "\"${p.name}\" eklendi: ${p.channelCount} kanal"
    }

    fun open(p: Playlist) = work {
        sortMode = SortMode.POPULAR
        channels = store.channels(p)
        selectedGroup = ALL
        query = ""
        openPlaylist = p
    }

    fun close() {
        explicitAllLanguages=false
        openPlaylist = null
        channels = emptyList()
    }

    fun refresh(p: Playlist) {
        if (p.source.startsWith(LiveTv.PREFIX)) { openLive(LiveTv.codeOf(p.source), force = true); return }
        refreshList(p)
    }

    private fun refreshList(p: Playlist) = work {
        val (updated, list) = store.refresh(p)
        playlists = store.playlists()
        reloadIptvCatalog()
        if (openPlaylist?.id == p.id) {
            openPlaylist = updated
            channels = list
        } else {
            message = "\"${updated.name}\" güncellendi: ${updated.channelCount} kanal"
        }
    }

    fun delete(p: Playlist) {
        store.delete(p)
        playlists = store.playlists()
        adoptAccounts()
        reloadIptvCatalog()
    }

    /** Hesap yenilenince eski kartlar (İzlemeye devam et, Listem) yeni girişle açılır. */
    private fun adoptAccounts() {
        if (!runCatching { store.adoptRenewedAccounts() }.getOrDefault(false)) return
        favorites = store.favorites()
        myList = store.myList().filterNot { com.iptvplayer.app.data.FreeSource.isFree(it.url) || hiddenStream(it) }
        refreshWatchState()
    }

    fun toggleFavorite(c: Channel) {
        favorites = if (c.url in favorites) favorites - c.url else favorites + c.url
        store.setFavorites(favorites)
    }

    fun saveDubConfig(c0: DubConfig) {
        val c = c0.withGeneratedSecrets()
        dubConfig = c
        store.setDubConfig(c)
    }

    /** Sunucuya bağlanır, kayıtlı sesleri getirir. */
    fun testDub(c: DubConfig) {
        dubTestMessage = "Bağlanılıyor…"
        dubVoices = null
        viewModelScope.launch {
            try {
                val cfg = c.withGeneratedSecrets()
                if (cfg != c) saveDubConfig(cfg)
                val (url, voices) = withContext(Dispatchers.IO) {
                    val client = com.iptvplayer.app.data.DubServer.ensure(getApplication(), cfg) {
                        viewModelScope.launch { dubTestMessage = it }
                    }
                    client.baseUrl() to client.voices()
                }
                dubVoices = voices
                dubTestMessage = if (voices.isEmpty()) "Bağlandı ($url) ama hiç ses profili yok. Ses Stüdyosu'ndan sesini kaydet."
                else "Bağlandı ✓  Ses seç:"
            } catch (e: Exception) {
                dubTestMessage = "Hata: ${e.message}"
            }
        }
    }

    fun groups(): List<String> {
        val cats = if (openPlaylist?.source == com.iptvplayer.app.data.ArchiveSource.SOURCE_SERIES)
            channels.groupingBy { it.group }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        else channels.map { it.group }.distinct()
        val base = listOf(ALL, FAVORITES, RECENT) + cats
        val nBroken = channels.count { isBroken(it) }
        return if (nBroken > 0) base + BROKEN else base
    }

    fun visibleChannels(): List<Channel> {
        val q = query.trim()
        val list = channels.filter { c ->
            when (selectedGroup) {
                ALL -> !isBroken(c)
                FAVORITES -> c.url in favorites
                RECENT -> c.allUrls.any { it in recent }
                BROKEN -> isBroken(c)
                else -> c.group == selectedGroup && !isBroken(c)
            } && (q.isEmpty() || c.name.contains(q, ignoreCase = true))
        }
        if (selectedGroup == RECENT) {
            val rank = recent.withIndex().associate { it.value to it.index }
            return list.sortedBy { c -> c.allUrls.mapNotNull { rank[it] }.minOrNull() ?: Int.MAX_VALUE }
        }
        if (!isArchive) return list
        return when (sortMode) {
            SortMode.POPULAR -> list.sortedByDescending { it.views ?: 0 }
            SortMode.RATING -> list.sortedByDescending { bayesRating(it) }
            SortMode.NEWEST -> list.sortedByDescending { it.year ?: 0 }
            SortMode.OLDEST -> list.sortedBy { it.year ?: 9999 }
            SortMode.NAME -> list.sortedBy { it.name.lowercase() }
        }
    }

    private fun work(block: suspend () -> Unit) {
        if (loading) return
        loading = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                message = "Hata: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                loading = false
            }
        }
    }

    companion object {
        /** Sürecin başladığı an (açılış süresi günlüğü için; Android 7 öncesinde ilk kullanım anı). */
        private val BORN = if (android.os.Build.VERSION.SDK_INT >= 24) android.os.Process.getStartElapsedRealtime() else android.os.SystemClock.elapsedRealtime()
        const val ALL = "Tümü"
        const val FAVORITES = "★ Favoriler"
        const val RECENT = "🕘 Son izlenenler"
        const val BROKEN = "⚠ Bozuk yayınlar"
    }
}

/** Uygulamadaki en eski yapım yılı (sahip isteği 2026-12-01: "1980 öncesi film olmasın"). */
const val MIN_YEAR = 1980

/** Yılı (yoksa "1960'lar" gibi on yıl grubunu) 1980 ve sonrası mı; yılı bilinmeyenler kalır. */
/** Filmlerde en eski yapım yılı (sahip 2026-12-15: önce 1995, sonra "1980 olsun yine sınır"). */
const val MIN_FILM_YEAR = 1980
/** Büyük ekrandaki ön gösterimde (tanıtım kartı) en eski film yılı (sahip 2026-12-15). */
const val HERO_MIN_YEAR = 2000

/** Film 1980 ve sonrası mı (dizi her zaman geçer; yılı bilinmeyen film kalır). */
fun filmRecentEnough(c: Channel): Boolean {
    if (c.isSeries || c.kind == "show") return true
    val y = c.year ?: groupYear(c.group) ?: return true
    return y >= MIN_FILM_YEAR
}

/** "1990'lar" gibi grup adından yıl (rakamla başlamıyorsa regex çalıştırılmaz). */
private fun groupYear(g: String): Int? = if (g.isEmpty() || !g[0].isDigit()) null else RX_GROUP_YEAR.find(g)?.groupValues?.get(1)?.toIntOrNull()

fun recentEnough(c: Channel): Boolean {
    val y = c.year ?: groupYear(c.group) ?: return true
    return y >= MIN_YEAR
}

enum class Tab(val label: String) { HOME("Ana Sayfa"), SERIES("Diziler"), FILMS("Filmler"), LIVE("Canlı TV"), CATEGORIES("Kategoriler"), LISTS("Listem") }

/** Ana sayfadaki tür sıralarının sırası (sahip isteği 2026-11-30). */
val GENRE_ORDER = listOf("Aksiyon", "Dram", "Komedi", "Aile", "Animasyon", "Gerilim", "Bilim-Kurgu", "Tarih", "Belgesel", "Savaş")

/** TMDB tür adını gösterime çevirir ("Bilim-Kurgu" -> "Bilim Kurgu"). */
fun genreLabel(g: String) = g.replace('-', ' ')

// Açılış hızı (sahip 2026-12-13: "açılması bir dakika sürüyor"): düzenli ifadeler bir kez derlenir
// (her film için yeniden derlemek on binlerce IPTV filminde açılışı dakikalarca uzatıyordu)
private val RX_YEAR = Regex("^(19|20)\\d{2}$")
private val RX_SCORE = Regex("^\\d{1,2}([.,]\\d)?$")
private val RX_YEAR_SUFFIX = Regex("\\s*\\((19|20)\\d{2}\\)\\s*$")
private val RX_YEAR_ANY = Regex("\\(?\\b(19|20)\\d{2}\\b\\)?")
private val RX_3D = Regex("(?i)(?<![a-z0-9])(3d|h-?sbs|half[- ]?sbs|sbs)(?![a-z0-9])")
private val RX_TAGS = Regex("(?i)\\b(tr|türkçe|dublaj|altyazı|altyazılı|hd|fhd|uhd|4k|1080p|720p)\\b")
private val RX_SEASON_TAIL = Regex("(?i)\\bS\\d{1,2}\\s*$")
private val RX_GROUP_YEAR = Regex("^(\\d{4})'")
