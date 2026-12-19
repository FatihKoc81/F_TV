package com.iptvplayer.app.player

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.YoutubeSource

/**
 * YouTube filmlerini uygulamanın içinde, YouTube'un resmi gömülü oynatıcısıyla (IFrame API) oynatır.
 * Çift dokunma / kumanda sağ-sol: 15 sn. Gömülemezse YouTube uygulamasına geçer.
 */
class YoutubePlayerActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var seekHint: TextView
    private var videoId = ""
    private val sg = SuggestState()
    private lateinit var sgView: androidx.compose.ui.platform.ComposeView
    @Volatile private var ytPlaying = true
    private val idle by lazy { com.iptvplayer.app.IdleExit.Watcher(this) { ytPlaying } }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        videoId = intent.getStringExtra(EXTRA_ID) ?: run { finish(); return }

        web = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                // Oynatıcı dışındaki bağlantılar (YouTube logosu vb.) YouTube uygulamasında açılsın
                override fun shouldOverrideUrlLoading(view: WebView, req: android.webkit.WebResourceRequest): Boolean {
                    if (req.isForMainFrame) return true   // dışarı (YouTube'a) gitmez
                    return false
                }
            }
            addJavascriptInterface(Bridge(), "Android")
            keepScreenOn = true
        }
        seekHint = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            setBackgroundColor(0x99000000.toInt())
            setPadding(36, 18, 36, 18)
            visibility = View.GONE
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(seekHint, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.CENTER))
        }
        // Önerilen videolar (sahip 2026-12-16, YouTube gibi): aşağı → şerit görünür, tekrar aşağı → seçilir
        sgView = androidx.compose.ui.platform.ComposeView(this).apply {
            isFocusable = false
            setContent {
                com.iptvplayer.app.ui.IptvTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                        SuggestionPanel(sg, onPlay = { c -> sg.hide(); PlayerActivity.start(this@YoutubePlayerActivity, listOf(c), 0); finish() },
                            onExit = { closeSuggestions() },
                            modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter))
                    }
                }
            }
        }
        root.addView(sgView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        // Çift dokunma: sol yarı geri, sağ yarı ileri (dokunuş oynatıcıya da geçer)
        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                seek(if (e.x < web.width / 2f) -15 else 15); return true
            }
        })
        web.setOnTouchListener { _, ev -> gestures.onTouchEvent(ev); false }

        // Yönlendiren adres (Referer) gerekli; yoksa YouTube gömülü oynatmayı reddediyor
        web.loadDataWithBaseURL("https://f-iptv.app/", html(videoId), "text/html", "utf-8", null)
        current?.let { c ->
            lifecycleScope.launch {
                sg.items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    runCatching { PlayerActivity.suggest?.invoke(c) }.getOrNull().orEmpty()
                }
            }
        }
    }

    private fun closeSuggestions() {
        sg.hide()
        sgView.isFocusable = false
        sgView.clearFocus()
        web.requestFocus()
    }

    private fun html(id: String) = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{position:absolute;inset:0;width:100%;height:100%}</style>
</head><body><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
var player;
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{videoId:'$id',playerVars:{autoplay:1,playsinline:1,rel:0,modestbranding:1,fs:0,controls:1,
    origin:'https://f-iptv.app',widget_referrer:'https://f-iptv.app'},
    events:{onReady:function(e){e.target.playVideo()},
            onStateChange:function(e){Android.onState(e.data)},
            onError:function(e){Android.onError(e.data)}}});
}
function seekBy(s){ if(player&&player.getCurrentTime){ player.seekTo(Math.max(0,player.getCurrentTime()+s),true); } }
function toggle(){ if(!player)return; if(player.getPlayerState()==1) player.pauseVideo(); else player.playVideo(); }
</script></body></html>
""".trimIndent()

    private fun seek(sec: Int) {
        web.evaluateJavascript("seekBy($sec)", null)
        seekHint.text = if (sec < 0) "◀◀  ${-sec} saniye" else "${sec} saniye  ▶▶"
        seekHint.visibility = View.VISIBLE
        seekHint.removeCallbacks(hide)
        seekHint.postDelayed(hide, 800)
    }

    private val hide = Runnable { seekHint.visibility = View.GONE }

    private fun openInYoutubeApp() {
        YoutubeSource.open(this, Channel(name = "", url = YoutubeSource.SCHEME + videoId))
        finish()
    }

    inner class Bridge {
        /** YouTube durum kodu: 1 oynuyor, 3 yükleniyor; diğerleri durmuş (30 dk kapanma sayacı işler). */
        @JavascriptInterface
        fun onState(state: Int) { ytPlaying = state == 1 || state == 3 }

        @JavascriptInterface
        fun onError(code: Int) {
            runOnUiThread {
                // 101/150/152/153: sahibi gömülü oynatmaya izin vermiyor ya da yapılandırma hatası
                // dışarı yönlendirme yok (sahip 2026-12-03): gömülemeyen video bozuk sayılır, listeden düşer
                com.iptvplayer.app.data.PlaylistStore(this@YoutubePlayerActivity).markBroken(YoutubeSource.SCHEME + videoId, true)
                Toast.makeText(this@YoutubePlayerActivity, "Bu film uygulama içinde oynatılamıyor; listeden kaldırıldı.", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        com.iptvplayer.app.IdleExit.touch()
        if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (sg.shown) { if (event.action == KeyEvent.ACTION_UP) closeSuggestions(); return true }
            if (event.action == KeyEvent.ACTION_UP) finish()
            return true
        }
        // Şeritteyken tuşlar önerilere gider (sağ/sol seç, OK aç, yukarı çık)
        if (sg.focused) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && sg.items.isNotEmpty()) {
            if (!sg.shown) sg.shown = true
            else { sgView.isFocusable = true; sgView.requestFocus(); sg.enter() }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DPAD_UP && sg.shown) { closeSuggestions(); return true }
        if (event.action == KeyEvent.ACTION_DOWN) when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { seek(-15); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seek(15); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> { web.evaluateJavascript("toggle()", null); return true }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() { idle.pause(); com.iptvplayer.app.FreezeWatch.foreground = false; super.onPause(); web.onPause() }
    override fun onResume() { super.onResume(); web.onResume(); com.iptvplayer.app.IdleExit.touch(); idle.resume(); com.iptvplayer.app.FreezeWatch.foreground = true }
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean { com.iptvplayer.app.IdleExit.touch(); return super.dispatchTouchEvent(ev) }
    override fun onDestroy() {
        if (::web.isInitialized) { web.loadUrl("about:blank"); web.destroy() }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_ID = "id"
        /** Açılan YouTube filmi (öneriler için). */
        private var current: Channel? = null
        fun start(context: Context, c: Channel) {
            current = c
            context.startActivity(Intent(context, YoutubePlayerActivity::class.java)
                .putExtra(EXTRA_ID, c.url.removePrefix(YoutubeSource.SCHEME)))
        }
    }
}
