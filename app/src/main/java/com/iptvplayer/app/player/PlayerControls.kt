package com.iptvplayer.app.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Recommend
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iptvplayer.app.ui.tvCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Açılamayan yayın: ne oldu, ne yapılabilir, küçük yazıyla hata kodu. */
data class PlayError(val title: String, val detail: String, val code: String = "")

/** Oynatıcı ekranının durumu (aktivite günceller, arayüz okur). */
class ControlsState {
    var visible by mutableStateOf(true)
    /** Doluysa kontrollerin yerine hata ekranı çizilir */
    var error by mutableStateOf<PlayError?>(null)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var live by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var title by mutableStateOf("")
    var subtitle by mutableStateOf("")
    var chips by mutableStateOf<List<String>>(emptyList())
    var hasPrev by mutableStateOf(false)
    var hasNext by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f)
    var zoom by mutableStateOf(false)
    var locked by mutableStateOf(false)
    var rating by mutableStateOf(0)
    var brightness by mutableFloatStateOf(0.5f)
    /** Çift dokunma geri bildirimi: -1 sol, 1 sağ, 0 yok */
    var seekSide by mutableStateOf(0)
    var seekText by mutableStateOf("")
    var seekTick by mutableLongStateOf(0L)
    var lastInteraction by mutableLongStateOf(System.currentTimeMillis())
    /** Önerilen videolar şeridi (YouTube gibi, sahip 2026-12-16) */
    val suggest = SuggestState()
    /** Dizi bölümü oynuyor: sağ altta her zaman "Sonraki bölüm" (sahip 2026-12-18) */
    var isEpisode by mutableStateOf(false)
    /** "Sonraki bölüm" basılı tutulunca yukarı açılan bölüm listesi (sahip 2026-12-20): (ad, sezon) */
    var epOpen by mutableStateOf(false)
    var epItems by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var epCurrent by mutableStateOf(0)
    /** Kumanda seçicisinin gideceği bölge; her istekte sayaç artar */
    var focusZone by mutableStateOf(Zone.MID)
    var focusTick by mutableStateOf(0)
    fun focus(z: Zone) { focusZone = z; focusTick++ }
    fun touch() { lastInteraction = System.currentTimeMillis() }
}

/** Oynatıcıdaki kumanda bölgeleri, yukarıdan aşağı: üst satır, orta düğmeler, ilerleme çubuğu, alt seçenekler (sonra öneriler). */
enum class Zone { TOP, MID, SEEK, BOTTOM }

interface ControlsActions {
    fun playPause()
    fun seekBy(ms: Long)
    fun seekTo(ms: Long)
    fun prev()
    fun next()
    fun cycleSpeed()
    fun toggleZoom()
    fun back()
    fun rate(r: Int)
    fun tracks()
    fun settings() {}
    fun setBrightness(f: Float)
    fun playSuggestion(c: com.iptvplayer.app.data.Channel) {}
    fun episodes() {}
    fun playEpisode(i: Int) {}
    fun retry() {}
}

private fun fmt(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** Seçiciyi düğmeye taşır; düğme henüz ekrana gelmediyse birkaç kare bekleyip seçici gerçekten oraya geçene dek yeniden dener
 *  (TV'de ilk istek boşa gidiyor, seçici en üstteki düğmelere düşüyordu). */
private suspend fun FocusRequester.focusSoon(done: () -> Boolean) {
    repeat(10) {
        runCatching { requestFocus() }
        androidx.compose.runtime.withFrameNanos { }
        if (done()) return
    }
}

@Composable
fun PlayerControls(st: ControlsState, act: ControlsActions) {
    st.error?.let { ErrorScreen(st, it, act); return }
    val playFocus = remember { FocusRequester() }
    val topFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val bottomReqs = remember { List(5) { FocusRequester() } }
    // Kumanda (sahip 2026-12-18): yukarı/aşağı bölgeler arasında, sağ/sol bölgenin içinde gezer.
    // Film izlerken aşağı → Hız seçili, 3 kez sağ → Sonraki, bir daha aşağı → önerilen filmler.
    var zone by remember { mutableStateOf(Zone.MID) }
    var bottomIdx by remember { mutableStateOf(0) }
    // Aşağı tuşu (sahip 2026-12-20): film de dizi de olsa tek basışta Hız seçili gelir, öneriler altta görünür ama seçilmez
    val speedIdx = if(st.live)2 else 1
    val bottomSlots=if(st.live)listOfNotNull(2,3,4.takeIf{st.hasNext})else
        listOfNotNull(0.takeIf{st.hasPrev},1,2,3,4.takeIf{st.hasNext})
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun go(z: Zone, i: Int = bottomIdx) {
        val target=if(i in bottomSlots)i else speedIdx
        if(z==Zone.BOTTOM)bottomIdx=target
        val req = when (z) { Zone.TOP -> topFocus; Zone.MID -> playFocus; Zone.SEEK -> seekFocus; Zone.BOTTOM -> bottomReqs[target] }
        scope.launch { req.focusSoon { zone == z && (z != Zone.BOTTOM || bottomIdx == target) } }
    }
    LaunchedEffect(bottomSlots){
        if(zone==Zone.BOTTOM&&bottomIdx !in bottomSlots){bottomIdx=speedIdx;go(Zone.BOTTOM,speedIdx)}
    }

    // Oynarken 4 sn dokunulmazsa gizle
    LaunchedEffect(st.visible, st.lastInteraction, st.playing, st.suggest.focused, st.epOpen) {
        if (st.visible && st.playing && !st.suggest.focused && !st.epOpen) {
            delay(4000)
            if (System.currentTimeMillis() - st.lastInteraction >= 3900) st.visible = false
        }
    }
    LaunchedEffect(st.seekTick) { if (st.seekSide != 0) { delay(700); st.seekSide = 0 } }
    LaunchedEffect(st.visible, st.focusTick) {
        if (st.visible) {
            if (st.focusZone == Zone.BOTTOM) bottomIdx = speedIdx
            go(st.focusZone, bottomIdx)
        } else st.suggest.hide()
    }
    // Öneriler yalnız alt seçenekler ya da şerit seçiliyken görünür (yukarı çıkınca film yeniden tam görünür)
    LaunchedEffect(zone, st.suggest.focused) {
        if (st.suggest.focused) return@LaunchedEffect
        if (zone == Zone.BOTTOM) { if (!st.live && st.suggest.items.isNotEmpty()) st.suggest.shown = true }
        else st.suggest.hide()
    }
    val suggestShift by androidx.compose.animation.core.animateFloatAsState(if (st.visible && st.suggest.shown && st.suggest.items.isNotEmpty()) 1f else 0f, label = "sg")

    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(
                onTap = { st.visible = !st.visible; st.touch() },
                onDoubleTap = { o ->
                    if (!st.live && !st.locked) {
                        if (o.x < size.width / 2f) act.seekBy(-10_000) else act.seekBy(10_000)
                    }
                },
            )
        }
    ) {
        val tv = maxWidth >= 720.dp

        // Çift dokunma göstergesi (sol / sağ yarım daire)
        if (st.seekSide != 0) {
            Box(
                Modifier.fillMaxHeight().width(maxWidth * 0.38f)
                    .align(if (st.seekSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .clip(if (st.seekSide < 0) RoundedCornerShape(topEnd = 400.dp, bottomEnd = 400.dp) else RoundedCornerShape(topStart = 400.dp, bottomStart = 400.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (st.seekSide < 0) "◀◀◀" else "▶▶▶", color = Color.White, fontSize = 18.sp)
                    Text(st.seekText, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (st.buffering) CircularProgressIndicator(Modifier.align(Alignment.Center).size(56.dp), color = Color.White, strokeWidth = 4.dp)

        AnimatedVisibility(st.visible && !st.locked, enter = fadeIn(), exit = fadeOut()) {
            // Sahibin örneği (2026-12-15, Netflix oynatıcısı birebir): yerleşim ekran yüksekliğine oranlı (örnek 2000×900 px);
            // üstte geri + ad, ortada üç puan düğmesi, sağda kilit; solda parlaklık simgesi %30, çubuk %38-66;
            // ortada 10 sn geri (%28) / duraklat / 10 sn ileri (%72); ilerleme çubuğu %85, en altta seçenekler %93,5 (sahip 2026-12-15: "biraz aşağı")
            BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
                    // Öneriler açıkken kontroller yalnız şeridin yüksekliği kadar yukarı kayar (sahip 2026-12-18: "çok boşluk var")
                    translationY = -suggestShift * (suggestPanelHeight(maxWidth, maxHeight).toPx() - size.height * 0.02f).coerceAtLeast(0f)
                }.background(Color.Black.copy(alpha = 0.55f))
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown || st.suggest.focused || st.epOpen) return@onPreviewKeyEvent false
                    st.touch()
                    when (e.key) {
                        Key.DirectionUp -> {
                            when (zone) {
                                Zone.TOP -> {}
                                Zone.MID -> go(Zone.TOP)
                                Zone.SEEK -> go(Zone.MID)
                                Zone.BOTTOM -> go(if (st.live) Zone.MID else Zone.SEEK)
                            }; true
                        }
                        Key.DirectionDown -> {
                            when (zone) {
                                Zone.TOP -> go(Zone.MID)
                                Zone.MID, Zone.SEEK -> { bottomIdx = speedIdx; go(Zone.BOTTOM, speedIdx) }
                                // Basılı tutunca (tekrarlanan tuş) önerilere kendiliğinden geçmesin
                                Zone.BOTTOM -> if (e.nativeKeyEvent.repeatCount == 0 && !st.live && st.suggest.items.isNotEmpty()) st.suggest.enter()
                            }; true
                        }
                        Key.DirectionLeft, Key.DirectionRight -> if (zone == Zone.BOTTOM) {
                            val current=bottomSlots.indexOf(bottomIdx).takeIf{it>=0}?:bottomSlots.indexOf(speedIdx)
                            val n=bottomSlots[(current+if(e.key==Key.DirectionRight)1 else -1).coerceIn(0,bottomSlots.lastIndex)]
                            if(n!=bottomIdx){bottomIdx=n;go(Zone.BOTTOM,n)}
                            true
                        } else false
                        else -> false
                    }
                }) {
                val u = maxHeight / 900f
                val w = maxWidth
                val H = maxHeight
                val density = androidx.compose.ui.platform.LocalDensity.current
                fun px(v: Float) = u * v
                // TV (sahip 2026-12-15: "durdur, ileri geri ve beğenme düğmeleri çok büyük"): orta düğmeler %70, beğenme %62
                val tvUi = (androidx.compose.ui.platform.LocalContext.current.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
                    android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
                fun mid(v: Float) = px(v) * (if (tvUi) 0.7f else 1f)
                fun rt(v: Float) = px(v) * (if (tvUi) 0.62f else 1f)
                fun fs(v: Float) = with(density) { (u * v).toSp() }
                // Üst satır
                Box(Modifier.fillMaxWidth().height(px(170f)).onFocusChanged { if (it.hasFocus) zone = Zone.TOP }) {
                    Box(Modifier.align(Alignment.CenterStart).offset(x = px(30f)).focusRequester(topFocus).tvCard(outline = false, shape = CircleShape) { act.back() }.padding(px(14f))) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = Color.White, modifier = Modifier.size(px(52f)))
                    }
                    Text(st.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = fs(40f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterStart).offset(x = px(152f)).width(if (st.live) w * 0.6f else w * 0.5f - px(380f)))
                    if (!st.live) Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(rt(38f))) {
                        listOf(0 to "Bana göre değil", 1 to "Beğendim", 2 to "Çok beğendim").forEach { (i, d) ->
                            val on = st.rating == i + 1
                            Box(Modifier.size(rt(112f)).tvCard(outline = false, shape = CircleShape) { act.rate(if (on) 0 else i + 1); st.touch() }
                                .background(if (on) Color.White else Color(0xFF333333)), contentAlignment = Alignment.Center) {
                                val tint = if (on) Color.Black else Color.White
                                when (i) {
                                    0 -> Icon(Icons.Outlined.ThumbDown, d, tint = tint, modifier = Modifier.size(rt(54f)))
                                    1 -> Icon(Icons.Outlined.ThumbUp, d, tint = tint, modifier = Modifier.size(rt(54f)))
                                    else -> Box(Modifier.size(rt(64f))) {
                                        Icon(Icons.Outlined.ThumbUp, d, tint = tint, modifier = Modifier.size(rt(44f)).align(Alignment.BottomStart))
                                        Icon(Icons.Outlined.ThumbUp, null, tint = tint, modifier = Modifier.size(rt(44f)).align(Alignment.TopEnd))
                                    }
                                }
                            }
                        }
                    }
                    Box(Modifier.align(Alignment.CenterEnd).offset(x = -px(30f)).tvCard(outline = false, shape = CircleShape) { st.locked = true; st.touch() }.padding(px(14f))) {
                        Icon(Icons.Outlined.LockOpen, "Ekranı kilitle", tint = Color.White, modifier = Modifier.size(px(56f)))
                    }
                }
                // Sol: parlaklık
                Icon(Icons.Outlined.LightMode, "Parlaklık", tint = Color.White,
                    modifier = Modifier.offset(x = px(82f) - px(30f), y = px(276f) - px(30f)).size(px(60f)))
                Box(Modifier.offset(x = px(82f) - px(24f), y = px(340f)).width(px(48f)).height(px(260f))
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { ch, _ -> act.setBrightness(1f - (ch.position.y / size.height).coerceIn(0f, 1f)); st.touch() }
                    }
                    .pointerInput(Unit) { detectTapGestures { o -> act.setBrightness(1f - (o.y / size.height).coerceIn(0f, 1f)); st.touch() } },
                    contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.width(px(12f)).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
                    Box(Modifier.width(px(12f)).fillMaxHeight(st.brightness.coerceIn(0.02f, 1f)).clip(CircleShape).background(Color.White))
                }
                // Orta: 10 sn geri / duraklat / 10 sn ileri
                if (!st.live) Box(Modifier.offset(x = w * 0.282f - mid(60f), y = H * 0.5f - mid(60f)).size(mid(120f))
                    .onFocusChanged { if (it.isFocused) zone = Zone.MID }
                    .tvCard(outline = false, shape = CircleShape) { act.seekBy(-10_000); st.touch() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Replay10, "10 saniye geri", tint = Color.White, modifier = Modifier.size(mid(104f)))
                }
                Box(Modifier.offset(x = w * 0.5f - mid(75f), y = H * 0.5f - mid(75f)).size(mid(150f)).focusRequester(playFocus)
                    .onFocusChanged { if (it.isFocused) zone = Zone.MID }
                    // Kumanda: oynat seçiliyken sağ / sol filmi 10 sn ileri / geri alır (Netflix gibi)
                    .onKeyEvent {
                        if (it.type != KeyEventType.KeyDown || st.live) return@onKeyEvent false
                        when (it.key) {
                            Key.DirectionLeft -> { act.seekBy(-10_000); st.touch(); true }
                            Key.DirectionRight -> { act.seekBy(10_000); st.touch(); true }
                            else -> false
                        }
                    }
                    .tvCard(outline = false, shape = CircleShape) { act.playPause(); st.touch() }, contentAlignment = Alignment.Center) {
                    if (st.playing) Row(horizontalArrangement = Arrangement.spacedBy(mid(18f))) {
                        repeat(2) { Box(Modifier.width(mid(33f)).height(mid(98f)).clip(RoundedCornerShape(mid(4f))).background(Color.White)) }
                    } else Icon(Icons.Filled.PlayArrow, "Oynat", tint = Color.White, modifier = Modifier.size(mid(140f)))
                }
                if (!st.live) Box(Modifier.offset(x = w * 0.718f - mid(60f), y = H * 0.5f - mid(60f)).size(mid(120f))
                    .onFocusChanged { if (it.isFocused) zone = Zone.MID }
                    .tvCard(outline = false, shape = CircleShape) { act.seekBy(10_000); st.touch() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Forward10, "10 saniye ileri", tint = Color.White, modifier = Modifier.size(mid(104f)))
                }
                // İlerleme çubuğu ve kalan süre
                // sahip 2026-12-15: çizgi ile alttaki yazılar arası 1/3 (çizgi aşağı)
                Row(Modifier.fillMaxWidth().offset(y = H * 0.883f - px(30f)).height(px(60f)).padding(start = px(34f), end = px(56f)),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (st.live) {
                        Spacer(Modifier.width(px(26f)))
                        Box(Modifier.size(px(20f)).clip(CircleShape).background(Color(0xFFE50914)))
                        Spacer(Modifier.width(px(12f)))
                        Text("CANLI", color = Color.White, fontWeight = FontWeight.Bold, fontSize = fs(32f))
                    } else {
                        Box(Modifier.weight(1f).focusRequester(seekFocus).onFocusChanged { if (it.hasFocus) zone = Zone.SEEK }) { SeekBar(st, act, u) }
                        Spacer(Modifier.width(px(40f)))
                        Remaining(st, fs(38f))
                    }
                }
                // VOD: three fixed center controls with actual previous/next at the edges.
                // Keep equal reserved edge geometry when absent; empty slots have no label or focus.
                Row(Modifier.fillMaxWidth().offset(y = H * 0.935f - px(40f)).height(px(80f)).padding(horizontal = w * (if(st.live)0.1f else 0.035f))
                    .onFocusChanged { if (it.hasFocus) zone = Zone.BOTTOM },
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    val speedLabel = "Hız (${if (st.speed % 1f == 0f) st.speed.toInt().toString() else st.speed.toString()}x)"
                    if(st.live){
                        BottomOption(Icons.AutoMirrored.Outlined.Chat, "Seslendirme ve Alt Yazı", u, bottomReqs[2], {bottomIdx=2}){act.tracks();st.touch()}
                        BottomOption(Icons.Outlined.AspectRatio,if(st.zoom)"Doldur"else"Sığdır",u,bottomReqs[3],{bottomIdx=3}){act.toggleZoom();st.touch()}
                        if(st.hasNext)BottomOption(Icons.Outlined.SkipNext,"Sonraki kanal",u,bottomReqs[4],{bottomIdx=4}){act.next();st.touch()}
                    }else{
                        val cu=u*0.80f
                        Box(Modifier.weight(1.1f),contentAlignment=Alignment.CenterStart){
                            if(st.hasPrev)BottomOption(Icons.Outlined.SkipPrevious,if(st.isEpisode)"Önceki bölüm"else"Önceki film",cu,bottomReqs[0],{bottomIdx=0}){act.prev();st.touch()}
                        }
                        Box(Modifier.weight(0.9f),contentAlignment=Alignment.Center){
                            BottomOption(Icons.Outlined.Speed,speedLabel,cu,bottomReqs[1],{bottomIdx=1}){act.cycleSpeed();st.touch()}
                        }
                        Box(Modifier.weight(2.0f),contentAlignment=Alignment.Center){
                            BottomOption(Icons.AutoMirrored.Outlined.Chat,"Seslendirme ve Alt Yazı",cu,bottomReqs[2],{bottomIdx=2}){act.tracks();st.touch()}
                        }
                        Box(Modifier.weight(0.9f),contentAlignment=Alignment.Center){
                            BottomOption(Icons.Outlined.Settings,"Ayarlar",cu,bottomReqs[3],{bottomIdx=3}){act.settings();st.touch()}
                        }
                        Box(Modifier.weight(1.1f),contentAlignment=Alignment.CenterEnd){
                            if(st.hasNext)BottomOption(Icons.Outlined.SkipNext,if(st.isEpisode)"Sonraki bölüm"else"Sonraki film",cu,bottomReqs[4],{bottomIdx=4},
                                onLongClick=if(st.isEpisode)({act.episodes();st.touch()})else null){act.next();st.touch()}
                        }
                    }
                }
                // Bölüm listesi: Sonraki bölüm düğmesinin üstünde, yukarı doğru açılır
                if (st.epOpen && st.epItems.isNotEmpty()) EpisodePopup(st, act, u,
                    Modifier.align(Alignment.BottomEnd).padding(end = w * 0.06f, bottom = H - (H * 0.935f - px(50f))))
            }
        }
        if (!st.locked) SuggestionPanel(st.suggest, onPlay = { act.playSuggestion(it) },
            onExit = { go(Zone.BOTTOM); st.touch() },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth())
        // Kilitliyken yalnız kilit açma düğmesi
        if (st.locked) AnimatedVisibility(st.visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopEnd)) {
            Box(Modifier.padding(if (tv) 28.dp else 14.dp).tvCard(outline = false, shape = CircleShape) { st.locked = false; st.touch() }
                .background(Color.Black.copy(alpha = 0.5f)).padding(10.dp)) {
                Icon(Icons.Rounded.Lock, "Kilidi aç", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
    }
}

/** Yayın açılamadı ekranı: üstte film adı, ortada neden ve yapılacak iş, altında Tekrar dene / Sonraki / Geri. */
@Composable
private fun ErrorScreen(st: ControlsState, e: PlayError, act: ControlsActions) {
    val first = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { first.focusSoon { focused } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        // Telefonda dik ekranda da sığsın diye ölçü kısa kenardan alınır
        val u = minOf(maxHeight, maxWidth) / 900f
        val density = androidx.compose.ui.platform.LocalDensity.current
        fun fs(v: Float) = with(density) { (u * v).toSp() }
        val center = androidx.compose.ui.text.style.TextAlign.Center
        Column(Modifier.fillMaxWidth(0.72f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (st.title.isNotBlank()) Text(st.title, color = Color.White.copy(alpha = 0.7f), fontSize = fs(34f), maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = center)
            Spacer(Modifier.height(u * 22f))
            Text(e.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = fs(54f), lineHeight = fs(64f), textAlign = center)
            Spacer(Modifier.height(u * 22f))
            Text(e.detail, color = Color.White.copy(alpha = 0.88f), fontSize = fs(36f), lineHeight = fs(50f), textAlign = center)
            Spacer(Modifier.height(u * 48f))
            Row(horizontalArrangement = Arrangement.spacedBy(u * 26f)) {
                ErrorButton("Tekrar dene", u, Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) focused = true }) { act.retry() }
                if (st.hasNext && (st.live || st.isEpisode)) ErrorButton(if (st.live) "Sonraki kanal" else "Sonraki bölüm", u) { act.next() }
                ErrorButton("Geri", u) { act.back() }
            }
            if (e.code.isNotBlank()) {
                Spacer(Modifier.height(u * 40f))
                Text(e.code, color = Color.White.copy(alpha = 0.45f), fontSize = fs(24f), maxLines = 1)
            }
        }
    }
}

@Composable
private fun ErrorButton(label: String, u: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    var on by remember { mutableStateOf(false) }
    Box(modifier.onFocusChanged { on = it.hasFocus }.tvCard(outline = false, shape = RoundedCornerShape(u * 16f), onClick = onClick)
        .background(if (on) Color.White else Color(0xFF333333)).padding(horizontal = u * 40f, vertical = u * 20f)) {
        Text(label, color = if (on) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, fontSize = with(density) { (u * 34f).toSp() }, maxLines = 1)
    }
}

/** Kalan süre ayrı çizilir: her 0,4 sn'lik güncellemede bütün kontroller yeniden çizilmesin (TV'de takılma). */
@Composable
private fun Remaining(st: ControlsState, size: androidx.compose.ui.unit.TextUnit) {
    Text(fmt((st.duration - st.position).coerceAtLeast(0)), color = Color.White, fontSize = size, maxLines = 1)
}

@Composable
private fun BottomOption(icon: ImageVector, label: String, u: androidx.compose.ui.unit.Dp, req: FocusRequester,
                         onFocus: () -> Unit, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    Row(Modifier.focusRequester(req).onFocusChanged { if (it.isFocused) onFocus() }.tvCard(outline = false, shape = RoundedCornerShape(u * 16f), onLongClick = onLongClick, onClick = onClick).padding(horizontal = u * 16f, vertical = u * 10f),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(u * 44f))
        Spacer(Modifier.width(u * 16f))
        Text(label, color = Color.White, fontWeight = FontWeight.Medium, fontSize = with(density) { (u * 36f).toSp() }, maxLines = 1)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, desc: String, size: androidx.compose.ui.unit.Dp, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(size).tvCard(outline = false, shape = CircleShape) { if (enabled) onClick() }
            .background(Color.White.copy(alpha = if (enabled) 0.18f else 0.06f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f)) }
}

@Composable
private fun PillIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.tvCard(outline = false, shape = CircleShape, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

/** YouTube tarzı ilerleme çubuğu: kırmızı ilerleme, yuvarlak tutamak; dokun/sürükle veya kumandayla 15 sn. */
@Composable
private fun SeekBar(st: ControlsState, act: ControlsActions, u: androidx.compose.ui.unit.Dp) {
    var focused by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val frac = dragFraction ?: if (st.duration > 0) (st.position.toFloat() / st.duration).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(u * 60f)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (it.key) {
                    Key.DirectionLeft -> { act.seekBy(-10_000); st.touch(); true }
                    Key.DirectionRight -> { act.seekBy(10_000); st.touch(); true }
                    else -> false
                }
            }
            .then(Modifier.tvCard(outline = false, shape = RoundedCornerShape(4.dp)) { })
            .pointerInput(st.duration) {
                detectTapGestures { o -> if (st.duration > 0) { act.seekTo((o.x / size.width * st.duration).toLong()); st.touch() } }
            }
            .pointerInput(st.duration) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragFraction = (o.x / size.width).coerceIn(0f, 1f); st.touch() },
                    onHorizontalDrag = { ch, _ -> dragFraction = (ch.position.x / size.width).coerceIn(0f, 1f); st.touch() },
                    onDragEnd = { dragFraction?.let { act.seekTo((it * st.duration).toLong()) }; dragFraction = null },
                    onDragCancel = { dragFraction = null },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Örnekteki gibi: ince gri çizgi, büyük kırmızı yuvarlak tutamak (çizgi tutamağın ortasından başlar)
        val thumb = u * (if (focused || dragFraction != null) 64f else 52f)
        val track = maxWidth - thumb
        val h = u * (if (focused || dragFraction != null) 10f else 7f)
        Box(Modifier.offset(x = thumb / 2).width(track).height(h).background(Color(0xFF6E6E6E)))
        Box(Modifier.offset(x = thumb / 2).width(track * frac).height(h).background(Color(0xFFE50914)))
        Box(Modifier.offset(x = track * frac).size(thumb).clip(CircleShape).background(Color(0xFFE50914)))
    }
}

/** "Sonraki bölüm" basılı tutulunca açılan bölüm listesi (sahip 2026-12-20); oynayan bölüm seçili gelir. */
@Composable
private fun EpisodePopup(st: ControlsState, act: ControlsActions, u: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val list = st.epItems
    val reqs = remember(list) { List(list.size) { FocusRequester() } }
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(list, st.epCurrent) {
        val k = st.epCurrent.coerceIn(0, list.size - 1)
        runCatching { state.scrollToItem((k - 2).coerceAtLeast(0)) }
        repeat(10) { runCatching { reqs[k].requestFocus() }; androidx.compose.runtime.withFrameNanos { } }
    }
    Column(modifier.width(u * 620f).heightIn(max = u * 560f).clip(RoundedCornerShape(u * 20f))
        .background(Color(0xF0141414)).padding(vertical = u * 12f)
        .onPreviewKeyEvent { e -> st.touch(); if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionLeft || e.key == Key.DirectionRight)) true else false }) {
        Text("Bölümler", color = Color.White, fontWeight = FontWeight.Bold, fontSize = with(density) { (u * 34f).toSp() },
            modifier = Modifier.padding(horizontal = u * 24f, vertical = u * 8f))
        androidx.compose.foundation.lazy.LazyColumn(state = state) {
            items(list.size) { i ->
                val (name, season) = list[i]
                val cur = i == st.epCurrent
                Row(Modifier.fillMaxWidth().padding(horizontal = u * 10f, vertical = u * 3f).focusRequester(reqs[i])
                    .tvCard(outline = false, shape = RoundedCornerShape(u * 12f)) { act.playEpisode(i) }
                    .background(if (cur) Color.White.copy(alpha = 0.14f) else Color.Transparent).padding(horizontal = u * 14f, vertical = u * 10f),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (cur) Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(u * 34f))
                    else Spacer(Modifier.width(u * 34f))
                    Spacer(Modifier.width(u * 12f))
                    Column {
                        Text(name, color = Color.White, fontWeight = if (cur) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, fontSize = with(density) { (u * 30f).toSp() })
                        if (season.isNotBlank() && season != "Bölümler") Text(season, color = Color.White.copy(alpha = 0.6f), maxLines = 1,
                            fontSize = with(density) { (u * 24f).toSp() })
                    }
                }
            }
        }
    }
}
