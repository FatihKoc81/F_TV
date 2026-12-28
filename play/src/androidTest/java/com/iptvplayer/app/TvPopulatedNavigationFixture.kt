package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.runtime.MutableState
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.ui.MainViewModel
import com.iptvplayer.app.ui.NoPoster
import com.iptvplayer.app.ui.TvFocus
import com.iptvplayer.app.ui.TvNavDiagnostics
import java.io.File

/** Android-test APK only. Never bundles a stream, real playlist, or catalog into F TV. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class TvPopulatedNavigationFixture : Instrumentation() {
    private var focused365 = false
    private var broad366 = false
    private var edge367 = false
    private var language378 = false
    private var auto381 = false
    private var pixels381 = false
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        focused365 = arguments?.getString("focused365") == "1"
        broad366 = arguments?.getString("broad366") == "1"
        edge367 = arguments?.getString("edge367") == "1"
        language378 = arguments?.getString("language378") == "1"
        auto381 = arguments?.getString("auto381") == "1"
        pixels381 = arguments?.getString("pixels381") == "1"
        start()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> state(vm: MainViewModel, name: String): MutableState<T> =
        MainViewModel::class.java.getDeclaredField(name + "\$delegate").apply { isAccessible = true }
            .get(vm) as MutableState<T>

    private fun catalog(activity: MainActivity) {
        fun artwork(name: String, width: Int, height: Int): String {
            val art = File(targetContext.cacheDir, name)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(88, 20, 33))
                art.outputStream().use { check(compress(Bitmap.CompressFormat.PNG, 100, it)) }
                recycle()
            }
            return android.net.Uri.fromFile(art).toString()
        }
        // TV rejects measured landscape images as posters; use realistic dimensions
        // so asynchronous image measurement cannot remove fixture cards mid-key.
        val backdrop = artwork("synthetic-focus-backdrop.png", 256, 144)
        val items = List(8) { row ->
            val group = "Fixture Sıra ${row + 1}"
            group to List(if (row == 0) 12 else 20) { index ->
                Channel(
                    name = "Fixture Film ${row + 1}-${index + 1}",
                    url = "https://fixture.invalid/movie/${row + 1}/${index + 1}.mp4",
                    logo = artwork("synthetic-focus-poster-${row + 1}-${index + 1}.png", 144, 216), backdrop = backdrop, group = group, genres = listOf(group),
                    kind = "movie", year = 2025, score = 8.1, votes = 40_000, language = "tr"
                )
            }
        }
        // Personal startup starts several independent catalog and update jobs.
        // Cancel and join them on the instrumentation thread BEFORE installing
        // synthetic data, including cancellation/finally cleanup. Keep the
        // ViewModel's parent scope alive for actual user-driven details/grid.
        waitForIdleSync()
        runBlocking {
            withTimeout(90_000L) {
                while (true) {
                    var pending = emptyList<Job>()
                    runOnMainSync {
                        val vm = ViewModelProvider(activity)[MainViewModel::class.java]
                        pending = requireNotNull(vm.viewModelScope.coroutineContext[Job]).children.toList()
                        pending.forEach { it.cancel() }
                    }
                    if (pending.isEmpty()) break
                    pending.joinAll()
                }
            }
        }
        runOnMainSync {
            val vm = ViewModelProvider(activity)[MainViewModel::class.java]
            check(requireNotNull(vm.viewModelScope.coroutineContext[Job]).children.none())
            vm.message = null // iptal edilen yüklemenin "Katalog yüklenemedi" penceresi testin önünü kapatmasın
            // Personal flavor also loads a built-in live-channel row; it is
            // irrelevant to the populated-film D-pad oracle.
            for (name in listOf("homeLive", "homeMovieChannels", "homeSeries", "youtubeFilms", "freeFilms", "freeSeries", "steamyFilms")) {
                state<List<Channel>>(vm, name).value = emptyList()
            }
            state<Boolean>(vm, "composing").value = false
            state<Boolean>(vm, "catalogTimedOut").value = false
            state<List<Channel>>(vm, "allSeries").value = items.first().second.mapIndexed { i, film ->
                film.copy(name = "Fixture Dizi ${i + 1}", url = "archive-series://fixture/start/$i", kind = "series")
            }
            MainViewModel::class.java.getDeclaredField("homeSnapshotShown").apply { isAccessible = true }.setBoolean(vm, true)
            state<List<Channel>>(vm, "allFilms").value = items.flatMap { it.second }
            state<List<Channel>>(vm, "topFilms").value = items.first().second + (13..20).map { i ->
                items.first().second.first().copy(name = "Fixture Film 1-$i", url = "https://fixture.invalid/movie/1/$i.mp4")
            }
            state<List<Channel>>(vm, "homeFilms").value = items.first().second
            state<List<Channel>>(vm, "recentChannels").value = items.first().second.take(4).mapIndexed { index, film ->
                film.copy(name = "Fixture Continue "+(index+1), url = "https://fixture.invalid/continue/"+index+".mp4")
            }
            check(vm.continueWatching().size == 4)
            state<List<Pair<String,List<Channel>>>>(vm, "homeGenresState").value = listOf("Aksiyon" to items.first().second) + items.drop(1)
            state<Boolean>(vm, "browseLoading").value = false
            state<Boolean>(vm, "catalogReady").value = true
        }
    }

    private data class Focus(val bounds: Rect, val label: String, val layoutWidth: Int = 0, val layoutHeight: Int = 0)
    private lateinit var runningActivity: MainActivity
    private val keyHistory = ArrayDeque<String>()
    private fun diagnostics(): String {
        var status = "unset"
        if (::runningActivity.isInitialized) runOnMainSync {
            val a = runningActivity
            status = "windowFocus=${a.hasWindowFocus()} androidView=${a.currentFocus?.javaClass?.simpleName} " +
                "uiMode=${a.resources.configuration.uiMode} composeRoot=${TvFocus.anyFocus} " +
                "nav=${TvFocus.navFocused} hero=${TvFocus.hero != null} firstRow=${TvFocus.firstRowReady()} " +
                "recovery=${TvFocus.recoverVisible != null} browse={${TvFocus.debugBrowseState?.invoke()}}"
        }
        return status + " history=" + keyHistory.joinToString(" | ")
    }

    private val fixtureCardPattern = Regex("Fixture Film ([0-9]+)-([0-9]+)")
    private data class CardId(val row: Int, val item: Int)
    private data class Scene(val focus: Focus?, val labels: Set<String>, val playButtons: List<Rect> = emptyList(),
        val filmLabels: List<Pair<Rect,String>> = emptyList()) {
        fun heroFocused() = focus?.let { f -> f.label.contains("Oynat") || playButtons.any { Rect.intersects(it, f.bounds) } } == true
    }
    // Android's accessibility virtual-node cache can lag real Compose input
    // focus. Keep this second oracle for diagnosis rather than allowing an
    // outdated Oynat node to override the actual framework focus + rendering.
    private fun accessibilityScene(): Scene {
        val root = uiAutomation.rootInActiveWindow ?: return Scene(null, emptySet())
        val labels = linkedSetOf<String>()
        var focus: Focus? = null
        val playButtons = mutableListOf<Rect>()
        val filmLabels = mutableListOf<Pair<Rect,String>>()
        fun walk(n: AccessibilityNodeInfo): List<String> {
            val own = listOfNotNull(n.text?.toString(), n.contentDescription?.toString())
            labels += own
            if ("Oynat" in own) playButtons += Rect().also(n::getBoundsInScreen)
            for (label in own) if (fixtureCardPattern.containsMatchIn(label)) filmLabels += Rect().also(n::getBoundsInScreen) to label
            val descendants = (0 until n.childCount).flatMap { i -> n.getChild(i)?.let(::walk).orEmpty() }
            if (n.isFocused && n.packageName?.toString() == targetContext.packageName) {
                val bounds = Rect().also(n::getBoundsInScreen)
                if (!bounds.isEmpty) focus = Focus(bounds, (own + descendants).joinToString(" "))
            }
            return own + descendants
        }
        walk(root)
        return Scene(focus, labels, playButtons, filmLabels)
    }

    private fun composeRoot(view: View): Pair<View, RootForTest>? {
        if (view is RootForTest) return view to view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            composeRoot(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    // Read the actual live AndroidX merged semantics tree on the app UI thread.
    // This is the same Focused property used by the Compose UI testing API,
    // not an application debug flag or a requested target. Hardware keys still
    // enter through Instrumentation.sendKeyDownUpSync and MainActivity.
    private fun scene(): Scene {
        var result = Scene(null, emptySet())
        if (!::runningActivity.isInitialized) return result
        runOnMainSync {
            val activity = runningActivity
            if (!activity.hasWindowFocus()) return@runOnMainSync
            val (view, root) = composeRoot(activity.window.decorView) ?: return@runOnMainSync
            if (!view.hasFocus()) return@runOnMainSync
            val screen = IntArray(2).also(view::getLocationOnScreen)
            val window = IntArray(2).also(view::getLocationInWindow)
            val dx = screen[0] - window[0]
            val dy = screen[1] - window[1]
            val labels = linkedSetOf<String>()
            val focussed = mutableListOf<Focus>()
            val playButtons = mutableListOf<Rect>()
            val filmLabels = mutableListOf<Pair<Rect, String>>()
            fun walk(node: SemanticsNode) {
                val position = node.boundsInWindow
                val rect = if (position.left.isFinite() && position.top.isFinite() &&
                    position.right.isFinite() && position.bottom.isFinite()) Rect(
                    kotlin.math.floor(position.left).toInt() + dx,
                    kotlin.math.floor(position.top).toInt() + dy,
                    kotlin.math.ceil(position.right).toInt() + dx,
                    kotlin.math.ceil(position.bottom).toInt() + dy
                ) else Rect()
                val own = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                if (!rect.isEmpty) {
                    labels += own
                    if ("Oynat" in own) playButtons += rect
                    for (label in own) if (fixtureCardPattern.containsMatchIn(label)) filmLabels += rect to label
                    if (node.config.getOrNull(SemanticsProperties.Focused) == true) {
                        focussed += Focus(rect, own.joinToString(" "), node.size.width, node.size.height)
                    }
                }
                node.children.forEach(::walk)
            }
            walk(root.semanticsOwner.rootSemanticsNode)
            check(focussed.size <= 1) { "Multiple real Compose input-focused nodes: $focussed" }
            result = Scene(focussed.singleOrNull(), labels, playButtons, filmLabels)
        }
        return result
    }

    /** The real lazy-grid semantics give measured bounds, not a hard-coded model count. */
    private data class GridCell(val id: Int, val bounds: Rect, val width: Int, val height: Int)
    private data class GridScene(val viewport: Rect?, val visible: Map<Int, GridCell>)
    private fun gridScene(): GridScene {
        var result = GridScene(null, emptyMap())
        runOnMainSync {
            val (view, root) = composeRoot(runningActivity.window.decorView) ?: return@runOnMainSync
            val screen = IntArray(2).also(view::getLocationOnScreen)
            val window = IntArray(2).also(view::getLocationInWindow)
            val dx = screen[0] - window[0]
            val dy = screen[1] - window[1]
            var viewport: Rect? = null
            val cells = linkedMapOf<Int, GridCell>()
            fun walk(node: SemanticsNode) {
                val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                if (tag != null) {
                    val b = node.boundsInWindow
                    val rect = if (b.left.isFinite() && b.top.isFinite() && b.right.isFinite() && b.bottom.isFinite()) Rect(
                        kotlin.math.floor(b.left).toInt() + dx, kotlin.math.floor(b.top).toInt() + dy,
                        kotlin.math.ceil(b.right).toInt() + dx, kotlin.math.ceil(b.bottom).toInt() + dy
                    ) else Rect()
                    if (tag == "ftv_tv_vod_grid") viewport = rect
                    tag.takeIf { it.startsWith("ftv_tv_vod_card_") }?.substringAfterLast('_')?.toIntOrNull()?.let { id ->
                        if (!rect.isEmpty) cells[id] = GridCell(id, rect, node.size.width, node.size.height)
                    }
                }
                node.children.forEach(::walk)
            }
            walk(root.semanticsOwner.rootSemanticsNode)
            result = GridScene(viewport, cells.filterValues { cell -> viewport?.let { Rect.intersects(it, cell.bounds) } == true })
        }
        return result
    }

    private data class Tagged(val bounds: Rect, val text: List<String>, val desc: List<String>)
    private fun tagged(): Map<String, Tagged> {
        val result = linkedMapOf<String, Tagged>()
        runOnMainSync {
            val (view, root) = composeRoot(runningActivity.window.decorView) ?: return@runOnMainSync
            val screen = IntArray(2).also(view::getLocationOnScreen)
            val window = IntArray(2).also(view::getLocationInWindow)
            val dx = screen[0]-window[0]; val dy = screen[1]-window[1]
            fun walk(node: SemanticsNode) {
                val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                if (tag != null) {
                    val b=node.boundsInWindow
                    val bounds=Rect(kotlin.math.floor(b.left).toInt()+dx,kotlin.math.floor(b.top).toInt()+dy,
                        kotlin.math.ceil(b.right).toInt()+dx,kotlin.math.ceil(b.bottom).toInt()+dy)
                    val text=node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                    val desc=node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                    if (!bounds.isEmpty) result[tag]=Tagged(bounds,text,desc)
                }
                node.children.forEach(::walk)
            }
            walk(root.semanticsOwner.rootSemanticsNode)
        }
        return result
    }
    private fun assertHeroFrame(original: Rect) {
        val actual=requireNotNull(tagged()["ftv_tv_hero_frame"]).bounds
        check(actual==original) { "Hero frame moved from $original to $actual" }
        check(kotlin.math.abs(actual.width().toFloat()/actual.height()-2.06f)<0.02f) { "Original 350 hero ratio lost: $actual" }
        val capture=requireNotNull(uiAutomation.takeScreenshot())
        try {
            // Original red top border must remain visible. Sample the first 6
            // physical scanlines, ignoring rounded corners and possible nav text.
            val red=(actual.left+45 until actual.right-45).count { x ->
                (actual.top until (actual.top+7).coerceAtMost(capture.height)).any { y ->
                    val color=capture.getPixel(x,y)
                    Color.red(color)>180 && Color.red(color)>Color.green(color)*1.7 && Color.red(color)>Color.blue(color)*1.3
                }
            }
            check(red>actual.width()/3) { "Original red hero top frame clipped or absent (red columns $red)" }
        } finally { capture.recycle() }
    }

    private fun verifyEightAndContinue() {
        val initial=requireNotNull(tagged()["ftv_tv_hero_frame"]).bounds
        assertHeroFrame(initial)
        val tags=tagged()
        val originalCards=tags.filterKeys { it.startsWith("ftv_top1000_card_") }
        val row=requireNotNull(tags["ftv_top1000_eight"]).bounds
        val visible=originalCards.filterValues { Rect.intersects(it.bounds,row) }
        check(visible.keys == (0 until 8).map { "ftv_top1000_card_"+it }.toSet()) { "Expected exactly eight visible films, actual="+visible.keys }
        check(visible.values.all { row.contains(it.bounds) }) { "A ranked film was clipped: $visible" }
        val firstBounds=requireNotNull(visible["ftv_top1000_card_0"]).bounds
        val lastBounds=requireNotNull(visible["ftv_top1000_card_7"]).bounds
        check(firstBounds.left >= 12 && lastBounds.right <= 1908 && kotlin.math.abs(firstBounds.left - (1920-lastBounds.right))<=3) {
            "Asymmetric outer edges: $firstBounds $lastBounds"
        }
        check(visible.values.map{it.bounds.width()}.distinct().size<=2 && lastBounds.right-firstBounds.left>=1850)
        check(tags["ftv_top1000_upper"]==null && tags["ftv_top1000_all"]==null && tags["ftv_top1000_end"]==null)
        val navs=listOf("FILMS","SERIES","LIVE","CATEGORIES").map { requireNotNull(tags["ftv_tv_nav_"+it]).bounds }
        check(tags["ftv_tv_nav_HOME"] == null && tags["ftv_tv_logo_home"] != null && tags["ftv_tv_logo_menu"] != null)
        check(navs.maxOf { it.width() } - navs.minOf { it.width() } <= 2) { "Unequal four TV navigation pills: $navs" }
        for (i in 0 until navs.lastIndex) {
            val gap=navs[i+1].left-navs[i].right
            check(gap in 2..10) { "Nav pill gap is not compact: $gap; $navs" }
        }
        check(navs.map{it.height()}.distinct().size<=2 && navs.last().right>1800)
        val search=requireNotNull(tags["ftv_tv_search_pill"]).bounds
        check(search.width()>=310 && search.right<navs.first().left)
        assertEqualNavGaps("content focused")
        screenshotEvidence("top1000-eight-and-compact-nav",scene())
        val first=key(KeyEvent.KEYCODE_DPAD_DOWN)
        check(card(first)==CardId(1,1)) { "First ranked film not reached" }
        assertHeroFrame(initial)
        screenshotEvidence("top1000-left-edge",first,true)
        var state=first
        for (n in 2..20) {
            state=key(KeyEvent.KEYCODE_DPAD_RIGHT)
            check(card(state)==CardId(1,n)) { "Horizontal navigation skipped film $n actual "+card(state) }
            check(state.focus?.bounds?.let { it.left>=0 && it.right<=1920 }==true)
            if (n==8) screenshotEvidence("top1000-first-eight",state,true)
            if (n==9) screenshotEvidence("top1000-ninth",state,true)
        }
        screenshotEvidence("top1000-twentieth",state,true)
        val twentieth=requireNotNull(tagged()["ftv_top1000_card_19"]).bounds
        state=key(KeyEvent.KEYCODE_DPAD_RIGHT)
        val end=requireNotNull(tagged()["ftv_top1000_end"]).bounds
        check(state.focus?.label.orEmpty().contains("TOP 1000 FİLM") && end.contains(state.focus!!.bounds.centerX(),state.focus!!.bounds.centerY())) { "End button not focused: "+state.focus }
        check(kotlin.math.abs(end.width()*2-twentieth.width())<=3 && kotlin.math.abs(end.height()-twentieth.height())<=2) { "End action not half-width and equal height: $end film=$twentieth" }
        screenshotEvidence("top1000-end-half-width",state)
        state=key(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(state.focus?.label.orEmpty().contains("TOP 1000 FİLM")) { "Right from end escaped" }
        for (n in 20 downTo 1) {
            state=key(KeyEvent.KEYCODE_DPAD_LEFT)
            check(card(state)==CardId(1,n)) { "LEFT skipped film $n actual "+card(state) }
        }
        assertHeroFrame(initial)
        val cont=key(KeyEvent.KEYCODE_DPAD_DOWN)
        check(cont.focus?.label.orEmpty().contains("Fixture Continue")) { "Skipped populated Continue Watching row: "+cont.focus }
        val action=key(KeyEvent.KEYCODE_DPAD_DOWN)
        check(card(action)==CardId(1,1)) { "DOWN from Continue Watching failed to enter Aksiyon: "+action.focus }
        val prev=key(KeyEvent.KEYCODE_DPAD_UP)
        check(prev.focus?.label.orEmpty().contains("Fixture Continue")) { "UP skipped Continue Watching" }
        val back=key(KeyEvent.KEYCODE_DPAD_UP)
        check(card(back)==CardId(1,1)) { "UP did not return to ranked strip" }
        assertHeroFrame(initial)
        key(KeyEvent.KEYCODE_DPAD_UP)
        until("hero after ranked/continue/action regression") { it.heroFocused() }
        sendStatus(2, Bundle().apply { putString("stream", "Eight equal visible cards, numbered 1–20, half-width TOP 1000 FİLM, 21 focus leaves, both horizontal directions, compact nav and unchanged hero/Continue Watching passed.\n") })
    }

    private fun testStatsNavbarGap(activity: MainActivity) {
        runOnMainSync { ViewModelProvider(activity)[MainViewModel::class.java].selectTab(com.iptvplayer.app.ui.Tab.LISTS) }
        val deadline=SystemClock.elapsedRealtime()+5000
        var tags=tagged()
        while ((tags["ftv_tv_nav_frame"]==null || tags["ftv_tv_stats_block"]==null) && SystemClock.elapsedRealtime()<deadline) {
            SystemClock.sleep(125); tags=tagged()
        }
        val nav=requireNotNull(tags["ftv_tv_nav_frame"]).bounds
        val stats=requireNotNull(tags["ftv_tv_stats_block"]).bounds
        val density=activity.resources.displayMetrics.density
        check(stats.top-nav.bottom >= (8*density).toInt()-2) { "TV stats overlap navbar: nav=$nav stats=$stats" }
        val labels=scene().labels
        for (label in listOf("Film","Dizi","Dizi bölümü","Uygulamada açılan film","Platformda açılan film","Toplam film ve dizi")) {
            check(label in labels) { "Stats card content lost: $label" }
        }
        screenshotEvidence("stats-navbar-gap",scene())
        // Native remote can enter the stats/list content below the fixed header.
        var state=scene()
        repeat(5) { if (state.focus?.bounds?.let { it.top >= nav.bottom } != true) state=key(KeyEvent.KEYCODE_DPAD_DOWN) }
        check(state.focus?.bounds?.let { it.top >= nav.bottom } == true) { "Remote could not enter body below navbar" }
        sendStatus(2, Bundle().apply { putString("stream", "TV Listem statistics block begins at least 8dp below measured fixed navbar; stats and D-pad body preserved.\\n") })
    }

    private fun testBrowseTabNoBounce(activity: MainActivity) {
        val filmList=ArrayList<Channel>()
        runOnMainSync {
            val vm=ViewModelProvider(activity)[MainViewModel::class.java]
            filmList.addAll(vm.allFilms)
            val series=filmList.mapIndexed { index, film -> film.copy(url="archive-series://fixture/browse/"+index,kind="series") }
            state<List<Channel>>(vm,"allSeries").value=series
            state<List<Channel>>(vm,"freeSeries").value=series
        }
        val homeTabs=listOf(com.iptvplayer.app.ui.Tab.FILMS,com.iptvplayer.app.ui.Tab.SERIES)
        for (tab in homeTabs) {
            runOnMainSync { ViewModelProvider(activity)[MainViewModel::class.java].selectTab(tab) }
            val deadline=SystemClock.elapsedRealtime()+5000
            while ((TvFocus.hero==null || tagged()["ftv_tv_hero_frame"]==null) && SystemClock.elapsedRealtime()<deadline) SystemClock.sleep(125)
            // A previous tab's deferred header-UP may settle after the new tab
            // composes. Wait for the actual stable input leaf, and use real DOWN
            // from the fixed header instead of racing it with requestFocus().
            var initialFocus=settledFocus("stable entry of "+tab.name)
            if (!initialFocus.heroFocused()) {
                check(initialFocus.focus?.bounds?.top?.let { it<100 } == true) {
                    "New tab did not start on its fixed header or hero: "+initialFocus.focus
                }
                initialFocus=key(KeyEvent.KEYCODE_DPAD_DOWN)
            }
            check(initialFocus.heroFocused()) { "Physical DOWN from header did not enter the new tab hero: "+initialFocus.focus }
            var previousRow=0
            var heroGone=false
            var lastHeroTop=tagged()["ftv_tv_hero_frame"]?.bounds?.top ?: 0
            val distinct=linkedSetOf<Int>()
            repeat(6) {
                val st=key(KeyEvent.KEYCODE_DPAD_DOWN)
                val id=requireNotNull(card(st)) { "D-pad DOWN lost actual film/series card in "+tab.name+": "+st.focus }
                check(id.row>=previousRow) { "D-pad bounced upward in "+tab.name+": "+previousRow+" to "+id.row }
                previousRow=id.row
                distinct.add(id.row)
                val hero=tagged()["ftv_tv_hero_frame"]?.bounds
                if (hero==null) heroGone=true
                else {
                    check(!heroGone && hero.top<=lastHeroTop+2) { "Hero/header jumped back during repeated DOWN in "+tab.name }
                    lastHeroTop=hero.top
                }
            }
            check(distinct.size>=4) { "Repeated DOWN did not reach distinct rows in "+tab.name+": "+distinct }
            var result=scene()
            repeat(12) { if (!result.heroFocused()) result=key(KeyEvent.KEYCODE_DPAD_UP) }
            check(result.heroFocused()) { "UP failed to return to hero in "+tab.name }
            val header=key(KeyEvent.KEYCODE_DPAD_UP)
            check(header.focus?.bounds?.top?.let { it<100 } == true) { "UP did not return to fixed header in "+tab.name }
            sendStatus(2, Bundle().apply { putString("stream", "TV "+tab.name+" six physical DOWN moves never bounced upward; physical UP returned to header.\\n") })
        }
    }

    private fun testHeldSeriesAndEndReturn(activity: MainActivity) {
        lateinit var vm: MainViewModel
        runOnMainSync {
            vm=ViewModelProvider(activity)[MainViewModel::class.java]
            // IPTV-only series: no built-in free catalogue, as on many real TVs.
            state<List<Channel>>(vm,"freeSeries").value=emptyList()
            state<List<Pair<String,List<Channel>>>>(vm,"seriesSections").value=vm.allSeries.groupBy{it.group}.map{it.key to it.value}
            TvNavDiagnostics.start()
            vm.selectTab(com.iptvplayer.app.ui.Tab.SERIES)
        }
        var focus=settledFocus("series header/hero")
        if (!focus.heroFocused()) focus=key(KeyEvent.KEYCODE_DPAD_DOWN)
        check(focus.heroFocused())
        var lastHeroTop=tagged()["ftv_tv_hero_frame"]?.bounds?.top ?: 0
        var heroGone=false
        var deepestRow=0
        repeat(7) {
            focus=key(KeyEvent.KEYCODE_DPAD_DOWN)
            val id=requireNotNull(card(focus)) { "IPTV-only series DOWN lost true row leaf: "+focus.focus }
            check(id.row>=deepestRow) { "IPTV-only series DOWN bounced: row $deepestRow -> $id" }
            deepestRow=id.row
            val frame=tagged()["ftv_tv_hero_frame"]?.bounds
            if(frame==null) heroGone=true else {
                check(!heroGone && frame.top<=lastHeroTop+2) { "IPTV-only series physical screen bounced up" }
                lastHeroTop=frame.top
            }
        }
        check(deepestRow>=4)
        val downAt=SystemClock.uptimeMillis()
        sendKeySync(KeyEvent(downAt,downAt,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN,0))
        repeat(8) { n ->
            SystemClock.sleep(100)
            sendKeySync(KeyEvent(downAt,SystemClock.uptimeMillis(),KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN,n+1))
        }
        sendKeySync(KeyEvent(downAt,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN,0))
        focus=settledFocus("physical held series DOWN")
        check(requireNotNull(card(focus)).row>=deepestRow) { "Held DOWN bounced to an earlier row" }
        screenshotEvidence("series-held-down",focus)
        check(TvNavDiagnostics.snapshot().isNotEmpty())
        // Return home, restore populated synthetic rows, then exercise real all-list open/BACK.
        runOnMainSync { vm.selectTab(com.iptvplayer.app.ui.Tab.HOME) }
        catalog(activity)
        var home=settledFocus("home after IPTV-only series test")
        if(!home.heroFocused()) { repeat(10) { if(!home.heroFocused()) home=key(KeyEvent.KEYCODE_DPAD_UP) } }
        check(home.heroFocused())
        home=key(KeyEvent.KEYCODE_DPAD_DOWN)
        check(card(home)==CardId(1,1))
        repeat(20) { home=key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        check(home.focus?.label.orEmpty().contains("TOP 1000 FİLM"))
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        var opened=false
        val deadline=SystemClock.elapsedRealtime()+5000
        while (!opened && SystemClock.elapsedRealtime()<deadline) {
            runOnMainSync { opened=vm.openPlaylist?.name=="En yüksek puanlı filmler" && vm.channels.size==20 }
            if(!opened) SystemClock.sleep(125)
        }
        check(opened) { "TOP 1000 FİLM did not open original full ranked-list destination" }
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        val restored=until("BACK restored exact end action") { it.focus?.label.orEmpty().contains("TOP 1000 FİLM") }
        screenshotEvidence("top1000-end-after-back",restored)
        check(card(key(KeyEvent.KEYCODE_DPAD_LEFT))==CardId(1,20))
        sendStatus(2, Bundle().apply { putString("stream", "IPTV-only series DOWN and held DOWN never returned to earlier row; end action opens original full list and BACK restores exact end focus.\n") })
    }

    private fun testGenreEndHeader(activity: MainActivity) {
        lateinit var vm: MainViewModel
        runOnMainSync { vm=ViewModelProvider(activity)[MainViewModel::class.java]; vm.selectTab(com.iptvplayer.app.ui.Tab.HOME) }
        catalog(activity)
        var focus=settledFocus("home before category right edge")
        repeat(15) { if(!focus.heroFocused()) focus=key(KeyEvent.KEYCODE_DPAD_UP) }
        check(focus.heroFocused())
        repeat(12) { if((card(focus)?.row ?: 0) != 2) focus=key(KeyEvent.KEYCODE_DPAD_DOWN) }
        val first=requireNotNull(card(focus))
        check(first.row==2)
        repeat(16-first.item) { focus=key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        check(card(focus)==CardId(2,16)) { "Could not reach last film: ${focus.focus}" }
        screenshotEvidence("genre-row2-film16",focus)
        val sameRow = focus.filmLabels.filter { (bounds, _) -> bounds.centerY() in requireNotNull(focus.focus).bounds.let { it.top..it.bottom } }
        sendStatus(2, Bundle().apply { putString("stream", "Row2 film16 actual focus; nearby visible film labels: $sameRow\n") })
        check(sameRow.none { (bounds,label) -> bounds.right>0 && bounds.left<1920 && label.contains("Fixture Film 2-17") }) { "Seventeenth card physically visible in row2: $sameRow" }
        val last = requireNotNull(focus.focus).bounds
        focus=key(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(focus.focus?.label.orEmpty().contains("Tümünü Gör") && requireNotNull(focus.focus).bounds.bottom<=last.top+5) {
            "One RIGHT did not select the same row header: ${focus.focus}, last=$last"
        }
        screenshotEvidence("genre-last-right-header",focus)
        check(key(KeyEvent.KEYCODE_DPAD_RIGHT).focus?.label.orEmpty().contains("Tümünü Gör")) { "RIGHT escaped the row header" }
        check(card(key(KeyEvent.KEYCODE_DPAD_LEFT))==CardId(2,16)) { "LEFT did not return to exact last film" }
        focus=key(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(focus.focus?.label.orEmpty().contains("Tümünü Gör"))
        // The row directly below uses the same 16-slot preview; verify the next row too.
        focus=key(KeyEvent.KEYCODE_DPAD_DOWN)
        val row3=requireNotNull(card(focus))
        check(row3.row==3) { "DOWN from row2 header skipped rows: $row3" }
        repeat(16-row3.item) { focus=key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        check(card(focus)==CardId(3,16))
        screenshotEvidence("genre-row3-film16",focus)
        val sameRow3=focus.filmLabels.filter { (bounds,_) -> bounds.centerY() in requireNotNull(focus.focus).bounds.let { it.top..it.bottom } }
        check(sameRow3.none { (bounds,label) -> bounds.right>0 && bounds.left<1920 && label.contains("Fixture Film 3-17") }) { "Seventeenth card physically visible in row3: $sameRow3" }
        check(key(KeyEvent.KEYCODE_DPAD_RIGHT).focus?.label.orEmpty().contains("Tümünü Gör"))
        check(card(key(KeyEvent.KEYCODE_DPAD_LEFT))==CardId(3,16))
        focus=key(KeyEvent.KEYCODE_DPAD_UP)
        val row2=requireNotNull(card(focus))
        check(row2.row==2) { "UP did not return to row2: $row2" }
        repeat(16-row2.item) { focus=key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        check(card(focus)==CardId(2,16))
        focus=key(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(focus.focus?.label.orEmpty().contains("Tümünü Gör"))
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        var opened=false
        val deadline=SystemClock.elapsedRealtime()+5000
        while(!opened && SystemClock.elapsedRealtime()<deadline) {
            runOnMainSync { opened=vm.openPlaylist?.name=="Fixture Sıra 2" && vm.channels.size==20 }
            if(!opened) SystemClock.sleep(100)
        }
        check(opened) { "Header CENTER did not open its own category" }
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        val restored=until("return from its own category") { it.focus!=null && it.labels.contains("Oynat") || it.focus?.label.orEmpty().contains("Tümünü Gör") }
        check(restored.focus!=null)
        sendStatus(2,Bundle().apply { putString("stream","One RIGHT from actual last genre film focused its own Tümünü Gör header; two long rows capped at 16, LEFT restored exact last film, UP/DOWN stayed sequential, CENTER opened correct full 20-item category.\n") })
    }

    private fun testFilmTitleVisibility(activity: MainActivity) {
        runOnMainSync {
            val vm=ViewModelProvider(activity)[MainViewModel::class.java]
            vm.openAll("Fixture Filmleri", vm.allFilms, inTab=com.iptvplayer.app.ui.Tab.FILMS)
        }
        val deadline=SystemClock.elapsedRealtime()+5000
        var tile=tagged()["ftv_tv_vod_card_0"]
        while (tile==null && SystemClock.elapsedRealtime()<deadline) { SystemClock.sleep(125); tile=tagged()["ftv_tv_vod_card_0"] }
        val first=requireNotNull(tile)
        check(first.text.none { it.contains("Fixture Film") }) { "Duplicate white film title present" }
        check(first.desc.any { it.contains("Fixture Film") }) { "Film accessibility title removed" }
        check(first.text.any { it.contains("2025") && it.contains("★") }) { "Year and rating metadata removed" }
        runOnMainSync { ViewModelProvider(activity)[MainViewModel::class.java].back() }
        sendStatus(2, Bundle().apply { putString("stream", "TV film grid duplicate titles hidden; accessible titles and year/rating retained.\n") })
    }

    /** Observe real grid card semantics and physical D-pad past position 50 for both brands. */
    private fun testTurkishPrefix(activity: MainActivity) {
        val raw=ArrayList<Channel>()
        runOnMainSync {
            val vm = ViewModelProvider(activity)[MainViewModel::class.java]
            val template=vm.allFilms.first()
            for (i in 0 until 120) {
                val tr=i%2==1
                raw += template.copy(name=if(tr) "TURKISH-SYNTH-$i" else "OTHER-SYNTH-$i",
                    url="https://fixture.invalid/turkish/$i.mp4", language=if(tr) "tr" else if(i%4==0) "en" else null,
                    group="Dram", genres=listOf("Dram"), views=(1000-i).toLong())
            }
            val stale = raw.map { it.copy(language = null) }
            val browse = com.iptvplayer.app.data.TurkishBrowse
            check(browse.verifiedOnly(stale).isEmpty())
            val restored = browse.mergeFresh(stale, raw)
            check(browse.verifiedOnly(restored).size == 60)
            check(browse.defaultOrder(restored).take(50).all(browse::verified))
            check(browse.defaultOrder(restored.filterNot { it.language == "tr" && it.name.endsWith("1") }).take(50).all(browse::verified))
            check(browse.isTurkishLanguage("[\"en\",\"tr\"]"))
            check(!browse.isTurkishLanguage("[\"en\",\"de\"]"))
            check(browse.verifiedOnly(listOf(stale[1],raw[1])).single().language == "tr")
            // Every default shelf is given the same deliberately mixed-language
            // source; do not let a named category rely on UI translation.
            state<List<Channel>>(vm,"topFilms").value=raw
            state<List<Pair<String,List<Channel>>>>(vm,"homeGenresState").value=listOf("Aksiyon" to raw,"Dram" to raw,"Komedi" to raw)
        }
        val shelfDeadline=SystemClock.elapsedRealtime()+8000
        while(tagged().filterKeys { it.startsWith("ftv_top1000_card_") }.values.none { "TURKISH-SYNTH-" in (it.text+it.desc).joinToString(" ") } && SystemClock.elapsedRealtime()<shelfDeadline) SystemClock.sleep(150)
        val topCards=tagged().filterKeys { it.startsWith("ftv_top1000_card_") }.values
        check(topCards.isNotEmpty() && topCards.all { "TURKISH-SYNTH-" in (it.text+it.desc).joinToString(" ") }) { "Top shelf leaked an unverified language" }
        screenshotEvidence("380-verified-language-home", scene())
        val shelves=linkedSetOf<String>()
        repeat(5) {
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            SystemClock.sleep(550)
            val s=scene()
            check(s.labels.none { "OTHER-SYNTH-" in it }) { "Default shelf revealed foreign content" }
            for(name in listOf("Aksiyon","Dram","Komedi")) if(s.labels.any { name in it }) shelves+=name
        }
        check(shelves.containsAll(listOf("Aksiyon","Dram","Komedi"))) { "Test did not visit all mixed shelves: $shelves" }
        runOnMainSync { ViewModelProvider(activity)[MainViewModel::class.java].openAll("Dil sınaması",raw,inTab=com.iptvplayer.app.ui.Tab.FILMS) }
        val seen=linkedSetOf<Int>()
        fun readPrefix() {
            val tags=tagged()
            for ((tag,node) in tags) {
                if(!tag.startsWith("ftv_tv_vod_card_")) continue
                val index=tag.removePrefix("ftv_tv_vod_card_").toIntOrNull() ?: continue
                if(index>=50) continue
                val text=(node.text+node.desc).joinToString(" ")
                check("OTHER-SYNTH-" !in text) { "Foreign card leaked at $index: $text" }
                if("TURKISH-SYNTH-" in text) seen+=index
            }
        }
        val start=SystemClock.elapsedRealtime()+8000
        while (gridScene().visible.size<24 && SystemClock.elapsedRealtime()<start) SystemClock.sleep(150)
        runOnMainSync { check(TvFocus.fallbackReady()); requireNotNull(TvFocus.fallback).requestFocus() }
        readPrefix()
        repeat(7) {
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            SystemClock.sleep(350)
            readPrefix()
        }
        check(seen==(0 until 50).toSet()) { "Could not observe exact first fifty Turkish rendered cards: $seen" }
        // Explicitly open an insufficient category; it must show only seven
        // verified cards rather than use 53 foreign/unknown cards as padding.
        runOnMainSync {
            val vm=ViewModelProvider(activity)[MainViewModel::class.java]
            val under=raw.filter { it.language!="tr" }+raw.filter { it.language=="tr" }.take(7)
            vm.openAll("Az Türkçe", under, inTab=com.iptvplayer.app.ui.Tab.FILMS)
        }
        val limit=SystemClock.elapsedRealtime()+6000
        while (gridScene().visible.keys!=(0 until 7).toSet() && SystemClock.elapsedRealtime()<limit) SystemClock.sleep(125)
        check(gridScene().visible.keys==(0 until 7).toSet()) { "Short category padded with foreign cards: "+gridScene().visible.keys }
        check(tagged().filterKeys { it.startsWith("ftv_tv_vod_card_") }.values.all { "OTHER-SYNTH-" !in (it.text+it.desc).joinToString(" ") })
        runOnMainSync {
            val vm=ViewModelProvider(activity)[MainViewModel::class.java]
            check(vm.channels.size==67) { "Original catalogue was truncated" }
            vm.query="OTHER-SYNTH"
        }
        val searchEnd=SystemClock.elapsedRealtime()+6000
        while (tagged().filterKeys { it.startsWith("ftv_tv_vod_card_") }.values.none { "OTHER-SYNTH-" in (it.text+it.desc).joinToString(" ") } && SystemClock.elapsedRealtime()<searchEnd) SystemClock.sleep(125)
        check(tagged().filterKeys { it.startsWith("ftv_tv_vod_card_") }.values.any { "OTHER-SYNTH-" in (it.text+it.desc).joinToString(" ") }) { "Explicit search lost foreign entries" }
        sendStatus(2,Bundle().apply { putString("stream","Real grid: D-pad across first 50 all Turkish, short category seven only, source unchanged and explicit foreign search passed.\n") })
    }

    private fun testLargeCategoryGrid(activity: MainActivity, movie: Boolean = false) {
        // Same openAll route used by the category/Tümü buttons, with the populated
        // 96-title synthetic catalog (no accounts, network streams, or real IPTV).
        runOnMainSync {
            val vm = ViewModelProvider(activity)[MainViewModel::class.java]
            val series = vm.allFilms.mapIndexed { index, film ->
                film.copy(name = film.name.replace("Fixture Film", "Fixture Dizi"),
                    url = "archive-series://fixture/$index", kind = "series")
            }
            check(series.size >= 32 && series.all { it.isSeries && it.isVod })
            if (movie) vm.openAll("En yüksek puanlı filmler", vm.allFilms, inTab = com.iptvplayer.app.ui.Tab.FILMS)
            else vm.openAll("Fixture Dizileri", series, inTab = com.iptvplayer.app.ui.Tab.SERIES)
        }
        val deadline = SystemClock.elapsedRealtime() + 5000L
        var view = gridScene()
        while (view.visible.keys != (0 until 24).toSet() && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(125)
            view = gridScene()
        }
        val grid = requireNotNull(view.viewport) { "Category grid did not open" }
        check(view.visible.keys == (0 until 24).toSet()) {
            "Expected exactly 24 fully visible placements, no fourth row. Actual IDs: ${view.visible.keys}; bounds=$grid"
        }
        val rows = (0 until 3).map { row ->
            (0 until 8).map { col ->
                val c = requireNotNull(view.visible[row * 8 + col])
                check(grid.contains(c.bounds) && c.bounds.width() + 3 >= c.width && c.bounds.height() + 3 >= c.height) {
                    "Partial poster shown: $c, viewport=$grid"
                }
                c
            }
        }
        for (row in rows) {
            check(row.all { kotlin.math.abs(it.bounds.top - row.first().bounds.top) <= 2 }) { "Eight cards not in one row: $row" }
            check(row.zipWithNext().all { (left, right) -> left.bounds.right <= right.bounds.left }) { "Cards overlap horizontally: $row" }
        }
        check(rows.zipWithNext().all { (upper, lower) -> upper.last().bounds.bottom < lower.first().bounds.top }) {
            "Three rows overlap or collapse: $rows"
        }
        check((0 until 8).all { c -> rows.all { kotlin.math.abs(it[c].bounds.left - rows.first()[c].bounds.left) <= 2 } }) {
            "The eight columns are not aligned: $rows"
        }
        // Compare actual clipped semantic bounds of the first row, filter chip and nav pill.
        if (movie) {
            val tags = tagged()
            val nav = requireNotNull(tags["ftv_tv_nav_FILMS"]).bounds
            val filter = requireNotNull(tags["ftv_tv_movie_filter_all"]).bounds
            val navGap = filter.top - nav.bottom
            val gridGap = rows.first().first().bounds.top - filter.bottom
            check(navGap >= 10 && kotlin.math.abs(navGap - gridGap) <= 2) { "Movie catalogue gaps asymmetric: nav=$navGap grid=$gridGap nav=$nav filter=$filter first=${rows.first().first().bounds}" }
            screenshotEvidence("movie-catalogue-8x3-symmetric", scene())
        } else screenshotEvidence("category-8x3", scene())

        // Start from the app's real first-item target, then use physical D-pad
        // movements; DOWN must cross rows and scroll beyond the first 24 posters.
        runOnMainSync {
            check(TvFocus.fallbackReady()) { "Category first-item focus target not ready" }
            requireNotNull(TvFocus.fallback).requestFocus()
        }
        fun focusedIndex(): Int? {
            val bounds = scene().focus?.bounds ?: return null
            return gridScene().visible.values.singleOrNull { it.bounds.contains(bounds.centerX(), bounds.centerY()) }?.id
        }
        fun waitIndex(expected: Int) {
            val end = SystemClock.elapsedRealtime() + 5000L
            while (focusedIndex() != expected && SystemClock.elapsedRealtime() < end) SystemClock.sleep(125)
            check(focusedIndex() == expected) { "Category D-pad expected card $expected, actual ${focusedIndex()}; ${diagnostics()}" }
        }
        waitIndex(0)
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
        waitIndex(1)
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
        waitIndex(0)
        for (i in listOf(8, 16, 24)) {
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            waitIndex(i)
        }
        check(24 in gridScene().visible) { "D-pad did not scroll the fourth row into view" }
        if (movie) screenshotEvidence("movie-catalogue-row4", scene())
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
        waitIndex(16)
        sendStatus(2, Bundle().apply { putString("stream", if (movie)
            "TV movie catalogue verified: exact 8x3, symmetric measured gaps, fourth row hidden then scrolled and returned.\n"
            else "TV category grid verified: 8 columns, 3 fully visible rows, fourth row initially hidden; hardware D-pad scrolled to item 24 and returned.\n") })
    }

    private fun testContinueWatchingDedup(activity: MainActivity) {
        val store = com.iptvplayer.app.data.PlaylistStore(targetContext)
        lateinit var newest: Channel
        lateinit var older: Channel
        lateinit var other: Channel
        lateinit var vm: MainViewModel
        runOnMainSync {
            vm = ViewModelProvider(activity)[MainViewModel::class.java]
            val template = vm.allFilms.first()
            val series = template.copy(name = "Adanalı", url = "iptv-group://fixture/adanali", kind = "series")
            older = template.copy(name = "8. Bölüm", url = "https://fixture.invalid/series/adanali/8.mp4")
            newest = template.copy(name = "12. Bölüm", url = "https://fixture.invalid/series/adanali/12.mp4")
            // Interleave another title, proving dedup across the row, not only adjacent copies.
            other = template.copy(name = "Fixture Other Resume", url = "https://fixture.invalid/movie/resume-other.mp4")
            store.addRecentChannel(older, series)
            store.savePosition(older.url, 41000, 90000)
            store.addRecentChannel(other)
            store.savePosition(other.url, 12000, 90000)
            store.addRecentChannel(newest, series)
            store.savePosition(newest.url, 53000, 90000)
            vm.refreshWatchState()
            val cards = vm.continueWatching()
            check(cards.map { it.url }.take(2) == listOf(newest.url, other.url) && cards.none { it.url == older.url }) { "Dedup lost most recent episode or unrelated content" }
            check(store.recentChannels().any { it.url == older.url } && store.resumePosition(newest.url) == 53000L && store.resumePosition(older.url) == 41000L) {
                "Dedup modified actual watch history or resume position"
            }
            vm.selectTab(com.iptvplayer.app.ui.Tab.FILMS)
            vm.selectTab(com.iptvplayer.app.ui.Tab.HOME)
        }
        var focused = settledFocus("home with real saved duplicate series history")
        if (!focused.heroFocused() && focused.focus?.bounds?.top?.let { it < 100 } == true)
            focused = key(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(10) { if (!focused.heroFocused()) focused = key(KeyEvent.KEYCODE_DPAD_UP) }
        check(focused.heroFocused())
        focused = key(KeyEvent.KEYCODE_DPAD_DOWN)
        check(card(focused)?.row == 1) { "Did not enter visible ranked strip: ${focused.focus}" }
        focused = key(KeyEvent.KEYCODE_DPAD_DOWN)
        check(focused.focus?.label.orEmpty().contains("12. Bölüm")) { "Newest episode not rendered/focused: ${focused.focus}" }
        check(focused.labels.none { it.contains("8. Bölüm") } && focused.labels.any { it.contains("Fixture Other Resume") })
        focused = key(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(focused.focus?.label.orEmpty().contains("Fixture Other Resume"))
        screenshotEvidence("continue-dedup-real-history", focused)
        sendStatus(2, Bundle().apply { putString("stream", "Continue Watching newest series episode only; unrelated tile and actual stored resume positions preserved.\n") })
    }

    /** Çizilen kenardan kenara: logo grubu | Ara | Filmler | Diziler | Canlı TV | Kategoriler arası birebir aynı. */
    private fun assertEqualNavGaps(where: String) {
        val t=tagged()
        val order=listOf("ftv_tv_logo_menu","ftv_tv_search_pill","ftv_tv_nav_FILMS","ftv_tv_nav_SERIES","ftv_tv_nav_LIVE","ftv_tv_nav_CATEGORIES")
        val b=order.map { requireNotNull(t[it]).bounds }
        val gaps=b.zipWithNext { l,r -> r.left-l.right }
        check(gaps.distinct().size==1 && gaps.first() in 2..12) { "Unequal top menu gaps ($where): $gaps; $b" }
        sendStatus(2, Bundle().apply { putString("stream", "Top menu gaps ($where): $gaps px; edges ${requireNotNull(t["ftv_tv_logo_home"]).bounds.left}..${b.last().right}\n") })
    }

    private fun testLogoHomeAndSettings(activity: MainActivity) {
        lateinit var vm: MainViewModel
        runOnMainSync { vm = ViewModelProvider(activity)[MainViewModel::class.java] }
        fun selectFilmAndFocusLogo() {
            runOnMainSync { vm.selectTab(com.iptvplayer.app.ui.Tab.FILMS) }
            val logo = requireNotNull(tagged()["ftv_tv_logo_home"]).bounds
            var focus = settledFocus("film before logo navigation")
            // Reach header from content, then move left across search/account.
            repeat(10) {
                if (focus.focus?.bounds?.let { it.top < logo.bottom && it.bottom <= logo.bottom + 8 } != true)
                    focus = key(KeyEvent.KEYCODE_DPAD_UP)
            }
            repeat(10) {
                if (focus.focus?.bounds?.let { logo.contains(it.centerX(), it.centerY()) } != true)
                    focus = key(KeyEvent.KEYCODE_DPAD_LEFT)
            }
            check(focus.focus?.bounds?.let { logo.contains(it.centerX(), it.centerY()) } == true) { "TV logo not reachable: ${focus.focus}" }
        }
        selectFilmAndFocusLogo()
        assertEqualNavGaps("logo focused, Filmler open")
        screenshotEvidence("wide-logo-focused", scene())
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        var atHome = false
        val deadline = SystemClock.elapsedRealtime() + 5000
        while (!atHome && SystemClock.elapsedRealtime() < deadline) {
            runOnMainSync { atHome = vm.tab == com.iptvplayer.app.ui.Tab.HOME && !vm.settingsOpen }
            if (!atHome) SystemClock.sleep(125)
        }
        check(atHome) { "Short TV logo click did not navigate directly home" }
        selectFilmAndFocusLogo()
        val start = SystemClock.uptimeMillis()
        sendKeySync(KeyEvent(start,start,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0))
        SystemClock.sleep(android.view.ViewConfiguration.getLongPressTimeout().toLong() + 250)
        sendKeySync(KeyEvent(start,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0))
        var settings = false
        val limit = SystemClock.elapsedRealtime() + 5000
        while (!settings && SystemClock.elapsedRealtime() < limit) {
            runOnMainSync { settings = vm.settingsOpen && vm.tab == com.iptvplayer.app.ui.Tab.FILMS }
            if (!settings) SystemClock.sleep(125)
        }
        check(settings) { "Held logo did not open settings directly, or also navigated home" }
        screenshotEvidence("logo-long-press-settings", scene())
        sendStatus(2, Bundle().apply { putString("stream", "TV logo physical short CENTER opened Home, held CENTER opened Settings without Home.\n") })
    }

    private var staleAccessibilitySamples = 0
    // Independently validate a visibly rendered white focus outline against the
    // actual semantic cell's physical bounds. Synthetic posters are dark red:
    // a few isolated white text pixels cannot satisfy a continuous edge strip.
    private fun screenshotEvidence(name: String, state: Scene, checkCardOutline: Boolean = false) {
        val screenshot = requireNotNull(uiAutomation.takeScreenshot()) { "No physical TV screenshot: $name" }
        try {
            check(screenshot.width == 1920 && screenshot.height == 1080) { "Wrong physical screen size: ${screenshot.width}x${screenshot.height}" }
            // Save the independently rendered pixels even if a later contour
            // assertion fails so the CI artifact can explain the failure.
            File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")), "ftv-fixture-$name.png").outputStream().use {
                check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            if (checkCardOutline) {
                val focused = requireNotNull(state.focus) { "No actual focused node for $name" }
                val r = focused.bounds
                check(card(state) != null && r.width() >= 40 && r.height() >= 40 &&
                    r.left >= 0 && r.top >= 0 && r.right <= screenshot.width && r.bottom <= screenshot.height &&
                    r.width() + 3 >= focused.layoutWidth && r.height() + 3 >= focused.layoutHeight) {
                    "Focused card not fully present in physical viewport: $focused"
                }
                fun white(x: Int, y: Int): Boolean {
                    if (x !in 0 until screenshot.width || y !in 0 until screenshot.height) return false
                    val c = screenshot.getPixel(x, y)
                    return Color.red(c) >= 227 && Color.green(c) >= 227 && Color.blue(c) >= 227
                }
                val y0 = r.top + r.height() / 4
                val y1 = r.bottom - r.height() / 4
                val x0 = r.left + r.width() / 4
                val x1 = r.right - r.width() / 4
                val xb = maxOf(12, r.width() / 18)
                val yb = maxOf(12, r.height() / 18)
                fun vertical(x: Int): Double = ((x - xb)..(x + xb)).maxOf { scan ->
                    (y0 until y1).count { y -> white(scan, y) }.toDouble() / (y1 - y0)
                }
                fun horizontal(y: Int): Double = ((y - yb)..(y + yb)).maxOf { scan ->
                    (x0 until x1).count { x -> white(x, scan) }.toDouble() / (x1 - x0)
                }
                val edges = listOf(vertical(r.left), vertical(r.right - 1), horizontal(r.top), horizontal(r.bottom - 1))
                check(edges.count { it >= 0.55 } >= 2 && edges.take(2).any { it >= 0.55 }) {
                    "The selected card has no verified rendered white outline: $focused edgeCoverage=$edges"
                }
                sendStatus(2, Bundle().apply { putString("stream", "Visible card focus outline $name: id=${card(state)} bounds=$r edges=$edges\n") })
            }
        } finally { screenshot.recycle() }
    }

    private fun card(scene: Scene): CardId? {
        val focus = scene.focus ?: return null
        fun ids(label: String) = fixtureCardPattern.findAll(label).map { m ->
            CardId(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }.distinct().toList()
        // A label on the input-focused accessibility subtree is authoritative.
        // Only use bounds to recover labels from sibling nodes if that subtree has no ID.
        val direct = ids(focus.label)
        if (direct.isNotEmpty()) return direct.singleOrNull()
        return scene.filmLabels.filter { (bounds, _) ->
            focus.bounds.contains(bounds.centerX(), bounds.centerY())
        }.flatMap { (_, label) -> ids(label) }.distinct().singleOrNull()
    }

    private fun until(expectation: String = "focused activity", check: (Scene) -> Boolean): Scene {
        val deadline = SystemClock.elapsedRealtime() + 5000L
        var result = scene()
        while (!check(result) && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(125)
            result = scene()
        }
        kotlin.check(check(result)) { "TV scene did not settle ($expectation); actualCard=${card(result)}; focused=${result.focus}; labels=${result.labels.take(20)}; ${diagnostics()}" }
        return result
    }

    private fun focusedBounds(): Rect? = scene().focus?.bounds

    private fun settledFocus(expectation: String): Scene {
        val start = SystemClock.elapsedRealtime()
        var previous: Rect? = null
        var repeats = 0
        while (SystemClock.elapsedRealtime() - start <= 5000) {
            // Poll only the input-focused node while settling, not every
            // accessibility node in the 96-film catalog each frame.
            val bounds = focusedBounds()
            if (bounds != null && bounds == previous) repeats++ else repeats = 0
            previous = bounds
            if (bounds != null && repeats >= 3 && SystemClock.elapsedRealtime() - start >= 700) {
                // Confirm the same truly focused node and its semantic identity
                // with the original full-scene oracle once before returning.
                val whole = scene()
                if (whole.focus?.bounds == bounds) return whole
            }
            SystemClock.sleep(125)
        }
        val last = scene()
        error("TV scene did not settle ($expectation); actualCard=${card(last)}; focused=${last.focus}; " +
            "labels=${last.labels.take(20)}; ${diagnostics()}")
    }

    private fun key(code: Int): Scene {
        val before = scene()
        val description = "key=$code before=${before.focus} id=${card(before)}"
        if (keyHistory.size == 12) keyHistory.removeFirst()
        keyHistory.addLast(description)
        sendKeyDownUpSync(code)
        return settledFocus("settled DPAD key $code").also { after ->
            keyHistory.removeLast()
            val transition = "$description after=${after.focus} id=${card(after)}"
            keyHistory.addLast(transition)
            val native = accessibilityScene()
            val same = native.focus?.let { focus -> after.focus?.let { actual -> Rect.intersects(focus.bounds, actual.bounds) } } == true &&
                (card(native) == card(after))
            if (!same) staleAccessibilitySamples++
            sendStatus(2, Bundle().apply { putString("stream", "$transition; nativeAccessibility=${native.focus} same=$same; ${diagnostics().substringBefore(" history=")}\n") })
        }
    }

    /** Real TLS and authenticated Xtream protocol against a loopback-only fixture. */
    private fun testLocalXtreamTls() {
        val password = "fixture-only-password".toCharArray()
        val ks = java.security.KeyStore.getInstance("PKCS12")
        context.assets.open("fixture-tls.p12").use { ks.load(it, password) }
        val keyManagers = javax.net.ssl.KeyManagerFactory.getInstance(javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm())
        keyManagers.init(ks, password)
        val trust = java.security.KeyStore.getInstance(java.security.KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("local-fixture", ks.getCertificate("fixture"))
        }
        val trustManagers = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
        trustManagers.init(trust)
        val tls = javax.net.ssl.SSLContext.getInstance("TLSv1.2")
        tls.init(keyManagers.keyManagers, trustManagers.trustManagers, null)
        val client = javax.net.ssl.SSLContext.getInstance("TLSv1.2")
        client.init(null, trustManagers.trustManagers, null)
        val original = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory()
        val mode = java.util.concurrent.atomic.AtomicReference("generic")
        val requests = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val server = tls.serverSocketFactory.createServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1")) as javax.net.ssl.SSLServerSocket
        val base = "https://localhost:${server.localPort}"
        val worker = Thread {
            while (!server.isClosed) {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 3000
                        val input = socket.getInputStream().bufferedReader()
                        val line = input.readLine() ?: return@use
                        while (!input.readLine().isNullOrEmpty()) {}
                        requests.add(line)
                        val authenticated = line.contains("username=fixture-user") && line.contains("password=fixture-pass")
                        val response = when (mode.get()) {
                            "generic" -> Triple("200 OK", "text/html", "<html>Generic HTTPS landing page</html>")
                            "redirect", "downgrade" -> Triple("302 Found", "text/plain", "")
                            "unconfirmed" -> Triple("401 Unauthorized", "text/plain", "")
                            else -> when {
                                !authenticated -> Triple("200 OK", "application/json", """{"user_info":{"auth":0}}""")
                                line.contains("get_live_streams") -> Triple("200 OK", "application/json", """[{"stream_id":"1","name":"Fixture Channel","category_id":"1"}]""")
                                line.contains("action=") -> Triple("200 OK", "application/json", "[]")
                                else -> Triple("200 OK", "application/json", """{"user_info":{"auth":1}}""")
                            }
                        }
                        val bytes = response.third.toByteArray(Charsets.UTF_8)
                        val location = when (mode.get()) { "redirect" -> "Location: $base/landing\r\n"; "downgrade" -> "Location: http://127.0.0.1:9/\r\n"; else -> "" }
                        socket.getOutputStream().apply {
                            write(("HTTP/1.1 ${response.first}\r\nContent-Type: ${response.second}\r\nContent-Length: ${bytes.size}\r\n$location" + "Connection: close\r\n\r\n").toByteArray())
                            write(bytes); flush()
                        }
                    }
                } catch (_: java.net.SocketException) { if (server.isClosed) break }
                  catch (_: java.io.IOException) {}
            }
        }.apply { isDaemon = true; start() }
        val endpoint = com.iptvplayer.app.data.XtreamHttpsEndpoint
        val xtream = com.iptvplayer.app.data.XtreamSource
        javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(client.socketFactory)
        try {
            check(endpoint.inspect(base) == null) { "Generic HTTPS page accepted as Xtream" }
            mode.set("redirect")
            val before = requests.size
            check(endpoint.inspect(base) == null) { "Redirect accepted" }
            check(requests.size == before + 1) { "Anonymous preflight followed redirect" }
            mode.set("unconfirmed")
            val unknown = requireNotNull(endpoint.inspect(base))
            check(unknown.status == com.iptvplayer.app.data.XtreamHttpsEndpoint.ApiStatus.AUTH_REQUIRED_UNKNOWN) { "401 must not claim API verification" }
            mode.set("xtream")
            val confirmed = requireNotNull(endpoint.inspect(base))
            check(confirmed.status == com.iptvplayer.app.data.XtreamHttpsEndpoint.ApiStatus.CONFIRMED && confirmed.endpoint == base)
            check(endpoint.inspect("https://127.0.0.1:${server.localPort}") == null) { "TLS hostname mismatch accepted" }
            check(requests.all { it == "GET /player_api.php HTTP/1.1" }) { "Anonymous preflight sent query credentials: " + requests }
            val source = xtream.encode(confirmed.endpoint, "fixture-user", "fixture-pass")
            check(xtream.buildM3u(source).contains("Fixture Channel")) { "Real authenticated Xtream catalog did not load" }
            check(requests.any { it.contains("username=fixture-user") && it.contains("password=fixture-pass") })
            check(runCatching { xtream.buildM3u(xtream.encode(base, "fixture-user", "bad-password")) }.isFailure) { "Incorrect credentials were accepted" }
            mode.set("downgrade")
            check(runCatching { xtream.buildM3u(source) }.exceptionOrNull()?.message.orEmpty().contains("şifresiz")) { "HTTPS account followed a cleartext redirect" }
        } finally {
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(original)
            server.close(); worker.join(4000)
        }
        sendStatus(2, Bundle().apply { putString("stream", "Loopback TLS verified: genuine anonymous Xtream API, unknown 401, generic/redirect/hostname rejection, successful auth and wrong-password rejection.\n") })
    }

    /** Explicit direct HTTP authentication using a loopback only, throwaway account. */
    private fun testLocalXtreamHttp() {
        val xtream = com.iptvplayer.app.data.XtreamSource
        val requests = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val server = java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"))
        val mode = java.util.concurrent.atomic.AtomicBoolean(false)
        val base = "http://127.0.0.1:${server.localPort}"
        val worker = Thread {
            while (!server.isClosed) try {
                server.accept().use { socket ->
                    socket.soTimeout = 3000
                    val reader = socket.getInputStream().bufferedReader()
                    val line = reader.readLine() ?: return@use
                    while (!reader.readLine().isNullOrEmpty()) {}
                    requests.add(line)
                    val auth = line.contains("username=fixture-user") && line.contains("password=fixture-pass")
                    val body = when {
                        mode.get() && !line.startsWith("GET /b/") -> ""
                        !auth -> """{"user_info":{"auth":0}}"""
                        line.contains("get_live_streams") -> """[{"stream_id":"1","name":"HTTP Fixture Channel","category_id":"1"}]"""
                        line.contains("action=") -> "[]"
                        else -> """{"user_info":{"auth":1}}"""
                    }.toByteArray()
                    val moved = mode.get() && !line.startsWith("GET /b/")
                    val status = if (moved) "302 Found" else "200 OK"
                    val location = if (moved) "Location: http://localhost:${server.localPort}/b${line.split(' ')[1]}\r\n" else ""
                    socket.getOutputStream().apply {
                        write(("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\n$location" + "Connection: close\r\n\r\n").toByteArray())
                        write(body); flush()
                    }
                }
            } catch (_: java.io.IOException) {}
        }.apply { isDaemon=true; start() }
        try {
            val denied = xtream.encode(base, "fixture-user", "fixture-pass")
            check(runCatching { xtream.buildM3u(denied) }.isFailure && requests.isEmpty()) { "Unapproved HTTP reached network" }
            val approved = xtream.encode(base, "fixture-user", "fixture-pass", httpApproved=true)
            check(xtream.decode(approved).server==base && xtream.decode(approved).httpApproved)
            val m3u=xtream.buildM3u(approved)
            check(m3u.contains("HTTP Fixture Channel") && m3u.contains(base+"/live/fixture-user/fixture-pass/1.ts"))
            check(runCatching { xtream.buildM3u(xtream.encode(base,"fixture-user","wrong",httpApproved=true)) }.isFailure)
            mode.set(true)
            val before=requests.size
            check(xtream.buildM3u(approved).contains("HTTP Fixture Channel") && requests.size > before + 1) { "HTTP hesapta başka adrese yönlendirme izlenmedi" }
            // Kullanıcının eklediği http:// M3U listesi: HTTP yayın ve afiş listede kalır; HTTPS hesapta HTTP adres ayıklanır
            mode.set(false)
            val list = File(targetContext.cacheDir, "http-list.m3u")
            list.writeText("#EXTM3U\n#EXTINF:-1 tvg-logo=\"http://127.0.0.1:9/a.png\",HTTP Liste Kanali\nhttp://127.0.0.1:9/live/1.ts\n")
            val listServer = java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1"))
            val listWorker = Thread { try { while (true) listServer.accept().use { s ->
                val r = s.getInputStream().bufferedReader(); while (!r.readLine().isNullOrEmpty()) {}
                val body = list.readBytes()
                s.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
            } } catch (_: java.io.IOException) {} }.apply { isDaemon = true; start() }
            val store = com.iptvplayer.app.data.PlaylistStore(targetContext)
            runBlocking {
                val viaLink = store.add("fixture-m3u", "http://127.0.0.1:${listServer.localPort}/liste.m3u")
                val channel = store.channels(viaLink).single()
                check(channel.url == "http://127.0.0.1:9/live/1.ts" && channel.logo == "http://127.0.0.1:9/a.png") { "HTTP list channel dropped" }
                val account = store.add("fixture-http", approved)
                check(store.channels(account).any { it.name == "HTTP Fixture Channel" && it.url.startsWith(base) }) { "HTTP account channel dropped" }
                store.delete(viaLink); store.delete(account)
            }
            listServer.close(); listWorker.join(2000); list.delete()
        } finally { server.close(); worker.join(4000) }
        sendStatus(2,Bundle().apply { putString("stream","HTTP login: approved account, HTTP channels and M3U link, wrong password, unapproved rejection and followed redirect passed.\n") })
    }

    private fun testSecureInput() {
        val endpoint = com.iptvplayer.app.data.XtreamHttpsEndpoint
        val attempts = mutableListOf<String>()
        check(endpoint.find("http://example.test:8080") {
            attempts.add(it); it == "https://example.test:8080"
        } == "https://example.test:8080")
        check(attempts == listOf("https://example.test:8080"))
        val alternative = requireNotNull(endpoint.inspect("http://example.test:8080") {
            if (it == "https://example.test:443") com.iptvplayer.app.data.XtreamHttpsEndpoint.ApiStatus.CONFIRMED
            else com.iptvplayer.app.data.XtreamHttpsEndpoint.ApiStatus.NOT_XTREAM
        })
        check(alternative.alternate && alternative.endpoint == "https://example.test:443")
        check(endpoint.find("http://example.test:8080") { false } == null)
        check(runCatching { endpoint.candidates("https://user:pass@example.test") }.isFailure)
        val xtream = com.iptvplayer.app.data.XtreamSource
        val secure = xtream.decode(xtream.encode("https://example.test", "u", "p"))
        check(secure.server == "https://example.test" && secure.user == "u" && secure.pass == "p")
        // The legacy encode() serializes a committed source only. decode() is
        // the first HTTPS validation in buildM3u(), before any network request.
        val plaintext = xtream.encode("http://127.0.0.1:9", "u", "p")
        fun refused(failure: Throwable?) = failure is IllegalArgumentException &&
            failure.message.orEmpty().contains("HTTPS")
        check(refused(runCatching { xtream.decode(plaintext) }.exceptionOrNull())) {
            "Unsafe account was accepted by the real decoder"
        }
        check(refused(runCatching { xtream.buildM3u(plaintext) }.exceptionOrNull())) {
            "Unsafe account reached the real catalog request path"
        }
        sendStatus(2, Bundle().apply { putString("stream", "Xtream input: HTTPS candidates and unapproved HTTP refusal passed.\n") })
    }

    // Loopback-only provider. No credentials, stream or artwork from the owner.
    private class FixtureProvider(private val media: ByteArray? = null) : java.io.Closeable {
        private val server = java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"))
        val base = "http://127.0.0.1:${server.localPort}/provider"
        val user = "fixture +user"
        val pass = "fixture password/+?"
        val requests = java.util.concurrent.atomic.AtomicInteger()
        val deniedMedia = java.util.concurrent.atomic.AtomicInteger()
        val acceptedMedia = java.util.concurrent.atomic.AtomicInteger()
        val fallbackMedia = java.util.concurrent.atomic.AtomicInteger()
        val badAgent = java.util.concurrent.atomic.AtomicInteger()
        private val worker = Thread {
            while (!server.isClosed) {
                try {
                    server.accept().use { socket ->
                        val input = socket.getInputStream().bufferedReader()
                        val line = input.readLine() ?: ""
                        val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                        val agent = headers.firstOrNull { it.startsWith("User-Agent:", true) }?.substringAfter(':')?.trim()
                        val uri = java.net.URI(line.split(' ').getOrElse(1) { "/" })
                        val path = uri.rawPath
                        val query = uri.rawQuery.orEmpty().split('&').filter { it.contains('=') }.associate {
                            java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8")
                        }
                        val isApi = path == "/provider/player_api.php"
                        val isMedia = path.startsWith("/provider/movie/")
                        val trustedAgent = agent == com.iptvplayer.app.data.XtreamSource.USER_AGENT
                        if ((isApi || isMedia) && !trustedAgent) badAgent.incrementAndGet()
                        requests.incrementAndGet()
                        val account = query["username"] == user && query["password"] == pass
                        val correctPath = path == "/provider/movie/fixture%20%2Buser/fixture%20password%2F%2B%3F/7.mp4"
                        val noAccessPath = path.endsWith("/8.mp4")
                        var code = 200
                        var type = "application/json"
                        var body = ""
                        var payload: ByteArray? = null
                        if (!trustedAgent && (isApi || isMedia)) code = 403
                        else if (isApi && !account) code = 401
                        else if (isApi) body = when (query["action"]) {
                            null -> """{"user_info":{"auth":1,"status":"Active","active_cons":"0","max_connections":"2"}}"""
                            "get_live_streams" -> """[{"stream_id":"1","name":"Synthetic Fixture","category_id":"1"}]"""
                            "get_vod_streams" -> """[{"stream_id":"7","name":"Synthetic Film","audio_language":"tr","category_id":"1","container_extension":"mp4"}]"""
                            "get_series" -> """[{"series_id":"3","name":"Synthetic Series","category_id":"1"}]"""
                            "get_series_info" -> """{"episodes":{"1":[{"id":"9","episode_num":1,"container_extension":"mp4","info":{"audio_tracks":[{"language":"tur"}]}}]}}"""
                            "get_vod_info" -> """{"info":{"original_language":"en","subtitles":[{"language":"tr"}],"audio":{"0":{"tags":{"language":"eng"}},"1":{"tags":{"language":"tur"}}}}}"""
                            else -> "[]"
                        } else if (isMedia) {
                            if (path.endsWith("/fallback.mp4")) { fallbackMedia.incrementAndGet(); code = 401 }
                            else if (noAccessPath || !correctPath) { deniedMedia.incrementAndGet(); code = 401 }
                            else { acceptedMedia.incrementAndGet(); type = "video/mp4"; payload = media ?: ByteArray(1) }
                        } else if (path == "/fixture-a.m3u" || path == "/fixture-b.m3u") {
                            type = "text/plain"
                            val which = if (path.endsWith("a.m3u")) "A" else "B"
                            body = "#EXTM3U\n#EXTINF:-1 kind=\"movie\" language=\"tr\",Fixture Stored $which\n$base/movie/fixture%20%2Buser/fixture%20password%2F%2B%3F/7.mp4\n"
                        } else code = 404
                        var bytes = payload ?: body.toByteArray(Charsets.UTF_8)
                        var range = ""
                        val requestRange = headers.firstOrNull { it.startsWith("Range: bytes=", true) }
                        if (code == 200 && payload != null && requestRange != null) {
                            val from = requestRange.substringAfter('=').substringBefore('-').toIntOrNull() ?: 0
                            val total = bytes.size
                            if (from in 0 until total) {
                                val to = requestRange.substringAfter('-').toIntOrNull()?.coerceAtMost(total-1) ?: (total-1)
                                if (to >= from) {
                                    bytes = bytes.copyOfRange(from, to+1)
                                    code = 206
                                    range = "Content-Range: bytes $from-$to/$total\r\n"
                                }
                            }
                        }
                        val status = when (code) { 200 -> "OK"; 206 -> "Partial Content"; 401 -> "Unauthorized"; 403 -> "Forbidden"; else -> "Not Found" }
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 $code $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nAccept-Ranges: bytes\r\n${range}Connection: close\r\n\r\n".toByteArray())
                            write(bytes); flush()
                        }
                    }
                } catch (_: java.net.SocketException) { if (server.isClosed) break }
                catch (_: java.io.IOException) { if (server.isClosed) break }
            }
        }.apply { isDaemon = true; start() }
        override fun close() { server.close(); worker.join(2000) }
    }

    private fun testHttpPolicy() {
        val xtream = com.iptvplayer.app.data.XtreamSource
        check(xtream.decode(xtream.encode("http://example.test:8080", "u", "p", httpApproved = true)).server == "http://example.test:8080")
        val secure = xtream.encode("https://fixture.invalid", "fixture-user", "fixture password")
        check(xtream.decode(secure).server == "https://fixture.invalid")
        check(xtream.decode(secure).pass == "fixture password")
        FixtureProvider().use { provider ->
            val source = xtream.encode(provider.base, provider.user, provider.pass, httpApproved = true)
            val m3uSource = xtream.fromM3uUrl("${provider.base}/get.php?username=fixture+%2Buser&password=fixture+password%2F%2B%3F")!!
            check(xtream.decode(m3uSource) == xtream.decode(source))
            val m3u = xtream.buildM3u(m3uSource)
            val list = com.iptvplayer.app.data.M3uParser.parse(m3u)
            val film = list.single { it.name == "Synthetic Film" }
            check(film.url == provider.base + "/movie/fixture%20%2Buser/fixture%20password%2F%2B%3F/7.mp4")
            check(list.single { it.name == "Synthetic Fixture" }.url.contains("/live/fixture%20%2Buser/"))
            val mediaBefore=provider.acceptedMedia.get()+provider.deniedMedia.get()+provider.fallbackMedia.get()
            check(xtream.probeAudio(source,film.copy(language=null))=="tr") { "Explicit audio detail tracks were not recovered" }
            check(xtream.probeAudio(source,film.copy(url=film.url.replace("fixture%20%2Buser","wrong")))==null) { "Foreign account probe attempted" }
            check(xtream.explicitDetailAudio(org.json.JSONObject("""{"info":{"original_language":"tr","subtitles":[{"language":"tr"}],"streams":[{"codec_type":"subtitle","tags":{"language":"tur"}},{"codec_type":"audio","tags":{"language":"eng"}}]}}"""))=="eng")
            check(xtream.explicitDetailAudio(org.json.JSONObject("""{"info":{"original_language":"tr","subtitles":[{"language":"tr"}]}}"""))==null)
            check(provider.acceptedMedia.get()+provider.deniedMedia.get()+provider.fallbackMedia.get()==mediaBefore) { "Metadata probe requested media!" }
            val series = list.single { it.name == "Synthetic Series" }
            check(xtream.probeAudio(source,series)=="tr") { "Series episode metadata was not recovered" }
            sendStatus(2,Bundle().apply{putString("stream","Audio recovery: explicit nested Turkish tracks, subtitle/original-only exclusion, exact account, series evidence and zero media requests verified.\n")})
            check(xtream.episodes(series.url, series.name).single().url.contains("/series/fixture%20%2Buser/"))
            check(xtream.accountInfo(film.url)?.let { it.accepted && it.active == 0 && it.max == 2 && !it.full } == true)
            val before = provider.requests.get()
            val wrong = runCatching { xtream.buildM3u(xtream.encode(provider.base, provider.user, "wrong", httpApproved = true)) }.exceptionOrNull()
            check(wrong is com.iptvplayer.app.data.XtreamSource.AccessDeniedException)
            check(provider.requests.get() == before + 1 && provider.badAgent.get() == 0)
        }
        sendStatus(2, Bundle().apply { putString("stream", "Personal HTTP and HTTPS account encoding; synthetic local HTTP Xtream authentication and catalog passed.\nCorrect RFC path credentials for live/movie/series and server subpath; invalid credentials rejected after single request.\n") })
    }

    private fun testMediaAuthorization(activity: MainActivity) {
        // The immediately preceding held-logo test intentionally leaves its Settings
        // overlay open. Close it through a real BACK before testing other routes.
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        var closed = false
        val closing = SystemClock.elapsedRealtime()+5000
        while (!closed && SystemClock.elapsedRealtime()<closing) {
            runOnMainSync { closed = !ViewModelProvider(activity)[MainViewModel::class.java].settingsOpen }
            if (!closed) SystemClock.sleep(100)
        }
        check(closed) { "Settings overlay did not close after physical BACK" }
        val playerClass = com.iptvplayer.app.player.PlayerActivity::class.java
        val media = context.assets.open("fixture-silent.mp4").use { it.readBytes() }
        FixtureProvider(media).use { provider ->
            val xtream = com.iptvplayer.app.data.XtreamSource
            val source = xtream.encode(provider.base, provider.user, provider.pass, httpApproved = true)
            val valid = com.iptvplayer.app.data.M3uParser.parse(xtream.buildM3u(source)).single { it.name == "Synthetic Film" }
            val bad = valid.copy(name="Synthetic Denied", url=valid.url.substringBeforeLast('/')+"/8.mp4",
                alternatives=listOf(valid.url.substringBeforeLast('/')+"/fallback.mp4"))
            fun launch(c: Channel): Activity {
                val monitor = addMonitor(playerClass.name, null, false)
                runOnMainSync { com.iptvplayer.app.player.PlayerActivity.start(activity, listOf(c), 0) }
                val p = waitForMonitorWithTimeout(monitor, 8000) ?: error("Real media player did not launch")
                removeMonitor(monitor)
                return p
            }
            val playerField = playerClass.getDeclaredField("player").apply { isAccessible = true }
            val stateField = playerClass.getDeclaredField("cs").apply { isAccessible = true }
            val ok = launch(valid)
            var playing = false
            val ready = SystemClock.elapsedRealtime()+18000
            while (!playing && SystemClock.elapsedRealtime()<ready) {
                runOnMainSync {
                    val p = playerField.get(ok) as? androidx.media3.exoplayer.ExoPlayer
                    playing = p != null && p.playbackState == androidx.media3.common.Player.STATE_READY && p.currentPosition > 100
                }
                if (!playing) SystemClock.sleep(150)
            }
            var playerState = ""; var playerInfo = ""
            runOnMainSync {
                val p = playerField.get(ok) as? androidx.media3.exoplayer.ExoPlayer
                playerState = "state=${p?.playbackState} duration=${p?.duration} position=${p?.currentPosition} error=${p?.playerError?.errorCodeName}"
                playerInfo = (stateField.get(ok) as com.iptvplayer.app.player.ControlsState).error.toString().take(280)
            }
            check(playing && provider.acceptedMedia.get() > 0) { "Correct authorized synthetic MP4 did not play: accepted=${provider.acceptedMedia.get()} denied=${provider.deniedMedia.get()} agent=${provider.badAgent.get()} $playerState $playerInfo" }
            runOnMainSync { ok.finish() }; waitForIdleSync(); SystemClock.sleep(400)
            val denied = launch(bad)
            var text = ""
            val deadline = SystemClock.elapsedRealtime()+12000
            while (!text.contains("HTTP 401") && SystemClock.elapsedRealtime()<deadline) {
                runOnMainSync { text = (stateField.get(denied) as com.iptvplayer.app.player.ControlsState).error?.code.orEmpty() }
                if (!text.contains("HTTP 401")) SystemClock.sleep(150)
            }
            check(text.contains("HTTP 401")) { "Provider 401 not displayed" }
            SystemClock.sleep(22000) // old retry/watchdog delays were 15 and 20 seconds.
            check(provider.deniedMedia.get()==1 && provider.fallbackMedia.get()==0 && provider.badAgent.get()==0) { "An explicitly denied stream was retried, changed or used another identity" }
            // Hata ekranında "Tekrar dene" seçili gelir (sahip 2026-12-24): OK tuşu tam bir kez daha dener, hata ekranı geri gelir
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            val again = SystemClock.elapsedRealtime()+12000
            while (provider.deniedMedia.get() < 2 && SystemClock.elapsedRealtime()<again) SystemClock.sleep(150)
            SystemClock.sleep(2500)
            runOnMainSync { text = (stateField.get(denied) as com.iptvplayer.app.player.ControlsState).error?.title.orEmpty() }
            check(provider.deniedMedia.get()==2 && text == "Sunucu bu yayını açmıyor") { "Retry button: ${provider.deniedMedia.get()} requests, screen=$text" }
            runOnMainSync { denied.finish() }; waitForIdleSync(); SystemClock.sleep(400)
            sendStatus(2, Bundle().apply { putString("stream", "Authorized synthetic MP4 actually played; explicit 401 displayed and never retried or switched to fallback/identity, including watchdog period.\n") })
            // Persist two actual M3U lists and activate the second through the TV UI.
            val store = com.iptvplayer.app.data.PlaylistStore(targetContext)
            val root = provider.base.substringBeforeLast('/')
            val one = runBlocking { store.add("Fixture M3U A", "$root/fixture-a.m3u") }
            val two = runBlocking { store.add("Fixture M3U B", "$root/fixture-b.m3u") }
            lateinit var vm: MainViewModel
            runOnMainSync {
                vm = ViewModelProvider(activity)[MainViewModel::class.java]
                state<List<com.iptvplayer.app.data.Playlist>>(vm,"playlists").value = store.playlists()
                vm.selectTab(com.iptvplayer.app.ui.Tab.LISTS)
            }
            var selection = settledFocus("M3U lists")
            // Test actual focus navigation, not dispatch to ViewModel.open().
            repeat(35) {
                if (!selection.focus?.label.orEmpty().contains("Fixture M3U B")) selection = key(KeyEvent.KEYCODE_DPAD_DOWN)
            }
            check(selection.focus?.label.orEmpty().contains("Fixture M3U B")) { "Could not focus persisted M3U B with remote: ${selection.focus}" }
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            var opened = false
            val until = SystemClock.elapsedRealtime()+5000
            while (!opened && SystemClock.elapsedRealtime()<until) {
                runOnMainSync { opened = vm.openPlaylist?.id==two.id && vm.channels.singleOrNull()?.name=="Fixture Stored B" }
                if (!opened) SystemClock.sleep(150)
            }
            check(opened && store.playlists().any { it.id==one.id } && store.playlists().any { it.id==two.id }) { "M3U activation or persistence failed" }
            sendStatus(2, Bundle().apply { putString("stream", "Authorized synthetic MP4 actually played; explicit 401 displayed and never retried or switched to fallback/identity, including watchdog period. Persisted M3U B remote CENTER opened correct list; both stored lists preserved.\n") })
        }
    }

    /** Cold stored 1000-film catalogue with no audio fields: no VM injection, provider loopback metadata only. */
    private fun testAutomatic381() {
        val server=java.net.ServerSocket(0,50,java.net.InetAddress.getByName("127.0.0.1"))
        val base="http://127.0.0.1:${server.localPort}"
        val user="auto-test-user";val pass="auto-test-pass"
        fun saveShot(name:String) {
            if(targetContext.packageManager.hasSystemFeature("android.software.leanback"))screenshotEvidence(name,scene())
            else requireNotNull(uiAutomation.takeScreenshot()).let{bitmap->
                try{File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")),"ftv-fixture-$name.png").outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}}finally{bitmap.recycle()}
            }
        }
        val count=java.util.concurrent.atomic.AtomicInteger()
        val media=java.util.concurrent.atomic.AtomicInteger()
        val artRequests=java.util.concurrent.atomic.AtomicInteger()
        val enabled=java.util.concurrent.atomic.AtomicBoolean(false)
        fun art(w:Int,h:Int):ByteArray=java.io.ByteArrayOutputStream().use{out->
            Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).apply{eraseColor(if(pixels381)Color.rgb(220,30,180)else Color.rgb(70,34,94));compress(Bitmap.CompressFormat.PNG,100,out);recycle()};out.toByteArray()}
        val poster=art(144,216);val backdrop=art(256,144)
        val executor=java.util.concurrent.Executors.newFixedThreadPool(5)
        val worker=Thread {
            while(!server.isClosed)try{val socket=server.accept();executor.execute{
                socket.use{ sock->
                    try{
                        val input=sock.getInputStream().bufferedReader();val line=input.readLine()?:""
                        generateSequence{input.readLine()}.takeWhile{it.isNotEmpty()}.toList()
                        val path=java.net.URI(line.split(' ').getOrElse(1){"/"})
                        val query=path.rawQuery.orEmpty()
                        var type="application/json";var code=200
                        var bytes=when {
                            path.path=="/player_api.php" && query.contains("action=get_vod_info") -> {
                                count.incrementAndGet()
                                Thread.sleep(800)
                                if(enabled.get()) """{"info":{"audio_tracks":[{"language":"tur"}],"movie_image":"$base/poster.png","backdrop_path":["$base/backdrop.png"]}}""".toByteArray()
                                else """{"info":{"original_language":"tr","subtitles":[{"language":"tr"}],"movie_image":"$base/poster.png"}}""".toByteArray()
                            }
                            path.path=="/poster.png" -> {artRequests.incrementAndGet();type="image/png";poster}
                            path.path=="/backdrop.png" -> {artRequests.incrementAndGet();type="image/png";backdrop}
                            path.path.startsWith("/movie/") -> {media.incrementAndGet();code=403;ByteArray(0)}
                            else -> {code=404;ByteArray(0)}
                        }
                        sock.getOutputStream().apply{write("HTTP/1.1 $code OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray());write(bytes);flush()}
                    }catch(_:Exception){}
                }
            }}catch(_:java.net.SocketException){break}
        }.apply{isDaemon=true;start()}
        try{
            val store=com.iptvplayer.app.data.PlaylistStore(targetContext)
            val source=com.iptvplayer.app.data.XtreamSource.encode(base,user,pass,httpApproved=true)
            val id="auto381-stored";val now=System.currentTimeMillis()
            targetContext.getSharedPreferences("iptv",0).edit().putString("playlists",
                org.json.JSONArray().put(org.json.JSONObject().put("id",id).put("name","Fixture 1000").put("source",source).put("updatedAt",now).put("count",1000)).toString()).commit()
            File(targetContext.filesDir,"playlists").mkdirs()
            File(targetContext.filesDir,"playlists/$id.m3u").writeText(buildString {
                append("#EXTM3U\n")
                for(i in 1..1000){append("#EXTINF:-1 kind=\"movie\" group-title=\"TR Aksiyon\" ,AUTO-381-$i\n$base/movie/$user/$pass/$i.mp4\n")}
            })
            val activity=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            runningActivity=activity
            val vm=ViewModelProvider(activity)[MainViewModel::class.java]
            val limit=SystemClock.elapsedRealtime()+60_000
            while((count.get()<1||tagged()["ftv_audio_check"]==null)&&SystemClock.elapsedRealtime()<limit)SystemClock.sleep(150)
            check(count.get()>0){"No automatic provider metadata requests after cold launch"}
            check(tagged()["ftv_audio_check"]!=null){"No recovery button in zero-verified screen"}
            check(store.channelsNow(store.playlists().single{it.id==id}).none(com.iptvplayer.app.data.TurkishBrowse::verified)){"Subtitle/original metadata fabricated Turkish audio"}
            saveShot("381-automatic-start")
            if(targetContext.packageManager.hasSystemFeature("android.software.leanback")){
                // Focus enters the actual visible primary control from navigation; RIGHT selects the second CTA.
                repeat(4){if(!scene().focus?.label.orEmpty().contains("Tüm diller")&&!scene().focus?.label.orEmpty().contains("Denetim")&&!scene().focus?.label.orEmpty().contains("Ses bilgilerini")){sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);SystemClock.sleep(350)}}
                if(!scene().focus?.label.orEmpty().contains("Denetim")&&!scene().focus?.label.orEmpty().contains("Ses bilgilerini")){sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);SystemClock.sleep(350)}
                val before=scene()
                check(before.focus?.label.orEmpty().contains("Denetim")||before.focus?.label.orEmpty().contains("Ses bilgilerini")){"D-pad could not focus actual scan button: ${before.focus}"}
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
                val until=SystemClock.elapsedRealtime()+5000
                var response=false
                while(!response&&SystemClock.elapsedRealtime()<until){runOnMainSync{response=vm.audioDiagnostic.contains("zaten çalışıyor")||vm.audioDiagnostic.contains("sınırı")};if(!response)SystemClock.sleep(20)}
                check(response){"D-pad CENTER did not activate scan button"}
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);SystemClock.sleep(350)
                check(scene().focus?.label.orEmpty().contains("Tüm diller")){"D-pad LEFT did not return to catalogue CTA: ${scene().focus}"}
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
                var opened=false;val openLimit=SystemClock.elapsedRealtime()+5000
                while(!opened&&SystemClock.elapsedRealtime()<openLimit){runOnMainSync{opened=vm.explicitAllLanguages&&vm.channels.size==1000};if(!opened)SystemClock.sleep(80)}
                check(opened){"Catalog CTA did not open explicitly labelled complete catalogue"}
                screenshotEvidence("381-all-languages-catalogue",scene())
                sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);SystemClock.sleep(500)
            }
            enabled.set(true)
            // A slow TV can exhaust one window while composing its first view. Simulate the next permitted
            // window (without asking the user to click), then background/resume the activity to trigger it.
            if(count.get()>=72){
                targetContext.getSharedPreferences("iptv",0).edit().remove("audio381-window-$id-$now").remove("audio381-window-$id-$now-count").commit()
                runOnMainSync{vm.onPause();vm.onResume()}
            }
            val deadline=SystemClock.elapsedRealtime()+60_000
            var verified=0
            while(SystemClock.elapsedRealtime()<deadline){
                runOnMainSync{verified=vm.allFilms.count(com.iptvplayer.app.data.TurkishBrowse::verified)}
                if(verified>=5)break
                SystemClock.sleep(200)
            }
            check(verified>=5){"Verified actual provider details did not progressively reach VM rows: $verified; requests ${count.get()}"}
            // Phone touch mode deliberately has no input focus. Inspect actual laid-out Compose
            // node semantics without imposing the separate TV hardware-focus oracle.
            fun visibleLabels():Set<String>{
                if(targetContext.packageManager.hasSystemFeature("android.software.leanback"))return scene().labels
                val labels=linkedSetOf<String>()
                runOnMainSync{
                    val (_,root)=composeRoot(activity.window.decorView)?:return@runOnMainSync
                    fun visit(n:SemanticsNode){
                        val bounds=n.boundsInWindow
                        if(bounds.width>0&&bounds.height>0){
                            labels+=n.config.getOrNull(SemanticsProperties.Text).orEmpty().map{it.text}
                            labels+=n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                        }
                        n.children.forEach(::visit)
                    }
                    visit(root.semanticsOwner.rootSemanticsNode)
                }
                return labels
            }
            val cardsDeadline=SystemClock.elapsedRealtime()+15000
            var visible=false
            while(!visible&&SystemClock.elapsedRealtime()<cardsDeadline){
                visible=visibleLabels().any{it.contains("AUTO-381-")}
                if(!visible)SystemClock.sleep(250)
            }
            if(!visible)saveShot("381-automatic-failure")
            check(visible){"No real rendered verified provider fixture films: ${visibleLabels().take(25)}"}
            if(pixels381){
                val artDeadline=SystemClock.elapsedRealtime()+35_000
                var painted=0
                while(SystemClock.elapsedRealtime()<artDeadline&&painted<80){
                    val bitmap=uiAutomation.takeScreenshot()
                    if(bitmap!=null){
                        try{
                            painted=0
                            for(y in bitmap.height/5 until bitmap.height step 6)for(x in 0 until bitmap.width step 6){
                                val c=bitmap.getPixel(x,y)
                                if(Color.red(c)>110&&Color.blue(c)>90&&Color.red(c)>Color.green(c)+45&&Color.blue(c)>Color.green(c)+40)painted++
                            }
                        }finally{bitmap.recycle()}
                    }
                    if(painted<80)SystemClock.sleep(250)
                }
                check(artRequests.get()>0&&painted>=80){"Provider artwork not physically painted: requests ${artRequests.get()}, sampled colored pixels $painted"}
                sendStatus(2,Bundle().apply{putString("stream","AUTO381 ART PIXELS VERIFIED: ${artRequests.get()} image requests; $painted sampled supplied-image pixels.\n")})
            }
            check(media.get()==0){"Recovery requested video data"}
            check(count.get()<=144){"Provider budget exceeded"}
            saveShot("381-automatic-films")
            sendStatus(2,Bundle().apply{putString("stream","AUTO381: 1000 stored unknowns, automatic exact metadata requests, genuine synthetic Turkish tracks and art, physical remote activation, visible catalogue, bounded requests; no media.\n")})
        }finally{server.close();executor.shutdownNow();worker.join(1000)}
    }

    override fun onStart() {
        try {
            if(auto381){testAutomatic381();finish(Activity.RESULT_OK,Bundle().apply{putString("stream","AUTO381 PASSED.\n")});return}
            testSecureInput()
            testLocalXtreamTls()
            testLocalXtreamHttp()
            testHttpPolicy()
            check(targetContext.packageManager.hasSystemFeature("android.software.leanback"))
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            runningActivity = activity
            catalog(activity)
            until { it.labels.any { label -> label.contains("Oynat") } && it.focus != null }
            if (language378) {
                testTurkishPrefix(activity)
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream","TURKISH-FIRST50 UI VERIFIED.\n") })
                return
            }
            if (edge367) {
                testGenreEndHeader(activity)
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream","Exact candidate sixteen-card row edges verified.\n") })
                return
            }
            if (focused365) {
                testContinueWatchingDedup(activity)
                testLogoHomeAndSettings(activity)
                testMediaAuthorization(activity)
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "Focused exact-source Test365 checks passed.\n") })
                return
            }
            verifyEightAndContinue()
            val heroLabel = { state: Scene -> state.labels.any { it == "Oynat" } }
            repeat(3) { cycle ->
                var state = scene()
                val deep = linkedSetOf<String>()
                var horizontalVerified = false
                repeat(10) { move ->
                    state = key(KeyEvent.KEYCODE_DPAD_DOWN)
                    if (move == 0) {
                        check(card(state) == CardId(1, 1) && !state.heroFocused()) {
                            "First DOWN did not enter actual TOP1000 first card: ${state.focus}; ${diagnostics()}"
                        }
                        if (cycle == 0) {
                            check("TOP 1000 TÜMÜ" !in state.labels) { "Fixed ranked button unexpectedly remained" }
                            screenshotEvidence("top1000-focus", state, true)
                        }
                    }
                    state.labels.filterTo(deep) { it.startsWith("Fixture Sıra ") }
                    val lower = card(state)
                    val adjacentVisible = lower != null && state.filmLabels.any { (bounds, label) ->
                        !bounds.isEmpty && fixtureCardPattern.findAll(label).any { match ->
                            match.groupValues[1].toInt() == lower.row && match.groupValues[2].toInt() == lower.item + 1
                        }
                    }
                    if (!horizontalVerified && !heroLabel(state) && lower != null && adjacentVisible) {
                        if (cycle == 0) screenshotEvidence("deep-focus", state, true)
                        val before = state.focus
                        key(KeyEvent.KEYCODE_DPAD_RIGHT)
                        val afterRight = until("RIGHT $lower → ${CardId(lower.row, lower.item + 1)}") { current ->
                            card(current) == CardId(lower.row, lower.item + 1)
                        }
                        val right = requireNotNull(card(afterRight))
                        check(right.item == lower.item + 1) { "RIGHT skipped a card: $lower → $right; before=$before after=${afterRight.focus}" }
                        key(KeyEvent.KEYCODE_DPAD_LEFT)
                        state = until("LEFT $right → $lower") { card(it) == lower }
                        horizontalVerified = true
                    }
                }
                check(deep.size >= 4 && !heroLabel(state)) { "Did not scroll past recycled hero; rows=$deep; focus=${state.focus}; ${diagnostics()}" }
                check(horizontalVerified) { "Never found an eligible deep film card; rows=$deep; focus=${state.focus}; filmLabels=${state.filmLabels.take(8)}" }
                repeat(12) {
                    if (!heroLabel(state) || !state.heroFocused())
                        state = key(KeyEvent.KEYCODE_DPAD_UP)
                }
                check(heroLabel(state) && state.heroFocused()) { "UP did not recover hero focus" }
            }
            // Independently exercise the real asynchronous bad-poster path:
            // invalidate a *preceding* image, not the next expected card.
            var dynamic = scene()
            repeat(9) {
                if ((card(dynamic)?.row ?: 0) < 2) dynamic = key(KeyEvent.KEYCODE_DPAD_DOWN)
            }
            var stable = requireNotNull(card(dynamic)) { "No lower card for asynchronous poster regression" }
            check(stable.row >= 2 && stable.item < 11)
            if (stable.item == 1) {
                val second = CardId(stable.row, 2)
                key(KeyEvent.KEYCODE_DPAD_RIGHT)
                dynamic = until("find second card before rejecting preceding poster") { card(it) == second }
                stable = requireNotNull(card(dynamic))
            }
            val rejected = CardId(stable.row, stable.item - 1)
            val rejectedTitle = "Fixture Film ${rejected.row}-${rejected.item}"
            check(rejectedTitle in dynamic.labels) { "Rejected sample was not visible before refresh: $rejected" }
            runOnMainSync {
                NoPoster.measured(Channel(name = rejectedTitle,
                    url = "https://fixture.invalid/movie/${rejected.row}/${rejected.item}.mp4",
                    logo = android.net.Uri.fromFile(File(targetContext.cacheDir, "synthetic-focus-poster-${rejected.row}-${rejected.item}.png")).toString(), kind = "movie"),
                    256, 144)
            }
            until("preceding poster removed asynchronously, current card retained") {
                rejectedTitle !in it.labels && card(it) == stable
            }
            val adjacent = CardId(stable.row, stable.item + 1)
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            until("RIGHT after rejected predecessor $stable → $adjacent") { card(it) == adjacent }
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            dynamic = until("LEFT after rejected predecessor $adjacent → $stable") { card(it) == stable }
            repeat(14) {
                if (!dynamic.heroFocused()) dynamic = key(KeyEvent.KEYCODE_DPAD_UP)
            }
            check(dynamic.heroFocused()) { "UP did not recover after asynchronous poster rejection" }
            // Stress rapid mixed keys separately: exact asynchronous ordering is
            // deliberately not assumed, but the UI must keep focus and recover UP.
            repeat(5) {
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
                sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            }
            var stressed = settledFocus("return of focus after rapid mixed keys")
            check(!stressed.heroFocused()) { "Rapid mixed keys never left the hero" }
            repeat(14) {
                if (!stressed.heroFocused()) stressed = key(KeyEvent.KEYCODE_DPAD_UP)
            }
            check(stressed.heroFocused()) { "UP did not recover after rapid mixed keys; focus=${stressed.focus}" }
            screenshotEvidence("hero-recovered", stressed)
            // Test real activation and BACK independently, not merely focus
            // state. Close the details before its timed playback can start.
            val chosen = key(KeyEvent.KEYCODE_DPAD_DOWN)
            check(card(chosen) == CardId(1, 1)) { "Expected actual first TOP1000 card before CENTER" }
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            val detailsDeadline = SystemClock.elapsedRealtime() + 2200L
            var openedUrl: String? = null
            var details = scene()
            do {
                runOnMainSync { openedUrl = ViewModelProvider(activity)[MainViewModel::class.java].details?.url }
                details = scene()
                if (openedUrl == "https://fixture.invalid/movie/1/1.mp4" && "Kapat" in details.labels) break
                SystemClock.sleep(100L)
            } while (SystemClock.elapsedRealtime() < detailsDeadline)
            check(openedUrl == "https://fixture.invalid/movie/1/1.mp4" && "Kapat" in details.labels) {
                "CENTER did not open actual selected TOP1000 detail; url=$openedUrl labels=${details.labels.take(15)}"
            }
            // LEFT cancels the existing automatic playback countdown, then
            // capture the actual details and return through physical BACK.
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            screenshotEvidence("selected-details", scene())
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            val returnDeadline = SystemClock.elapsedRealtime() + 4000L
            var restoredCard = scene()
            do {
                runOnMainSync { openedUrl = ViewModelProvider(activity)[MainViewModel::class.java].details?.url }
                restoredCard = scene()
                if (openedUrl == null && "Kapat" !in restoredCard.labels &&
                    card(restoredCard) == CardId(1, 1) &&
                    restoredCard.focus?.bounds?.let { Rect.intersects(it, chosen.focus!!.bounds) } == true) break
                SystemClock.sleep(100L)
            } while (SystemClock.elapsedRealtime() < returnDeadline)
            check(openedUrl == null && "Kapat" !in restoredCard.labels &&
                card(restoredCard) == CardId(1, 1) &&
                restoredCard.focus?.bounds?.let { Rect.intersects(it, chosen.focus!!.bounds) } == true) {
                "Physical BACK did not restore the exact visibly focused TOP1000 card: ${restoredCard.focus}, url=$openedUrl"
            }
            SystemClock.sleep(220L)
            screenshotEvidence("returned-card", scene(), true)
            var returned = key(KeyEvent.KEYCODE_DPAD_UP)
            repeat(14) { if (!returned.heroFocused()) returned = key(KeyEvent.KEYCODE_DPAD_UP) }
            check(returned.heroFocused()) { "Remote did not recover hero after actual card selection and BACK" }
            testFilmTitleVisibility(activity)
            testLargeCategoryGrid(activity, movie = true)
            testLargeCategoryGrid(activity)
            testStatsNavbarGap(activity)
            testBrowseTabNoBounce(activity)
            testHeldSeriesAndEndReturn(activity)
            // 16 kart ölçümü temiz açılışta (edge367): yukarıda bir afiş bilerek elendiği için sıraya 17. film girer
            if (!broad366) {
                testContinueWatchingDedup(activity)
                testLogoHomeAndSettings(activity)
            }
            finish(Activity.RESULT_OK, Bundle().apply {
                putString("stream", "Populated TV navigation passed: three deep-row/recycled-hero cycles with horizontal navigation.\nAsynchronous bad poster removed; exact surviving neighbors remained navigable.\nRapid mixed keys did not lock focus; UP recovered the hero.\nReal CENTER opened exact selected card; BACK closed details and recovered remote focus.\nRendered white focus outlines verified in TOP1000 and deep genre.\nNative accessibility mismatches against real Compose focus: $staleAccessibilitySamples (separate signal).\n")
            })
        } catch (error: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error)) })
        }
    }
}

