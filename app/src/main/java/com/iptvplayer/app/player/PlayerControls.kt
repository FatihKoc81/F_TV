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
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iptvplayer.app.ui.tvCard
import kotlinx.coroutines.delay

/** Oynatıcı ekranının durumu (aktivite günceller, arayüz okur). */
class ControlsState {
    var visible by mutableStateOf(true)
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
    fun touch() { lastInteraction = System.currentTimeMillis() }
}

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
    fun setBrightness(f: Float)
}

private fun fmt(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

@Composable
fun PlayerControls(st: ControlsState, act: ControlsActions) {
    val playFocus = remember { FocusRequester() }

    // Oynarken 4 sn dokunulmazsa gizle
    LaunchedEffect(st.visible, st.lastInteraction, st.playing) {
        if (st.visible && st.playing) {
            delay(4000)
            if (System.currentTimeMillis() - st.lastInteraction >= 3900) st.visible = false
        }
    }
    LaunchedEffect(st.seekTick) { if (st.seekSide != 0) { delay(700); st.seekSide = 0 } }
    LaunchedEffect(st.visible) { if (st.visible) runCatching { playFocus.requestFocus() } }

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
            // Netflix oynatıcısı gibi (sahip 2026-12-13): üstte geri + ad, puan düğmeleri, kilit; solda parlaklık;
            // ortada 10 sn geri / oynat / 10 sn ileri; altta kırmızı çubuk ve kalan süre; en altta Hız, Seslendirme ve Alt Yazı, Sonraki
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
                val hp = if (tv) 48.dp else 22.dp
                Row(Modifier.fillMaxWidth().padding(horizontal = hp, vertical = if (tv) 28.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.tvCard(outline = false, shape = CircleShape) { act.back() }.padding(6.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text(st.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (tv) 26.sp else 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (st.subtitle.isNotBlank() && tv) Text(st.subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, maxLines = 1)
                    }
                    if (!st.live) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        listOf(Icons.Rounded.ThumbDown to "Bana göre değil", Icons.Rounded.ThumbUp to "Beğendim", Icons.Rounded.Recommend to "Çok beğendim")
                            .forEachIndexed { i, (ic, d) ->
                                val on = st.rating == i + 1
                                Box(Modifier.size(if (tv) 56.dp else 48.dp).tvCard(outline = false, shape = CircleShape) { act.rate(if (on) 0 else i + 1); st.touch() }
                                    .background(if (on) Color.White else Color.White.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                                    Icon(ic, d, tint = if (on) Color.Black else Color.White, modifier = Modifier.size(24.dp))
                                }
                            }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.tvCard(outline = false, shape = CircleShape) { st.locked = true; st.touch() }.padding(6.dp)) {
                        Icon(Icons.Rounded.LockOpen, "Ekranı kilitle", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
                // Sol: parlaklık
                Column(Modifier.align(Alignment.CenterStart).padding(start = hp - 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.LightMode, "Parlaklık", tint = Color.White, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(12.dp))
                    BoxWithConstraints(Modifier.width(28.dp).height(if (tv) 200.dp else 150.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { ch, _ -> act.setBrightness(1f - (ch.position.y / size.height).coerceIn(0f, 1f)); st.touch() }
                        }
                        .pointerInput(Unit) { detectTapGestures { o -> act.setBrightness(1f - (o.y / size.height).coerceIn(0f, 1f)); st.touch() } },
                        contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(6.dp).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
                        Box(Modifier.width(6.dp).fillMaxHeight(st.brightness.coerceIn(0.02f, 1f)).clip(CircleShape).background(Color.White))
                    }
                }
                // Orta: 10 sn geri / oynat / 10 sn ileri
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (tv) 140.dp else 90.dp)) {
                    if (!st.live) Box(Modifier.tvCard(outline = false, shape = CircleShape) { act.seekBy(-10_000); st.touch() }.padding(6.dp)) {
                        Icon(Icons.Rounded.Replay10, "10 saniye geri", tint = Color.White, modifier = Modifier.size(if (tv) 64.dp else 54.dp))
                    }
                    Box(Modifier.focusRequester(playFocus)
                        // Kumanda: oynat seçiliyken sağ / sol filmi 10 sn ileri / geri alır (Netflix gibi)
                        .onKeyEvent {
                            if (it.type != KeyEventType.KeyDown || st.live) return@onKeyEvent false
                            when (it.key) {
                                Key.DirectionLeft -> { act.seekBy(-10_000); st.touch(); true }
                                Key.DirectionRight -> { act.seekBy(10_000); st.touch(); true }
                                else -> false
                            }
                        }
                        .tvCard(outline = false, shape = CircleShape) { act.playPause(); st.touch() }.padding(8.dp)) {
                        Icon(if (st.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Oynat/Duraklat", tint = Color.White,
                            modifier = Modifier.size(if (tv) 96.dp else 80.dp))
                    }
                    if (!st.live) Box(Modifier.tvCard(outline = false, shape = CircleShape) { act.seekBy(10_000); st.touch() }.padding(6.dp)) {
                        Icon(Icons.Rounded.Forward10, "10 saniye ileri", tint = Color.White, modifier = Modifier.size(if (tv) 64.dp else 54.dp))
                    }
                }
                // Alt: çubuk + kalan süre, en altta seçenekler
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = hp, vertical = if (tv) 22.dp else 10.dp)) {
                    if (st.live) Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFE50914)))
                        Spacer(Modifier.width(6.dp))
                        Text("CANLI", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    } else Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SeekBar(st, act) }
                        Spacer(Modifier.width(16.dp))
                        Text(fmt((st.duration - st.position).coerceAtLeast(0)), color = Color.White, fontSize = if (tv) 20.sp else 16.sp)
                    }
                    Spacer(Modifier.height(if (tv) 16.dp else 8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        if (!st.live) BottomOption(Icons.Rounded.Speed, "Hız (${if (st.speed % 1f == 0f) st.speed.toInt().toString() else st.speed.toString()}x)", tv) { act.cycleSpeed(); st.touch() }
                        BottomOption(Icons.Rounded.Subtitles, "Seslendirme ve Alt Yazı", tv) { act.tracks(); st.touch() }
                        BottomOption(Icons.Rounded.AspectRatio, if (st.zoom) "Doldur" else "Sığdır", tv) { act.toggleZoom(); st.touch() }
                        if (st.hasNext) BottomOption(Icons.Rounded.SkipNext, if (st.live) "Sonraki kanal" else "Sonraki", tv) { act.next(); st.touch() }
                    }
                }
            }
        }
        // Kilitliyken yalnız kilit açma düğmesi
        if (st.locked) AnimatedVisibility(st.visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopEnd)) {
            Box(Modifier.padding(if (tv) 28.dp else 14.dp).tvCard(outline = false, shape = CircleShape) { st.locked = false; st.touch() }
                .background(Color.Black.copy(alpha = 0.5f)).padding(10.dp)) {
                Icon(Icons.Rounded.Lock, "Kilidi aç", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
    }
}

@Composable
private fun BottomOption(icon: ImageVector, label: String, tv: Boolean, onClick: () -> Unit) {
    Row(Modifier.tvCard(outline = false, shape = RoundedCornerShape(10.dp), onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(if (tv) 28.dp else 24.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = if (tv) 20.sp else 16.sp, maxLines = 1)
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
private fun SeekBar(st: ControlsState, act: ControlsActions) {
    var focused by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val frac = dragFraction ?: if (st.duration > 0) (st.position.toFloat() / st.duration).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(28.dp)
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
        val h = if (focused || dragFraction != null) 6.dp else 4.dp
        Box(Modifier.fillMaxWidth().height(h).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
        Box(Modifier.fillMaxWidth(frac).height(h).clip(CircleShape).background(Color(0xFFFF0033)))
        val thumb = if (focused || dragFraction != null) 16.dp else 12.dp
        Box(Modifier.offset(x = maxWidth * frac - thumb / 2).size(thumb).clip(CircleShape).background(Color(0xFFFF0033)))
    }
}
