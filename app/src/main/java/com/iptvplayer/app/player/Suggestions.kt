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
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.M3uParser
import com.iptvplayer.app.ui.tvCard

/**
 * YouTube tarzı "Önerilen videolar" (sahip 2026-12-16): izlerken aşağı → alt şeritte öneriler görünür,
 * tekrar aşağı → şeride girilir, sağ/sol ile seçilir, OK ile açılır; yukarı / Geri şeritten çıkar.
 */
class SuggestState {
    var items by mutableStateOf<List<Channel>>(emptyList())
    /** Şerit ekranda (odak oynatıcıda olabilir). */
    var shown by mutableStateOf(false)
    /** Odak şeritteki kartlarda. */
    var focused by mutableStateOf(false)
    /** Şeride girmek için istek sayacı (her artışta ilk/son seçilen karta odak). */
    var enterTick by mutableStateOf(0)
    fun enter() { shown = true; enterTick++ }
    fun hide() { shown = false; focused = false }
}

/** Panel yüksekliği: ekran yüksekliğinin ~%42'si. */
fun suggestPanelHeight(screenH: Dp): Dp = screenH * 0.42f

@Composable
fun SuggestionPanel(s: SuggestState, onPlay: (Channel) -> Unit, onExit: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(s.shown && s.items.isNotEmpty(), modifier = modifier,
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val screenW = maxWidth
            val cardW = (screenW - 48.dp * 2 - 16.dp * 3) / 4.3f
            val firstFocus = remember { FocusRequester() }
            var last by remember { mutableStateOf(0) }
            val reqs = remember(s.items) { List(s.items.size) { FocusRequester() } }
            val listState = rememberLazyListState()
            LaunchedEffect(s.enterTick) {
                if (s.enterTick > 0) {
                    val i = last.coerceIn(0, (s.items.size - 1).coerceAtLeast(0))
                    runCatching { listState.scrollToItem(i) }
                    runCatching { (reqs.getOrNull(i) ?: firstFocus).requestFocus() }
                }
            }
            Column(Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.25f to Color.Black.copy(alpha = 0.75f), 1f to Color.Black.copy(alpha = 0.92f)))
                .padding(top = 28.dp, bottom = 18.dp)
                .onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown || !s.focused) return@onPreviewKeyEvent false
                    when (it.key) {
                        Key.DirectionUp -> { onExit(); true }
                        Key.DirectionDown -> true // en alttayız: odak dışarı kaçmasın
                        else -> false
                    }
                }) {
                Text("Önerilen videolar", color = Color.White, fontWeight = FontWeight.Bold,
                    style = androidx.compose.material3.MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
                LazyRow(state = listState, contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.onFocusChanged { s.focused = it.hasFocus }) {
                    itemsIndexed(s.items, key = { _, c -> c.url }) { i, c ->
                        Column(Modifier.width(cardW)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                .focusRequester(reqs.getOrElse(i) { firstFocus })
                                .onFocusChanged { f -> if (f.isFocused) last = i }
                                .tvCard(outline = true, shape = RoundedCornerShape(10.dp)) { onPlay(c) }
                                .background(Color(0xFF202024))) {
                                AsyncImage(model = c.backdrop ?: c.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
                                c.year?.let { y -> Text("$y", color = Color.White, style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(M3uParser.cleanName(c.name).replace(Regex("\\s*\\(\\d{4}\\)$"), ""), color = Color.White, fontWeight = FontWeight.SemiBold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                            val meta = listOfNotNull(c.genres.firstOrNull() ?: c.group.takeIf { it.isNotBlank() },
                                c.score?.let { "★ %.1f".format(it) }).joinToString(" • ")
                            if (meta.isNotEmpty()) Text(meta, color = Color.White.copy(alpha = 0.65f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
