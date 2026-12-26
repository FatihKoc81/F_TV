package com.iptvplayer.app.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.iptvplayer.app.ui.wideArt
import kotlinx.coroutines.launch
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.M3uParser
import com.iptvplayer.app.ui.tvCard

/**
 * YouTube tarzı "Önerilen videolar" (sahip 2026-12-16): izlerken aşağı → alt şeritte öneriler görünür,
 * tekrar aşağı → şeride girilir, sağ/sol ile seçilir, OK ile açılır; yukarı / Geri şeritten çıkar.
 */
class SuggestState {
    /** Sıralar: (başlık, videolar). İlki "Önerilen videolar". */
    var items by mutableStateOf<List<Pair<String, List<Channel>>>>(emptyList())
    /** Şerit ekranda (odak oynatıcıda olabilir). */
    var shown by mutableStateOf(false)
    /** Odak şeritteki kartlarda. */
    var focused by mutableStateOf(false)
    /** Odaktaki sıra (0 = ilk sıra). */
    var row by mutableStateOf(0)
    /** Şeride girmek için istek sayacı (her artışta ilk sıraya odak). */
    var enterTick by mutableStateOf(0)
    /** Kartlar yalnız kumandayla bilerek inilince seçilebilir (sahip 2026-12-20: aşağıya basınca bazen doğrudan film seçiliyordu) */
    var active by mutableStateOf(false)
    fun enter() { shown = true; active = true; row = 0; enterTick++ }
    fun hide() { shown = false; focused = false; active = false; row = 0 }
}

// Ölçüler (sahip 2026-12-18): sıralar arası boşluk az, aşağı inince ekrana tam 3 sıra sığar; ilk sıra alt şeritte ince durur
private val TITLE_H = 28.dp
private val CARD_PAD_V = 4.dp
private val TEXT_GAP = 4.dp
private val TEXT_H = 40.dp
private val PANEL_TOP = 12.dp

/** Kart genişliği: ekrana 4,3 kart sığar ama 3 sıra da ekran yüksekliğine sığacak kadar küçülür. */
fun suggestCardWidth(w: Dp, h: Dp): Dp {
    val byWidth = (w - 48.dp * 2 - 16.dp * 3) / 4.3f
    val img = (h - PANEL_TOP) / 3f - (TITLE_H + CARD_PAD_V * 2 + TEXT_GAP + TEXT_H)
    return minOf(byWidth, img * 16f / 9f).coerceAtLeast(120.dp)
}

/** Bir sıranın yüksekliği: başlık + 16:9 kart + bir satır ad + tür/puan. */
fun suggestRowHeight(cardW: Dp): Dp = TITLE_H + CARD_PAD_V * 2 + cardW * 9f / 16f + TEXT_GAP + TEXT_H

/** Alt şeridin (yalnız ilk sıra) yüksekliği; oynatıcı kontrolleri bu kadar yukarı kayar. */
fun suggestPanelHeight(w: Dp, h: Dp): Dp = minOf(suggestRowHeight(suggestCardWidth(w, h)) + PANEL_TOP, h * 0.55f)

// Zıplama (sahip videosu 2026-12-19): aşağı/yukarıda sıra hem kod hem odak tarafından kaydırılıyor, panel boyu da aynı anda
// büyüyordu; sıralar üst üste binip sıçrıyordu. Dikeyde odak kaydırmaz, sıra tek seferde yerine oturur.
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private val NoVerticalBringIntoView = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SuggestionPanel(s: SuggestState, onPlay: (Channel) -> Unit, onExit: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(s.shown && s.items.isNotEmpty(), modifier = modifier,
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val maxHeight = this.maxHeight
            val screenW = maxWidth
            val cardW = suggestCardWidth(screenW, maxHeight)
            val rowH = suggestRowHeight(cardW)
            // Resmi olmayan ya da boş çıkan video önerilerde de yok (sahip 2026-12-19, kalıcı kural)
            val pv = com.iptvplayer.app.ui.NoPoster.version
            val rows = remember(s.items, pv) {
                s.items.map { (t, l) -> t to l.filter { (it.backdrop ?: it.logo) != null && com.iptvplayer.app.ui.NoPoster.ok(it) } }.filter { it.second.isNotEmpty() }
            }
            // Her sıranın her kartı için seçici; her sırada son seçilen kart hatırlanır
            val reqs = remember(rows) { rows.map { (_, l) -> List(l.size) { FocusRequester() } } }
            val lastIn = remember(rows) { IntArray(rows.size) }
            val listState = rememberLazyListState()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            fun focusRow(r: Int) {
                val k = r.coerceIn(0, rows.size - 1)
                scope.launch {
                    s.row = k
                    runCatching { listState.scrollToItem(k) }
                    val i = lastIn.getOrElse(k) { 0 }.coerceIn(0, (reqs[k].size - 1).coerceAtLeast(0))
                    runCatching { reqs[k][i].requestFocus() }
                }
            }
            LaunchedEffect(s.enterTick) { if (s.enterTick > 0) { runCatching { listState.scrollToItem(0) }; focusRow(0) } }
            // İlk sırada panel alt kısımda; aşağı inince ekranı kaplar, sıralar alt alta görünür (YouTube gibi)
            val deep = s.focused && s.row > 0
            val panelH = if (deep) maxHeight else suggestPanelHeight(screenW, maxHeight)
            Column(Modifier.fillMaxWidth().height(panelH)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.18f to Color.Black.copy(alpha = if (deep) 0.9f else 0.75f), 1f to Color.Black.copy(alpha = 0.95f)))
                .padding(top = PANEL_TOP)
                .onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown || !s.focused) return@onPreviewKeyEvent false
                    when (it.key) {
                        Key.DirectionUp -> { if (s.row == 0) { s.active = false; onExit() } else focusRow(s.row - 1); true }
                        Key.DirectionDown -> { if (s.row < rows.size - 1) focusRow(s.row + 1); true }
                        else -> false
                    }
                }) {
                val rowSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides NoVerticalBringIntoView) {
                LazyColumn(state = listState, userScrollEnabled = false, modifier = Modifier.fillMaxWidth().weight(1f)
                    .onFocusChanged { s.focused = it.hasFocus }) {
                    itemsIndexed(rows, key = { i, _ -> i }) { r, (title, list) ->
                        Column(Modifier.fillMaxWidth().height(rowH)) {
                            Text(title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1,
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                modifier = Modifier.height(TITLE_H).padding(start = 48.dp))
                            val rowState = rememberLazyListState()
                            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rowSpec) {
                            LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = 48.dp, vertical = CARD_PAD_V),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                itemsIndexed(list, key = { i, c -> c.url + "#" + i }) { i, c ->  // kimlik her zaman benzersiz (aynı adres iki kez gelse de çökmez)
                                    SuggestCard(c, cardW, s.active, reqs[r][i],
                                        onFocused = { s.row = r; if (r < lastIn.size) lastIn[r] = i }) { onPlay(c) }
                                }
                            }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun SuggestCard(c: Channel, cardW: Dp, active: Boolean, req: FocusRequester, onFocused: () -> Unit, onClick: () -> Unit) {
    Column(Modifier.width(cardW)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            .focusRequester(req)
            .focusProperties { canFocus = active }
            .onFocusChanged { f -> if (f.isFocused) onFocused() }
            .tvCard(outline = true, shape = RoundedCornerShape(10.dp), onClick = onClick)
            .background(Color(0xFF202024))) {
            val art = c.wideArt()
            AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                onError = { if (art != null) { com.iptvplayer.app.ui.NoPoster.artFailed(art, forGood = false); com.iptvplayer.app.ui.NoPoster.artGone(c) } })
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
            c.year?.let { y -> Text("$y", color = Color.White, style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) }
        }
        Spacer(Modifier.height(TEXT_GAP))
        Text(M3uParser.cleanName(c.name).replace(Regex("\\s*\\(\\d{4}\\)$"), ""), color = Color.White, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
        val meta = listOfNotNull(c.genres.firstOrNull() ?: c.group.takeIf { it.isNotBlank() },
            c.score?.let { "★ %.1f".format(it) }).joinToString(" • ")
        if (meta.isNotEmpty()) Text(meta, color = Color.White.copy(alpha = 0.65f), maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
    }
}
