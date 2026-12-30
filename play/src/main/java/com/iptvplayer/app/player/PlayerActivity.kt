package com.iptvplayer.app.player

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.iptvplayer.app.data.DubClient
import com.iptvplayer.app.data.DubServer
import com.iptvplayer.app.data.DubStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.iptvplayer.app.data.ArchiveSource
import com.iptvplayer.app.data.YoutubeSource
import com.iptvplayer.app.data.FreeSource
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.PlaylistStore
import com.iptvplayer.app.data.XtreamSource
import kotlin.math.abs

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var info: TextView
    private lateinit var channels: List<Channel>
    private var index = 0
    private var triedAsHls = false
    private var altIndex = 0
    // Use the same truthful identity for account and media access. Do not rotate
    // identities or alternate URLs in response to access control.
    private var accessRejected = false
    private var playGeneration = 0L
    private var accountStatusJob: Job? = null
    private val store by lazy { PlaylistStore(this) }
    private val handler = Handler(Looper.getMainLooper())
    private val hideInfo = Runnable { info.visibility = View.GONE }
    private lateinit var gestures: GestureDetector
    private var resumeMs = 0L
    private var resumeAfterResolve = 0L

    // ---- Dublaj (F-STUDIO) ----
    private var dubMode = false
    private var dubClient: DubClient? = null
    private var dubStatus: DubStatus? = null
    private var dubPlayer: ExoPlayer? = null
    private var dubPollJob: Job? = null
    private var pausedForDub = false
    private var requestedChunk = -1
    private val dubSync = object : Runnable {
        override fun run() {
            syncDub()
            handler.postDelayed(this, 250)
        }
    }

    @SuppressLint("SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.fk.playpresence.FkPlayPresence.install(this,"ftv","com.fatihkoc.ftvplayer")
        channels = queue
        if (channels.isEmpty()) { finish(); return }
        index = (savedInstanceState?.getInt(KEY_INDEX) ?: startIndex).coerceIn(channels.indices)
        resumeMs = savedInstanceState?.getLong(KEY_POS) ?: 0L
        dubMode = intent.getBooleanExtra(EXTRA_DUB, false)

        playerView = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            keepScreenOn = true
            useController = false // kendi (YouTube tarzı) kontrollerimiz var
        }
        controlsView = androidx.compose.ui.platform.ComposeView(this).apply {
            setContent { com.iptvplayer.app.ui.IptvTheme { PlayerControls(cs, actions) } }
        }
        info = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setBackgroundColor(0xAA000000.toInt())
            val p = (16 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p / 2)
            gravity = Gravity.CENTER
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(playerView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(controlsView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            // Kısa bilgi yazısı üst satırın (geri, film adı, beğenme) altında, ortada: başlığın ve soldaki parlaklık çubuğunun üstüne
            // binmez (sahip 2026-12-24, TV fotoğrafı). Hatalar burada değil, oynatıcının kendi hata ekranında (PlayError).
            val m = (24 * resources.displayMetrics.density).toInt()
            addView(info, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                setMargins(m * 5, (resources.displayMetrics.heightPixels * 0.2f).toInt(), m * 5, m)
            })
        }
        setContentView(root)
        controlsView.requestFocus()
        handler.post(ticker)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        // Telefonda yukarı/aşağı kaydırarak kanal değiştirme
        gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (!dubMode && abs(vy) > abs(vx) * 1.5f && abs(vy) > 1200) {
                    if (vy < 0) play(index + 1) else play(index - 1)
                    return true
                }
                return false
            }
        })
    }

    override fun onStart() {
        super.onStart()
        if (!::channels.isInitialized || channels.isEmpty()) return
        // TV (sahip 2026-12-14: "telefonda hepsi açılıyor, TV'de hiçbiri"): donanım çözücüsü biçimi açamazsa başka çözücü denenir
        val renderers = androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true)
        val p = ExoPlayer.Builder(this, renderers).build()
        p.addListener(listener)
        p.playWhenReady = true
        // Dizi detayında seçilen seslendirme / alt yazı (sahip 2026-12-20)
        TrackPrefs.apply(this, p)
        player = p
        playerView.player = p
        val resume = resumeMs
        play(index)
        if (resume > 0) {
            pendingStart = resume
            if (ArchiveSource.isArchive(channels[index].url) && resolved[channels[index].url] == null) resumeAfterResolve = resume
            else p.seekTo(resume)
        }
        if (dubMode) startDub()
    }

    override fun onStop() {
        super.onStop()
        savePosition()
        player?.let { if (!it.isCurrentMediaItemLive) resumeMs = it.currentPosition }
        stopDub()
        handler.removeCallbacks(watchdog)
        accountStatusJob?.cancel()
        playGeneration++
        player?.release()
        player = null
        handler.removeCallbacks(hideInfo)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(sbsCheck)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_INDEX, index)
        outState.putLong(KEY_POS, player?.currentPosition ?: resumeMs)
    }

    // ---------------------------------------------------------------- Dublaj
    private fun startDub() {
        val cfg0 = PlaylistStore(this).dubConfig()
        val cfg = cfg0.withGeneratedSecrets().also { if (it != cfg0) PlaylistStore(this).setDubConfig(it) }
        if (!cfg.isComplete) {
            showInfo("Dublaj ayarları eksik (⚙ Ayarlar → Dublaj ve Ses)", sticky = true)
            dubMode = false
            return
        }
        var client = DubClient(cfg)
        dubClient = client
        val http = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(mapOf("X-Api-Key" to client.password))
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(60_000)
        dubPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .build()
        player?.volume = 0f
        player?.pause()
        pausedForDub = true
        requestedChunk = -1
        showInfo("🎙 Dublaj sunucusuna bağlanılıyor…", sticky = true)
        val ch = channels[index]
        dubPollJob = lifecycleScope.launch {
            try {
                val url = realUrl(ch)
                client = withContext(Dispatchers.IO) {
                    DubServer.ensure(this@PlayerActivity, cfg) { msg -> runOnUiThread { showInfo("🎙 $msg", sticky = true) } }
                }
                dubClient = client
                val voice = PlaylistStore(this@PlayerActivity).dubConfig().voice.ifBlank { cfg.voice }
                val pos = (resumeMs.coerceAtLeast(player?.currentPosition ?: 0L)) / 1000.0
                showInfo("🎙 Dublaj başlıyor…", sticky = true)
                dubStatus = withContext(Dispatchers.IO) { client.start(url, ch.userAgent, ch.referrer, pos, voice) }
                handler.post(dubSync)
                var failures = 0
                while (isActive) {
                    delay(3000)
                    val id = dubStatus?.id ?: break
                    // Geçici ağ kopmalarında hemen vazgeçme; 5 kez üst üste başarısızsa hata ver
                    val r = runCatching { withContext(Dispatchers.IO) { client.status(id) } }
                    r.onSuccess { dubStatus = it; failures = 0 }
                    r.onFailure { if (++failures >= 5) throw it }
                }
            } catch (e: Exception) {
                if (!isActive) return@launch
                handler.removeCallbacks(dubSync)
                dubPlayer?.release()
                dubPlayer = null
                player?.volume = 1f
                if (pausedForDub) player?.play()
                pausedForDub = false
                showInfo("Dublaj açılamadı: ${e.message}\nOrijinal sesle devam ediliyor.", sticky = true)
            }
        }
    }

    private fun stopDub() {
        handler.removeCallbacks(dubSync)
        dubPollJob?.cancel()
        dubPollJob = null
        dubPlayer?.release()
        dubPlayer = null
        dubStatus = null
    }

    /** Dublaj sesini videonun konumuna kilitler; hazır olmayan kısımda videoyu bekletir. */
    private fun syncDub() {
        val main = player ?: return
        val dp = dubPlayer ?: return
        val st = dubStatus ?: return
        val client = dubClient ?: return
        if (st.error != null) {
            dp.pause()
            main.volume = 1f
            if (pausedForDub) { pausedForDub = false; main.play() }
            showInfo("Dublaj hatası: ${st.error}\nOrijinal sesle devam ediliyor.", sticky = true)
            return
        }
        val chunkMs = (st.chunkSec * 1000).toLong()
        val pos = main.currentPosition
        val k = (pos / chunkMs).toInt().coerceAtMost(st.chunks - 1)
        val offset = pos - k * chunkMs

        if (k in st.ready) {
            main.volume = 0f
            if (pausedForDub) {
                pausedForDub = false
                main.play()
                handler.removeCallbacks(hideInfo)
                info.visibility = View.GONE
            }
            val current = dp.currentMediaItem?.mediaId?.toIntOrNull()
            if (current != k) {
                val items = mutableListOf(dubItem(client, st.id, k))
                if (k + 1 in st.ready) items += dubItem(client, st.id, k + 1)
                dp.setMediaItems(items, 0, offset)
                dp.prepare()
            } else {
                if (dp.mediaItemCount == 1 && k + 1 in st.ready) dp.addMediaItem(dubItem(client, st.id, k + 1))
                if (dp.playbackState == Player.STATE_READY && abs(dp.currentPosition - offset) > 300) dp.seekTo(offset)
            }
            dp.playWhenReady = main.playWhenReady && main.playbackState == Player.STATE_READY
        } else {
            dp.pause()
            if (main.playWhenReady) {
                main.pause()
                pausedForDub = true
            }
            if (requestedChunk != k) {
                requestedChunk = k
                lifecycleScope.launch {
                    runCatching { dubStatus = withContext(Dispatchers.IO) { client.seek(st.id, pos / 1000.0) } }
                }
            }
            val readyMin = st.ready.count { it >= k } * st.chunkSec / 60
            val working = if (st.workingOn != null) "işleniyor: ${st.workingOn * st.chunkSec.toInt() / 60}. dk" else "sırada"
            showInfo("🎙 Dublaj hazırlanıyor… ($working)\nBuradan sonrası hazır: ${"%.0f".format(readyMin)} dk", sticky = true)
        }
    }

    private fun dubItem(client: DubClient, id: String, k: Int) =
        MediaItem.Builder().setUri(client.chunkUrl(id, k)).setMediaId(k.toString()).build()

    // ---------------------------------------------------------------- YouTube tarzı kontroller
    private val cs = ControlsState()
    private lateinit var controlsView: androidx.compose.ui.platform.ComposeView
    private val speeds = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

    private val ticker = object : Runnable {
        override fun run() {
            player?.let { p ->
                cs.playing = p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING)
                cs.buffering = p.playbackState == Player.STATE_BUFFERING
                // Film/dizi açılmadan (ya da açılamayınca) süresi bilinmez: "CANLI / Sonraki kanal" yazmasın (sahip 2026-12-24)
                cs.live = p.isCurrentMediaItemLive ||
                    (p.duration == androidx.media3.common.C.TIME_UNSET && channels.getOrNull(index)?.let(::isFilm) != true)
                cs.position = p.currentPosition
                cs.duration = p.duration.coerceAtLeast(0)
                checkStall(p)
                if ((p.isPlaying && System.currentTimeMillis() - lastSave > 5_000) ||
                    (p.playbackState == Player.STATE_ENDED && System.currentTimeMillis() - lastSave > 2_000)) savePosition()
            }
            handler.postDelayed(this, 400)
        }
    }

    /** Oynayan dizinin tüm bölümleri: kuyruk zaten bölümlerse o, değilse dizinin bölüm listesi. */
    private fun fullEpisodes(): List<Channel> {
        val cur = channels[index]
        val q = channels.filter { isEpisode(it) }
        val full = runCatching { episodeList?.invoke(cur) }.getOrNull().orEmpty()
        return if (full.size > q.size && full.any { it.url == cur.url }) full else if (q.size == channels.size) channels else full
    }

    private fun showControls(zone: Zone = Zone.MID) {
        cs.visible = true
        cs.touch()
        controlsView.requestFocus()
        cs.focus(zone)
    }

    private val actions = object : ControlsActions {
        override fun playPause() {
            val p = player ?: return
            if (cs.error != null) { retry(); return }
            if (p.isPlaying) p.pause() else { if (p.playbackState == Player.STATE_ENDED) p.seekTo(0); p.play() }
        }
        override fun seekBy(ms: Long) {
            val p = player ?: return
            if (cs.live) return
            val target = (p.currentPosition + ms).coerceIn(0, if (p.duration > 0) p.duration else Long.MAX_VALUE)
            p.seekTo(target)
            cs.position = target
            cs.seekSide = if (ms < 0) -1 else 1
            cs.seekText = "${kotlin.math.abs(ms) / 1000} saniye"
            cs.seekTick = System.currentTimeMillis()
        }
        override fun seekTo(ms: Long) { player?.seekTo(ms); cs.position = ms }
        // Önceki / Sonraki yanlışlıkla basılınca film değişmesin (sahip 2026-12-12): ilk basışta sorar, 3 sn içinde ikinci basışta geçer
        override fun prev() {
            if(!cs.hasPrev||index<=0)return
            if(cs.isEpisode&&!cs.live)play(index-1)else confirmSwitch(index-1)
        }
        override fun episodes() {
            val full = fullEpisodes()
            if (full.isEmpty()) { showInfo("Bölüm listesi bulunamadı"); return }
            val curUrl = channels[index].url
            val j = full.indexOfFirst { it.url == curUrl }
            if (j >= 0) { channels = full; index = j; updateTitle() }
            cs.epItems = channels.map { com.iptvplayer.app.data.M3uParser.cleanName(it.name) to it.group }
            cs.epCurrent = index
            cs.epOpen = true
            cs.touch()
        }
        override fun playEpisode(i: Int) { cs.epOpen = false; if (i in channels.indices && i != index) play(i) }
        override fun next() {
            if(!cs.hasNext||index>=channels.lastIndex)return
            if(cs.isEpisode&&!cs.live)play(index+1)else confirmSwitch(index+1)
        }
        override fun cycleSpeed() {
            if (dubMode) { showInfo("Dublajlı izlerken hız değiştirilemez"); return }
            val nextSpeed = speeds[(speeds.indexOf(cs.speed) + 1) % speeds.size]
            cs.speed = nextSpeed
            player?.setPlaybackSpeed(nextSpeed)
        }
        override fun toggleZoom() {
            cs.zoom = !cs.zoom
            playerView.resizeMode = if (cs.zoom) androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        override fun back() = finish()
        override fun retry() = play(index)
        override fun playSuggestion(c: Channel) {
            cs.suggest.hide()
            // Yeni oynatıcı açılır (YouTube filmi YouTube oynatıcısında), bu kapanır
            start(this@PlayerActivity, listOf(c), 0); finish()
        }
        override fun rate(r: Int) {
            val url = channels.getOrNull(index)?.url ?: return
            getSharedPreferences("ratings", MODE_PRIVATE).edit().putInt(url, r).apply()
            cs.rating = r
            if (r > 0) showInfo(when (r) { 1 -> "Bana göre değil"; 2 -> "Beğendim"; else -> "Çok beğendim" })
        }
        override fun setBrightness(f: Float) {
            cs.brightness = f
            window.attributes = window.attributes.apply { screenBrightness = f.coerceIn(0.02f, 1f) }
        }
        /** Seslendirme ve alt yazı seçimi (yayında birden çok ses/alt yazı varsa) */
        override fun settings() {
            val item=channels.getOrNull(index)?:return
            if(cs.live)return
            cs.touch()
            // Native focusable Buttons, rather than single-choice list rows: Android TV
            // DPAD_CENTER and ENTER activate exactly the focused verdict (same as touch).
            fun showMenu(title:String,items:List<Pair<String,()->Unit>>){
                val host=this@PlayerActivity
                val television=host.packageManager.hasSystemFeature("android.software.leanback")
                val panel=android.widget.LinearLayout(host).apply{
                    orientation=android.widget.LinearLayout.VERTICAL
                    val p=(20*resources.displayMetrics.density).toInt()
                    setPadding(p,p/2,p,0)
                }
                val dialog=android.app.AlertDialog.Builder(host).setTitle(title).setView(panel)
                    .setNegativeButton("Vazgeç"){_,_->showControls(Zone.BOTTOM)}.create()
                val buttons=items.map{(label,action)->
                    android.widget.Button(host).apply{
                        text=label;setAllCaps(false);isFocusable=true;isFocusableInTouchMode=television
                        setOnClickListener{dialog.dismiss();action()}
                        setOnKeyListener{_,key,event->
                            if(key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER){
                                if(event.action==KeyEvent.ACTION_UP&&!event.isCanceled)performClick()
                                true
                            }else false
                        }
                        panel.addView(this,android.widget.LinearLayout.LayoutParams(MATCH_PARENT,android.widget.LinearLayout.LayoutParams.WRAP_CONTENT))
                    }
                }
                dialog.setOnShowListener{if(television)buttons.firstOrNull()?.requestFocus()}
                dialog.show()
            }
            showMenu("Ayarlar",listOf("Ses bildir" to {
                val report=com.iptvplayer.app.data.AudioBadgeEvidence
                fun save(value:String){
                    report.setManual(this@PlayerActivity,item,value)
                    showControls(Zone.BOTTOM)
                    showInfo("Ses bilgisi bu cihazda kaydedildi")
                }
                showMenu("Ses bildir",listOf(
                    "Türkçe ses var" to {save(report.PRESENT)},
                    "Türkçe ses yok" to {save(report.MISSING)}
                ))
            }))
        }
        override fun tracks() {
            val p = player ?: return
            val audio = p.currentTracks.groups.count { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO }
            val text = p.currentTracks.groups.count { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }
            fun open(type: Int, title: String) = androidx.media3.ui.TrackSelectionDialogBuilder(this@PlayerActivity, title, p, type)
                .setShowDisableOption(type == androidx.media3.common.C.TRACK_TYPE_TEXT).build().show()
            when {
                audio == 0 && text == 0 -> showInfo("Bu yayında seçilebilir seslendirme ya da alt yazı yok")
                text == 0 -> open(androidx.media3.common.C.TRACK_TYPE_AUDIO, "Seslendirme")
                else -> android.app.AlertDialog.Builder(this@PlayerActivity).setTitle("Seslendirme ve Alt Yazı")
                    .setItems(arrayOf("Seslendirme", "Alt yazı")) { _, w ->
                        if (w == 0) open(androidx.media3.common.C.TRACK_TYPE_AUDIO, "Seslendirme") else open(androidx.media3.common.C.TRACK_TYPE_TEXT, "Alt yazı")
                    }.show()
            }
        }
    }

    private fun updateTitle() {
        val ch = channels[index]
        cs.rating = getSharedPreferences("ratings", MODE_PRIVATE).getInt(ch.url, 0)
        cs.brightness = window.attributes.screenBrightness.takeIf { it >= 0 } ?: 0.5f
        cs.title = com.iptvplayer.app.data.M3uParser.cleanName(ch.name)
        cs.subtitle = listOfNotNull(
            ch.group.takeIf { it.isNotBlank() }, ch.year?.toString(),
            if (channels.size > 1) "${index + 1} / ${channels.size}" else null,
        ).joinToString(" • ")
        cs.chips = listOfNotNull(
            if (dubMode) "🎙 Türkçe dublaj" else null,
            ch.language?.let { com.iptvplayer.app.ui.Lang.badge(it) },
            ch.rating?.let { "★ %.1f".format(it) },
        )
        cs.isEpisode = isEpisode(ch)
        // A boundary is a real boundary, not an invented next episode or random fallback.
        fun neighbor(i:Int):Boolean{
            val other=channels.getOrNull(i)?:return false
            return when{
                cs.isEpisode->isEpisode(other)
                isFilm(ch)->isFilm(other)&&!isEpisode(other)
                else->true
            }
        }
        cs.hasPrev=neighbor(index-1)
        cs.hasNext=neighbor(index+1)
    }

    /** Canlı olmadığı baştan belli yayın (IPTV filmi ya da dizi bölümü). */
    private fun isFilm(ch: Channel): Boolean = ch.kind != "live" && (ch.kind == "movie" || isEpisode(ch) || "/movie/" in ch.url || "/series/" in ch.url)

    private fun isEpisode(ch: Channel): Boolean = ch.kind != "live" && (ch.group == "Bölümler" || ch.group.endsWith(". Sezon") ||
        EPISODE_NAME.containsMatchIn(ch.name) || ch.url.contains("/series/"))

    // İzlemeye devam et (sahip 2026-12-19): film/bölümün kaldığı yer kaydedilir, yeniden açınca oradan sürer
    // Boş film (sahip 2026-12-19, Köstebek: çizgi 3 sn'de doluyordu): film/bölüm 2 dakikadan kısaysa sağlayıcıdaki dosya boştur;
    // yedek adres varsa o denenir, yoksa içerik her listeden kalıcı olarak kaldırılır ve oynatıcı kapanır
    private var emptyChecked = false
    private val confirmedFilmFailures=mutableSetOf<String>()
    private fun checkEmpty(): Boolean {
        if (emptyChecked) return false
        val p = player ?: return false
        val ch = channels.getOrNull(index) ?: return false
        val dur = p.duration
        if (dur == androidx.media3.common.C.TIME_UNSET || dur <= 0) return false
        emptyChecked = true
        if (ch.kind == "live" || p.isCurrentMediaItemLive || dur >= EMPTY_MS) return false
        if (!(ch.isVod || ch.kind == "movie" || isEpisode(ch))) return false
        val film=com.iptvplayer.app.data.FilmDisplayPolicy.isMovie(ch) && !isEpisode(ch)
        if(film && !com.iptvplayer.app.data.FilmDisplayPolicy.emptyFile(ch.runtime,dur))return false
        if(film)confirmedFilmFailures.add(ch.allUrls.getOrElse(altIndex){ch.url})
        if (altIndex + 1 < ch.allUrls.size) {
            altIndex++; emptyChecked = false
            showInfo("${ch.name}\nBu adreste film boş, yedek adres deneniyor…")
            p.stop(); p.clearMediaItems(); prepare(ch, forceHls = false)
            return true
        }
        val urls = (ch.allUrls + listOfNotNull(originOf[ch.url])).distinct()
        val hidden=!film||com.iptvplayer.app.data.FilmDisplayPolicy.terminal(confirmedFilmFailures,ch.allUrls)
        if(film){if(hidden)com.iptvplayer.app.ui.NoPoster.markFilmFailure(this,ch,originOf[ch.url])}
        else{com.iptvplayer.app.ui.NoPoster.markEmpty(this, urls);store.markFinished(ch.url)}
        handler.removeCallbacks(watchdog)
        p.stop()
        showInfo("${ch.name}\nBu film sağlayıcıda boş (yalnız ${dur / 1000} sn). ${if(hidden)"Gösterimden kaldırıldı; aramadan yeniden denenebilir."else "Yeniden denenebilir."}", sticky = true)
        handler.postDelayed({ if (!isFinishing) finish() }, 3500)
        return true
    }

    // ---- 3D yan yana (SBS) film (sahip 2026-12-19, Aquaman ekranda iki kez): adında 3D/SBS geçen ya da görüntünün iki yarısı
    // aynı çıkan filmde sol yarı tam ekrana yayılır; bulunan adres hatırlanır
    private var sbs = false
    private var sbsVotes = 0
    private var sbsMisses = 0
    private val sbsPrefs by lazy { getSharedPreferences("sbs", MODE_PRIVATE) }

    private fun applySbs(on: Boolean) {
        if (on && playerView.videoSurfaceView !is android.view.TextureView) {
            val pl = player ?: return
            val tv = layoutInflater.inflate(com.iptvplayer.app.R.layout.player_texture, null) as PlayerView
            tv.resizeMode = playerView.resizeMode
            val parent = playerView.parent as android.view.ViewGroup
            val at = parent.indexOfChild(playerView)
            parent.removeView(playerView)
            parent.addView(tv, at, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            PlayerView.switchTargetView(pl, playerView, tv)
            playerView = tv
        }
        sbs = on
        val v = playerView.videoSurfaceView ?: return
        v.pivotX = 0f
        v.scaleX = if (on) 2f else 1f
    }

    private fun startSbsCheck(ch: Channel) {
        handler.removeCallbacks(sbsCheck)
        sbsVotes = 0; sbsMisses = 0
        if (sbs) applySbs(false)
        if (ch.kind == "live") return
        val named = listOfNotNull(ch.name, ch.originalName, ch.group, ch.url).any { RX_3D.containsMatchIn(it) }
        if (named || sbsPrefs.getBoolean(ch.url, false)) { applySbs(true); return }
        handler.postDelayed(sbsCheck, 8_000)
    }

    /** Oynayan karenin sol ve sağ yarısı neredeyse aynıysa (3D yan yana) iki ölçümde onaylanınca düzeltilir. */
    private val sbsCheck = object : Runnable {
        override fun run() {
            if (android.os.Build.VERSION.SDK_INT < 24 || sbs || sbsVotes >= 2 || sbsMisses >= 3) return
            val p = player ?: return
            val sv = playerView.videoSurfaceView as? android.view.SurfaceView ?: return
            if (!p.isPlaying || p.videoSize.width <= 0) { handler.postDelayed(this, 10_000); return }
            val ch = channels.getOrNull(index) ?: return
            val bmp = android.graphics.Bitmap.createBitmap(64, 36, android.graphics.Bitmap.Config.ARGB_8888)
            runCatching {
                android.view.PixelCopy.request(sv, bmp, { r ->
                    if (r == android.view.PixelCopy.SUCCESS && channels.getOrNull(index) == ch) {
                        when (halvesAlike(bmp)) {
                            true -> sbsVotes++
                            false -> sbsMisses++
                            null -> {}
                        }
                        if (sbsVotes >= 2) { sbsPrefs.edit().putBoolean(ch.url, true).apply(); applySbs(true) }
                        else if (sbsMisses < 3) handler.postDelayed(this, 12_000)
                    }
                    bmp.recycle()
                }, handler)
            }
        }
    }

    private var lastSave = 0L
    /** Film açılana dek başlanacak konum (ms); film oynamaya başlayınca sıfırlanır. */
    private var pendingStart = 0L
    private fun savePosition() {
        val p = player ?: return
        val ch = channels.getOrNull(index) ?: return
        if (ch.kind == "live" || p.isCurrentMediaItemLive) return
        val dur = p.duration
        if (dur <= 0 || dur == androidx.media3.common.C.TIME_UNSET) return
        val pos = p.currentPosition
        lastSave = System.currentTimeMillis()
        if (p.playbackState == Player.STATE_ENDED || pos >= dur - minOf(60_000L, dur / 20)) store.markFinished(ch.url)
        else if (pos > 10_000) store.savePosition(ch.url, pos, dur)
    }

    private fun play(i: Int) {
        val n=channels.size
        if(n==0)return
        // Live channel scrolling retains its original wrap. VOD never wraps across an edge.
        val current=channels.getOrNull(index)
        if(current!=null&&isFilm(current)&&i !in channels.indices)return
        if(current!=null&&isFilm(current)&&(i==index-1&&!cs.hasPrev||i==index+1&&!cs.hasNext))return
        savePosition()
        index = ((i % n) + n) % n
        updateTitle()
        showControls()
        triedAsHls = false
        altIndex = 0
        accessRejected = false
        cs.error = null
        playGeneration++
        accountStatusJob?.cancel()
        handler.removeCallbacks(watchdog)
        resumeMs = 0
        emptyChecked = false
        confirmedFilmFailures.clear()
        retried = false
        reached = false
        reconnects = 0
        stuckSince = 0L
        lastPos = -1L
        // Önceki filmin sunucu bağlantısı hemen kapansın (sağlayıcı açık bağlantıyı tutunca film bir daha açılmıyordu)
        player?.stop(); player?.clearMediaItems()
        val cur = channels[index]
        startSbsCheck(cur)
        store.addRecentChannel(cur, if (isEpisode(cur)) runCatching { seriesOf?.invoke(cur) }.getOrNull() ?: store.recentSeries(cur.url) else null)
        // Kaldığı yer (sahip 2026-12-19 "baştan aldı"): ilk açılışta HLS denemesi / sunucu reddi gibi yeniden hazırlıklarda
        // konum kayboluyordu; film gerçekten oynayana dek her prepare aynı yerden başlatır
        pendingStart = if (cur.kind != "live") store.resumePosition(cur.url) else 0L
        prepare(cur, forceHls = false)
        if (pendingStart > 0) pendingStart.let { at ->
            val s = at / 1000
            showInfo("Kaldığın yerden: " + (if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)))
        }
        loadSuggestions()
    }

    private var suggestJob: Job? = null
    private fun loadSuggestions() {
        val ch = channels.getOrNull(index) ?: return
        suggestJob?.cancel()
        cs.suggest.items = emptyList()
        if (cs.live || ch.kind == "live") return
        suggestJob = lifecycleScope.launch {
            cs.suggest.items = withContext(Dispatchers.Default) { runCatching { suggest?.invoke(ch) }.getOrNull().orEmpty() }
        }
    }

    private val resolved = HashMap<String, String>()

    /** archive:// gibi sanal adresleri gerçek video adresine çevirir. */
    private suspend fun realUrl(ch: Channel): String {
        if (!ArchiveSource.isArchive(ch.url)) return ch.url
        resolved[ch.url]?.let { return it }
        return withContext(Dispatchers.IO) { ArchiveSource.resolve(ch.url) }.also { resolved[ch.url] = it }
    }

    private fun prepare(ch: Channel, forceHls: Boolean) {
        if (ArchiveSource.isArchive(ch.url) && resolved[ch.url] == null) {
            showInfo("${ch.name}\nFilm hazırlanıyor…", sticky = true)
            val target = index
            lifecycleScope.launch {
                try {
                    realUrl(ch)
                    if (index == target) {
                        prepare(ch, forceHls)
                        if (resumeAfterResolve > 0) player?.seekTo(resumeAfterResolve)
                        resumeAfterResolve = 0
                        handler.post(hideInfo)
                    }
                } catch (e: Exception) {
                    if(e is kotlinx.coroutines.CancellationException)throw e
                    if(index!=target)return@launch
                    if (e.message?.contains("video dosyası yok") == true && com.iptvplayer.app.data.FilmDisplayPolicy.isMovie(ch) && !isEpisode(ch)) com.iptvplayer.app.ui.NoPoster.markFilmFailure(this@PlayerActivity,ch,originOf[ch.url])
                    showError("Film açılamadı", e.message ?: "Adres alınamadı.")
                }
            }
            return
        }
        val currentUrl = ch.allUrls.getOrElse(altIndex) { ch.url }
        val playUrl = resolved[currentUrl] ?: currentUrl
        val p = player ?: return
        val headers = buildMap { ch.referrer?.let { put("Referer", it) } }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(if (XtreamSource.accountFromStreamUrl(playUrl) != null) XtreamSource.USER_AGENT else ch.userAgent ?: XtreamSource.USER_AGENT)
            .setAllowCrossProtocolRedirects(playUrl.startsWith("http://", true)) // HTTPS yayın şifresiz adrese düşürülmez
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setDefaultRequestProperties(headers)
        val item = MediaItem.Builder().setUri(playUrl).apply {
            if (forceHls || playUrl.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8)
        }.build()
        val policy = object : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(loadErrorInfo: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                val denied = generateSequence<Throwable>(loadErrorInfo.exception) { it.cause }
                    .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
                    .any { XtreamSource.isAccessDenied(it.responseCode) }
                return if (denied) androidx.media3.common.C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
            }
        }
        val source = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))
            .setLoadErrorHandlingPolicy(policy).createMediaSource(item)
        p.setMediaSource(source)
        p.prepare()
        if (!reached && pendingStart > 0) p.seekTo(pendingStart)
        p.play()
        armWatchdog()
    }

    // Takılma bekçisi (sahip 2026-12-12): film 20 sn içinde başlamazsa bağlantı kapatılıp bir kez yeniden denenir,
    // yine olmazsa nedeni ekrana yazılır
    private var retried = false
    private val watchdog = Runnable {
        val p = player ?: return@Runnable
        if (accessRejected) return@Runnable
        // 2026-12-19 (sahip: "asla donmasın"): açılmadan önce süre bilinmediği için her yayın "canlı" görünüyor ve bekçi hiç
        // çalışmıyordu; artık canlı kanalda da açılmayan yayın yeniden denenir
        if (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_ENDED) return@Runnable
        val ch = channels.getOrNull(index) ?: return@Runnable
        // Film bir kez açıldıysa ortadaki takılma "açılmadı" sayılmaz: kaldığı yerden yeniden bağlanılır (sahip 2026-12-18, film yarıda donuyordu)
        if (reached) {
            reconnect("Yayın takıldı, kaldığı yerden yeniden bağlanılıyor…")
            return@Runnable
        }
        if (!retried) {
            retried = true
            showInfo("${ch.name}\nSunucu yanıt vermiyor, yeniden deneniyor…")
            val pos = p.currentPosition
            p.stop(); p.clearMediaItems()
            prepare(ch, forceHls = triedAsHls)
            if (pos > 0) p.seekTo(pos)
        } else {
            p.stop()
            showError("Sunucu yanıt vermiyor", "İki deneme de 20 saniyede sonuç vermedi. Hesap başka yerde açıksa kapat, birkaç dakika sonra tekrar dene.")
        }
    }

    // ---- Donma koruması (sahip 2026-12-18): film yarıda takılır ya da görüntü donarsa kaldığı yerden yeniden bağlanır
    private var reached = false        // bu film en az bir kez oynamaya başladı
    private var reconnects = 0         // art arda yeniden bağlanma sayısı (film ilerleyince sıfırlanır)
    private var lastReconnectAt = 0L
    private var lastPos = -1L
    private var stuckSince = 0L

    private var bufferingSince = 0L

    /** Oynuyor görünüp konumu 12 sn ilerlemeyen yayın (görüntü donması) ya da açıldıktan sonra 15 sn (canlıda 10 sn)
     *  yüklemede kalan yayın kendiliğinden yeniden bağlanır; hiçbir zaman kalıcı olarak beklemede kalmaz (sahip 2026-12-19). */
    private fun checkStall(p: ExoPlayer) {
        val now = System.currentTimeMillis()
        if (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING && reached && !pausedForDub) {
            if (bufferingSince == 0L) bufferingSince = now
            else if (now - bufferingSince > (if (cs.live) 10_000 else 15_000)) {
                bufferingSince = 0L
                reconnect("Yayın takıldı, kaldığı yerden yeniden bağlanılıyor…")
            }
            stuckSince = 0L
            return
        }
        bufferingSince = 0L
        if (!p.playWhenReady || p.playbackState != Player.STATE_READY || pausedForDub) { stuckSince = 0L; return }
        val pos = p.currentPosition
        if (pos != lastPos) {
            lastPos = pos; stuckSince = 0L
            if (reconnects > 0 && now - lastReconnectAt > 60_000) reconnects = 0
            return
        }
        if (stuckSince == 0L) { stuckSince = now; return }
        if (now - stuckSince > 12_000) {
            stuckSince = 0L
            reconnect("Görüntü dondu, kaldığı yerden yeniden bağlanılıyor…")
        }
    }

    private fun reconnect(msg: String) {
        if (accessRejected) return
        val p = player ?: return
        val ch = channels.getOrNull(index) ?: return
        // Art arda denemeler hızlıyken ilk 6'sı hemen, sonra 30 sn arayla sürer: yayın kalıcı olarak donuk kalmaz
        if (reconnects >= MAX_RECONNECTS && System.currentTimeMillis() - lastReconnectAt < 30_000) { armWatchdog(); return }
        reconnects++
        lastReconnectAt = System.currentTimeMillis()
        val pos = if (cs.live) 0L else maxOf(p.currentPosition, lastPos, 0L)
        showInfo("${ch.name}\n$msg" + if (reconnects <= MAX_RECONNECTS) " ($reconnects/$MAX_RECONNECTS)" else "")
        p.stop(); p.clearMediaItems()
        prepare(ch, forceHls = triedAsHls)
        if (pos > 0) p.seekTo(pos)
    }

    private fun armWatchdog() {
        handler.removeCallbacks(watchdog)
        if (!accessRejected) handler.postDelayed(watchdog, 20_000)
    }

    /** Hata kodunun Türkçe nedeni (TV'de yalnız "ERROR_CODE…" görünüyordu). */
    private fun httpCode(e: PlaybackException): Int =
        generateSequence(e.cause) { it.cause }.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()?.responseCode ?: 0

    private fun isReject(code: Int) = XtreamSource.isAccessDenied(code) || code in 500..599

    private fun explainError(e: PlaybackException): String {
        val http = httpCode(e)
        val ssl = generateSequence(e.cause) { it.cause }.any { it is javax.net.ssl.SSLException }
        return when {
            XtreamSource.isAccessDenied(http) -> "Sunucu bu yayını reddetti."
            http == 404 || http == 410 -> "Bu yayın sunucuda artık yok."
            http > 0 -> "Sunucuda bir sorun var. Birkaç dakika sonra tekrar dene."
            ssl -> "Güvenli bağlantı kurulamadı (cihazın Android sürümü eski olabilir)."
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED || e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Sunucuya bağlanılamadı. İnternet bağlantını kontrol et."
            e.errorCode in 4000..4999 -> "Bu cihaz filmin görüntü/ses biçimini çözemiyor."
            e.errorCode in 3000..3999 -> "Yayın biçimi okunamadı."
            else -> "Bilinmeyen hata."
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val p = player ?: return
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            val ch = channels[index]
            val cur = ch.allUrls.getOrElse(altIndex) { ch.url }
            // Film oynarken kopan bağlantı (sahip 2026-12-18): baştan "HLS mi?" denemesi ya da bozuk sayma yok,
            // 2 sn sonra kaldığı yerden yeniden bağlanılır
            if (reached && !isReject(httpCode(error)) && error.errorCode in 1000..3999 && reconnects < MAX_RECONNECTS) {
                handler.removeCallbacks(watchdog)
                handler.postDelayed({ if (player != null && channels.getOrNull(index) == ch) reconnect("Bağlantı koptu, kaldığı yerden yeniden bağlanılıyor…") }, 2000)
                return
            }
            // Uzantısı olmayan adresler çoğu zaman HLS'dir: bir de öyle dene
            if (!triedAsHls && !isReject(httpCode(error)) && !ArchiveSource.isArchive(cur) && !cur.contains(".m3u8", ignoreCase = true)) {
                triedAsHls = true
                prepare(ch, forceHls = true)
                return
            }
            val code = httpCode(error)
            if (XtreamSource.isAccessDenied(code)) {
                // Stop on the provider's explicit denial. No player-identity
                // rotation, authentication replay, alternate stream or watchdog retry.
                accessRejected = true
                handler.removeCallbacks(watchdog)
                handler.removeCallbacks(hideInfo)
                val generation = playGeneration
                val codeText = "Hata kodu: HTTP $code"
                showError("Yayın açılamadı", "Sunucu yayını reddetti. Nedeni sunucuya soruluyor…", codeText)
                accountStatusJob?.cancel()
                accountStatusJob = lifecycleScope.launch {
                    val (title, detail) = withContext(Dispatchers.IO) {
                        // Xtream adresi değilse hesap sorulamaz: "eski hesap" denmez
                        val known = XtreamSource.accountFromStreamUrl(cur) != null
                        XtreamSource.explainDenial(if (known) XtreamSource.accountInfo(cur) else null, store.accountNameOf(cur))
                    }
                    if (player != null && playGeneration == generation && accessRejected) showError(title, detail, codeText)
                }
                return
            }
            // Bu adres bozuk: işaretle, sıradaki yedek yayına geç (sunucu reddi bozukluk sayılmaz)
            val film=com.iptvplayer.app.data.FilmDisplayPolicy.isMovie(ch)&&!isEpisode(ch)
            val definitive=!dubMode && film && com.iptvplayer.app.data.FilmDisplayPolicy.definitive(code,error.errorCode)
            if(definitive)confirmedFilmFailures.add(cur)
            if (!film&&!dubMode && !isReject(code)) store.markBroken(cur, true)
            if (altIndex + 1 < ch.allUrls.size) {
                altIndex++
                triedAsHls = false
                showInfo("${ch.name}\nYedek yayın deneniyor (${altIndex + 1}/${ch.allUrls.size})…")
                prepare(ch, forceHls = false)
                return
            }
            if(definitive && com.iptvplayer.app.data.FilmDisplayPolicy.terminal(confirmedFilmFailures,ch.allUrls))
                com.iptvplayer.app.ui.NoPoster.markFilmFailure(this@PlayerActivity,ch,originOf[ch.url])
            showError("Yayın açılamadı", explainError(error), "Hata kodu: " + if (code > 0) "HTTP $code" else error.errorCodeName.removePrefix("ERROR_CODE_"))
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_BUFFERING) armWatchdog()
            if (state == Player.STATE_READY) {
                cs.error = null
                if (checkEmpty()) return
                reached = true
                pendingStart = 0L
                retried = false
                handler.removeCallbacks(watchdog)
                handler.postDelayed(hideInfo, 2500)
                // Açıldı: daha önce bozuk işaretlendiyse temizle
                channels.getOrNull(index)?.allUrls?.getOrNull(altIndex)?.let { if (store.isBroken(it)) store.markBroken(it, false) }
            }
        }
    }

    private var pendingSwitch = -1
    private var pendingAt = 0L
    private fun confirmSwitch(target: Int) {
        val now = System.currentTimeMillis()
        if (cs.live || (pendingSwitch == target && now - pendingAt < 3000)) { pendingSwitch = -1; play(target); return }
        pendingSwitch = target; pendingAt = now
        showInfo((if (target > index) "Sonraki film: " else "Önceki film: ") + channels[target].name + "\nGeçmek için tekrar bas")
    }

    /** Açılamayan yayın: kontrollerin yerine tek, sade hata ekranı (sahip 2026-12-24: yazılar başlığın ve çubuğun üstüne biniyordu). */
    private fun showError(title: String, detail: String, code: String = "") {
        handler.removeCallbacks(watchdog)
        handler.removeCallbacks(hideInfo)
        info.visibility = View.GONE
        cs.error = PlayError(title, detail, code)
        cs.epOpen = false
        cs.locked = false
        cs.visible = true
        controlsView.requestFocus()
    }

    private fun showInfo(text: String, sticky: Boolean = false) {
        handler.removeCallbacks(hideInfo)
        info.text = text
        info.visibility = View.VISIBLE
        if (!sticky) handler.postDelayed(hideInfo, 4000)
    }

    // Netflix gibi (sahip 2026-12-19): film durmuşken 30 dk tuşa basılmazsa uygulama kapanır; oynarken kapanmaz
    private val idle by lazy {
        com.iptvplayer.app.IdleExit.Watcher(this) { player?.let { it.isPlaying || (it.playWhenReady && it.playbackState == Player.STATE_BUFFERING) } == true }
    }
    override fun onResume() { super.onResume(); com.fk.playpresence.FkPlayPresence.foreground(true); com.iptvplayer.app.IdleExit.touch(); idle.resume(); com.iptvplayer.app.FreezeWatch.foreground = true }
    override fun onPause() { com.fk.playpresence.FkPlayPresence.foreground(false); idle.pause(); com.iptvplayer.app.FreezeWatch.foreground = false; super.onPause() }
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean { com.iptvplayer.app.IdleExit.touch(); return super.dispatchGenericMotionEvent(ev) }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        com.iptvplayer.app.IdleExit.touch()
        // Geri: oynatıcıdan doğrudan çık (sahip 2026-12-19: geri, öneri şeridindeyken Hız düğmesini seçiyordu; artık her zaman çıkar,
        // kaldığı yer onStop'ta kaydedilir)
        if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            // Bölüm listesi açıksa geri önce listeyi kapatır (sahip 2026-12-20)
            if (cs.epOpen) { if (event.action == KeyEvent.ACTION_UP) { cs.epOpen = false; showControls(Zone.BOTTOM) }; return true }
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) { savePosition(); finish() }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> if (!dubMode) { play(index + 1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> if (!dubMode) { play(index - 1); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> { actions.playPause(); showControls(); return true }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { actions.seekBy(10_000); return true }
                KeyEvent.KEYCODE_MEDIA_REWIND -> { actions.seekBy(-10_000); return true }
            }
            if (!cs.visible) {
                when (event.keyCode) {
                    // Kontroller kapalıyken: sağ/sol 10 sn (Netflix gibi), yukarı/aşağı canlıda kanal değiştirir
                    KeyEvent.KEYCODE_DPAD_LEFT -> { actions.seekBy(-10_000); return true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { actions.seekBy(10_000); return true }
                    KeyEvent.KEYCODE_DPAD_UP -> { if (cs.live && !dubMode) play(index + 1) else showControls(); return true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        // Film izlerken aşağı (sahip 2026-12-18): Hız seçili gelir, 3 kez sağ → Sonraki, bir daha aşağı → öneriler
                        if (cs.live && !dubMode) play(index - 1)
                        else showControls(Zone.BOTTOM)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> { showControls(); return true }
                }
            } else {
                cs.touch()

            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        com.iptvplayer.app.IdleExit.touch()
        if (::gestures.isInitialized && gestures.onTouchEvent(ev)) return true
        return super.dispatchTouchEvent(ev)
    }

    companion object {
        private const val KEY_INDEX = "index"
        private const val KEY_POS = "pos"
        private const val EXTRA_DUB = "dub"
        // Kanal listesi Intent'e sığmayacak kadar büyük olabilir; bellekte tutulur.
        private var queue: List<Channel> = emptyList()
        private var startIndex = 0

        /** Aynı filmin bizim IPTV'deki kaydı (MainViewModel kurar). */
        @Volatile var iptvMatch: ((Channel) -> Channel?)? = null
        /** Önerilen videolar (MainViewModel kurar; arka iş parçacığında çağrılır). */
        @Volatile var suggest: ((Channel) -> List<Pair<String, List<Channel>>>)? = null
        /** Bölümün ait olduğu dizinin bütün bölümleri, sırayla (MainViewModel kurar). */
        @Volatile var episodeList: ((Channel) -> List<Channel>?)? = null
        /** Bölümün dizisi (MainViewModel kurar): İzlemeye devam et kartında dizi adı ve afişi. */
        @Volatile var seriesOf: ((Channel) -> Channel?)? = null
        private const val MAX_RECONNECTS = 6
        private const val EMPTY_MS = 120_000L
        private val RX_3D = Regex("(?i)(?<![a-z0-9])(3d|h-?sbs|half[- ]?sbs|sbs)(?![a-z0-9])")

        /** Sol ve sağ yarı aynı mı (3D yan yana)? Karanlık/düz karede karar verilmez (null). */
        internal fun halvesAlike(bmp: android.graphics.Bitmap): Boolean? {
            val w = bmp.width / 2; val h = bmp.height
            fun lum(x: Int, y: Int): Int { val c = bmp.getPixel(x, y); return ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10 }
            var sum = 0.0; var sum2 = 0.0; var diff = 0.0; var n = 0
            for (y in 0 until h) for (x in 0 until w) {
                val a = lum(x, y); val b = lum(x + w, y)
                sum += a; sum2 += a.toDouble() * a; diff += abs(a - b); n++
            }
            val mean = sum / n
            val std = kotlin.math.sqrt((sum2 / n - mean * mean).coerceAtLeast(0.0))
            if (std < 14) return null
            return diff / n < std * 0.3
        }
        /** IPTV kaydının yerine geçtiği katalog kaydı (boş çıkarsa ikisi de gizlenir). */
        private val originOf = java.util.concurrent.ConcurrentHashMap<String, String>()
        private val EPISODE_NAME = Regex("(?i)^\\d+\\.\\s*Bölüm|\\bS\\d{1,2}\\s*E\\d{1,4}\\b")

        fun start(context: Context, list0: List<Channel>, index: Int, dub: Boolean = false) {
            // Sahip 2026-12-15: film bizim IPTV'de varsa YouTube'a/platforma gitmeden IPTV'den açılır; yalnız bizde olmayan YouTube'dan
            var list = list0
            list.getOrNull(index)?.takeIf { YoutubeSource.isYoutube(it.url) || com.iptvplayer.app.data.StreamSource.isStream(it.url) || FreeSource.isFree(it.url) }
                ?.let { c -> runCatching { iptvMatch?.invoke(c) }.getOrNull() }
                ?.let { own -> originOf[own.url] = list[index].url; list = list.toMutableList().also { it[index] = own } }
            // YouTube filmleri YouTube'un kendi oynatıcısında açılır
            list.getOrNull(index)?.takeIf { YoutubeSource.isYoutube(it.url) }?.let {
                PlaylistStore(context).addRecentChannel(it)
                YoutubePlayerActivity.start(context, it); return
            }
            // Netflix / HBO Max: platformun kendi uygulamasında açılır (DRM; üyelik sahibinde)
            list.getOrNull(index)?.takeIf { com.iptvplayer.app.data.StreamSource.isStream(it.url) }?.let {
                // Ayarlarda "Başka siteye yönlendiren filmler" kapalıysa asla yönlendirme yok (sahip 2026-12-14)
                if (!PlaylistStore(context).redirectCatalog()) {
                    android.widget.Toast.makeText(context, "Bu film IPTV hesabında yok, uygulama içinde oynatılamıyor.", android.widget.Toast.LENGTH_LONG).show()
                    return
                }
                PlaylistStore(context).addRecentChannel(it)
                if (!com.iptvplayer.app.data.StreamSource.open(context, it))
                    android.widget.Toast.makeText(context, "${it.platforms} uygulaması bu cihazda kurulu değil.", android.widget.Toast.LENGTH_LONG).show()
                return
            }
            // Ücretsiz platform filmleri (Filmzie, JustWatch TV…) yayın hakkı olan platformda açılır
            list.getOrNull(index)?.takeIf { FreeSource.isFree(it.url) }?.let {
                // dış siteye yönlendirme yok (sahip 2026-12-03)
                android.widget.Toast.makeText(context, "Bu film uygulama içinde oynatılamıyor.", android.widget.Toast.LENGTH_LONG).show()
                return
            }
            queue = list
            startIndex = index
            context.startActivity(Intent(context, PlayerActivity::class.java).putExtra(EXTRA_DUB, dub))
        }
    }
}
