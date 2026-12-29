package com.iptvplayer.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.isSpecified
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.itemsIndexed
import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.iptvplayer.app.data.ArchiveSource
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.M3uParser
import com.iptvplayer.app.data.Playlist
import com.iptvplayer.app.player.PlayerActivity
import kotlinx.coroutines.delay

/** Uygulama iskeleti: üstte hap sekmeler (TV ve telefon), altında içerik; detay ve arama üstte açılır. */
@Composable
fun App(vm: MainViewModel) {
    var showSettings by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }

    if (vm.showStudio) {
        VoiceStudioScreen(vm) { showSettings = true }
    } else if (vm.settingsOpen) {
        SettingsScreen(vm, openDubSettings = { showSettings = true }, openHelp = { showHelp = true })
    } else {
        BackHandler(enabled = vm.tab != Tab.HOME || vm.details != null || vm.searchOpen) { vm.back() }
        BoxWithConstraints(Modifier.fillMaxSize().background(Background).onFocusChanged { TvFocus.anyFocus = it.hasFocus }) {
            val wide = maxWidth >= 720.dp
            // Üst bar tamamen şeffaf ve içeriğin üstünde (sahip isteği 2026-11-30); tanıtım alanı barın altından başlar
            // Tanıtım kartı ekrana sığar: barın altında, altındaki sıranın başlığı görünür kalır
            // TV: büyük film ve altındaki ilk sıra (başlık + kartlar) aynı ekrana sığar (sahip isteği 2026-11-30)
            // büyük film + ilk sıra (başlık ~36, kart, kart boşluğu 12, bilgi alanı, aralık 8) = ekranın tamamı
            // TV: Netflix ölçüsü (1080p'de ~1776 × 840 piksel, ~2,1 : 1, ekranın %78'i); üst bar büyük filmin içinde,
            // altındaki sıranın üst kısmı görünür, aşağı basınca sıra yukarı kayar (sahip isteği 2026-11-30)
            // TV: büyük film ekranın üst %66'sı (üst bar içinde), altında "En yüksek puanlı" sırası tam görünür
            // 2026-12-02 (sahip: "Açılışta tam ekran büyük filmi göstersin"): TV'de resim tüm ekranı kaplar; yazı ve düğmeler
            // üst %64'te, ilk sıra resmin alt kısmının üstünde durur (heroH = yerleşim yüksekliği, resim maxHeight)
            val heroH = if (wide) maxHeight * 0.68f + 2.dp else (maxWidth - 24.dp) / 0.82f
            screenH = maxHeight
            // Kumanda odağı: tanıtım kartının Oynat düğmesi (üst bardan aşağı basınca da buraya gelir)
            var measuredTvNavHeightPx by remember { mutableIntStateOf(0) }
            var measuredTvPillBottomPx by remember { mutableIntStateOf(0) }
            val navDensity = androidx.compose.ui.platform.LocalDensity.current
            val tvListInset = if (wide) with(navDensity) { measuredTvNavHeightPx.toDp() } + 8.dp else 0.dp
            val tvMovieInset = if (wide) with(navDensity) { measuredTvPillBottomPx.toDp() } + TV_MOVIE_CATALOGUE_GAP else 0.dp
            val heroFocus = remember { FocusRequester() }
            val heroReady = remember { mutableStateOf(false) }
            val firstItem = remember { FocusRequester() to mutableStateOf(false) }
            TvFocus.fallback = firstItem.first
            TvFocus.fallbackReady = { firstItem.second.value }
            androidx.compose.runtime.CompositionLocalProvider(LocalFirstItemFocus provides firstItem) {
                TabContent(vm, wide, heroH, heroFocus, heroReady, tvListInset, tvMovieInset)
            }
            TopNav(vm, wide, onSettings = { showSettings = true }, onHelp = { showHelp = true },
                onMeasured = { if (wide) measuredTvNavHeightPx = it },
                 onPillBottomMeasured = { if (wide) measuredTvPillBottomPx = it },
                down = when {
                    vm.details != null || vm.searchOpen -> FocusRequester.Default
                    heroReady.value -> heroFocus
                    firstItem.second.value -> firstItem.first
                    else -> FocusRequester.Default
                })
            if (vm.searchOpen) SearchOverlay(vm, wide)
            vm.details?.let { DetailsOverlay(vm, it, wide) }
        }
    }

    if (showSettings) DubSettingsDialog(vm) { showSettings = false; if (vm.showStudio) vm.loadStudio() }
    if (showHelp) HelpDialog(vm) { showHelp = false }
    if (vm.updateDialog) ApexUpdateCard(vm)
    vm.updateMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.updateMessage = null },
            confirmButton = { TextButton(onClick = { vm.updateMessage = null }) { Text("Tamam") } },
            title = { Text("Güncelleme") }, text = { Text(msg) },
        )
    }
    vm.message?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.message = null },
            confirmButton = { TextButton(onClick = { vm.message = null }) { Text("Tamam") } },
            text = { Text(msg) },
        )
    }
}

@Composable
private fun TabContent(vm: MainViewModel, wide: Boolean, heroH: Dp, heroFocus: FocusRequester, heroReady: androidx.compose.runtime.MutableState<Boolean>, tvListInset: Dp, tvMovieInset: Dp) {
    val open = vm.openPlaylist
    // Şeffaf barın altında kalmasın diye tanıtım alanı olmayan sayfalar bar yüksekliği kadar aşağıdan başlar
    val listStats = wide && vm.tab == Tab.LISTS && open == null
    val movieCatalogue = open != null && isTvMovieCatalogue(vm, wide)
    val inset = if (movieCatalogue) maxOf(navHeight(wide), tvMovieInset)
        else if (listStats) maxOf(navHeight(wide) + 8.dp, tvListInset) else navHeight(wide)
    val below = Modifier.fillMaxSize().padding(top = inset)
    when {
        open == null && (vm.tab == Tab.HOME || vm.tab == Tab.FILMS || vm.tab == Tab.SERIES) -> {
            if (wide) androidx.compose.runtime.key(vm.tab) { BrowsePage(vm, vm.tab, wide, heroH, heroFocus, heroReady) }
            else BrowsePage(vm, vm.tab, wide, heroH, heroFocus, heroReady)
        }
        else -> Box(below) {
            when (vm.tab) {
                Tab.CATEGORIES -> if (open != null) ChannelsScreen(vm, open) else CategoriesPage(vm, wide)
                Tab.LISTS -> if (open != null) ChannelsScreen(vm, open) else MyListPage(vm, wide)
                Tab.LIVE -> if (open != null) ChannelsScreen(vm, open) else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (vm.loading) CircularProgressIndicator(color = Color.White)
                    else TextButton(onClick = { vm.selectTab(Tab.LIVE) }) { Text("Tekrar dene") }
                }
                else -> if (open != null) ChannelsScreen(vm, open)
            }
        }
    }
}

private fun navHeight(wide: Boolean) = if (wide) 48.dp else 60.dp

/** Kategoriler: film ve dizi türleri kutular hâlinde; basınca o türün tamamı açılır. */
@Composable
private fun CategoriesPage(vm: MainViewModel, wide: Boolean) {
    // Kategori adları alt alta; dokununca o kategori açılır (sahip 2026-12-12). Katalogdan doğrudan hesaplanır.
    val pad = if (wide) 36.dp else 16.dp
    val films = remember(vm.allFilms, vm.allSeries) { com.iptvplayer.app.Brand.pinRows(vm.categoryRows(vm.allFilms.filterNot(com.iptvplayer.app.data.Adult::isSteamy)), vm.pinCatalog()) }
    val shows = remember(vm.allSeries, vm.freeSeries) { vm.categoryRows((vm.freeSeries + vm.allSeries).distinctBy { it.url }) }
    val steamy = vm.steamyFilms
    if (films.isEmpty() && shows.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (vm.browseLoading || vm.composing) CircularProgressIndicator(color = Accent1)
            else Text("Henüz kategori yok. Ayarlar'dan film kaynaklarını aç ya da IPTV hesabı ekle.", color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
        }
        return
    }
    @Composable
    fun row(name: String, count: Int, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = pad, vertical = 4.dp)
                .tvCard(outline = false, shape = RoundedCornerShape(12.dp), onClick = onClick)
                .background(SurfaceColor).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(genreLabel(name), color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("$count", color = Muted, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            Text("›", color = Muted, fontSize = 22.sp)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 12.dp)) {
        if (films.isNotEmpty()) item { Box(Modifier.padding(horizontal = pad)) { CategoryHeader("Film kategorileri") } }
        items(films, key = { "cf_" + it.first }) { (g, list) -> row(g, list.size) { vm.openAll(genreLabel(g), list, inTab = Tab.CATEGORIES) } }
        if (steamy.isNotEmpty()) item(key = "cf_steamy") { row(STEAMY_TITLE, steamy.size) { vm.openAll(STEAMY_TITLE, steamy, inTab = Tab.CATEGORIES) } }
        if (shows.isNotEmpty()) item { Box(Modifier.padding(horizontal = pad, vertical = 8.dp)) { CategoryHeader("Dizi kategorileri") } }
        items(shows, key = { "cs_" + it.first }) { (g, list) -> row(g, list.size) { vm.openAll(genreLabel(g) + " dizileri", list, inTab = Tab.CATEGORIES) } }
    }
}

@Composable
private fun CategoryHeader(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

/** Bir sırada gösterilen en çok kart; gerisi "Tümü"nde. */
private const val ROW_LIMIT = 20
private const val TV_HEADER_ROW_LIMIT = 16

/** Kumanda kurtarma: hiçbir öğe seçili değilken MainActivity buradan seçiciyi büyük filme ya da ilk sıraya koyar. */
object TvFocus {
    /** Ekran kapanınca eski ekranın odak bağlantıları bırakılır (yoksa eski ekran ve katalog bellekte kalıyordu). */
    fun reset() {
        anyFocus = false; navFocused = false
        hero = null; firstRow = null; firstRowReady = { false }; revealHero = null; recoverVisible = null; repairBrowseLeaf = null
        fallback = null; fallbackReady = { false }; debugBrowseState = null; populatedHeroDown = null
    }

    /** Uygulama içinde seçili bir öğe var mı. */
    @Volatile var anyFocus = false
    /** Büyük film (Oynat) ve ilk sıranın ilk kartı; ana sayfa açıkken dolu. */
    var hero: FocusRequester? = null
    var firstRow: FocusRequester? = null
    var firstRowReady: () -> Boolean = { false }
    /** Scroll back to a lazy hero that is no longer composed. */
    var revealHero: (() -> Boolean)? = null
    var recoverVisible: ((Boolean) -> Boolean)? = null
    var repairBrowseLeaf: ((Boolean) -> Boolean)? = null
    var debugBrowseState: (() -> String)? = null
    var populatedHeroDown: (() -> Boolean)? = null

    fun recoverAfterVertical(down: Boolean) {
        // ComposeView may retain native focus when no Compose leaf is focused.
        if (repairBrowseLeaf?.invoke(down) == true) return
        if (!anyFocus) recover(down)
    }
    /** Ekrandaki başka ızgara (Canlı TV vb.) ilk öğesi. */
    var fallback: FocusRequester? = null
    var fallbackReady: () -> Boolean = { false }

    /** Seçici üst bardayken (MainActivity aşağı oku buradan yönlendirir). */
    @Volatile var navFocused = false

    /** Üst bardan aşağı: ana sayfada büyük film, Canlı TV vb. ızgarada ilk öğe. */
    private fun request(target: FocusRequester?, moved: () -> Boolean): Boolean =
        target != null && runCatching { target.requestFocus(); moved() }.getOrDefault(false)

    fun navDown(): Boolean {
        if (request(hero) { anyFocus && !navFocused }) return true
        if (firstRowReady() && request(firstRow) { anyFocus && !navFocused }) return true
        if (fallbackReady() && request(fallback) { anyFocus && !navFocused }) return true
        return revealHero?.invoke() == true
    }

    fun recover(down: Boolean): Boolean {
        if (recoverVisible?.invoke(down) == true) return true
        if (down && firstRowReady() && request(firstRow) { anyFocus }) return true
        if (request(hero) { anyFocus }) return true
        return fallbackReady() && request(fallback) { anyFocus }
    }
}

/** Kanal/film ızgarasının ilk kartı: üst bardan aşağı basınca seçici buraya gelir. */
val LocalFirstItemFocus = androidx.compose.runtime.staticCompositionLocalOf<Pair<FocusRequester, androidx.compose.runtime.MutableState<Boolean>>> {
    FocusRequester() to androidx.compose.runtime.mutableStateOf(false)
}

/** TV'de sıra kartlarının yüksekliği ve altındaki bilgi alanı. */
private val ROW_CARD_TV = 124.dp
/** TV: bir sırada görünen kart sayısı ve kartlar arası boşluk. */
private const val ROW_VISIBLE = 8 // sahip 2026-12-16: sırada 8 film
/** TV ana sayfa ilk sırası: ekranda en çok 13 film (sahip 2026-12-15). */
private const val ROW_VISIBLE_HOME = 13
private val ROW_GAP_TV = 14.dp
/** TV sıra başlığı yüksekliği (sabit: 3 sıra tam sığsın). */
private val ROW_HEADER_TV = 30.dp

/** Bir sıraya odak gelince o sırayı üst barın hemen altına kaydırır (y: sıranın ekrandaki üst kenarı, piksel). */
private val LocalRowSnap = androidx.compose.runtime.staticCompositionLocalOf<(androidx.compose.ui.layout.LayoutCoordinates?) -> Unit> { { } }

// ---------------------------------------------------------------- Üst menü

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun TopNav(vm: MainViewModel, wide: Boolean, onSettings: () -> Unit, onHelp: () -> Unit, down: FocusRequester, onMeasured: (Int) -> Unit = {}, onPillBottomMeasured: (Int) -> Unit = {}) {
    // Sahibin tasarımı (2026-12-12): logo | ara + mikrofon tek kapsülde | kırmızı seçili sekmeler kapsülü; sağdaki simgeler yok
    // (Ayarlar logo menüsünde, Listem sekmelerde)
    val navDown = Modifier.focusProperties { this.down = down }
    val pill = RoundedCornerShape(26.dp)
    val tvW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val compactTv = wide && tvW < 1000.dp
    @Composable
    fun divider() = Box(Modifier.padding(horizontal = if (wide) 14.dp else 6.dp).width(1.dp).height(if (wide) 26.dp else 26.dp).background(Color.White.copy(alpha = 0.3f)))
    Row(
        Modifier.fillMaxWidth()
            .then(if (wide) Modifier.testTag("ftv_tv_nav_frame").onGloballyPositioned { onMeasured(it.size.height) } else Modifier.background(Background))
            .onFocusChanged { TvFocus.navFocused = it.hasFocus }.then(navDown)
            .padding(start = if (wide) tvW * 0.036f else 8.dp, end = if (wide) tvW * 0.041f else 8.dp, top = if (wide) 18.dp else 8.dp, bottom = if (wide) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LogoMenu(vm, wide, onSettings, onHelp)
        if (wide) Spacer(Modifier.width((tvW * 0.039f).coerceAtLeast(12.dp))) else divider()
        // Sahibin tasarımı (2026-12-15): "Ara" yazılı arama + mikrofon tek koyu kapsülde
        Row((if (wide) Modifier.width(tvW * 0.177f).testTag("ftv_tv_search_pill") else Modifier).clip(pill).border(1.dp, Color.White.copy(alpha = if (wide) 0.4f else 0.45f), pill).then(if (wide) Modifier else Modifier.background(Color(0xFF141414).copy(alpha = 0.85f))),
            verticalAlignment = Alignment.CenterVertically) {
            Row((if (wide) Modifier.weight(1f) else Modifier).then(navDown).tvCard(outline = false, shape = pill, focusScale = if (wide) 1f else 1.08f, focusShadow = if (wide) 0.dp else 20.dp) { vm.searchOpen = true }.padding(horizontal = if (wide) 16.dp else 9.dp, vertical = if (wide) 6.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, "Ara", tint = Color.White, modifier = Modifier.size(20.dp))
                if (wide) { Spacer(Modifier.width(8.dp)); Text("Ara", color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(0.dp)) }
            }
            if (!wide) Box(Modifier.width(1.dp).height(18.dp).background(Color.White.copy(alpha = 0.35f)))
            Box(navDown.tvCard(outline = false, shape = pill, focusScale = if (wide) 1f else 1.08f, focusShadow = if (wide) 0.dp else 20.dp) { vm.startVoiceSearch() }.padding(horizontal = if (wide) 14.dp else 9.dp, vertical = if (wide) 5.dp else 7.dp)) {
                Icon(Icons.Rounded.Mic, "Sesli ara", tint = Color.White, modifier = Modifier.size(if (wide) 20.dp else 20.dp))
            }
        }
        if (wide) Spacer(Modifier.width((tvW * 0.021f).coerceAtLeast(10.dp))) else divider()
        @Composable
        fun tab(t: Tab, slot: Modifier = Modifier) {
            val sel = vm.tab == t
            Row(
                slot.then(if (wide) Modifier.height(35.dp).testTag("ftv_tv_nav_" + t.name)
                    .then(if (t == Tab.FILMS) Modifier.onGloballyPositioned {
                        onPillBottomMeasured(kotlin.math.round(it.positionInRoot().y + it.size.height).toInt())
                    } else Modifier) else Modifier)
                    .then(if (wide && sel) Modifier.shadow(14.dp, pill, ambientColor = Accent1, spotColor = Accent1) else Modifier)
                    .then(navDown.tvCard(outline = false, shape = pill, focusScale = if (wide) 1f else 1.08f, focusShadow = if (wide) 8.dp else 20.dp) { vm.selectTab(t) })
                    // TV: her sekme ayrı koyu kapsül, seçili olan parlak kırmızı (sahibin tasarımı 2026-12-15)
                    .then(if (wide && !sel) Modifier.border(1.dp, Color.White.copy(alpha = 0.4f), pill) else Modifier) // içi şeffaf, yalnız çizgi (sahip 2026-12-15)
                    .background(if (sel) Brush.verticalGradient(listOf(Color(0xFFFF2A35), Accent1)) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                    .padding(horizontal = if (wide) 4.dp else 10.dp, vertical = if (wide) 1.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                Icon(tabIcon(t), null, tint = Color.White, modifier = Modifier.size(if (wide && !compactTv) 20.dp else 16.dp))
                Spacer(Modifier.width(if (wide && compactTv) 4.dp else 6.dp))
                Text(t.label, color = Color.White, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold,
                    style = if (wide) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium, maxLines = 1,
                    fontSize = if (compactTv) 11.sp else androidx.compose.ui.unit.TextUnit.Unspecified, softWrap = false)
            }
        }
        val pillMod = Modifier.clip(pill).border(1.dp, Color.White.copy(alpha = 0.28f), pill).background(Color.Black.copy(alpha = 0.4f))
        // TV: sekme kapsülü sağ kenara kadar uzar, sekmeler eşit aralıklı; Listem logo menüsünde (sahibin tasarımı 2026-12-12)
        if (wide) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val tabs = NAV_TABS.filter { it != Tab.LISTS && it != Tab.HOME }
            tabs.forEach { t -> tab(t, Modifier.weight(1f)) }
        }
        else LazyRow(
            Modifier.weight(1f, fill = false).then(pillMod),
            contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
        ) { items(NAV_TABS) { tab(it) } }
    }
}

private fun tabIcon(t: Tab) = when (t) {
    Tab.HOME -> Icons.Rounded.Home
    Tab.FILMS -> Icons.Rounded.Movie
    Tab.SERIES -> Icons.Rounded.Tv
    Tab.LIVE -> Icons.Rounded.LiveTv
    Tab.CATEGORIES -> Icons.Rounded.GridView
    Tab.LISTS -> Icons.Rounded.Bookmark
}

/** Üstteki sekmeler (sahip isteği 2026-11-30): Ana Sayfa, Filmler, Diziler, Canlı TV, Kategoriler, Listem. */
private val NAV_TABS = listOf(Tab.HOME, Tab.FILMS, Tab.SERIES, Tab.LIVE, Tab.CATEGORIES, Tab.LISTS)

/** Logo: basınca altında menü açılır (güncelleme, liste/hesap ekleme, girişler). */
@Composable
private fun LogoMenu(vm: MainViewModel, wide: Boolean, onSettings: () -> Unit, onHelp: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf<Boolean?>(null) } // true = Xtream, false = M3U
    Box {
        if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
            // Consume TV centre/enter down and up together so a held key cannot
            // accidentally navigate HOME when the settings screen closes.
            Box(Modifier.testTag("ftv_tv_logo_home")
                .semantics { contentDescription = "Ana Sayfa" }
                .onPreviewKeyEvent { event ->
                    val key = event.nativeKeyEvent
                    if (key.keyCode !in listOf(android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
                            android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)) return@onPreviewKeyEvent false
                    if (key.action == android.view.KeyEvent.ACTION_UP && !key.isCanceled) {
                        if (key.eventTime - key.downTime >= android.view.ViewConfiguration.getLongPressTimeout()) {
                            vm.settingsOpen = true; vm.settingsPage = null
                        } else vm.selectTab(Tab.HOME)
                    }
                    true
                }
                .tvCard(outline = false, shape = RoundedCornerShape(14.dp), focusScale = 1f, focusShadow = 0.dp,
                    onLongClick = { vm.settingsOpen = true; vm.settingsPage = null }) {
                    vm.selectTab(Tab.HOME)
                }.padding(3.dp)) { Logo(40) }
            Box(Modifier.testTag("ftv_tv_logo_menu")
                .tvCard(outline = false, shape = RoundedCornerShape(10.dp), focusScale = 1f, focusShadow = 0.dp) { open = true }
                .padding(3.dp)) {
                Icon(Icons.Rounded.ArrowDropDown, "Menü", tint = Color.White)
            }
        } else Row(
            Modifier.tvCard(outline = false, shape = RoundedCornerShape(14.dp)) { open = true }
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(32)
            Icon(Icons.Rounded.ArrowDropDown, "Menü", tint = Color.White)
        }
        androidx.compose.material3.DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.background(Color(0xFF1C1C1E)).widthIn(min = 280.dp).padding(vertical = 4.dp),
        ) {
            // Menü düğmeleri: yuvarlatılmış, mavi çerçeveli; yalnızca başlık (sahip isteği 2026-11-30)
            val menuShape = RoundedCornerShape(14.dp)
            @Composable
            fun entry(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, sub: String? = null, action: () -> Unit) {
                androidx.compose.material3.DropdownMenuItem(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp).clip(menuShape)
                        .border(1.5.dp, MenuBlue, menuShape).background(MenuBlue.copy(alpha = 0.08f)),
                    leadingIcon = { Icon(icon, null, tint = MenuBlue) },
                    text = {
                        Column {
                            Text(text, color = Color.White, fontWeight = FontWeight.SemiBold)
                            // alt satır (sahip 2026-12-12: "Xtream yazısı alt satırda olsun")
                            sub?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
                        }
                    },
                    onClick = { open = false; action() },
                )
            }
            entry(Icons.Rounded.Home, "Ana Sayfa") { vm.selectTab(Tab.HOME) }
            entry(Icons.Rounded.Login, "IPTV hesabı ekle", "Xtream Codes") { add = true }
            entry(Icons.Rounded.PlaylistAdd, "M3U listesi ekle") { add = false }
            entry(Icons.Rounded.ViewList, "Listelerim ve hesaplarım") { vm.selectTab(Tab.LISTS) }
            if (vm.dubEnabled) {
                entry(Icons.Rounded.Mic, "Dublaj sunucusu girişi", action = onSettings)
                entry(Icons.Rounded.RecordVoiceOver, "Ses Stüdyosu") { vm.openStudio() }
            }
            entry(Icons.Rounded.Settings, "Ayarlar") { vm.settingsOpen = true; vm.settingsPage = null }
            entry(Icons.Rounded.Info, "Yardım", action = onHelp)
            if (wide) {
                val context = LocalContext.current
                if (!TvNavDiagnostics.enabled) entry(Icons.Rounded.Info, "Kumanda teşhisini başlat") {
                    TvNavDiagnostics.start()
                    android.widget.Toast.makeText(context, "Teşhis başladı. Sorunu tekrar oluşturun.", android.widget.Toast.LENGTH_SHORT).show()
                } else entry(Icons.Rounded.Info, "Kumanda teşhisini gönder") {
                    TvNavDiagnostics.stopAndSend(context)
                    android.widget.Toast.makeText(context, "Teşhis raporu sıraya alındı.", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            entry(Icons.Rounded.SystemUpdate, "Güncellemeleri denetle") { vm.checkUpdate() }
        }
    }
    add?.let { x ->
        AddPlaylistDialog(onDismiss = { add = null }, startXtream = x) { name, source ->
            add = null
            vm.selectTab(Tab.LISTS)
            vm.addPlaylist(name, source)
        }
    }
}

// ---------------------------------------------------------------- Göz atma sayfaları

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun BrowsePage(vm: MainViewModel, kind: Tab, wide: Boolean, heroH: Dp, firstFocus: FocusRequester, heroReady: androidx.compose.runtime.MutableState<Boolean>) {
    val context = LocalContext.current
    val pad = if (wide) 36.dp else 12.dp
    // The catalogue may update while artwork resolves. Keep the selected identity
    // and stable deterministic order; a host/metadata update must not shuffle/reset the hero.
    val ftvHomeCarousel = com.iptvplayer.app.BuildConfig.FLAVOR == "ftv" && com.iptvplayer.app.BuildConfig.RELEASE_PREFIX.isEmpty() && kind == Tab.HOME
    val heroSeed=remember(kind){kotlin.random.Random.nextInt()}
    val eligiblePool=remember(kind,vm.topFilms,vm.homeFilms,vm.allFilms,vm.freeSeries,vm.allSeries){when(kind){
        Tab.SERIES -> vm.freeSeries.ifEmpty{vm.allSeries}
        Tab.FILMS -> vm.allFilms
        else -> (vm.topFilms+vm.homeFilms+vm.allFilms)
    }}
    val desired=remember(kind,vm.topFilms,vm.homeFilms,vm.allFilms,vm.freeSeries,vm.allSeries,wide,NoPoster.version){
        val arranged=when(kind){
            Tab.SERIES -> vm.freeSeries.take(8).ifEmpty{vm.allSeries.take(6)}
            Tab.FILMS -> vm.allFilms.drop(3).take(6).ifEmpty{vm.allFilms.take(6)}
            else -> (vm.topFilms.filter{(it.year?:0)>=HERO_MIN_YEAR}.take(20).filter{it.backdrop!=null}.shuffled(kotlin.random.Random(heroSeed)).take(6)+vm.homeFilms.filter{(it.year?:0)>=HERO_MIN_YEAR}.shuffled(kotlin.random.Random(heroSeed xor 31)).take(8)).distinctBy{it.url}.take(8)
        }.let{l->l.filter{(it.year?:0)>=HERO_MIN_YEAR}.ifEmpty{l}}
            .let{l->(if(wide)l.filter{it.backdrop!=null}else emptyList()).ifEmpty{l.filter{it.logo!=null}}.ifEmpty{l}}
        val preferred=arranged.withPosters().ifEmpty{eligiblePool.withPosters().distinctBy{it.url}.take(8)}
            .ifEmpty{arranged.ifEmpty{eligiblePool.take(8)}.distinctBy{it.url}.take(8)}
        // When the preferred year/backdrop filter leaves only one candidate, an
        // actually available image elsewhere in the same catalogue keeps normal F TV Home rotating.
        if(ftvHomeCarousel&&preferred.size==1)(preferred+eligiblePool.withPosters()).distinctBy{it.url}.take(8) else preferred
    }
    var selectedHeroUrl by remember(kind){mutableStateOf<String?>(null)}
    val actualHero=desired.firstOrNull{it.url==selectedHeroUrl}
        ?: eligiblePool.firstOrNull{it.url==selectedHeroUrl}
        ?: desired.firstOrNull()
    val heroes=if(actualHero!=null&&desired.none{it.url==actualHero.url})listOf(actualHero)+desired.take(7)else desired
    val heroIndex=heroes.indexOfFirst{it.url==actualHero?.url}.coerceAtLeast(0)
    SideEffect{if(selectedHeroUrl!=actualHero?.url)selectedHeroUrl=actualHero?.url}
    var paintedHeroUrl by remember(kind){mutableStateOf<String?>(null)}
    var interactionEpoch by remember(kind){mutableIntStateOf(0)}
    var touchActive by remember(kind){mutableStateOf(false)}
    // Aşağı ok: tanıtım kartından ilk sıranın (En yüksek puanlı 1000 film / Yeni diziler) ilk kartına
    val rowFocus = remember { FocusRequester() }
    val rowReady = remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        TvFocus.hero = firstFocus; TvFocus.firstRow = rowFocus; TvFocus.firstRowReady = { rowReady.value }
        onDispose { if (TvFocus.hero === firstFocus) { TvFocus.hero = null; TvFocus.firstRow = null; TvFocus.firstRowReady = { false }; TvFocus.revealHero = null } }
    }
    fun playLive(list: List<Channel>, i: Int) = PlayerActivity.start(context, list, i)

    // 2026-12-03 (sahip videosu: ana sayfada ilk bir saniye başka sıralar/film görünüp sonra değişiyordu):
    // ana sayfa katalog hazır olana kadar yalnız yükleniyor göstergesi gösterir
    if ((vm.allFilms.isEmpty() && vm.browseLoading && kind != Tab.HOME) ||
        (kind == Tab.HOME && !vm.showPartialHome && (!vm.catalogReady || (vm.topFilms.isEmpty() && vm.browseLoading)))) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (kind == Tab.HOME && vm.catalogTimedOut) {
                // 90 sn'de IPTV kataloğu gelmedi: sonsuz bekleme yerine neden ve seçenek
                val retry = remember { FocusRequester() }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("IPTV film listesi 90 saniyede yüklenemedi.", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text("Hesap sunucusu yavaş ya da yanıt vermiyor olabilir. Yükleme arkada sürüyor.", color = Color.White.copy(alpha = 0.7f))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { vm.catalogTimedOut = false }, modifier = Modifier.focusRequester(retry),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent1)) { Text("Beklemeye devam et") }
                        OutlinedButton(onClick = { vm.showPartialHome = true }) { Text("Ana sayfayı yine de aç", color = Color.White) }
                    }
                }
                LaunchedEffect(Unit) { runCatching { retry.requestFocus() } }
            }
            // Ekranın tam ortasında yalnız "Yükleniyor..." (sahip 2026-12-04)
            else Text("Yükleniyor...", color = Color.White, style = MaterialTheme.typography.titleLarge)
        }
        return
    }

    // Kumanda (2026-11-30 takılma hatası): aşağı/yukarı ok odağı taşıyamazsa liste bir sıra kaydırılır ve yeniden denenir
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val navPx = with(density) { navHeight(wide).toPx() }
    val screenBottomPx = with(density) { screenH.toPx() }
    val screenCenterPx = (navPx + screenBottomPx) / 2f
    // Açılışta bazen sayfa kayık açılıyordu (TV ilk odağı bir sıraya verip sonra büyük filme dönünce iki kaydırma yarışıyordu):
    // tek kaydırma işi var, yenisi eskisini iptal eder; büyük film seçiliyken sayfa hep en başta durur
    var scrollJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val heroHasFocus = remember { mutableStateOf(false) }
    // İBRAHİM kilidi (sahip 2026-12-15): ekrana çizilen sıralarda da Aksiyon'un ilk kartı Eşref Tek (F TV'de değişiklik yok)
    val posterVersion = NoPoster.version
    val pinCatalog = remember(vm.allSeries, vm.allFilms) { vm.pinCatalog() }
    val pinnedGenres = remember(kind, vm.homeGenres, vm.allSeries, vm.allFilms, posterVersion) {
        if (kind == Tab.HOME) com.iptvplayer.app.Brand.pinRows(vm.homeGenres, pinCatalog) else vm.homeGenres
    }
    val pinnedSeries = vm.seriesSections
    val firstRowHasFocus = remember { mutableStateOf(false) }
    val carouselOwner=androidx.compose.ui.platform.LocalLifecycleOwner.current
    var carouselActive by remember(carouselOwner){mutableStateOf(carouselOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))}
    androidx.compose.runtime.DisposableEffect(carouselOwner){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,_->carouselActive=carouselOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)}
        carouselOwner.lifecycle.addObserver(observer)
        onDispose{carouselOwner.lifecycle.removeObserver(observer)}
    }
    val heroVisible= listState.layoutInfo.visibleItemsInfo.firstOrNull{it.index==0}?.let{
        val viewport=listState.layoutInfo
        val visible=(minOf(it.offset+it.size,viewport.viewportEndOffset)-maxOf(it.offset,viewport.viewportStartOffset)).coerceAtLeast(0)
        visible>=it.size*0.6f
    }?:false
    val currentCandidates by rememberUpdatedState(heroes)
    val mayRotate=carouselActive&&heroVisible&&!touchActive&&!listState.isScrollInProgress&&
        (ftvHomeCarousel||!wide||(!heroHasFocus.value&&!firstRowHasFocus.value))&&vm.details==null&&!vm.searchOpen&&!vm.settingsOpen&&
        actualHero!=null&&heroes.size>1
    // F TV Home 367/377 used a 10-second interval. Its automatic TV initial focus
    // is not viewer interaction, and an image-loader callback must not restart the clock.
    // Real touch, DPAD activity, scrolling, overlays and lost visibility still suspend it.
    val paintedRotationKey=ftvHomeCarousel||paintedHeroUrl==actualHero?.url
    LaunchedEffect(actualHero?.url,mayRotate,interactionEpoch,paintedRotationKey){
        if(mayRotate){
            // An unreachable poster cannot lock carousel forever. Give it longer than
            // a painted image, keep the real title, and allow manual dots at any time.
            delay(if(ftvHomeCarousel||paintedHeroUrl==actualHero?.url)10_000L else 15_000L)
            val order=currentCandidates
            val at=order.indexOfFirst{it.url==actualHero?.url}
            if(at>=0&&order.size>1){selectedHeroUrl=order[(at+1)%order.size].url;paintedHeroUrl=null}
        }
    }

    // Hiç afişi kalmayan sıra (sahip 2026-12-19: afişsiz gösterilmez) başlığıyla birlikte kalkar: boş sırada seçilecek kart olmadığı
    // için aşağı basınca sayfa ona kayıp geri dönüyordu (2026-12-23). Afişler sonradan elendikçe NoPoster.version bunu yeniler.
    val shownSeries = remember(pinnedSeries, posterVersion) { pinnedSeries.filter { it.second.anyPoster() } }
    val newSeries = remember(vm.freeSeries, posterVersion) { vm.freeSeries.filter { (it.year ?: 0) >= 2015 }.takeIf { it.anyPoster() }.orEmpty() }
    val turkishSeries = remember(vm.freeSeries, posterVersion) { vm.freeSeries.filter { it.language == "tr" }.takeIf { it.size >= 4 && it.anyPoster() }.orEmpty() }
    val freeSeriesGroups = remember(vm.freeSeries, posterVersion) {
        vm.freeSeries.groupBy { it.group }.entries.sortedByDescending { it.value.size }.map { it.key to it.value }.filter { it.second.size >= 6 && it.second.anyPoster() }
    }
    val firstSeriesKey = if (kind == Tab.SERIES) when {
        newSeries.isNotEmpty() -> "fs_new"
        turkishSeries.isNotEmpty() -> "fs_tr"
        freeSeriesGroups.isNotEmpty() -> "fs_" + freeSeriesGroups.first().first
        shownSeries.isNotEmpty() -> "ss_" + shownSeries.first().first
        else -> null
    } else null
    val recentFilms = vm.continueWatching().takeIf { l -> posterVersion >= 0 && l.any { NoPoster.okSaved(it) && !NoPoster.isWide(it) } }.orEmpty()
    val continueKey = "browse_continue_watching"
    // The viewport may show a preceding row while focus is centered on another one.
    // Keep a stable LazyColumn key and use actual focus, not firstVisibleItemIndex.
    val focusedGenre = remember(kind) { mutableStateOf<String?>(null) }
    val genreFocusTargets = remember(kind) { mutableMapOf<String, FocusRequester>() }
    val genreLeafTargets = remember(kind) { mutableMapOf<String, TvRowFocusHandle>() }
    // Focus recovery is a separate transaction from decorative scroll/row centering.
    // A lazy detach must not cancel the work that restores input focus.
    var verticalJob by remember(kind) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var intendedIndex by remember(kind) { mutableIntStateOf(-1) }
    var intendedKey by remember(kind) { mutableStateOf<Any?>(null) }
    val pendingSnap = remember(kind) { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val userMoved = remember { mutableStateOf(wide && kind == Tab.HOME && vm.topStripReturnPending) }
    fun centerRow(lc: androidx.compose.ui.layout.LayoutCoordinates?) {
        if (!wide || !userMoved.value || heroHasFocus.value || lc == null || !lc.isAttached) return
        scrollJob?.cancel()
        scrollJob = scope.launch {
            if (!lc.isAttached) return@launch
            val distance = lc.positionInRoot().y + lc.size.height / 2f - screenCenterPx
            if (kotlin.math.abs(distance) > 2f) listState.animateScrollBy(distance,
                androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
        }
    }
    var verticalEpoch by remember(kind) { mutableIntStateOf(0) }
    var previousGenreIndex by remember(kind) { mutableIntStateOf(-1) }
    fun requester(item: androidx.compose.foundation.lazy.LazyListItemInfo): FocusRequester? =
        (item.key as? String)?.let(genreFocusTargets::get)
            ?: when {
                item.index == 0 && heroReady.value -> firstFocus
                item.index == 1 && rowReady.value -> rowFocus
                else -> null
            }
    val topFocusInset = 0f // Focus outline stays inside the unchanged card bounds
    fun firstRowHasLeaf(): Boolean {
        if (wide) {
            val key = if (kind == Tab.SERIES) firstSeriesKey else "browse_top_films"
            if (key != null) genreLeafTargets[key]?.let { return it.hasLeaf() }
        }
        return firstRowHasFocus.value
    }
    fun hasBrowseLeaf(): Boolean = TvFocus.navFocused || heroHasFocus.value || firstRowHasLeaf() ||
        genreLeafTargets.values.any { it.hasLeaf() }

    fun focusedRowCoordinates(key: Any): androidx.compose.ui.layout.LayoutCoordinates? =
        (key as? String)?.let(genreLeafTargets::get)?.coordinates()?.takeIf { it.isAttached }

    fun isPhysicalRowVisible(key: Any): Boolean {
        val coordinates = focusedRowCoordinates(key) ?: return false
        val top = coordinates.positionInRoot().y
        val bottom = top + coordinates.size.height
        // TOP1000 cards scale on focus. Keep their measured row and focus
        // outline inside the viewport, not just the unscaled lazy item.
        val inset = if (key == "browse_top_films") topFocusInset else 0f
        return top.isFinite() && top >= navPx + inset - 3f && bottom <= screenBottomPx - inset + 3f
    }

    fun focusVisibleItem(item: androidx.compose.foundation.lazy.LazyListItemInfo): Boolean {
        val row = (item.key as? String)?.let(genreLeafTargets::get)
        if (row != null) return isPhysicalRowVisible(item.key) && row.focusVisibleLeaf()
        val target = requester(item) ?: return false
        runCatching { target.requestFocus() }
        return when (item.index) {
            0 -> heroHasFocus.value
            1 -> firstRowHasFocus.value || (item.key != "browse_top_films" &&
                rowReady.value && !heroHasFocus.value && !TvFocus.navFocused && TvFocus.anyFocus)
            else -> false
        }
    }

    fun restoreInView(down: Boolean): Boolean {
        val layout = listState.layoutInfo
        val candidates = layout.visibleItemsInfo.filter {
            requester(it) != null && it.offset + it.size > layout.viewportStartOffset && it.offset < layout.viewportEndOffset
        }
        val goal = intendedKey
        val anchor = layout.visibleItemsInfo.firstOrNull { goal != null && it.key == goal }?.index
            ?: if (intendedIndex >= 0) intendedIndex else previousGenreIndex
        val closest = if (anchor < 0) candidates
        else candidates.sortedWith(compareBy<androidx.compose.foundation.lazy.LazyListItemInfo>(
            { if (goal != null && it.key == goal) 0 else 1 },
            { kotlin.math.abs(it.index - anchor) }, { if (down) -it.index else it.index }))
        for (item in closest) {
            if (focusVisibleItem(item)) return true
        }
        return false
    }
    androidx.compose.runtime.DisposableEffect(listState, wide) {
        val recover: (Boolean) -> Boolean = { down ->
            wide && (verticalJob?.isActive == true || restoreInView(down))
        }
        val repairLeaf: (Boolean) -> Boolean = { down ->
            // A first DOWN can arrive while the old startup scroll is still
            // settling. Recover that specific requested handoff if it ended
            // with the hero still visibly focused, not merely a missing leaf.
            if (wide && down && (intendedKey == "browse_top_films" || (kind == Tab.SERIES && intendedKey == (if (vm.update != null) "update_card" else firstSeriesKey))) && heroHasFocus.value && userMoved.value)
                verticalJob?.isActive == true || TvFocus.populatedHeroDown?.invoke() == true
            else wide && intendedIndex >= 0 && !hasBrowseLeaf() &&
                (verticalJob?.isActive == true || restoreInView(down))
        }
        val debugState: () -> String = {
            val visible = listState.layoutInfo.visibleItemsInfo
            val tracked = visible.filter { requester(it) != null }.map { item ->
                val coordinate = focusedRowCoordinates(item.key)
                "${item.index}:${(item.key as? String)?.let(genreLeafTargets::get)?.hasLeaf()}" +
                    ":${coordinate?.positionInRoot()?.y}+${coordinate?.size?.height}"
            }
            "intendedIndex=$intendedIndex intendedKey=$intendedKey previousGenre=$previousGenreIndex " +
                "focusedGenre=${focusedGenre.value} firstFocused=${firstRowHasFocus.value} heroFocused=${heroHasFocus.value} " +
                "verticalActive=${verticalJob?.isActive} tracked=$tracked " +
                "visible=${visible.map { it.index }} registry=${genreLeafTargets.size}"
        }
        if (wide) {
            TvFocus.recoverVisible = recover
            TvFocus.repairBrowseLeaf = repairLeaf
            if (com.iptvplayer.app.BuildConfig.DEBUG) TvFocus.debugBrowseState = debugState
        }
        onDispose {
            if (TvFocus.debugBrowseState === debugState) TvFocus.debugBrowseState = null
            if (TvFocus.recoverVisible === recover) TvFocus.recoverVisible = null
            if (TvFocus.repairBrowseLeaf === repairLeaf) TvFocus.repairBrowseLeaf = null
        }
    }
    // Seçili sıra bütünüyle kalkarsa (hiç afişi kalmadı) seçim yerine gelen komşu sıraya geçer, sayfa başa dönmez (sahip 2026-12-23)
    val leftRow = remember(kind) { object { var key = ""; var index = -1; var at = 0L; var epoch = -1 } }
    fun rowFocusChanged(key: String, hasFocus: Boolean) {
        if (hasFocus) {
            focusedGenre.value = key
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { previousGenreIndex = it.index; leftRow.index = it.index }
            leftRow.key = key; leftRow.epoch = verticalEpoch
        } else if (focusedGenre.value == key) focusedGenre.value = null
        leftRow.at = android.os.SystemClock.uptimeMillis()
    }
    /** Seçim kumandaya basılmadan sıradan büyük karta geçtiyse (seçili kart silindi, Android en üsttekini seçti) sayfa başa kaydırılmaz. */
    fun heroStolen() = wide && leftRow.epoch == verticalEpoch && android.os.SystemClock.uptimeMillis() - leftRow.at < STOLEN_MS
    fun rowGone(key: String) {
        val held = focusedGenre.value == key || (leftRow.key == key && android.os.SystemClock.uptimeMillis() - leftRow.at < STOLEN_MS)
        if (focusedGenre.value == key) focusedGenre.value = null
        if (!wide || !held || verticalJob?.isActive == true) return
        val epoch = verticalEpoch
        scope.launch {
            repeat(12) {
                androidx.compose.runtime.withFrameNanos { }
                if (verticalEpoch != epoch || vm.details != null || firstRowHasLeaf() || genreLeafTargets.values.any { it.hasLeaf() }) return@launch
                intendedIndex = leftRow.index; intendedKey = null
                if (restoreInView(false)) return@launch
            }
        }
    }
    // Yukarıdan sıra kalkınca (afiş sunucusu kapandı, liste yenilendi) sayfa kayıp seçili sırayı ekranın dışında bırakıyordu:
    // sıralar değişince seçili sıra görünmüyorsa yeniden ortaya alınır (2026-12-26)
    if (wide) LaunchedEffect(posterVersion, vm.homeGenres, vm.seriesSections, vm.freeSeries, vm.freeFilms, vm.steamyFilms) {
        if (!userMoved.value) return@LaunchedEffect
        repeat(3) { androidx.compose.runtime.withFrameNanos { } }
        while (verticalJob?.isActive == true || scrollJob?.isActive == true) androidx.compose.runtime.withFrameNanos { }
        val row = focusedGenre.value?.let { focusedRowCoordinates(it) } ?: return@LaunchedEffect
        val top = row.positionInRoot().y
        if (top < navPx - 3f || top + row.size.height > screenBottomPx + 3f) centerRow(row)
    }
    /** [from]: basışta seçili olan sıra. Tam o anda yukarıda bir sıra gelir ya da kalkarsa [target] kayar; hedef, seçili sıranın yeni yerinden yeniden sayılır. */
    fun seekAndFocus(first: Int, down: Boolean, dir: androidx.compose.ui.focus.FocusDirection, stableKey: Any? = null, from: Any? = null) {
        var target = first
        intendedIndex = target
        intendedKey = stableKey ?: listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }?.key
        pendingSnap.value = null
        scrollJob?.cancel()
        verticalJob?.cancel()
        // Ekranda olmayan sıra doğrudan ortaya getirilir: önce tepeye konup sonra ortalanınca sayfa geri kayıyordu
        suspend fun bringToCenter(index: Int) {
            val height = listState.layoutInfo.visibleItemsInfo.lastOrNull { it.index > 0 }?.size ?: 0
            listState.scrollToItem(index, -(screenCenterPx - height / 2f).toInt().coerceAtLeast(0))
        }
        verticalJob = scope.launch {
            try {
                if (intendedKey == "browse_top_films" && kind == Tab.HOME) {
                    listState.scrollToItem(0)
                } else if (listState.layoutInfo.visibleItemsInfo.none { it.index == target }) bringToCenter(target)
                repeat(8) {
                    androidx.compose.runtime.withFrameNanos { }
                    var items = listState.layoutInfo.visibleItemsInfo
                    if (from != null && (intendedKey == null || items.none { it.key == intendedKey })) {
                        val real = items.firstOrNull { it.key == from }?.let { it.index + if (down) 1 else -1 }
                        if (real != null && real != target && real in 0 until listState.layoutInfo.totalItemsCount) {
                            target = real; intendedIndex = real
                            if (items.none { it.index == real }) { bringToCenter(real); items = listState.layoutInfo.visibleItemsInfo }
                            intendedKey = items.firstOrNull { it.index == real }?.key
                        }
                    }
                    val preferred = intendedKey
                    val entry = if (preferred == null) items.firstOrNull { it.index == target }
                        else items.firstOrNull { it.key == preferred }
                    if (entry != null) {
                        if (intendedKey == null) intendedKey = entry.key
                        val coordinate = focusedRowCoordinates(entry.key)
                        if (coordinate != null) {
                            val top = coordinate.positionInRoot().y
                            val bottom = top + coordinate.size.height
                            // TOP1000 stays alongside the hero whenever it fits;
                            // scroll just enough to expose the entire real card
                            // and focus border. Deep genre rows retain centering.
                            val distance = if (entry.key == "browse_top_films" && kind == Tab.HOME) {
                                if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                                    listState.scrollToItem(0)
                                    androidx.compose.runtime.withFrameNanos { }
                                }
                                0f
                            } else top + coordinate.size.height / 2f - screenCenterPx
                            if (distance.isFinite() && kotlin.math.abs(distance) > 4f) {
                                // Bring the actual composed row above clipping first. Request
                                // focus only after its physical layout has been updated.
                                // TOP1000's small focus-outline inset is not a
                                // decorative animation. One measured scroll
                                // avoids competing with delayed startup moves.
                                if (entry.key == "browse_top_films") listState.scrollBy(distance)
                                else listState.animateScrollBy(distance,
                                    androidx.compose.animation.core.tween(180, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                                androidx.compose.runtime.withFrameNanos { }
                            }
                        }
                        val fresh = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry.key }
                        if (fresh != null && focusVisibleItem(fresh)) {
                            TvNavDiagnostics.record(kind.name, "SETTLED", listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, entry.index, heroHasFocus.value)
                            return@launch
                        }
                    }
                }
                if (!hasBrowseLeaf()) restoreInView(down)
                else focusManager.moveFocus(dir)
            } finally {
                if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive == true) {
                    val row = pendingSnap.value
                    pendingSnap.value = null
                    centerRow(row)
                }
            }
        }
    }
    // The details overlay has its own focus targets. Capture a real card
    // before opening it, then wait for the overlay to detach before returning
    // focus to the exact selected card (or the previously selected hero).
    var detailReturnFocus by remember(kind) { mutableStateOf<(() -> Boolean)?>(null) }
    val open: (Channel) -> Unit = { selected ->
        if (wide) {
            val activeRow = if (firstRowHasLeaf() && kind != Tab.SERIES) "browse_top_films"
                else focusedGenre.value ?: genreLeafTargets.entries.firstOrNull { it.value.hasLeaf() }?.key
            val captured = activeRow?.let(genreLeafTargets::get)?.captureRestore?.invoke()
            val heroRestore: () -> Boolean = {
                runCatching { firstFocus.requestFocus() }
                heroHasFocus.value
            }
            detailReturnFocus = captured ?: if (heroHasFocus.value) heroRestore else ({ restoreInView(false) })
        }
        vm.showDetails(selected)
    }
    LaunchedEffect(vm.details, kind) {
        if (!wide || vm.details != null) return@LaunchedEffect
        val restore = detailReturnFocus ?: return@LaunchedEffect
        // Compose may keep the overlay's previous focus until the next frame;
        // do not hand remote input to the unrelated top menu on a delayed BACK.
        repeat(12) {
            androidx.compose.runtime.withFrameNanos { }
            if (vm.details != null) return@LaunchedEffect
            if (restore()) {
                detailReturnFocus = null
                return@LaunchedEffect
            }
        }
        if (vm.details == null) {
            if (!restoreInView(false)) runCatching { firstFocus.requestFocus() }
            detailReturnFocus = null
        }
    }

    // Do not scroll before the viewer has moved the remote.
    fun handoffPopulatedHero(): Boolean {
        if (!wide || !heroHasFocus.value) return false
        val firstKey = if (kind == Tab.SERIES) (if (vm.update != null) "update_card" else firstSeriesKey ?: return false)
            else if (vm.topFilms.isNotEmpty()) "browse_top_films" else return false
        userMoved.value = true
        if (verticalJob?.isActive == true && intendedKey == firstKey) return true
        verticalEpoch++
        // This row has a stable slot just after the hero, even when the lazy
        // layout has not created a beyond-bounds item for native focus search.
        scrollJob?.cancel()
        val next = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == firstKey }
        val index = next?.index ?: 1
        intendedIndex = index
        intendedKey = firstKey
        if (next == null || (kind == Tab.HOME && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) || !focusVisibleItem(next)) {
            seekAndFocus(index, true, androidx.compose.ui.focus.FocusDirection.Down, firstKey)
        }
        return true
    }
    androidx.compose.runtime.DisposableEffect(listState, wide, kind, firstSeriesKey, vm.topFilms.isNotEmpty(), vm.update != null) {
        val handler = { handoffPopulatedHero() }
        if (wide) TvFocus.populatedHeroDown = handler
        onDispose { if (TvFocus.populatedHeroDown === handler) TvFocus.populatedHeroDown = null }
    }
    var lastVertical by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    fun atTop() = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
    var rescueJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    androidx.compose.runtime.DisposableEffect(listState, wide, firstFocus) {
        val restore: () -> Boolean = restore@{
            if (!wide || !listState.canScrollBackward) return@restore false
            if (rescueJob?.isActive == true) return@restore true
            userMoved.value = true
            scrollJob?.cancel()
            rescueJob = scope.launch {
                listState.scrollToItem(0)
                androidx.compose.runtime.withFrameNanos { }
                if (TvFocus.navFocused) runCatching { firstFocus.requestFocus() }
            }
            true
        }
        TvFocus.revealHero = restore
        onDispose { if (TvFocus.revealHero === restore) TvFocus.revealHero = null }
    }
    // 2026-12-02 (sahip videosu: aşağı inip yukarı çıkınca sayfa bir tık aşağıda kalıyordu, yukarı tuşu düzeltmiyordu):
    // odağın kendi "görünür yap" kaydırması bu animasyonu kesebiliyor; kesilirse kısa beklemeden sonra sayfa en başa atlanır
    fun scrollTop() {
        scrollJob?.cancel()
        if (!userMoved.value) { scrollJob = scope.launch { listState.scrollToItem(0) }; return }
        scrollJob = scope.launch {
            try { listState.animateScrollToItem(0) } catch (e: kotlinx.coroutines.CancellationException) { if (!kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]!!.isActive) throw e }
            delay(250)
            if (!atTop()) listState.scrollToItem(0)
        }
    }
    fun vertical(down: Boolean): Boolean {
        TvNavDiagnostics.record(kind.name, if (down) "DOWN" else "UP", listState.firstVisibleItemIndex,
            listState.firstVisibleItemScrollOffset, intendedIndex, heroHasFocus.value)
        if (down && handoffPopulatedHero()) return true
        // Preserve Claude 363 intended-row accumulation during fast presses.
        // Only one actual remote scroll transaction at a time on movie/series tabs.
        if (wide && kind != Tab.HOME) { scrollJob?.cancel(); userMoved.value = true }
        verticalEpoch++
        val dir = if (down) androidx.compose.ui.focus.FocusDirection.Down else androidx.compose.ui.focus.FocusDirection.Up
        // büyük film seçiliyken yukarı: sayfa başta değilse önce başa al
        if (!down && heroHasFocus.value && !atTop()) { scrollTop(); return true }
        // ilk sıradan yukarı (2026-12-02 zıplama videosu): odak taşınınca TV önce yarım kaydırıyor, sonra başa sıçrıyordu;
        // önce sayfa yumuşakça başa kayar, sonra Oynat seçilir (tam göründüğü için ek kaydırma olmaz)
        if (!down && firstRowHasLeaf() && heroReady.value) {
            intendedIndex = 0
            intendedKey = null
            verticalJob?.cancel()
            scrollJob?.cancel()
            scrollJob = scope.launch { listState.animateScrollToItem(0); if (!atTop()) listState.scrollToItem(0); runCatching { firstFocus.requestFocus() } }
            return true
        }
        val layout = listState.layoutInfo
        // Önceki basışın kaydırması sürerken gelen basış, seçimin henüz ayrılmadığı sıradan değil gidilen sıradan sayılır
        val heading = if (wide && verticalJob?.isActive == true && intendedIndex >= 0) intendedKey as? String else null
        val focusedKey = heading ?: if (firstRowHasLeaf()) (if (kind == Tab.SERIES) firstSeriesKey else "browse_top_films")
            else focusedGenre.value ?: genreLeafTargets.entries.firstOrNull { it.value.hasLeaf() }?.key
        val active = layout.visibleItemsInfo.firstOrNull { it.key == focusedKey }
        val step = if (down) 1 else -1
        if (wide && kind == Tab.HOME && recentFilms.isNotEmpty() && vm.update == null) {
            if (down && focusedKey == "browse_top_films") {
                val next = layout.visibleItemsInfo.firstOrNull { it.key == continueKey }
                val index = next?.index ?: (active?.index ?: 1) + 1
                seekAndFocus(index, true, dir, continueKey)
                return true
            }
            if (!down && focusedKey == continueKey) {
                seekAndFocus(1, false, dir, "browse_top_films")
                return true
            }
        }
        val maxIndex = layout.totalItemsCount - 1
        // A vertical key inside a named catalog row belongs to the adjacent row.
        // Prefer its first card when already composed; otherwise compose it then focus.
        if (wide && active != null && active.index + step in 0..maxIndex) {
            val index = active.index + step
            val key = layout.visibleItemsInfo.firstOrNull { it.index == index }?.key
            val neighbor = layout.visibleItemsInfo.firstOrNull { it.key == key }
            val entirelyVisible = neighbor != null && neighbor.offset >= layout.viewportStartOffset &&
                neighbor.offset + neighbor.size <= layout.viewportEndOffset
            if (entirelyVisible && neighbor != null) {
                // Do not discard the target on its first focus event; composition
                // and center-snap may recycle it before Android's next input frame.
                intendedIndex = index
                intendedKey = neighbor.key
                if (focusVisibleItem(neighbor)) return true
            }
            seekAndFocus(index, down, dir, from = active.key)
            return true
        }
        if (focusManager.moveFocus(dir)) return true
        val current = active?.index ?: listState.firstVisibleItemIndex
        if (maxIndex < 0) return false
        val target = (current + step).coerceIn(0, maxIndex)
        if (target == current && (down || atTop())) return false
        seekAndFocus(target, down, dir)
        return true
    }
    // Sahip 2026-12-16: seçilen sıra ekranın ORTASINA gelir (üst barın altı ile ekran altı arası); tek, yumuşak kaydırma.
    // Konum odak anında taze ölçülür; hızlı basışta yeni kaydırma kalan mesafeyi baştan hesaplar (zıplama yok)
    val snap: (androidx.compose.ui.layout.LayoutCoordinates?) -> Unit = { coordinates ->
        if (verticalJob?.isActive == true) pendingSnap.value = coordinates
        else centerRow(coordinates)
    }
    // 2026-12-06 (sahip videosu: açılışta sayfa yine bir sıra aşağı kayıp geri sıçradı): kumandaya basılana kadar odak
    // değişimi ("görünür yap") listeyi hiç kaydırmaz
    val defaultSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    val pinnedSpec = remember(defaultSpec) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override val scrollAnimationSpec get() = defaultSpec.scrollAnimationSpec
            // TV: sıralar odak gelince kendini tek kaydırmayla üst barın altına alır (snap); TV'nin kendi "görünür yap" kaydırması
            // onunla yarışıp sayfayı takılır gibi iki kez oynatıyordu (sahip 2026-12-15). Yalnız tamamen ekran dışındaki öğede devreye girer.
            // Yalnız tamamen ekran dışındaki öğede (güncelleme kartı vb.); sıralarda hemen ardından gelen snap kaydırması bunu iptal edip
            // kalan mesafeyi taze konumdan hesaplar
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
                !wide -> defaultSpec.calculateScrollDistance(offset, size, containerSize)
                !userMoved.value -> 0f
                offset + size <= 0f || offset >= containerSize -> defaultSpec.calculateScrollDistance(offset, size, containerSize)
                else -> 0f
            }
        }
    }
    // İlk sıra (büyük filmin altı) seçilince sayfa en başta kalır: büyük film + ilk sıra birlikte görünür
    val snapTop: (androidx.compose.ui.layout.LayoutCoordinates?) -> Unit = {
        if (wide && userMoved.value && !atTop()) {
            scrollJob?.cancel()
            scrollJob = scope.launch { try { listState.animateScrollToItem(0) } catch (e: kotlinx.coroutines.CancellationException) { throw e }; if (!atTop()) listState.scrollToItem(0) }
        }
    }
    // Kumandayla gezinme her sırayı tanımalı (sahip 2026-12-23, "Diziler'de aşağı basınca ekran zıplıyor"): tanınmayan bir sıra
    // seçiliyken gecikmeli odak kurtarma (MainActivity.deferTvFocusRecovery) "seçili bir şey yok" sanıp sayfayı eski sıraya çekiyordu.
    // Yeni eklenen her sıra trackedRow ya da TrackedBlock ile çizilir.
    @Composable
    fun trackedRow(key: String, title: String, cards: List<Channel>, numbered: Boolean = false, onAll: () -> Unit) {
        if (!wide) {
            ExpandRow(title, cards, wide, pad, numbered = numbered,
                firstFocus = if (key == "fs_new") rowFocus else null,
                firstReady = if (key == "fs_new") rowReady else null, onAll = onAll, onOpen = open)
            return
        }
        val entry = remember(key, firstSeriesKey) { if (key == firstSeriesKey) rowFocus else FocusRequester() }
        androidx.compose.runtime.DisposableEffect(key, entry, wide) {
            if (wide) genreFocusTargets[key] = entry
            onDispose {
                if (genreFocusTargets[key] === entry) genreFocusTargets.remove(key)
                rowGone(key)
            }
        }
        ExpandRow(title, cards, wide, pad, numbered = numbered,
            firstFocus = entry, firstReady = if (key == firstSeriesKey) rowReady else null,
            verticalEpoch = { verticalEpoch }, onRowHandle = { handle ->
                if (wide && handle != null) genreLeafTargets[key] = handle else genreLeafTargets.remove(key)
            }, onRowFocus = { hasFocus ->
                if (wide) rowFocusChanged(key, hasFocus)
            }, onAll = onAll, onOpen = open)
    }
    /** Kartları tek tek izlenmeyen bölüm (güncelleme kartı, canlı kanal sırası): seçili olduğu bilinir, odak ilk öğesine verilir. */
    @Composable
    fun TrackedBlock(key: String, content: @Composable () -> Unit) {
        if (!wide) { content(); return }
        val entry = remember(key) { FocusRequester() }
        val hasLeaf = remember(key) { mutableStateOf(false) }
        val coordinates = remember(key) { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
        androidx.compose.runtime.DisposableEffect(key, entry) {
            val handle = TvRowFocusHandle({ hasLeaf.value },
                { runCatching { entry.requestFocus() }; hasLeaf.value }, { coordinates.value })
            genreFocusTargets[key] = entry
            genreLeafTargets[key] = handle
            onDispose {
                if (genreFocusTargets[key] === entry) genreFocusTargets.remove(key)
                if (genreLeafTargets[key] === handle) genreLeafTargets.remove(key)
                rowGone(key)
            }
        }
        Box(Modifier.onGloballyPositioned { coordinates.value = it }.focusRequester(entry).onFocusChanged { f ->
            hasLeaf.value = f.hasFocus
            rowFocusChanged(key, f.hasFocus)
        }) { content() }
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalRowSnap provides snap, androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pinnedSpec) {
    LazyColumn(Modifier.fillMaxSize().pointerInput(kind) {
            awaitPointerEventScope {
                while(true){
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    val pressed=event.changes.any{it.pressed}
                    if(pressed!=touchActive){touchActive=pressed;interactionEpoch++}
                }
            }
        }.onPreviewKeyEvent { e ->
            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
            interactionEpoch++
            // Basılı tutulan ok tuşu (donma): tekrar olayları en çok ~6/sn işlenir, arası yutulur; kaydırmalar birikmez
            if ((e.key == androidx.compose.ui.input.key.Key.DirectionDown || e.key == androidx.compose.ui.input.key.Key.DirectionUp) && wide) {
                val now = android.os.SystemClock.uptimeMillis()
                if (e.nativeKeyEvent.repeatCount > 0 && now - lastVertical < 170) return@onPreviewKeyEvent true
                lastVertical = now
            }
            if (e.key == androidx.compose.ui.input.key.Key.DirectionDown || e.key == androidx.compose.ui.input.key.Key.DirectionUp ||
                e.key == androidx.compose.ui.input.key.Key.DirectionLeft || e.key == androidx.compose.ui.input.key.Key.DirectionRight) userMoved.value = true
            if (!wide) return@onPreviewKeyEvent false
            when (e.key) {
                androidx.compose.ui.input.key.Key.DirectionDown -> vertical(true)
                androidx.compose.ui.input.key.Key.DirectionUp -> vertical(false)
                else -> false
            }
        }, state = listState,
        contentPadding = PaddingValues(top = if (wide) 0.dp else navHeight(wide), bottom = if (wide) screenH / 2 else 32.dp), verticalArrangement = Arrangement.spacedBy(if (wide) 0.dp else 16.dp)) {
        item {
            val hero = actualHero
            if (hero != null) HeroCard(hero, wide, heroH, pad, firstFocus, onFocused = { f -> heroHasFocus.value = f; if (f && !heroStolen()) { if (wide && kind != Tab.HOME) { scrollJob?.cancel(); scrollJob = scope.launch { listState.scrollToItem(0) } } else scrollTop() } }, down = if (rowReady.value) rowFocus else FocusRequester.Default,
                onReady = { heroReady.value = it }, dots = heroes.size to heroIndex,
                onArtworkReady = { if(selectedHeroUrl==hero.url)paintedHeroUrl=hero.url },
                artworkReady = paintedHeroUrl==hero.url,
                onPage = { page -> heroes.getOrNull(page)?.let{if(selectedHeroUrl!=it.url){selectedHeroUrl=it.url;paintedHeroUrl=null};interactionEpoch++} },
                inList = vm.inMyList(hero), onList = { vm.toggleMyList(hero) },
                onPlay = { if (hero.isSeries) open(hero) else vm.playQueue(hero).let { (q, qi) -> PlayerActivity.start(context, q, qi, dub = vm.shouldAutoDub(hero)) } },
                onInfo = { open(hero) })
            else if (wide) EmptyPersonalHero(wide, heroH, pad, firstFocus,
                down = if (rowReady.value) rowFocus else FocusRequester.Default, onReady = { heroReady.value = it },
                loading = vm.browseLoading, onAdd = { if (!vm.browseLoading) vm.loadCatalog() })
            else Box(Modifier.padding(horizontal = pad).fillMaxWidth().height(heroH).clip(RoundedCornerShape(16.dp)).background(SurfaceColor), contentAlignment = Alignment.Center) {
                if (vm.browseLoading) CircularProgressIndicator(color = Accent1)
                else TextButton(onClick = { vm.loadCatalog() }) { Text("Filmleri ve dizileri yükle", color = Color.White) }
            }
        }
        // En yüksek puanlı 1000 film (puana göre sıralı); hemen altında "İzlemeye devam et"
        if (kind != Tab.SERIES && vm.topFilms.isNotEmpty()) item(key = "browse_top_films") {
            Box(Modifier.onFocusChanged {
                firstRowHasFocus.value = it.hasFocus
                if (it.hasFocus && !userMoved.value && heroReady.value) scope.launch {
                    if (!userMoved.value) {
                        listState.scrollToItem(0)
                        if (!userMoved.value) runCatching { firstFocus.requestFocus() }
                    }
                }
            }.then(if (wide) Modifier.focusGroup() else Modifier)) {
            // TV (sahibin tasarımı 2026-12-12): başlıksız, kartlar doğrudan tanıtım kartının altında; 2026-12-14: sıra 2dp yukarı, büyük film üste ve alta 5dp eşit
            androidx.compose.runtime.CompositionLocalProvider(LocalRowSnap provides (if (wide && kind == Tab.HOME) snapTop else snap)) {
            // Sahip 2026-12-23: TV ana sayfada büyük filmin altında 8 eşit geniş kart; sağda alt alta TOP, 1000, TÜMÜ yazan kutu
            if (wide && kind == Tab.HOME) TopWideRow(vm.topFilms, pad,
                rowHeight = (screenH - 4.dp - (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 24.dp) / HERO_RATIO_TV - 2.dp - 4.dp).coerceAtLeast(48.dp),
                firstFocus = rowFocus, firstReady = rowReady, verticalEpoch = { verticalEpoch },
                onRowHandle = { handle ->
                    if (handle != null) genreLeafTargets["browse_top_films"] = handle
                    else genreLeafTargets.remove("browse_top_films")
                },
                restoreEnd = vm.topStripReturnPending, onEndRestored = { vm.topStripReturnPending = false },
                onAll = { vm.topStripReturnPending = true; vm.openAll(if(vm.topFilms.any{it.score==null}) "Filmler (puanı doğrulanmayanlar dahil)" else "En yüksek puanlı filmler", vm.topFilms) }, onOpen = open)
            else ExpandRow("En yüksek puanlı 1000 film", vm.topFilms, wide, pad, numbered = !(wide && kind == Tab.HOME), firstFocus = rowFocus, firstReady = rowReady,
                // Sahip 2026-12-15: üstte 1.5 cm, altta yarım cm boşluk vardı; afişler büyür, ekranda en çok 13 film.
                // Büyük karta dokunulmaz: sıra-kart arası 2dp (8dp aralık - 6dp), sıranın dikey payı 3+3dp, altta 2dp
                // Sahip 2026-12-15 (2): büyük kart yarım cm yukarı (üst pay 8→4dp), afişler ekranın altına kadar iner ve büyür
                showHeader = !(wide && kind == Tab.HOME), topGap = if (wide && kind == Tab.HOME) 2.dp else 0.dp, // sıralar arası boşluk kalktı (2026-12-16): -6+8
                rowHeight = if (wide && kind == Tab.HOME) (screenH - 4.dp - (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 24.dp) / HERO_RATIO_TV - 2.dp - 4.dp).coerceAtLeast(48.dp) else null,
                verticalEpoch = { verticalEpoch },
                onRowHandle = { handle ->
                    if (wide && handle != null) genreLeafTargets["browse_top_films"] = handle
                    else genreLeafTargets.remove("browse_top_films")
                }, onRowFocus = { hasFocus -> if (wide) firstRowHasFocus.value = hasFocus },
                onAll = { vm.openAll(if(vm.topFilms.any{it.score==null}) "Filmler (puanı doğrulanmayanlar dahil)" else "En yüksek puanlı filmler", vm.topFilms) }, onOpen = open) } }
        }
        if (wide && kind == Tab.HOME && vm.topFilms.isEmpty()) item {
            EmptyPersonalTopRow(wide && kind == Tab.HOME, pad,
                (screenH - 4.dp - (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 24.dp) / HERO_RATIO_TV - 2.dp - 4.dp).coerceAtLeast(48.dp),
                focus = rowFocus, up = firstFocus, onReady = { rowReady.value = it },
                onAdd = { if (!vm.browseLoading) vm.loadCatalog() })
        }
        // Güncelleme kartı ilk sıranın altında: büyük film ve ilk sıra ekrana sığsın
        vm.update?.let { u -> item(key = "update_card") { TrackedBlock("update_card") { Box(Modifier.padding(horizontal = pad)) { UpdateCard(u.versionName, u.notes, vm.updateProgress) { vm.downloadAndInstall() } } } } }
        // İzlemeye devam et (sahip 2026-12-19): dizi bölümleri de görünür; açınca kaldığı saniyeden sürer
        if (kind == Tab.HOME && recentFilms.isNotEmpty()) item(key = continueKey) {
            val rowScope = androidx.compose.runtime.rememberCoroutineScope()
            val rowEntry = remember(continueKey) { FocusRequester() }
            androidx.compose.runtime.DisposableEffect(continueKey, rowEntry, wide) {
                if (wide) genreFocusTargets[continueKey] = rowEntry
                onDispose {
                    if (genreFocusTargets[continueKey] === rowEntry) genreFocusTargets.remove(continueKey)
                    rowGone(continueKey)
                }
            }
            ExpandRow("İzlemeye devam et", recentFilms, wide, pad, saved = true,
                firstFocus = rowEntry, verticalEpoch = { verticalEpoch },
                onRowHandle = { handle ->
                    if (handle != null) genreLeafTargets[continueKey] = handle
                    else genreLeafTargets.remove(continueKey)
                }, onRowFocus = { hasFocus ->
                    if (wide) rowFocusChanged(continueKey, hasFocus)
                }) { c ->
                if (c.url.startsWith(ArchiveSource.SCHEME)) open(c)
                else rowScope.launch { val (q, qi) = vm.continueQueue(c); PlayerActivity.start(context, q, qi) }
            }
        }
        if (kind != Tab.SERIES) {
            // Film türleri: Aksiyon, Dram, Komedi, Aile, Animasyon, Gerilim, Bilim Kurgu, Tarih, Belgesel, Savaş, sonra diğerleri
            // Sevişme ağırlıklı filmler diğer sıralarda yok; hepsi üstten 20. kategoride bir arada (sahip 2026-12-12)
            // İBRAHİM kilidi (sahip 2026-12-15): ekrana çizilen sıralarda da Aksiyon'un ilk kartı Eşref Tek
            val genreRowsShown = pinnedGenres.filter { it.second.size >= 4 && it.second.anyPoster() }
            val before = (if (vm.topFilms.isNotEmpty()) 1 else 0) + (if (kind == Tab.HOME && recentFilms.isNotEmpty()) 1 else 0)
            val steamyAt = if (vm.steamyFilms.size >= 4 && vm.steamyFilms.anyPoster()) (STEAMY_ROW - 1 - before).coerceIn(0, genreRowsShown.size) else -1
            genreRowsShown.forEachIndexed { gi, (genre, list) ->
                if (gi == steamyAt) item(key = "steamy") { trackedRow("steamy", STEAMY_TITLE, vm.steamyFilms) { vm.openAll(STEAMY_TITLE, vm.steamyFilms) } }
                item(key = "g_$genre") {
                    val key = "g_$genre"
                    val rowEntry = remember(key) { FocusRequester() }
                    androidx.compose.runtime.DisposableEffect(key, rowEntry, wide) {
                        if (wide) genreFocusTargets[key] = rowEntry
                        onDispose {
                            if (genreFocusTargets[key] === rowEntry) genreFocusTargets.remove(key)
                            rowGone(key)
                        }
                    }
                    ExpandRow(genreLabel(genre), list, wide, pad, firstFocus = rowEntry,
                        onAll = { if (kind == Tab.HOME) vm.openAll(genreLabel(genre), list) else vm.openGenre(genre) }, verticalEpoch = { verticalEpoch },
                        onRowHandle = { handle ->
                            if (handle != null) genreLeafTargets[key] = handle
                            else genreLeafTargets.remove(key)
                        }, onRowFocus = { hasFocus ->
                            if (wide) rowFocusChanged(key, hasFocus)
                        }, onOpen = open)
                }
            }
            if (steamyAt == genreRowsShown.size) item(key = "steamy") { trackedRow("steamy", STEAMY_TITLE, vm.steamyFilms) { vm.openAll(STEAMY_TITLE, vm.steamyFilms) } }
        }
        // YouTube filmleri artık yukarıdaki tür sıralarında (2026-12-03); ayrı "· YouTube" sıraları tekrar olurdu
        // Türkiye'de ücretsiz platformlarda (Filmzie, JustWatch TV, Artiflix…) yasal olarak izlenen filmler
        val recentFree = if (kind != Tab.SERIES) vm.freeFilms.filter { (it.year ?: 0) >= 2000 } else emptyList()
        if (recentFree.anyPoster()) {
            // Not aynı öğede: seçilemeyen ayrı bir öğe kumandayla inerken ara durak oluyordu
            item(key = "free_films") { Column {
                trackedRow("free_films", "Ücretsiz platformlarda yeni filmler", recentFree.take(30)) { vm.openAll("Ücretsiz filmler", recentFree) }
                if (!wide) Spacer(Modifier.height(16.dp))
                Text("Ücretsiz platform verileri: TMDB ve JustWatch. Filmler hak sahibi platformda açılır.",
                style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(horizontal = pad))
            } }
        }
        // Türkiye'de ücretsiz izlenebilen diziler (puhutv, JustWatch TV, Crunchyroll, Shahid…): platformda açılır
        if (vm.freeSeries.isNotEmpty()) {
            if (kind == Tab.HOME) {
                if (turkishSeries.isNotEmpty()) item(key = "fs_tr_home") {
                    trackedRow("fs_tr_home", "Türk dizileri", turkishSeries.take(30)) { vm.openAll("Türk dizileri", turkishSeries, inTab = Tab.SERIES) }
                }
            }
            if (kind == Tab.SERIES) {
                if (newSeries.isNotEmpty()) item(key = "fs_new") {
                    trackedRow("fs_new", "Yeni diziler", newSeries.take(40)) {
                        vm.openAll("Yeni diziler", newSeries, inTab = Tab.SERIES)
                    }
                }
                if (turkishSeries.isNotEmpty()) item(key = "fs_tr") {
                    trackedRow("fs_tr", "Türk dizileri", turkishSeries.take(40)) { vm.openAll("Türk dizileri", turkishSeries, inTab = Tab.SERIES) }
                }
                freeSeriesGroups.forEach { (g, list) ->
                    item(key = "fs_$g") {
                        trackedRow("fs_$g", "$g dizileri", list.take(40)) { vm.openAll("Diziler", vm.freeSeries, group = g, inTab = Tab.SERIES) }
                    }
                }
            }
        }
        // Klasik diziler (1940'lar … 2020'ler, "Klasik Diziler") kaldırıldı (sahip 2026-12-15); IPTV dizileri kendi kategorileriyle
        // Sahip 2026-12-15: en çok izlenen 100 dizi, altında Türk TV dizileri, Netflix, Amazon Prime, HBO Max
        if (kind == Tab.SERIES) shownSeries.forEachIndexed { si, (title, list) ->
            item(key = "ss_$title") {
                trackedRow("ss_$title", title, list.take(if (si == 0) 100 else 40), numbered = si == 0) {
                    vm.openAll(title, list, inTab = Tab.SERIES)
                }
            }
        }
        // Sağlayıcının kategori sıraları kaldırıldı: geri kalan diziler "Karışık diziler" sırasında (sahip 2026-12-15)
        if (kind == Tab.HOME && vm.homeMovieChannels.isNotEmpty()) item(key = "movie_channels") {
            TrackedBlock("movie_channels") {
                LiveRow("7/24 film kanalları", vm.homeMovieChannels, wide, pad) { i -> playLive(vm.homeMovieChannels, i) }
            }
        }
    }
    }
    // Seçici her girişte büyük filmde (Oynat): açılışta, sekme değişince ve uygulamaya geri dönünce (2026-11-30)
    suspend fun focusHero() {
        delay(350)
        val previouslyMoved = userMoved.value
        val epoch = verticalEpoch
        // Preserve the old recovery path on activity resume when no real focus
        // remains, but never interrupt a viewer's live navigation.
        if ((wide && kind == Tab.HOME && vm.topStripReturnPending) || (wide && kind != Tab.HOME && TvFocus.navFocused) || (previouslyMoved && (TvFocus.anyFocus || verticalJob?.isActive == true)) || vm.details != null) return
        scrollJob?.cancel()
        runCatching { listState.scrollToItem(0) }
        // A genuine remote press can occur during scrollToItem's suspension.
        // Never steal that input's newly selected focus or cancel its scroll.
        if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive != true ||
            (!previouslyMoved && userMoved.value) || verticalEpoch != epoch ||
            verticalJob?.isActive == true || vm.details != null) return
        runCatching { firstFocus.requestFocus() }
        delay(400)
        // Correct only an untouched startup. The viewer's DOWN may have already
        // begun revealing TOP1000 while hero still owns the old focus.
        if (!userMoved.value && vm.details == null && heroHasFocus.value &&
            listState.firstVisibleItemScrollOffset + listState.firstVisibleItemIndex > 0)
            runCatching { listState.scrollToItem(0) }
    }
    LaunchedEffect(heroes.isNotEmpty(), kind) { if (heroes.isNotEmpty()) focusHero() }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner, heroes.isNotEmpty()) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME && heroes.isNotEmpty() && vm.details == null && !vm.searchOpen) scope.launch { focusHero() }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

/** TV ekran yüksekliği: büyük film resmi bu yükseklikte çizilir. */
private var screenH = 0.dp

/** Geniş resmin sunucusu kapalıyken yerine dik afiş geldi: ekrana yayılıp bulanıklaşmaz, sağda bütün hâliyle durur (2026-12-26). */
private fun Channel.spareFor(img: String?) = img != null && backdrop != null && img != backdrop && img != com.iptvplayer.app.data.ArtworkFallback.catalogueArt(this)?.backdrop
private const val SPARE_DIM = 0.3f
@Composable
private fun SpareArt(img: String?) = coil.compose.AsyncImage(model = img, contentDescription = null, contentScale = ContentScale.Fit,
    alignment = androidx.compose.ui.BiasAlignment(0.7f, 0f), modifier = Modifier.fillMaxSize())

/** Büyük, yuvarlak köşeli tanıtım kartı. */
/** TV büyük film kartı oranı (sahip 2026-12-15: "2.06:1 gibi"). */
private const val HERO_RATIO_TV = 2.06f

@Composable
private fun HeroCard(c: Channel, wide: Boolean, height: Dp, pad: Dp, focus: FocusRequester, onFocused: (Boolean) -> Unit, down: FocusRequester, onReady: (Boolean) -> Unit,
                     dots: Pair<Int, Int>, inList: Boolean = false, onList: () -> Unit = {}, onPlay: () -> Unit, onInfo: () -> Unit, onArtworkReady: () -> Unit = {}, artworkReady:Boolean=false, onPage:(Int)->Unit={}) {
    androidx.compose.runtime.DisposableEffect(Unit) { onReady(true); onDispose { onReady(false) } }
    // TV (sahibin tasarımı 2026-11-30): tam genişlik, üst bar resmin içinde; solda "ÖNE ÇIKAN", büyük ad, bilgi satırı,
    // kırmızı Oynat + Detaylar + Listeme Ekle; altta sayfa noktaları. Telefonda yuvarlak köşeli kart.
    // Sahibin tasarımı (2026-12-12): tanıtım alanı yuvarlak köşeli çerçevede; çerçeve solda kırmızı, sağda mavi ışıltılı
    val shape = RoundedCornerShape(if (wide) 24.dp else 18.dp)
    // 2026-12-15 (sahibin F TV tasarımı): üst bar çerçevenin içinde, çerçeve baştan sona kırmızı neon ışıltılı
    val neon = SolidColor(Color(0xFFFF2A35))
    Box((if (wide) Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp) else Modifier.padding(horizontal = pad))
        .fillMaxWidth().then(if (wide) Modifier.aspectRatio(HERO_RATIO_TV) else Modifier.height(height)) // 2026-12-15 (sahip): TV'de kart 2.06:1
        .then(if (wide) Modifier.testTag("ftv_tv_hero_frame").onPreviewKeyEvent{e->
            if(e.type==androidx.compose.ui.input.key.KeyEventType.KeyDown&&dots.first>1){
                when(e.key){androidx.compose.ui.input.key.Key.PageUp->{onPage((dots.second+dots.first-1)%dots.first);true};androidx.compose.ui.input.key.Key.PageDown->{onPage((dots.second+1)%dots.first);true};else->false}
            }else false
        } else Modifier.testTag("ftv_phone_hero_frame"))
        .shadow(24.dp, shape, ambientColor = Accent1, spotColor = Accent1)
        .clip(shape).border(if (wide) 2.5.dp else 2.dp, neon, shape)) {
        // Use the same recoverable provider-art loader as actual film cards; the hero's
        // frame, crop alignment, gradients, buttons and fallback portrait treatment stay unchanged.
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3A3A3A), Color(0xFF111111))))) {
            PosterArt(c,if(wide)listOf(c.backdrop,c.logo,c.logoAlt)else listOf(c.logo,c.logoAlt,c.backdrop),
                null,Modifier.fillMaxSize(),scale=ContentScale.Crop,widthPx=1280,heightPx=720,wideFirst=wide,
                alignment=androidx.compose.ui.BiasAlignment(0.3f,-0.4f),onArtworkReady=onArtworkReady)
        }
        if (wide) {
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Background.copy(alpha = 0.92f), 0.3f to Background.copy(alpha = 0.55f), 0.6f to Color.Transparent)))
            // solda kırmızı ışıltı
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Accent1.copy(alpha = 0.28f), 0.12f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.16f to Color.Transparent, 0.5f to Color.Transparent, 0.78f to Background.copy(alpha = 0.7f), 1f to Background)))
        } else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
        Box(Modifier.fillMaxWidth().fillMaxHeight()) {
        Column(Modifier.align(Alignment.BottomStart).then(if (wide) Modifier.fillMaxWidth(0.5f) else Modifier.fillMaxWidth())
            .padding(start = if (wide) 48.dp else 16.dp, end = 16.dp, bottom = if (wide) 40.dp else 16.dp)) {
            // "F FİLM · TÜR" etiketi kaldırıldı (sahip 2026-12-15: logonun yanındaki yazılara gerek yok)
            // Sahip 2026-12-15 ("adın bir harfi alt satıra geçmiş"): kelime bölünmez; sığmazsa yazı küçülür (en çok 2 satır)
            val title = displayTitle(c).uppercase(java.util.Locale.forLanguageTag("tr"))
            val baseStyle = (if (wide) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium).copy(
                fontWeight = FontWeight.Black, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, letterSpacing = 1.sp,
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(0f, 4f), 12f))
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                val maxW = constraints.maxWidth
                val style = remember(title, maxW, baseStyle) {
                    var st = baseStyle
                    val words = title.split(' ').filter { it.isNotBlank() }
                    for (k in 0 until 14) {
                        val wordOk = words.all { w -> measurer.measure(w, st, maxLines = 1, softWrap = false).size.width <= maxW }
                        val lines = measurer.measure(title, st, constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxW)).lineCount
                        if (wordOk && lines <= 2) break
                        st = st.copy(fontSize = st.fontSize * 0.9f, lineHeight = if (st.lineHeight.isSpecified) st.lineHeight * 0.9f else st.lineHeight)
                    }
                    st
                }
                Text(title, style = style, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier=Modifier.testTag("ftv_hero_identity").semantics{stateDescription=if(artworkReady)"Afiş hazır"else "Afiş yükleniyor"})
            }
            Spacer(Modifier.height(if (wide) 10.dp else 6.dp))
            val dur = c.runtime?.let { m -> if (m >= 60) "${m / 60} sa ${m % 60} dk" else "$m dk" }
            // Bilgi satırı: sarı puan rozeti, yıl • süre, yaş sınırı kapsülü
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 10.dp)) {
                val gold = Color(0xFFF5C518)
                c.score?.let { sc ->
                    Row(Modifier.clip(CircleShape).border(1.5.dp, gold, CircleShape), verticalAlignment = Alignment.CenterVertically) {
                        Text("PUAN", color = Color.Black, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.background(gold).padding(horizontal = 8.dp, vertical = 3.dp))
                        Text("%.1f".format(sc), color = gold, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
                listOfNotNull(c.year?.toString(), c.seasons?.let { "$it sezon" + (c.episodes?.let { e -> " · $e bölüm" } ?: "") } ?: dur)
                    .takeIf { it.isNotEmpty() }?.let { Text(it.joinToString("  •  "), color = Color.White, fontWeight = FontWeight.SemiBold,
                        style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, maxLines = 1) }
                c.age?.takeIf { it.isNotBlank() }?.let { a ->
                    Text(a, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape).padding(horizontal = 10.dp, vertical = 2.dp))
                }
            }
            if (wide) cleanDescription(c.description)?.let { d ->
                Spacer(Modifier.height(12.dp))
                Text(d.replace('\n', ' '), color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodyLarge,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(if (wide) 20.dp else 10.dp))
            Row(Modifier.focusProperties { this.down = down }.onFocusChanged { onFocused(it.hasFocus) }
                .then(if (wide) Modifier.focusGroup() else Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())),
                horizontalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onPlay, modifier = Modifier.focusRequester(focus)
                    .then(if (wide) Modifier.shadow(16.dp, CircleShape, ambientColor = Accent1, spotColor = Accent1) else Modifier), shape = CircleShape,
                    contentPadding = if (wide) PaddingValues(horizontal = 30.dp, vertical = 12.dp) else ButtonDefaults.ContentPadding,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF01622), contentColor = Color.White)) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(if (wide) 28.dp else 24.dp)); Spacer(Modifier.width(6.dp))
                    Text("Oynat", fontWeight = FontWeight.Bold, style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge)
                }
                // Detaylar ve Listeye Ekle ayrı, yarı saydam yuvarlak düğmeler (sahibin tasarımı 2026-12-12)
                val dark = Color(0xFF1A1A1A).copy(alpha = 0.85f)
                Button(onClick = onInfo, shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                    contentPadding = if (wide) PaddingValues(horizontal = 24.dp, vertical = 12.dp) else ButtonDefaults.ContentPadding,
                    colors = ButtonDefaults.buttonColors(containerColor = dark, contentColor = Color.White)) {
                    Icon(Icons.Outlined.Info, null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Detaylar", fontWeight = FontWeight.SemiBold)
                }
                Button(onClick = onList, shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                    contentPadding = PaddingValues(horizontal = if (wide) 24.dp else 14.dp, vertical = if (wide) 12.dp else 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = dark, contentColor = Color.White)) {
                    Icon(if (inList) Icons.Rounded.Check else Icons.Rounded.Add, null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(4.dp))
                    Text(if (inList) "Listemde" else "Listeme Ekle", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
        }
        // Sayfa noktaları: yuvarlak, seçili olan kırmızı (sahibin tasarımı 2026-12-15)
        if (dots.first > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = if (wide) 14.dp else 4.dp), horizontalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            repeat(dots.first) { k ->
                Box(Modifier.size(if (wide) 12.dp else 8.dp).clip(CircleShape)
                    .background(if (k == dots.second) Color(0xFFFF2A35) else Color.White.copy(alpha = 0.85f))
                    .testTag("ftv_hero_dot_$k")
                    .then(if(!wide)Modifier.clickable{onPage(k)}else Modifier))
            }
        }
        }
    }
}

/** Birleşik düğmenin bir yarısı: kumandayla seçilince açık zemin. */
@Composable
private fun SplitHalf(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxHeight().background(if (focused) Color.White.copy(alpha = 0.3f) else Color.Transparent)
        .onFocusChanged { focused = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp))
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
    }
}

/** Açıklamadan bağlantı ve reklam satırlarını (YouTube "abone ol", "👉 https://…") çıkarır. */
fun cleanDescription(d: String?): String? = d?.lines()
    ?.filterNot { l -> l.contains("http", true) || l.contains("www.", true) || l.contains("👉") || l.contains("abone", true) }
    ?.joinToString("\n")?.trim()?.ifBlank { null }

@Composable
private fun Badge(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 8.dp, vertical = 4.dp))
}

@Composable
private fun GenreTile(name: String, wide: Boolean, count: Int? = null, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(if (wide) 84.dp else 64.dp)
            .tvCard(outline = false, shape = RoundedCornerShape(12.dp), onClick = onClick)
            .background(Brush.verticalGradient(listOf(Color(0xFF3B3B3F), Color(0xFF26262A)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.uppercase(java.util.Locale.forLanguageTag("tr")), color = Color.White, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
            style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            letterSpacing = 1.sp, maxLines = 2, modifier = Modifier.padding(8.dp))
        count?.let { Text("$it", color = Muted, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)) }
    }
}


private const val STEAMY_ROW = 20
private const val STEAMY_TITLE = "Tutkulu filmler"

/**
 * TV ana sayfa şeridi (sahip 2026-12-23): 8 eşit geniş ekran film, sağda dar TOP / 1000 / TÜMÜ kutusu. Şeridin iki ucu büyük
 * film kartının kenarlarıyla ([edge]) aynı hizada; tüm aralıklar eşit. Ölçüler tam piksele
 * indirilir: yuvarlama 8. kartı kesemez, artan pay kutunundur.
 */
internal data class TopStripGeometry(val cardWidth: Dp, val gap: Dp, val viewportWidth: Dp)
internal const val TOP_STRIP_FILMS = 8
private const val TOP_STRIP_END_KEY = "ftv-top-strip-all"
@Composable
internal fun topStripGeometry(screenW: Dp): TopStripGeometry {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gap = 4.dp
    // Exact whole-pixel slots: eight cards plus seven gaps, centered inside
    // the safe screen margins. No partial ninth tile and no clipped edge.
    return with(density) {
        val gapPx = gap.roundToPx()
        val cardPx = ((screenW.roundToPx() - 28.dp.roundToPx() - 7 * gapPx) / 8).coerceAtLeast(1)
        TopStripGeometry(cardPx.toDp(), gapPx.toDp(), (8 * cardPx + 7 * gapPx).toDp())
    }
}

/** TV home only: full-width eight visible ranked films, twenty scrollable, one half-width final action. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TopWideRow(list: List<Channel>, pad: Dp, rowHeight: Dp, firstFocus: FocusRequester, firstReady: androidx.compose.runtime.MutableState<Boolean>,
                       verticalEpoch: () -> Int, onRowHandle: (TvRowFocusHandle?) -> Unit, restoreEnd: Boolean = false, onEndRestored: () -> Unit = {},
                       onAll: () -> Unit, onOpen: (Channel) -> Unit) {
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val pv = NoPoster.version
    val good = remember(list, pv) { list.withPosters().distinctBy { it.url }.take(ROW_LIMIT) }
    var focusedCardKey by remember { mutableStateOf<String?>(null) }
    val shown = keepSelected(good, list) { focusedCardKey }
    val geometry = topStripGeometry(screenW)
    val gap = geometry.gap
    val cardW = geometry.cardWidth
    val shape = RoundedCornerShape(12.dp)
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
    val rowScope = androidx.compose.runtime.rememberCoroutineScope()
    var coordinates by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val attachedCards = remember { mutableMapOf<String, FocusRequester>() }
    var horizontalJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val endFocus = remember { FocusRequester() }
    val currentOnRowHandle = androidx.compose.runtime.rememberUpdatedState(onRowHandle)
    val currentShown = androidx.compose.runtime.rememberUpdatedState(shown)
    suspend fun moveTo(index: Int, forward: Boolean): Boolean {
        val films = currentShown.value
        val k = if (index == films.size) TOP_STRIP_END_KEY else films.getOrNull(index)?.url ?: return false
        val layout = rowState.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
        if (item == null || item.offset < layout.viewportStartOffset || item.offset + item.size > layout.viewportEndOffset) {
            val anchor = if (index == films.size) index else if (forward) (index - 7).coerceAtLeast(0) else index
            rowState.scrollToItem(anchor)
        }
        repeat(15) {
            androidx.compose.runtime.withFrameNanos { }
            val requester = attachedCards[k]
            if (requester != null) {
                runCatching { requester.requestFocus() }
                if (focusedCardKey == k) return true
            }
        }
        return false
    }
    LaunchedEffect(restoreEnd, shown.size) {
        if (restoreEnd && shown.isNotEmpty()) {
            if (moveTo(shown.size, true)) onEndRestored()
        }
    }
    androidx.compose.runtime.DisposableEffect(rowState) {
        val requestVisible: () -> Boolean = move@{
            val layout = rowState.layoutInfo
            val visible = layout.visibleItemsInfo.filter { it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset }
            for (item in visible) {
                val key = item.key as? String ?: continue
                val candidate = attachedCards[key] ?: continue
                runCatching { candidate.requestFocus() }
                if (focusedCardKey == key) return@move true
            }
            false
        }
        val captureRestore: () -> (() -> Boolean)? = capture@{
            val key = focusedCardKey ?: return@capture null
            val restore: () -> Boolean = {
                val requester = attachedCards[key]
                if (requester == null) false else {
                    runCatching { requester.requestFocus() }
                    focusedCardKey == key
                }
            }
            restore
        }
        currentOnRowHandle.value(TvRowFocusHandle(
            { focusedCardKey != null }, requestVisible, { coordinates }, captureRestore))
        onDispose { currentOnRowHandle.value(null) }
    }
    // Preserve Claude 363's selected-card-removal recovery in this longer strip.
    val held = remember { HeldCard() }
    val shownKeys = remember(shown) { shown.map { it.url } }
    val latestShownKeys = androidx.compose.runtime.rememberUpdatedState(shownKeys)
    KeepCardFocus(held, shownKeys, { verticalEpoch() }) { key ->
        runCatching { attachedCards[key]?.requestFocus() }
        focusedCardKey == key
    }
    Row(Modifier.fillMaxWidth().onGloballyPositioned { coordinates = it }
        .padding(vertical = 3.dp).height(rowHeight), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center) {
        androidx.compose.foundation.lazy.LazyRow(Modifier.width(geometry.viewportWidth).fillMaxHeight()
            .testTag("ftv_top1000_eight").onPreviewKeyEvent { e ->
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val forward = when (e.key) {
                    androidx.compose.ui.input.key.Key.DirectionRight -> true
                    androidx.compose.ui.input.key.Key.DirectionLeft -> false
                    else -> return@onPreviewKeyEvent false
                }
                val key = focusedCardKey ?: return@onPreviewKeyEvent false
                val current = if (key == TOP_STRIP_END_KEY) shown.size else shown.indexOfFirst { it.url == key }
                if (current < 0) return@onPreviewKeyEvent false
                if (horizontalJob?.isActive == true) return@onPreviewKeyEvent true
                val next = current + if (forward) 1 else -1
                if (next !in 0..shown.size) return@onPreviewKeyEvent true
                horizontalJob = rowScope.launch { moveTo(next, forward) }
                true
            }, state = rowState,
            horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(shown, key = { _, c -> c.url }) { i, c ->
                val entry = remember(c.url, i == 0, firstFocus) { if (i == 0) firstFocus else FocusRequester() }
                androidx.compose.runtime.DisposableEffect(c.url, entry) {
                    attachedCards[c.url] = entry
                    if (i == 0) firstReady.value = true
                    onDispose {
                        if (attachedCards[c.url] === entry) attachedCards.remove(c.url)
                        if (focusedCardKey == c.url) focusedCardKey = null
                        if (i == 0) firstReady.value = false
                    }
                }
                Box(Modifier.width(cardW).fillMaxHeight().testTag("ftv_top1000_card_"+i)
                    .focusRequester(entry)
                    .focusProperties { if (i == 0) left = FocusRequester.Cancel }
                    .onFocusChanged {
                        if (it.isFocused) { focusedCardKey = c.url; held.key = c.url; held.index = i }
                        else {
                            if (focusedCardKey == c.url) focusedCardKey = null
                            if (held.key == c.url && c.url in latestShownKeys.value) held.key = null
                        }
                    }
                    .semantics { contentDescription = displayTitle(c) }
                    .tvCard(outline = false, shape = shape, focusScale = 1f, focusShadow = 0.dp) { onOpen(c) }
                    .border(1.dp, Color.White.copy(alpha = 0.3f), shape)
                    .background(SurfaceColor)) {
                    PosterArt(c, listOf(c.backdrop, c.logo, c.logoAlt), null, Modifier.fillMaxSize(), scale = ContentScale.Crop, widthPx = 480, heightPx = 270, wideFirst = true)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))))
                    Text(displayTitle(c), color = Color.White, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 5.dp))
                    Text("${i + 1}", color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.TopStart).clip(RoundedCornerShape(topStart = 12.dp, bottomEnd = 10.dp))
                            .background(Accent1).padding(horizontal = 8.dp, vertical = 1.dp))
                    NoTurkishAudioBadge(c)
                }

            }
            item(key = TOP_STRIP_END_KEY) {
                androidx.compose.runtime.DisposableEffect(endFocus) {
                    attachedCards[TOP_STRIP_END_KEY] = endFocus
                    onDispose {
                        if (attachedCards[TOP_STRIP_END_KEY] === endFocus) attachedCards.remove(TOP_STRIP_END_KEY)
                        if (focusedCardKey == TOP_STRIP_END_KEY) focusedCardKey = null
                    }
                }
                Box(Modifier.width(cardW / 2).fillMaxHeight().testTag("ftv_top1000_end")
                    .focusRequester(endFocus).focusProperties { right = FocusRequester.Cancel }
                    .onFocusChanged {
                        if (it.isFocused) focusedCardKey = TOP_STRIP_END_KEY
                        else if (focusedCardKey == TOP_STRIP_END_KEY) focusedCardKey = null
                    }
                    .semantics { contentDescription = "TOP 1000 FİLM" }
                    .tvCard(outline = false, shape = shape, focusScale = 1f, focusShadow = 0.dp, onClick = onAll)
                    .border(1.dp, Accent1, shape).background(Brush.verticalGradient(listOf(Color(0xFF2A0A0E), Color(0xFF111111)))),
                    contentAlignment = Alignment.Center) {
                    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center) {
                        val size = with(androidx.compose.ui.platform.LocalDensity.current) {
                            minOf(maxWidth / 3.6f, maxHeight / 3.45f).toSp().value.coerceAtMost(13f).sp
                        }
                        Text("TOP\n1000\nFİLM", color = Color.White, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center, fontSize = size, lineHeight = size * 1.08f,
                            softWrap = false, maxLines = 3)
                    }
                }
            }
        }
    }
}

/**
 * Dik etiket (sahip 2026-12-21: "dik yazı olsun, her harf alt alta normal şekilde görünsün, her harf ayrı ayrı"):
 * harfler döndürülmez, her biri düz durur ve alt alta dizilir; boyu sıranın yüksekliğine sığacak kadar küçülür.
 */
@Composable
private fun VerticalLabel(text: String) {
    val chars = text.filterNot { it.isWhitespace() }.map { it.toString() }
    BoxWithConstraints(Modifier.fillMaxHeight().padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
        // TV'de sıra ~76dp: 7 harf için hücre ~10dp; büyük harf hücreye sığdığı için yazı hücreden biraz büyük tutulur
        val cell = (maxHeight / chars.size.coerceAtLeast(1)).coerceAtMost(20.dp)
        val density = androidx.compose.ui.platform.LocalDensity.current
        val size = with(density) { (cell * 1.1f).toSp() }
        val line = with(density) { cell.toSp() }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            chars.forEach { ch ->
                // Her harf tam bir hücre: harf hücreden taşsa da yer kaplamaz, son harf kesilmez (1.0.349'da son "0" ve ">" kayboluyordu)
                Box(Modifier.height(cell).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(ch, color = Color.White, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                        style = TextStyle(fontSize = size, lineHeight = line),
                        modifier = Modifier.wrapContentSize(Alignment.Center, unbounded = true))
                }
            }
        }
    }
}

/**
 * Seçili kart listeden çıkınca (afişi yüklenemedi, katalog yenilendi) Android seçimi en üste veriyor, sayfa başa zıplıyordu
 * (sahip 2026-12-23). Seçim aynı yerdeki karta geçer; araya kumanda basışı girerse dokunulmaz.
 */
private class HeldCard { var key: String? = null; var index = -1 }
@Composable
private fun KeepCardFocus(held: HeldCard, keys: List<String>, epoch: () -> Int?, request: (String) -> Boolean) {
    LaunchedEffect(keys) {
        val lost = held.key ?: return@LaunchedEffect
        val at = keys.indexOf(lost)
        if (at >= 0) { held.index = at; return@LaunchedEffect }
        held.key = null
        val target = keys.getOrNull(held.index.coerceAtMost(keys.lastIndex)) ?: return@LaunchedEffect
        val started = epoch()
        repeat(12) {
            androidx.compose.runtime.withFrameNanos { }
            if (epoch() != started || request(target)) return@LaunchedEffect
        }
    }
}

/** Yavaş TV'de sıranın seçimi bırakmasıyla büyük kartın onu alması arasında birkaç çizim geçebiliyor. */
private const val STOLEN_MS = 600L
private const val CARD_ORDINAL = "#ftv-card-"

/**
 * Seçili kartın afişi o anda elenirse kart, seçim ayrılana kadar yerinde kalır (adı yazar). Seçili kart silinince Android seçimi en üstteki
 * büyük karta veriyor, yavaş TV'de sayfa birden başa dönüyordu (2026-12-26 denemesi). [good]: gösterilecek kartlar, [all]: sıranın tamamı.
 */
@Composable
private fun keepSelected(good: List<Channel>, all: List<Channel>, selected: () -> String?): List<Channel> {
    val lost by remember(good) { androidx.compose.runtime.derivedStateOf { selected()?.takeIf { url -> good.none { it.url == url } } } }
    val url = lost
    return remember(good, all, url) {
        val at = if (url == null) -1 else all.indexOfFirst { it.url == url }
        if (at < 0) good else {
            val urls = good.mapTo(HashSet()) { it.url }
            good.toMutableList().apply { add((0 until at).count { all[it].url in urls }.coerceAtMost(size), all[at]) }
        }
    }
}

private class TvRowFocusHandle(
    val hasLeaf: () -> Boolean,
    val focusVisibleLeaf: () -> Boolean,
    val coordinates: () -> androidx.compose.ui.layout.LayoutCoordinates?,
    val captureRestore: () -> (() -> Boolean)? = { null },
)

/** Kart sırası: TV'de odaklanan kart yataya genişler, altında bilgisi görünür. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ExpandRow(title: String, list: List<Channel>, wide: Boolean, pad: Dp, numbered: Boolean = false,
                      firstFocus: FocusRequester? = null, firstReady: androidx.compose.runtime.MutableState<Boolean>? = null,
                      onAll: (() -> Unit)? = null, showHeader: Boolean = true, topGap: Dp = 0.dp, rowHeight: Dp? = null, verticalEpoch: (() -> Int)? = null, onRowHandle: ((TvRowFocusHandle?) -> Unit)? = null, onRowFocus: ((Boolean) -> Unit)? = null, saved: Boolean = false, onOpen: (Channel) -> Unit) {
    var focused by remember(list) { mutableIntStateOf(-1) }
    // TV: ekranda tam 8 kart; sağda ve solda eşit boşluk, kartlar arası eşit aralık (sahip isteği 2026-11-30)
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    // Sahip 2026-12-16: ekrana tam 3 sıra (üst barın altı / 3), sırada 8 film, afiş oranı 0.8 korunur, aralıklar eşit
    val slotH = (screenH - navHeight(wide)) / 3
    val fitH = slotH - ROW_HEADER_TV - 12.dp
    val tvPoster = if (wide && rowHeight != null) (screenW - pad * 2 - ROW_GAP_TV * (ROW_VISIBLE_HOME - 1)) / ROW_VISIBLE_HOME
        else minOf((screenW - pad * 2 - ROW_GAP_TV * (ROW_VISIBLE - 1)) / ROW_VISIBLE, fitH * 0.8f)
    val gap = if (!wide) 8.dp else if (rowHeight != null) ROW_GAP_TV else (screenW - pad * 2 - tvPoster * ROW_VISIBLE) / (ROW_VISIBLE - 1)
    val h = if (wide) rowHeight ?: (tvPoster / 0.8f) else 160.dp
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
    val rowScope = androidx.compose.runtime.rememberCoroutineScope()
    val snapRow = LocalRowSnap.current
    var rowCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    // Sırada en çok 20 kart; sonuncudan sağa basınca seçici "Tümü"ne geçer (sahip isteği 2026-11-30)
    // Afişsiz kart yok (sahip 2026-12-19, kalıcı kural; NoPoster)
    val pv = NoPoster.version
    // Sahip 2026-12-20: afişi düzgün olmayan (yatay/kare resimli) hiçbir sırada görünmez
    val previewLimit = if (wide && showHeader) TV_HEADER_ROW_LIMIT else ROW_LIMIT
    val good = remember(list, pv, previewLimit, onAll != null) {
        (if (saved) list.filter { NoPoster.okSaved(it) && !NoPoster.isWide(it) } else list.goodPosters()).let { if (onAll != null) it.take(previewLimit) else it }
    }
    var focusedCardKey by remember { mutableStateOf<String?>(null) }
    val shown = keepSelected(good, list) { focusedCardKey?.substringBeforeLast(CARD_ORDINAL) }
    val allFocus = remember { FocusRequester() }
    // Üstünde durulan kartın geniş resmi önceden indirilir: detay sayfası hazır açılır. Geçilen kartlarınki istenmez (2026-12-26:
    // her adımda üç büyük resim aynı sunucuda afişlerin önüne geçiyordu)
    val ctx = LocalContext.current
    LaunchedEffect(focused) {
        if (!wide || focused < 0) return@LaunchedEffect
        delay(1_200)
        shown.getOrNull(focused)?.backdrop?.takeIf(NoPoster::artOk)?.let {
            coil.Coil.imageLoader(ctx).execute(coil.request.ImageRequest.Builder(ctx).data(it).build())
        }
    }
    // Kumanda (sahip videosu 2026-12-12): aşağı inince sıraya hep ilk filmden girilir; sıradan çıkınca sıra başa döner
    val ownFirst = remember { FocusRequester() }
    val firstReq = firstFocus ?: ownFirst
    val firstAttached = remember { mutableStateOf(false) }
    // A wide catalog row can move on screen while focus changes, so directional
    // geometry alone can select a different card after the previous scroll.
    val trackCards = wide && (onRowFocus != null || (showHeader && onAll != null))
    val cardKeys = remember(shown, trackCards) {
        if (!trackCards) emptyList()
        else {
            val occurrences = mutableMapOf<String, Int>()
            shown.map { c ->
                val ordinal = occurrences.getOrDefault(c.url, 0)
                occurrences[c.url] = ordinal + 1
                "${c.url}$CARD_ORDINAL$ordinal"
            }
        }
    }
    val latestCardKeys = androidx.compose.runtime.rememberUpdatedState(cardKeys)
    val attachedCards = remember { mutableMapOf<String, FocusRequester>() }
    var headerLeafFocused by remember { mutableStateOf(false) }
    val currentOnRowHandle = androidx.compose.runtime.rememberUpdatedState(onRowHandle)
    androidx.compose.runtime.DisposableEffect(rowState, trackCards) {
        if (trackCards) {
            val requestVisible: () -> Boolean = move@{
                val layout = rowState.layoutInfo
                for (item in layout.visibleItemsInfo) {
                    if (item.offset + item.size <= layout.viewportStartOffset || item.offset >= layout.viewportEndOffset) continue
                    val key = item.key as? String ?: continue
                    val candidate = attachedCards[key] ?: continue
                    runCatching { candidate.requestFocus() }
                    if (focusedCardKey == key) return@move true
                }
                // Son kartı da o anda elenen sıra: seçim eski sıraya dönmesin, başlıktaki "Tümünü Gör"e gelsin
                if (latestCardKeys.value.isEmpty()) runCatching { allFocus.requestFocus() }
                headerLeafFocused
            }
            val captureRestore: () -> (() -> Boolean)? = capture@{
                if (headerLeafFocused && showHeader && onAll != null) return@capture {
                    runCatching { allFocus.requestFocus() }
                    headerLeafFocused
                }
                val key = focusedCardKey ?: return@capture null
                val restore: () -> Boolean = {
                    val requester = attachedCards[key]
                    if (requester == null) false else {
                        runCatching { requester.requestFocus() }
                        focusedCardKey == key
                    }
                }
                restore
            }
            currentOnRowHandle.value?.invoke(TvRowFocusHandle(
                { focusedCardKey != null || headerLeafFocused }, requestVisible, { rowCoords }, captureRestore))
        }
        onDispose { if (trackCards) currentOnRowHandle.value?.invoke(null) }
    }
    val held = remember { HeldCard() }
    if (trackCards) KeepCardFocus(held, cardKeys, { verticalEpoch?.invoke() }) { key ->
        runCatching { attachedCards[key]?.requestFocus() }
        focusedCardKey == key
    }
    var horizontalJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun stepCard(from: String, step: Int): Boolean {
        val ids = latestCardKeys.value
        val fromIndex = ids.indexOf(from)
        if (fromIndex < 0) return false
        if (step > 0 && fromIndex == ids.lastIndex && showHeader && onAll != null) {
            horizontalJob?.cancel()
            runCatching { allFocus.requestFocus() }
            return true
        }
        val target = ids.getOrNull(fromIndex + step) ?: return false
        val epoch = verticalEpoch?.invoke()
        horizontalJob?.cancel()
        horizontalJob = rowScope.launch {
            repeat(6) {
                if (verticalEpoch?.invoke() != epoch) return@launch
                val currentIndex = latestCardKeys.value.indexOf(target)
                if (currentIndex < 0) return@launch
                val visible = rowState.layoutInfo.visibleItemsInfo.any { it.key == target }
                val entry = attachedCards[target]
                if (!visible || entry == null) {
                    rowState.scrollToItem(currentIndex)
                }
                androidx.compose.runtime.withFrameNanos { }
                if (verticalEpoch?.invoke() != epoch) return@launch
                if (rowState.layoutInfo.visibleItemsInfo.any { it.key == target }) {
                    runCatching { attachedCards[target]?.requestFocus() }
                    if (focusedCardKey == target) return@launch
                }
            }
        }
        return true
    }
    // TV ana sayfa: ilk sıra tanıtım kartından biraz aşağıda (sahip 2026-12-13)
    // Negatif boşluk (sahip 2026-12-14): ilk sıra büyük filme yapışık, araya boşluk girmez
    Column(Modifier.layout { m, c ->
            val gapPx = topGap.roundToPx()
            val p = m.measure(c)
            layout(p.width, (p.height + gapPx).coerceAtLeast(0)) { p.place(0, gapPx) }
        }.onGloballyPositioned { rowCoords = it }
         .onFocusChanged {
            onRowFocus?.invoke(it.hasFocus)
            if (it.hasFocus) snapRow(rowCoords)
            else if (wide && !trackCards && rowState.firstVisibleItemIndex > 0) rowScope.launch { rowState.scrollToItem(0) }
        }.then(if (trackCards) Modifier.focusGroup() else Modifier)) {
        if (showHeader) Row(Modifier.fillMaxWidth().then(if (wide) Modifier.height(ROW_HEADER_TV) else Modifier).padding(start = pad, end = if (wide) pad else pad / 2), verticalAlignment = Alignment.CenterVertically) {
            Text(if (numbered) "🔥 $title" else title, style = if (wide) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f).padding(vertical = if (wide) 0.dp else 4.dp))
            // TV: kırmızı çerçeveli "Tümünü Gör ›"
            // Kırmızı çerçeveli "Tümünü Gör ›" (sahibin tasarımı)
            if (onAll != null) Text("Tümünü Gör  ›", color = Color.White, fontWeight = FontWeight.SemiBold,
                style = if (wide) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                modifier = Modifier.focusRequester(allFocus)
                    .then(if (trackCards) Modifier.onFocusChanged { headerLeafFocused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                androidx.compose.ui.input.key.Key.DirectionRight -> true
                                androidx.compose.ui.input.key.Key.DirectionLeft -> {
                                    val last = latestCardKeys.value.lastOrNull() ?: return@onPreviewKeyEvent true
                                    val req = attachedCards[last]
                                    if (req != null) runCatching { req.requestFocus() }
                                    else {
                                        horizontalJob?.cancel()
                                        val epoch = verticalEpoch?.invoke()
                                        horizontalJob = rowScope.launch {
                                            repeat(6) {
                                                if (verticalEpoch?.invoke() != epoch) return@launch
                                                val pos = latestCardKeys.value.indexOf(last)
                                                if (pos < 0) return@launch
                                                rowState.scrollToItem(pos)
                                                androidx.compose.runtime.withFrameNanos { }
                                                if (verticalEpoch?.invoke() != epoch) return@launch
                                                runCatching { attachedCards[last]?.requestFocus() }
                                                if (focusedCardKey == last) return@launch
                                            }
                                        }
                                    }
                                    true
                                }
                                else -> false
                            }
                        } else Modifier)
                    .tvCard(outline = false, shape = CircleShape, onClick = onAll)
                    .border(1.5.dp, Accent1, CircleShape).background(Color.Black.copy(alpha = 0.3f))
                    .padding(horizontal = if (wide) 16.dp else 12.dp, vertical = if (wide) 2.dp else 6.dp))
        }
        // Seçilen kart sıranın başına kayar ve genişler, diğerleri dar kalır (sahip isteği 2026-11-30)
        // TV: sıra kenar boşluklarının içinde kalır (9. kart sağ boşluğa taşmaz); 6dp pay seçili kartın büyümesi için
        // Geçiş (sahip videosu 2026-12-13, kartlar sağa sola zıplıyordu): TV'de sıranın kendi "odağı görünür yap" kaydırması kapalı;
        // seçilen kart tek bir kaydırmayla sıranın başına gelir (iki kaydırma birbiriyle yarışıyordu)
        val parentSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
        val rowSpec = remember(wide, parentSpec) {
            object : androidx.compose.foundation.gestures.BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                    if (wide) 0f else parentSpec.calculateScrollDistance(offset, size, containerSize)
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rowSpec) {
        LazyRow(state = rowState, modifier = (if (wide) Modifier.padding(horizontal = pad - 6.dp) else Modifier)
                .focusProperties { if (wide) enter = { if (firstAttached.value && rowState.firstVisibleItemIndex == 0) firstReq else FocusRequester.Default } },
            contentPadding = PaddingValues(start = if (wide) 6.dp else pad, end = if (wide) 6.dp else pad, top = if (wide && rowHeight != null) 3.dp else 6.dp, bottom = if (wide && rowHeight != null) 1.dp else 6.dp), horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.Bottom) {
            itemsIndexed(shown, key = if (trackCards) ({ i, _ -> cardKeys[i] }) else null) { i, c ->
                val cardKey = if (trackCards) cardKeys[i] else null
                val cardEntry = if (cardKey != null) remember(cardKey, i == 0, firstReq) {
                    if (i == 0) firstReq else FocusRequester()
                } else null
                if (cardKey != null && cardEntry != null) {
                    androidx.compose.runtime.DisposableEffect(cardKey, cardEntry) {
                        attachedCards[cardKey] = cardEntry
                        onDispose { if (attachedCards[cardKey] === cardEntry) attachedCards.remove(cardKey) }
                    }
                    // Ayrı: öndeki kart silinince seçili kart ilk sıraya geçer ve yalnız [cardEntry] değişir; seçim bilgisi silinmemeli
                    // (silinince sıra "seçili değil" sanılıp sayfa her basışta bir sıra geri çekiliyordu)
                    androidx.compose.runtime.DisposableEffect(cardKey) { onDispose { if (focusedCardKey == cardKey) focusedCardKey = null } }
                }
                // Çökme raporu (1.0.350, "FocusRequester is not initialized"): sıra boşalmışken ya da ilk kart çizilmemişken ona odak verilmez
                if (i == 0) androidx.compose.runtime.DisposableEffect(Unit) { firstAttached.value = true; onDispose { firstAttached.value = false } }
                if (i == 0 && firstReady != null) androidx.compose.runtime.DisposableEffect(Unit) { firstReady.value = true; onDispose { firstReady.value = false } }
                // Sahip 2026-12-19 ("bastığın zaman görüntü değişiyor, büyük ekranda tamamını göstermiyor"): seçilen kart genişleyip
                // geniş (kırpılmış) resme geçmez; afişin tamamı kalır, kart yalnız büyür ve beyaz çerçeve alır (tvCard)
                val expanded = false
                // TV: kartlar yuvarlak köşeli, ince çerçeveli; seçilen kart genişler (sahibin tasarımı 2026-11-30)
                val poster = if (wide) tvPoster else h * 2 / 3
                // Geçiş (sahip videosu 2026-12-12): genişleme ve kaydırma aynı süre ve eğriyle, birlikte akar
                val w by animateDpAsState(if (expanded) h * 16 / 9 else poster, animationSpec = androidx.compose.animation.core.snap(), label = "w") // sahip 2026-12-15: sağdaki filmi bir kerede yutar, yavaş yavaş değil
                val cardShape = RoundedCornerShape(if (wide) 12.dp else 6.dp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Box(
                        Modifier.width(w).height(h)
                            .onFocusChanged {
                                if (it.hasFocus) { focused = i; if (cardKey != null && it.isFocused) { focusedCardKey = cardKey; held.key = cardKey; held.index = i }; if (wide) rowScope.launch {
                                    // Sahip 2026-12-15 ("tüm sıra hareket ediyor, etmesin"): sıra yerinde durur; yalnız seçilen kart genişler,
                                    // önceki eski hâline döner. Genişleyen kart ekrandan taşacaksa sıra yalnız taşan kadar kayar.
                                    val info = rowState.layoutInfo
                                    val item = info.visibleItemsInfo.firstOrNull { v -> v.index == i }
                                    if (item == null) { rowState.scrollToItem(i); return@launch }
                                    val full = with(density) { w.toPx() }
                                    val end = info.viewportEndOffset - info.afterContentPadding
                                    val start = info.viewportStartOffset + info.beforeContentPadding
                                    // soldaki genişlemiş kart eski hâline dönerken bu kart sola kayar: hedef konum ona göre
                                    val posterPx = with(density) { tvPoster.toPx() }
                                    val shrink = info.visibleItemsInfo.filter { v -> v.index < i }.sumOf { v -> (v.size - posterPx).coerceAtLeast(0f).toDouble() }.toInt()
                                    val over = item.offset - shrink + full - end
                                    when {
                                        item.offset - shrink < start -> rowState.scrollBy((item.offset - shrink - start).toFloat())
                                        over > 0f -> rowState.scrollBy(over)
                                    }
                                } }
                                else {
                                    if (focused == i) focused = -1
                                    if (cardKey != null && focusedCardKey == cardKey) focusedCardKey = null
                                    if (cardKey != null && held.key == cardKey && cardKey in latestCardKeys.value) held.key = null
                                }
                            }
                            // Başlık gizliyse "Tümünü Gör" yok: oraya geçmeye çalışmak uygulamayı çökertiyordu (1.0.157, son karttan sağa basınca)

                            .then(when {
                                cardKey != null && cardEntry != null -> Modifier.focusRequester(cardEntry).onPreviewKeyEvent { event ->
                                    if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (event.key) {
                                        androidx.compose.ui.input.key.Key.DirectionLeft -> stepCard(cardKey, -1)
                                        androidx.compose.ui.input.key.Key.DirectionRight -> stepCard(cardKey, 1)
                                        else -> false
                                    }
                                }
                                i == 0 -> Modifier.focusRequester(firstReq)
                                else -> Modifier
                            })
                            // İlk filmde sola basınca odak alt sıraya kaçıp sayfa takılıyordu (sahip videosu 2026-12-12)
                            .then(if (i == 0 && wide) Modifier.focusProperties { left = FocusRequester.Cancel } else Modifier)
                            .then(if (wide) Modifier.semantics { contentDescription = displayTitle(c) } else Modifier)
                            .tvCard(outline = false, shape = cardShape) { onOpen(c) }
                            .then(if (wide) Modifier.border(1.dp, Color.White.copy(alpha = 0.3f), cardShape) else Modifier)
                            .background(SurfaceColor)
                    ) {
                        Box(Modifier.fillMaxSize()) {
                        // Geçiş (sahip videosu 2026-12-12, gri boş kart): afiş hep altta kalır, geniş resim yüklenince üstüne yumuşakça biner
                        // AsyncImage (alt kompozisyonsuz): yüzlerce kartta SubcomposeAsyncImage TV'yi yavaşlatıyordu (donma, 2026-12-16)
                        // Sahip 2026-12-20 ("yazının yarısı, kafanın yarısı görünmüyor"): afiş kırpılmaz, tamamı görünür;
                        // kenarlardaki boşluğu aynı afişin karartılmış hâli doldurur
                        // Sahip 2026-12-26 ("içleri boş"): geciken afişin yerinde filmin adı durur, gelmezse yedek afiş denenir (PosterArt)
                        PosterArt(c, c.posters, if (wide) displayTitle(c) else null, Modifier.fillMaxSize(), fill = true)
                        if (expanded && c.wideArt() != null) coil.compose.AsyncImage(
                            model = coil.request.ImageRequest.Builder(LocalContext.current).data(c.wideArt()).crossfade(false).build(),
                            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        if (expanded || !wide) {
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))))
                            Text(displayTitle(c), color = Color.White, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = if (expanded) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodySmall,
                                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
                        }
                        // Sıra numarası: sol üst köşede kırmızı sekme
                        if (numbered) Text("${i + 1}", color = Color.White, fontWeight = FontWeight.Black,
                            style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                            modifier = Modifier.align(Alignment.TopStart)
                                .clip(RoundedCornerShape(topStart = if (wide) 12.dp else 6.dp, bottomEnd = 10.dp))
                                .background(Accent1).padding(horizontal = 9.dp, vertical = 2.dp))
                        else if (Lang.isForeign(c.language) && !com.iptvplayer.app.data.FreeSource.isFree(c.url)) Text("🎙", modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                        NoTurkishAudioBadge(c,extraEnd=if(!numbered&&Lang.isForeign(c.language)&&!com.iptvplayer.app.data.FreeSource.isFree(c.url))18 else 0)
                        }
                    }
                }
            }
            // Son kartın sağında aynı hizada "Tüm filmler" kartı; basınca listenin tamamı açılır (sahip 2026-12-13)
            if (onAll != null && list.size > shown.size && !(wide && showHeader)) item(key = "all_card") {
                val cardShape = RoundedCornerShape(if (wide) 12.dp else 6.dp)
                Box(Modifier.width(if (wide) tvPoster else h * 2 / 3).height(h)
                    .tvCard(outline = false, shape = cardShape, onClick = onAll)
                    .border(1.5.dp, Accent1, cardShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF2A0A0E), Color(0xFF111111)))),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
                        Icon(Icons.Rounded.GridView, null, tint = Color.White, modifier = Modifier.size(if (wide) 40.dp else 28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(if (numbered) "Tüm filmler" else "Tümünü gör", color = Color.White, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
                            style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge)
                        Text("${list.size} ›", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        }
        val f = shown.getOrNull(focused)
        // TV: seçilen kartın bilgisi sabit yükseklikli alanda (odak gelince sıra büyüyüp sayfayı kaydırmaz)
        // TV: seçilen kartın altında ayrıca bilgi yok (kartlar ekranın altına yakın durur; bilgi detay ekranında)
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun LiveRow(title: String, list: List<Channel>, wide: Boolean, pad: Dp, onPlay: (Int) -> Unit) {
    val snapRow = LocalRowSnap.current
    var rowCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    Column(Modifier.onGloballyPositioned { rowCoords = it }
        .onFocusChanged { if (it.hasFocus) snapRow(rowCoords) }) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.padding(horizontal = pad, vertical = 4.dp))
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides MinimalBringIntoView) {
        LazyRow(contentPadding = PaddingValues(horizontal = pad, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(list) { i, c ->
                Column(Modifier.width(if (wide) 210.dp else 150.dp).tvCard(outline = false, shape = RoundedCornerShape(6.dp)) { onPlay(i) }.background(SurfaceColor)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Brush.verticalGradient(listOf(Color(0xFF2E2E32), Color(0xFF1A1A1D)))),
                        contentAlignment = Alignment.Center) {
                        val name: @Composable () -> Unit = { Text(M3uParser.cleanName(c.name), color = Color.White, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(8.dp)) }
                        if (c.logo != null) SubcomposeAsyncImage(model = c.logo, contentDescription = null, contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(18.dp), loading = { name() }, error = { name() }) else name()
                        Text("CANLI", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(3.dp)).background(Accent1).padding(horizontal = 5.dp, vertical = 1.dp))
                    }
                    Text(M3uParser.cleanName(c.name), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                }
            }
        }
        }
    }
}

/** Yatay sıra: seçilen kart yarım görünüyorsa yalnız taşan kadar kaydırılır. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private val MinimalBringIntoView = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailing = offset + size
        return when {
            offset >= 0f && trailing <= containerSize -> 0f
            offset < 0f && trailing > containerSize -> 0f
            kotlin.math.abs(offset) < kotlin.math.abs(trailing - containerSize) -> offset
            else -> trailing - containerSize
        }
    }
}

private fun displayTitle(c: Channel) = M3uParser.cleanName(c.name).replace(Regex("\\s*\\(\\d{4}\\)$"), "")

private fun metaLine(c: Channel) = listOfNotNull(
    if (c.isSeries || c.kind == "show") "Dizi" else "Film", c.group.takeIf { it.isNotBlank() }, c.year?.toString(),
    (c.score?.let { "★ %.1f".format(it) } ?: c.rating?.let { "★ %.1f/5".format(it) }), c.language?.let { Lang.badge(it) } ?: "Dil doğrulanmadı",
).joinToString("  •  ")

// ---------------------------------------------------------------- Detay

/** İçindeki bir düğme seçilince düğmenin değil, bu bölümün tamamının görünmesi istenir. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Modifier.wholeInView(): Modifier {
    val size = remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
    val responder = remember {
        object : androidx.compose.foundation.relocation.BringIntoViewResponder {
            override fun calculateRectForParent(localRect: androidx.compose.ui.geometry.Rect) =
                androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset.Zero, size.value)
            override suspend fun bringChildIntoView(localRect: () -> androidx.compose.ui.geometry.Rect?) = Unit
        }
    }
    return onSizeChanged { size.value = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }.bringIntoViewResponder(responder)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DetailsOverlay(vm: MainViewModel, c: Channel, wide: Boolean) {
    if (!wide) { PhoneDetails(vm, c); return }
    val context = LocalContext.current
    val playFocus = remember { FocusRequester() }
    // TV: 5 saniye içinde hiçbir tuşa basılmazsa film kendiliğinden açılır (sahip isteği 2026-11-30)
    var touched by remember(c) { mutableStateOf(false) }
    var countdown by remember(c) { mutableIntStateOf(if (wide && !c.isSeries) 5 else 0) }
    fun play() { touched = true; countdown = 0; val (q, qi) = vm.playQueue(c); PlayerActivity.start(context, q, qi, dub = vm.shouldAutoDub(c)) }
    LaunchedEffect(c) {
        while (countdown > 0 && !touched) { delay(1000); if (!touched) countdown-- }
        if (!touched && wide && !c.isSeries && vm.details == c) play()
    }
    @Composable
    fun action(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
        Row(Modifier.padding(vertical = 2.dp).tvCard(outline = false, shape = RoundedCornerShape(10.dp), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp))
            Text(text, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
    @Composable
    fun info(modifier: Modifier, fixed: Boolean = false) {
        Column(modifier) {
            Text(displayTitle(c), style = (if (wide) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium)
                .copy(fontWeight = FontWeight.Black), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            // Yıl · tür · süre (dizide sezon), yaş sınırı, puan
            val dur = c.runtime?.let { m -> if (m >= 60) "${m / 60} sa. ${m % 60} dk." else "$m dk." }
            val line = listOfNotNull(c.year?.toString(), (c.genres.firstOrNull() ?: c.group).takeIf { it.isNotBlank() }?.let(::genreLabel),
                c.seasons?.let { "$it sezon" + (c.episodes?.let { e -> " · $e bölüm" } ?: "") } ?: dur, c.score?.let { "★ %.1f".format(it) }).joinToString("  •  ")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(line, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                c.age?.let {
                    Spacer(Modifier.width(10.dp))
                    Text(it, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                }
                Spacer(Modifier.width(10.dp)); Text(c.language?.let { Lang.badge(it) } ?: "Dil doğrulanmadı", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            c.views?.let { Text(formatViews(it), color = Muted, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(10.dp))
            // Telefonda ekran sabit; uzun özet yalnız kendi alanında kayar (sahip 2026-12-04)
            if (fixed) Box(Modifier.weight(1f, fill = false).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                cleanDescription(c.description)?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodyLarge) }
            }
            else cleanDescription(c.description)?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodyLarge,
                maxLines = if (wide) 3 else 8, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(8.dp))
            if (c.cast.isNotEmpty()) Text("Oyuncu kadrosu: " + c.cast.joinToString(", "), color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.directors.isNotEmpty()) Text((if (c.kind == "show") "Yaratıcı: " else "Yönetmen: ") + c.directors.joinToString(", "),
                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            c.platforms?.let { Text(if (com.iptvplayer.app.data.StreamSource.platformOf(c.url)?.free == false) "$it ile açılır (üyelik)" else "Ücretsiz izle: $it", color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
            Spacer(Modifier.height(14.dp))
            // Oynat geniş ve seçili; diğer seçenekler altında alt alta (Listem, Türkçe dublajlı, Kapat)
            if (!c.isSeries) {
                Row(
                    Modifier.width(if (wide) 340.dp else 260.dp).focusRequester(playFocus)
                        .tvCard(outline = false, shape = CircleShape) { play() }
                        .background(Color.White).padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black); Spacer(Modifier.width(8.dp))
                    Text(if (countdown > 0 && !touched) "Oynat  ·  $countdown" else "Oynat", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                if (vm.dubEnabled && (Lang.isForeign(c.language) || c.language == null) && !com.iptvplayer.app.data.FreeSource.isFree(c.url) && !com.iptvplayer.app.data.StreamSource.isStream(c.url))
                    action(Icons.Rounded.Mic, "Türkçe dublajlı izle") { touched = true; val (q, qi) = vm.playQueue(c); PlayerActivity.start(context, q, qi, dub = true) }
            } else {
                // Dizide de Oynat (sahip 2026-12-15: "Oynat çıkmadı"): ilk bölümden başlar, sıradaki bölümler kuyrukta
                val eps = vm.episodes
                Row(
                    Modifier.width(if (wide) 340.dp else 260.dp).focusRequester(playFocus)
                        .tvCard(outline = false, shape = CircleShape) { touched = true; if (!eps.isNullOrEmpty()) PlayerActivity.start(context, eps, 0) }
                        .background(if (eps.isNullOrEmpty()) Color.White.copy(alpha = 0.6f) else Color.White).padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black); Spacer(Modifier.width(8.dp))
                    Text(when { eps == null && vm.episodesError == null -> "Bölümler yükleniyor…"; eps.isNullOrEmpty() -> "Bölüm bulunamadı"; else -> "Oynat" },
                        color = Color.Black, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
            }
            // Listeme ekle ve Kapat yan yana
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    action(if (vm.inMyList(c)) Icons.Rounded.Check else Icons.Rounded.Add, if (vm.inMyList(c)) "Listemde" else "Listeme ekle") { touched = true; vm.toggleMyList(c) }
                }
                Spacer(Modifier.width(8.dp))
                action(Icons.Rounded.Close, "Kapat") { vm.details = null }
            }
            // Dizide seslendirme ve alt yazı burada, oynatıcının altında değil (sahip 2026-12-20)
            if (c.isSeries) {
                var trackLabel by remember { mutableStateOf(com.iptvplayer.app.player.TrackPrefs.label(context)) }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.padding(vertical = 2.dp).tvCard(outline = false, shape = RoundedCornerShape(10.dp)) {
                        touched = true
                        com.iptvplayer.app.player.TrackPrefs.showDialog(context) { trackLabel = com.iptvplayer.app.player.TrackPrefs.label(context) }
                    }.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Outlined.Chat, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Seslendirme ve Alt Yazı", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(trackLabel, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    // TV'nin varsayılanı seçili öğeyi ekranın üst üçte birine çeker: bölümler gelince sayfa kendiliğinden aşağı kayıyor, başlık
    // kesiliyordu (sahip videosu 2026-12-24). Üst bölümde bir düğme seçiliyken sayfa hep en üstte durur; bölümlerde kaydırma aynı.
    val parentSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    val headerSpec = remember(parentSpec) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                if (size >= containerSize * 0.9f) offset else parentSpec.calculateScrollDistance(offset, size, containerSize)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Background).onPreviewKeyEvent { if (it.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) touched = true; false }) {
        val screenH = maxHeight
        if (!wide && !c.isSeries) {
            // Telefon, film: sayfa kaymaz; resim üstte, bilgiler ve düğmeler altta sabit
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().heightIn(max = screenH * 0.4f).aspectRatio(1.2f)) {
                    SubcomposeAsyncImage(model = c.wideArt(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Background)))
                }
                info(Modifier.weight(1f).padding(start = 16.dp, end = 16.dp, bottom = 12.dp), fixed = true)
            }
        } else androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides headerSpec) {
          LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                if (wide) {
                    // TV: resim tüm ekranı kaplar; yazılar ve seçenekler solda, karartılmış alanda
                    Box(Modifier.fillMaxWidth().height(screenH).wholeInView()) {
                        val img = c.wideArt(); val spare = c.spareFor(img)
                        SubcomposeAsyncImage(model = img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = if (spare) SPARE_DIM else 1f)
                        if (spare) SpareArt(img)
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Background, 0.38f to Background.copy(alpha = 0.75f), 0.65f to Color.Transparent)))
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.65f to Color.Transparent, 1f to Background)))
                        info(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.5f).padding(start = 56.dp, top = 24.dp, bottom = 24.dp))
                    }
                } else {
                    Column {
                        Box(Modifier.fillMaxWidth().aspectRatio(1.2f)) {
                            SubcomposeAsyncImage(model = c.wideArt(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Background)))
                        }
                        info(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
            if (c.isSeries) {
                item { Spacer(Modifier.height(24.dp)); Text("Bölümler", style = MaterialTheme.typography.titleLarge, color = Color.White,
                    modifier = Modifier.padding(horizontal = if (wide) 48.dp else 16.dp)) }
                val eps = vm.episodes
                when {
                    vm.episodesError != null -> item { Text(vm.episodesError!!, color = Muted, modifier = Modifier.padding(top = 10.dp)) }
                    eps == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent1) } }
                    else -> {
                        // Netflix gibi: sezon seçici, bölüm sayısı; her bölümde küçük resim, ad, süre ve özet (sahip 2026-12-12)
                        val seasons = eps.map { it.group }.distinct()
                        item(key = "season_bar") {
                            var season by remember(c) { mutableStateOf(seasons.firstOrNull()) }
                            val hp = if (wide) 48.dp else 16.dp
                            Column {
                                Text("${seasons.size} sezon · ${eps.size} bölüm", color = Muted, style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = hp, vertical = 4.dp))
                                if (seasons.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = hp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 8.dp)) {
                                    items(seasons) { sn ->
                                        val on = sn == season
                                        Box(Modifier.tvCard(outline = false, shape = CircleShape) { season = sn }
                                            .background(if (on) Color.White else SurfaceColor, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp)) {
                                            Text(sn, color = if (on) Color.Black else Color.White, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                eps.forEachIndexed { i, ep ->
                                    if (seasons.size > 1 && ep.group != season) return@forEachIndexed
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = hp, vertical = 6.dp)
                                            .tvCard(outline = false, shape = RoundedCornerShape(8.dp)) { PlayerActivity.start(context, eps, i, dub = vm.shouldAutoDub(ep)) }
                                            .padding(4.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Box(Modifier.width(if (wide) 200.dp else 130.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).background(SurfaceColor),
                                            contentAlignment = Alignment.Center) {
                                            SubcomposeAsyncImage(model = NoPoster.best(ep.logo, c.wideArt()), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp)
                                                .background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(3.dp))
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(ep.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            ep.runtime?.let { Text("$it dk.", color = Muted, style = MaterialTheme.typography.bodySmall) }
                                            ep.description?.let { Text(it, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall,
                                                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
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
    LaunchedEffect(c) { delay(250); runCatching { playFocus.requestFocus() } }
}

// ---------------------------------------------------------------- Arama

@Composable
private fun SearchOverlay(vm: MainViewModel, wide: Boolean) {
    val context = LocalContext.current
    val fr = remember { FocusRequester() }
    // Arama arka planda (2026-12-19, donma): sesli aramada her ara sonuçta tüm katalog ana iş parçacığında taranıyordu
    val results by androidx.compose.runtime.produceState(emptyList<com.iptvplayer.app.data.Channel>(), vm.searchQuery, vm.allFilms, vm.allSeries) {
        delay(150)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { vm.searchResults() }.getOrDefault(emptyList()) }
    }
    var listening by remember { mutableStateOf(false) }
    // Sesli arama bitince klavye kapanır, seçici ilk sonuca gider (2026-11-30)
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val searchFocus = androidx.compose.ui.platform.LocalFocusManager.current
    val firstResult = remember { FocusRequester() }
    var voiceDone by remember { mutableIntStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val episodeAsk = remember(vm.searchQuery) { com.iptvplayer.app.data.EpisodeQuery.parse(vm.searchQuery.trim()) }
    var episodeBusy by remember { mutableStateOf(false) }
    // "Tuzlu Kahve 9. bölüm" (sahip 2026-12-19): dizinin o bölümü doğrudan açılır
    suspend fun openEpisode(): Boolean {
        val eq = com.iptvplayer.app.data.EpisodeQuery.parse(vm.searchQuery.trim()) ?: return false
        if (episodeBusy) return true
        episodeBusy = true
        val found = try { vm.findEpisode(vm.searchQuery.trim()) } finally { episodeBusy = false }
        if (found == null) { vm.message = "${eq.title} ${eq.episode}. bölüm bulunamadı; bulunan sonuçlar aşağıda."; return false }
        val (eps, i) = found
        vm.searchOpen = false
        PlayerActivity.start(context, eps, i, dub = vm.shouldAutoDub(eps[i]))
        return true
    }
    LaunchedEffect(voiceDone) {
        if (voiceDone == 0) return@LaunchedEffect
        keyboard?.hide()
        searchFocus.clearFocus()
        if (openEpisode()) return@LaunchedEffect
        delay(300)
        runCatching { firstResult.requestFocus() }
    }
    fun speechIntent() = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
        .putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Film, dizi ya da kanal adını söyle")
    // Yedek yol: sistemin sesli arama ekranı (uygulama içi tanıma yoksa)
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { r ->
        listening = false
        val text = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) { vm.searchQuery = text; voiceDone++ }
    }
    // Uygulama içi tanıma (2026-11-30): "İşlemi şunu kullanarak tamamla" penceresi ve başka uygulamanın mikrofon izni gerekmez
    val recognizer = remember {
        if (android.speech.SpeechRecognizer.isRecognitionAvailable(context)) android.speech.SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    androidx.compose.runtime.DisposableEffect(recognizer) { onDispose { runCatching { recognizer?.destroy() } } }
    fun startRecognizer() {
        val r = recognizer
        if (r == null) {
            try { listening = true; voice.launch(speechIntent()) } catch (e: Exception) {
                listening = false; vm.message = "Bu cihazda sesli arama yok. Google uygulamasını yükleyip tekrar dene."
            }
            return
        }
        r.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(p: android.os.Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: android.os.Bundle?) {}
            override fun onPartialResults(p: android.os.Bundle?) {
                p?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { vm.searchQuery = it }
            }
            override fun onResults(p: android.os.Bundle?) {
                listening = false
                p?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { vm.searchQuery = it; voiceDone++ }
            }
            override fun onError(code: Int) {
                listening = false
                if (code == android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
                    vm.message = "Mikrofon izni yok. Ayarlar → Uygulamalar → ${com.iptvplayer.app.BuildConfig.APP_NAME} → İzinler → Mikrofon'u aç."
                else if (code != android.speech.SpeechRecognizer.ERROR_NO_MATCH && code != android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    vm.message = "Sesli arama çalışmadı (hata $code). Tekrar dene."
            }
        })
        listening = true
        r.startListening(speechIntent())
    }
    val micPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startRecognizer()
        else vm.message = "Sesli arama için mikrofon izni gerekiyor. İzin penceresinde \"İzin ver\"i seç ya da Ayarlar → Uygulamalar → ${com.iptvplayer.app.BuildConfig.APP_NAME} → İzinler'den aç."
    }
    fun listen() {
        if (listening) { recognizer?.stopListening(); listening = false; return }
        val ok = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (ok || recognizer == null) startRecognizer() else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(vm.voiceTick) { if (vm.voiceTick > 0) listen() }
    Column(Modifier.fillMaxSize().background(Background).padding(horizontal = if (wide) 40.dp else 12.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(vm.searchQuery, { vm.searchQuery = it }, singleLine = true, modifier = Modifier.weight(1f).focusRequester(fr),
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                    keyboard?.hide()
                    scope.launch { if (!openEpisode()) { searchFocus.clearFocus(); delay(300); runCatching { firstResult.requestFocus() } } }
                }),
                placeholder = { Text(if (listening) "Dinliyorum… şimdi söyle" else "Film, dizi ya da kanal ara… ya da 🎤 ile söyle") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) })
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(52.dp).tvCard(outline = false, shape = CircleShape) { listen() }
                    .background(if (listening) Accent1 else Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Mic, "Sesli ara", tint = Color.White) }
            IconButton(onClick = { vm.searchOpen = false }) { Icon(Icons.Rounded.Close, "Kapat", tint = Color.White) }
        }
        Spacer(Modifier.height(12.dp))
        episodeAsk?.let { eq ->
            Row(
                Modifier.padding(bottom = 10.dp).tvCard(outline = false, shape = CircleShape) { scope.launch { openEpisode() } }
                    .background(Color.White, CircleShape).padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black); Spacer(Modifier.width(8.dp))
                Text(if (episodeBusy) "Bölüm aranıyor…" else "${eq.title} · ${eq.season?.let { "$it. sezon " } ?: ""}${eq.episode}. bölümü aç",
                    color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
        if (vm.searchQuery.trim().length >= 2 && results.isEmpty()) Text("Sonuç yok", color = Muted)
        LazyVerticalGrid(GridCells.Adaptive(if (wide) 150.dp else 104.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(results.withPosters().distinctBy { it.url }, key = { _, c -> c.url }) { i, c ->
                Box(if (i == 0) Modifier.focusRequester(firstResult) else Modifier) {
                    if (c.isVod) PosterCard(c, false, { vm.searchOpen = false; vm.showDetails(c) }, {})
                    else ChannelCard(c, false, { PlayerActivity.start(context, listOf(c), 0) }, {})
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
}

// ---------------------------------------------------------------- Listem

@Composable
private fun MyListPage(vm: MainViewModel, wide: Boolean) {
    var showAdd by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Playlist?>(null) }
    val pad = if (wide) 36.dp else 12.dp
    val lists = vm.playlists.filterNot { it.source.startsWith("archive:") }
    var parentalTaps by remember { mutableStateOf(0) }
    var parentalLast by remember { mutableStateOf(0L) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Film / dizi / bölüm sayıları (sahip 2026-12-12); altında ayrıntı ve toplam
        item {
            val nf = java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("tr"))
            val series = (vm.freeSeries + vm.allSeries).distinctBy { it.url }
            val eps = series.sumOf { it.episodes ?: 0 }
            val inApp = vm.allFilms.count { !com.iptvplayer.app.data.StreamSource.isStream(it.url) }
            val onPlatform = vm.allFilms.size - inApp
            // Tüm sayılar kart içinde (sahip 2026-12-12)
            @Composable
            fun card(mod: Modifier, label: String, n: Int, onClick: (() -> Unit)? = null) = Column(
                mod.clip(RoundedCornerShape(14.dp)).then(if (onClick != null) Modifier.clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick) else Modifier).border(1.5.dp, MenuBlue, RoundedCornerShape(14.dp))
                    .background(MenuBlue.copy(alpha = 0.08f)).padding(vertical = 12.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(nf.format(n), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Text(label, color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Column(Modifier.padding(horizontal = pad).then(if (wide) Modifier.testTag("ftv_tv_stats_block") else Modifier), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    card(Modifier.weight(1f), "Film", vm.allFilms.size)
                    card(Modifier.weight(1f), "Dizi", series.size)
                    // Gizli giriş (sahip 2026-12-14): "Dizi bölümü"ne art arda 5 kez basınca Ebeveyn denetimi açılır
                    card(Modifier.weight(1f), "Dizi bölümü", eps) {
                        val now = System.currentTimeMillis()
                        parentalTaps = if (now - parentalLast < 1500) parentalTaps + 1 else 1
                        parentalLast = now
                        if (parentalTaps >= 5) { parentalTaps = 0; vm.settingsOpen = true; vm.settingsPage = "parental" }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    card(Modifier.weight(1f), "Uygulamada açılan film", inApp)
                    card(Modifier.weight(1f), "Platformda açılan film", onPlatform)
                }
                card(Modifier.fillMaxWidth(), "Toplam film ve dizi", vm.allFilms.size + series.size)
            }
        }
        item {
            if (vm.myList.isEmpty()) Text("Listen boş. Bir film ya da dizide \"+ Listem\"e bas.", color = Muted, modifier = Modifier.padding(horizontal = pad, vertical = 8.dp))
            else ExpandRow("Listem", vm.myList, wide, pad, saved = true) { vm.showDetails(it) }
        }
        item {
            Row(Modifier.padding(horizontal = pad), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("M3U listelerim", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Seçenekler için listeye basılı tut", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                Button(onClick = { showAdd = true }, shape = CircleShape) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(4.dp)); Text("Ekle") }
            }
        }
        if (vm.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = pad)) }
        items(lists, key = { it.id }) { p ->
            Box(Modifier.padding(horizontal = pad)) { PlaylistRow(p, onOpen = { vm.open(p) }, onRefresh = { vm.refresh(p) }, onDelete = { toDelete = p }) }
        }
        if (lists.isEmpty()) item {
            OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.padding(horizontal = pad)) { Text("M3U listesi ekle") }
        }
    }
    if (showAdd) AddPlaylistDialog(onDismiss = { showAdd = false }) { name, source -> showAdd = false; vm.addPlaylist(name, source) }
    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Listeyi sil") }, text = { Text("\"${p.name}\" silinsin mi?") },
            confirmButton = { TextButton(onClick = { vm.delete(p); toDelete = null }) { Text("Sil") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Vazgeç") } },
        )
    }
}


/**
 * Güncelleme kartı APEX'teki ile aynı (sahip 2026-12-12): lacivert #0B1528 kart, 2 dp #2F7BE5 çerçeve, 24 dp köşe;
 * "İNDİR VE KUR" kartın içinde indirir ("İNDİRİLİYOR %N" + çubuk), sonra kurulum ekranını açar; "ŞİMDİ DEĞİL" kapatır.
 */
@Composable
private fun ApexUpdateCard(vm: MainViewModel) {
    val u = vm.update
    val p = vm.updateProgress
    val close = { vm.updateDialog = false }
    androidx.compose.ui.window.Dialog(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF0B1528))
                .border(2.dp, Color(0xFF2F7BE5), RoundedCornerShape(24.dp)).padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 22.dp),
        ) {
            Text("${com.iptvplayer.app.BuildConfig.APP_NAME} GÜNCELLEMESİ", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
            val body = when {
                vm.updateChecking -> "Güncellemeler denetleniyor…"
                u == null -> "Uygulama güncel (sürüm ${com.iptvplayer.app.update.Updater.currentName})."
                p == null -> "${com.iptvplayer.app.BuildConfig.APP_NAME} ${u.versionName} sürümü indirilsin ve kurulsun mu?"
                p >= 1f -> "İndirme tamam (%100). Kurulum ekranında “Güncelle”ye dokun."
                else -> "${com.iptvplayer.app.BuildConfig.APP_NAME} indiriliyor, uygulamadan çıkma."
            }
            Text(body, color = Color(0xFFC9D3E6), fontSize = 16.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 12.dp))
            if (p != null) Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(Color(0xFF1B2A47))) {
                Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF2F7BE5), Color(0xFF4EA0FF)))))
            }
            // Kart açılınca seçici doğrudan İNDİR VE KUR'da (sahip 2026-12-15: önce aşağı basmak gerekiyordu)
            val first = remember { FocusRequester() }
            @Composable
            fun button(label: String, stroke: Color, text: Color, top: Int, focus: FocusRequester? = null, onClick: () -> Unit) {
                var f by remember { mutableStateOf(false) }
                Box(
                    Modifier.padding(top = top.dp).fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp))
                        .background(if (f) stroke.copy(alpha = 0.35f) else Color.Transparent)
                        .border(if (f) 3.dp else 2.dp, if (f) Color.White else stroke, RoundedCornerShape(18.dp))
                        .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                        .onFocusChanged { f = it.isFocused }.clickable(onClick = onClick),
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = if (f) Color.White else text, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp) }
            }
            LaunchedEffect(u != null, vm.updateChecking) { delay(150); runCatching { first.requestFocus() } }
            if (u != null && !vm.updateChecking) {
                val label = when {
                    p == null -> "İNDİR VE KUR"
                    p >= 1f -> "KUR"
                    else -> "İNDİRİLİYOR %${(p * 100).toInt()}"
                }
                button(label, Color(0xFF2F7BE5), Color(0xFF4EA0FF), 22, first) { if (p == null || p >= 1f) vm.downloadAndInstall() }
                button("ŞİMDİ DEĞİL", Color(0xFF4D5A70), Color(0xFFC9D3E6), 12, onClick = close)
            } else if (!vm.updateChecking) {
                button("TAMAM", Color(0xFF2F7BE5), Color(0xFF4EA0FF), 22, first, close)
            }
        }
    }
}

/**
 * Telefon: film / dizi sayfası Netflix gibi (sahip 2026-12-13): geri oku, geniş resim, ad, bilgi satırı, tam genişlikte
 * Oynat, 3 satırlık özet ("devamı" kırmızı, basınca tamamı), oyuncular, Listem / Puan Ver / Paylaş, bölümler ve Benzerleri.
 */
@Composable
private fun PhoneDetails(vm: MainViewModel, c: Channel) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ratings", android.content.Context.MODE_PRIVATE) }
    var rating by remember(c) { mutableIntStateOf(prefs.getInt(c.url, 0)) }
    var expanded by remember(c) { mutableStateOf(false) }
    var overflow by remember(c) { mutableStateOf(false) }
    val similar = remember(c, vm.allFilms, vm.allSeries) { vm.similarTo(c) }
    val rank = remember(c, vm.topFilms) { vm.topFilms.indexOfFirst { it.url == c.url } }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(c) { listState.scrollToItem(0) }
    BackHandler { vm.details = null }
    LazyColumn(Modifier.fillMaxSize().background(Color.Black), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Box(Modifier.tvCard(outline = false, shape = CircleShape) { vm.details = null }.padding(10.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                SubcomposeAsyncImage(model = c.wideArt(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                c.platforms?.let { Text(it.uppercase(java.util.Locale.forLanguageTag("tr")), color = Accent1, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium) }
                Text(displayTitle(c), color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    c.year?.let { Text("$it", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.titleMedium) }
                    c.age?.let { Text(it, color = Color.White, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) }
                    val dur = c.seasons?.let { s -> "$s sezon" + (c.episodes?.let { e -> " · $e bölüm" } ?: "") }
                        ?: c.runtime?.let { m -> if (m >= 60) "${m / 60} sa. ${m % 60} dk." else "$m dk." }
                    dur?.let { Text(it, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.titleMedium) }
                    c.score?.let { Text("★ %.1f".format(it), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.titleMedium) }
                    Text("HD", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                        modifier = Modifier.border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp))
                }
                if (rank >= 0) Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.background(Accent1, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("TOP", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black, lineHeight = 9.sp)
                        Text("1000", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, lineHeight = 13.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("En yüksek puanlılarda ${rank + 1}. sırada", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(4.dp)).background(Color.White)
                    .tvCard(outline = false, shape = RoundedCornerShape(4.dp)) {
                        if (c.isSeries) vm.episodes?.firstOrNull()?.let { PlayerActivity.start(context, vm.episodes!!, 0) }
                        else { val (q, qi) = vm.playQueue(c); PlayerActivity.start(context, q, qi, dub = vm.shouldAutoDub(c)) }
                    }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (c.isSeries) "1. Bölümü Oynat" else "Oynat", color = Color.Black, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                }
                if (vm.dubEnabled && !c.isSeries && Lang.isForeign(c.language)) {
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.16f))
                        .tvCard(outline = false, shape = RoundedCornerShape(4.dp)) { val (q, qi) = vm.playQueue(c); PlayerActivity.start(context, q, qi, dub = true) },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Mic, null, tint = Color.White); Spacer(Modifier.width(8.dp))
                        Text("Türkçe dublajlı izle", color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    }
                }
                cleanDescription(c.description)?.let { d ->
                    Spacer(Modifier.height(14.dp))
                    Text(d, color = Color.White, style = MaterialTheme.typography.bodyLarge, maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis, onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow })
                    if (overflow && !expanded) Text("devamı", color = Accent1, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.clickable { expanded = true }.padding(vertical = 2.dp))
                }
                Spacer(Modifier.height(8.dp))
                if (c.cast.isNotEmpty()) Text("Başroldekiler: " + c.cast.joinToString(", "), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyMedium)
                if (c.directors.isNotEmpty()) Text((if (c.kind == "show") "Yaratıcı: " else "Yönetmen: ") + c.directors.joinToString(", "),
                    color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    @Composable
                    fun action(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
                        Column(Modifier.width(96.dp).tvCard(outline = false, shape = RoundedCornerShape(10.dp), onClick = onClick).padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(icon, label, tint = Color.White, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(4.dp))
                            Text(label, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    action(if (vm.inMyList(c)) Icons.Rounded.Check else Icons.Rounded.Add, "Listem") { vm.toggleMyList(c) }
                    action(if (rating > 0) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (rating > 0) "Beğendim" else "Puan Ver") {
                        rating = if (rating > 0) 0 else 2; prefs.edit().putInt(c.url, rating).apply()
                    }
                    action(Icons.Rounded.Share, "Paylaş") {
                        val text = displayTitle(c) + (c.year?.let { " ($it)" } ?: "") + " — ${com.iptvplayer.app.BuildConfig.APP_NAME} ile izliyorum"
                        context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), "Paylaş")
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }
        if (c.isSeries) {
            val eps = vm.episodes
            item {
                Text("Bölümler", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                when {
                    vm.episodesError != null -> Text(vm.episodesError!!, color = Muted, modifier = Modifier.padding(horizontal = 14.dp))
                    eps == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent1) }
                    else -> {
                        val seasons = eps.map { it.group }.distinct()
                        var season by remember(c) { mutableStateOf(seasons.firstOrNull()) }
                        if (seasons.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(seasons) { sn ->
                                val on = sn == season
                                Text(sn, color = if (on) Color.Black else Color.White, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(if (on) Color.White else SurfaceColor).clickable { season = sn }
                                        .padding(horizontal = 16.dp, vertical = 8.dp))
                            }
                        }
                        eps.forEachIndexed { i, ep ->
                            if (seasons.size > 1 && ep.group != season) return@forEachIndexed
                            Row(Modifier.fillMaxWidth().clickable { PlayerActivity.start(context, eps, i, dub = vm.shouldAutoDub(ep)) }
                                .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                                Box(Modifier.width(130.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).background(SurfaceColor), contentAlignment = Alignment.Center) {
                                    SubcomposeAsyncImage(model = NoPoster.best(ep.logo, c.wideArt()), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(3.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(ep.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    ep.runtime?.let { Text("$it dk.", color = Muted, style = MaterialTheme.typography.bodySmall) }
                                    ep.description?.let { Text(it, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (similar.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 18.dp)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.2f)))
                    Box(Modifier.padding(start = 14.dp).width(120.dp).height(4.dp).background(Accent1))
                    Text("Benzerleri", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 10.dp))
                }
            }
            items(similar.filter { !it.logo.isNullOrBlank() }.withPosters().chunked(3)) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { s ->
                        Box(Modifier.weight(1f).aspectRatio(0.7f).clip(RoundedCornerShape(6.dp)).background(SurfaceColor).clickable { vm.showDetails(s) }) {
                            PosterArt(s, listOf(s.logo, s.logoAlt, s.backdrop), displayTitle(s), Modifier.fillMaxSize(), scale = ContentScale.Crop)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun EmptyPersonalHero(wide: Boolean, height: Dp, pad: Dp, focus: FocusRequester, down: FocusRequester,
                          onReady: (Boolean) -> Unit, loading: Boolean, onAdd: () -> Unit) {
    androidx.compose.runtime.DisposableEffect(Unit) { onReady(true); onDispose { onReady(false) } }
    val shape = RoundedCornerShape(if (wide) 24.dp else 18.dp)
    Box((if (wide) Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp) else Modifier.padding(horizontal = pad))
        .fillMaxWidth().then(if (wide) Modifier.aspectRatio(HERO_RATIO_TV) else Modifier.height(height))
        .shadow(24.dp, shape, ambientColor = Accent1, spotColor = Accent1)
        .clip(shape).border(if (wide) 2.5.dp else 2.dp, Color(0xFFFF2A35), shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF3A171C), Color(0xFF191316), Color(0xFF0C0C0C))))) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .padding(start = if (wide) 48.dp else 16.dp, end = 16.dp, bottom = if (wide) 40.dp else 22.dp)) {
            Text("F TV", style = if (wide) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium,
                color = Color.White, fontWeight = FontWeight.Black, maxLines = 2)
            Spacer(Modifier.height(8.dp))
            Text(if (loading) "İçerikler yükleniyor…" else "Filmleri ve dizileri yükle.", style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.75f))
            Spacer(Modifier.height(10.dp))
            Button(onClick = onAdd, modifier = Modifier.focusRequester(focus).focusProperties { this.down = down },
                colors = ButtonDefaults.buttonColors(containerColor = Accent1)) {
                Icon(Icons.Rounded.PlaylistAdd, null)
                Spacer(Modifier.width(8.dp))
                Text(if (loading) "Yükleniyor…" else "Filmleri ve dizileri yükle")
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(8) { i ->
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (i == 0) Accent1 else Color.White.copy(alpha = 0.45f)))
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun EmptyPersonalTopRow(wide: Boolean, pad: Dp, height: Dp, focus: FocusRequester, up: FocusRequester, onReady: (Boolean) -> Unit, onAdd: () -> Unit) {
    androidx.compose.runtime.DisposableEffect(wide) { onReady(wide); onDispose { onReady(false) } }
    val shape = RoundedCornerShape(if (wide) 12.dp else 6.dp)
    if (wide) {
        val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
        val geometry = topStripGeometry(screenW)
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(height),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(geometry.gap, Alignment.CenterHorizontally)) {
            repeat(8) { i ->
                if (i == 0) Box(Modifier.width(geometry.cardWidth).fillMaxHeight().focusRequester(focus)
                    .focusProperties { this.up = up }.tvCard(outline = false, shape = shape, focusScale = 1f, focusShadow = 0.dp, onClick = onAdd)
                    .border(1.dp, Accent1, shape).background(SurfaceColor), contentAlignment = Alignment.Center) {
                    Text("IPTV hesabı ekle", color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                } else Box(Modifier.width(geometry.cardWidth).fillMaxHeight().clip(shape).background(SurfaceColor)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), shape))
            }
        }
    } else Column {
        Row(Modifier.fillMaxWidth().padding(start = pad, end = pad / 2), verticalAlignment = Alignment.CenterVertically) {
            Text("🔥 En yüksek puanlı 1000 film", modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Tümünü Gör  ›", color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.tvCard(outline = false, shape = CircleShape, onClick = onAdd)
                    .border(1.5.dp, Accent1, CircleShape).background(Color.Black.copy(alpha = 0.3f)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        LazyRow(contentPadding = PaddingValues(start = pad, end = pad, top = 6.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(6) { i ->
                Box(Modifier.width(160.dp * 2 / 3).height(160.dp).clip(shape).background(SurfaceColor)) {
                    Text("${i + 1}", color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.TopStart).clip(RoundedCornerShape(topStart = 6.dp, bottomEnd = 8.dp))
                            .background(Accent1).padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
        }
    }
}

