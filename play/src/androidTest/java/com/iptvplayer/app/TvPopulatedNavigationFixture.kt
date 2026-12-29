package com.iptvplayer.app

import kotlinx.coroutines.async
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
    private var poster383 = false
    private var unknown384 = false
    private var artwork385 = false
    private var carousel386 = false
    private var ftvHero388 = false
    private var ftvHeroReopened388 = false
    private var official386 = false
    private var observeBroken382 = false
    private var posterQueue383 = false
    private var seed382 = false
    private var rollback382 = false
    private var player382 = false
    private var reportPersist382 = false
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        focused365 = arguments?.getString("focused365") == "1"
        broad366 = arguments?.getString("broad366") == "1"
        edge367 = arguments?.getString("edge367") == "1"
        poster383=arguments?.getString("poster383")=="1"
        unknown384=arguments?.getString("unknown384")=="1"
        artwork385=arguments?.getString("artwork385")=="1"
        carousel386=arguments?.getString("carousel386")=="1"
        ftvHero388=arguments?.getString("ftvHero388")=="1"
        ftvHeroReopened388=ftvHero388&&arguments?.getString("ftvHeroReopened388")=="1"
        official386=arguments?.getString("official386")=="1"
        observeBroken382=arguments?.getString("observeBroken382")=="1"
        posterQueue383=arguments?.getString("posterQueue383")=="1"
        seed382 = arguments?.getString("seed382") == "1"
        rollback382 = arguments?.getString("rollback382") == "1"
        player382=arguments?.getString("player382")=="1"
        reportPersist382=arguments?.getString("reportPersist382")=="1"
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
                    kind = "movie", year = 2025, score = 8.1, votes = 40_000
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
                        val correctPath = path == "/provider/movie/fixture%20%2Buser/fixture%20password%2F%2B%3F/7.mp4" || (path.substringBeforeLast('/') + "/" == "/provider/movie/fixture%20%2Buser/fixture%20password%2F%2B%3F/" && path.substringAfterLast('/') in listOf("9.mp4","10.mp4","11.mp4","12.mp4","13.mp4"))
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
                            "get_vod_streams" -> """[{"stream_id":"7","name":"Synthetic Film","category_id":"1","container_extension":"mp4"}]"""
                            "get_series" -> """[{"series_id":"3","name":"Synthetic Series","category_id":"1"}]"""
                            "get_series_info" -> """{"episodes":{"1":[{"id":"9","episode_num":1,"container_extension":"mp4"}]}}"""
                            else -> "[]"
                        } else if (isMedia) {
                            if (path.endsWith("/fallback.mp4")) { fallbackMedia.incrementAndGet(); code = 401 }
                            else if (noAccessPath || !correctPath) { deniedMedia.incrementAndGet(); code = 401 }
                            else { acceptedMedia.incrementAndGet(); type = "video/mp4"; payload = media ?: ByteArray(1) }
                        } else if (path == "/fixture-a.m3u" || path == "/fixture-b.m3u") {
                            type = "text/plain"
                            val which = if (path.endsWith("a.m3u")) "A" else "B"
                            body = "#EXTM3U\n#EXTINF:-1 kind=\"movie\",Fixture Stored $which\n$base/movie/fixture%20%2Buser/fixture%20password%2F%2B%3F/7.mp4\n"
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
            val series = list.single { it.name == "Synthetic Series" }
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

    private val rollbackBase="http://127.0.0.1:18632"
    private val rollbackUser="fixture-rollback-user"
    private val rollbackPass="fixture-rollback-pass"
    private val rollbackId="saved-before-382"
    private fun rollbackName(i:Int)="ROLLBACK-382-"+when(if(unknown384)2 else i%3){0->"TR";1->"EN";else->"UNK"}+"-"+i.toString().padStart(4,'0')
    private fun rollbackLanguage(i:Int)=when(if(unknown384)2 else i%3){0->"tr";1->"en";else->null}
    private fun rollbackUrl(i:Int)="$rollbackBase/movie/$rollbackUser/$rollbackPass/$i.mp4"
    private fun rollbackM3u()=buildString{
        append("#EXTM3U\n")
        for(i in 1..1000){
            val lang=rollbackLanguage(i)?.let{" language=\"$it\""}?:""
            val group=if(i%2==0)"Dram" else "Aksiyon"
            append("#EXTINF:-1 kind=\"movie\" year=\"2025\" rating=\"4.0\" tvg-logo=\"$rollbackBase/${if(artwork385) "dead-provider.png" else "poster.png"}?id=$i\" group-title=\"$group\"$lang,${rollbackName(i)}\n${rollbackUrl(i)}\n")
        }
    }
    private fun rollbackSource()=com.iptvplayer.app.data.XtreamSource.encode(rollbackBase,rollbackUser,rollbackPass,httpApproved=true)
    /** Runs against the installed 381, BEFORE package replacement. Never starts playback. */
    private fun seedRollback382(){
        val p=targetContext.getSharedPreferences("iptv",0)
        val src=rollbackSource()
        val json=org.json.JSONArray().put(org.json.JSONObject().put("id",rollbackId).put("name","Previously saved fixture account")
            .put("source",src).put("updatedAt",1700000000000L).put("count",1000))
        val url=rollbackUrl(1)
        val saved=org.json.JSONObject().put("n",rollbackName(1)).put("u",url).put("l","$rollbackBase/${if(artwork385) "dead-provider.png" else "poster.png"}?id=1")
            .put("g","Aksiyon").put("lang","en").put("y",2025).put("k","movie")
        check(p.edit().putString("playlists",json.toString()).putStringSet("favorites",setOf(url)).putString("recent",url)
            .putString("recent_ch",org.json.JSONArray().put(saved).toString()).putString("my_list",org.json.JSONArray().put(saved).toString())
            .putBoolean("builtin_catalog",false).putBoolean("redirect_catalog",false).putString("live_country","TR").commit())
        check(targetContext.getSharedPreferences("watch_pos",0).edit().putString("watch_pos",
            org.json.JSONObject().put(url,org.json.JSONArray().put(30_000).put(100_000).put(System.currentTimeMillis())).toString()).commit())
        File(targetContext.filesDir,"playlists").mkdirs()
        File(targetContext.filesDir,"playlists/$rollbackId.m3u").writeText(rollbackM3u())
        // On-device TEST-ONLY metadata pack used by the exact old ranking algorithm:
        // all 1000 fictitious titles have stable ratings, votes and loopback artwork.
        // No real content, provider accounts or URLs in test files.
        val meta=org.json.JSONArray()
        if(!unknown384)for(i in 1..1000)meta.put(org.json.JSONObject().put("t",rollbackName(i)).put("o",rollbackName(i))
            .put("p",if(poster383)"http://localhost:18632/cdn-poster.png?id=$i"else "$rollbackBase/poster.png?id=$i")
            .put("b",if(poster383)"http://localhost:18632/cdn-backdrop.png?id=$i"else "$rollbackBase/backdrop.png?id=$i")
            .put("g",org.json.JSONArray().put(if(i%2==0)"Dram"else "Aksiyon"))
            .put("y",2025).put("v",9.0-i/1000.0).put("n",40000).put("r",100))
        val dummy=org.json.JSONObject().put("pf","netflix").put("id","test-only").put("t","Fixture metadata index")
            .put("k","movie").put("y",2025).put("v",1.0).put("n",1)
        val pack=File(targetContext.filesDir,"stream.json.gz")
        java.util.zip.GZIPOutputStream(pack.outputStream()).use{it.write(org.json.JSONObject()
            .put("items",org.json.JSONArray().put(dummy)).put("meta",meta).toString().toByteArray())}
        pack.setLastModified(System.currentTimeMillis()+3_600_000)
        // Prevent old Turkish-specific cached layout from becoming the source of the rollback.
        android.util.Log.i("FTV-fixture","Seeded synthetic 1000-film account, favorites, progress and cache on 381")
        sendStatus(2,Bundle().apply{putString("stream","ROLLBACK382 SEED: actual saved config, 1000 cached films, favorite, list and playback position.\n")})
    }
    private fun testOfficial386(){
        val c=targetContext
        val rows=org.json.JSONArray(context.assets.open("official386-fixture.json").bufferedReader().use{it.readText()})
        check(rows.length()>=7)
        val films=(0 until rows.length()).map{i->
            val o=rows.getJSONObject(i)
            Channel(name=o.getString("t"),url="https://fixture.invalid/movie/official/$i.mp4",kind="movie",year=o.getInt("y"),
                originalName=o.optString("o").ifBlank{null})
        }
        runOnMainSync{com.iptvplayer.app.ui.ArtworkTransport.install(c);com.iptvplayer.app.data.ArtworkFallback.load(c)}
        val ready=SystemClock.elapsedRealtime()+30000
        while(films.any{com.iptvplayer.app.data.ArtworkFallback.catalogueArt(it)?.poster==null}&&SystemClock.elapsedRealtime()<ready)SystemClock.sleep(100)
        var exactCount=0
        for((i,film) in films.withIndex()){
            val art=requireNotNull(com.iptvplayer.app.data.ArtworkFallback.catalogueArt(film)){"Reported title/year not matched: "+film.name}
            val poster=requireNotNull(art.poster)
            check(java.net.URI(poster).host=="image.tmdb.org"&&!com.iptvplayer.app.data.ArtworkAccessPolicy.blocked(poster))
            val got=runBlocking{com.iptvplayer.app.ui.ArtworkRetryPolicy.fetch(c,poster,512)}
            check(got is android.graphics.drawable.BitmapDrawable){"Official poster did not decode on Android for "+film.name}
            val b=(got as android.graphics.drawable.BitmapDrawable).bitmap
            val colors=HashSet<Int>()
            for(y in 0 until b.height step maxOf(1,b.height/12))for(x in 0 until b.width step maxOf(1,b.width/12))colors+=b.getPixel(x,y)
            check(colors.size>=20){"Official poster bitmap lacks real image variance"}
            if(i<2){
                val back=requireNotNull(art.backdrop){"Reported hero lacks independent backdrop"}
                check(java.net.URI(back).host=="image.tmdb.org")
                val wide=runBlocking{com.iptvplayer.app.ui.ArtworkRetryPolicy.fetch(c,back,1024)}
                check(wide is android.graphics.drawable.BitmapDrawable)
            }
            exactCount++
        }
        // Materialize exactly the real title/year/rating metadata (no blocked URL fields)
        // into an isolated native playlist fixture. No movie endpoints are requested.
        val id="official386"
        val plist=org.json.JSONArray().put(org.json.JSONObject().put("id",id).put("name","Official artwork diagnostic")
            .put("source","https://fixture.invalid/official.m3u").put("updatedAt",1700000000000L).put("count",films.size))
        check(c.getSharedPreferences("iptv",0).edit().putString("playlists",plist.toString()).putBoolean("builtin_catalog",false).putBoolean("redirect_catalog",false).commit())
        val dir=java.io.File(c.filesDir,"playlists");dir.mkdirs()
        java.io.File(dir,"$id.m3u").writeText(buildString{
            append("#EXTM3U\n")
            for((i,f) in films.withIndex()){
                val o=rows.getJSONObject(i);val genre=o.optJSONArray("g")?.optString(0)?.ifBlank{"Film"}?:"Film"
                append("#EXTINF:-1 kind=\"movie\" year=\"${f.year}\" group-title=\"$genre\",${f.name}\n${f.url}\n")
            }
        })
        val dummy=org.json.JSONObject().put("pf","netflix").put("id","official-meta-index").put("t","Official test index").put("k","movie").put("y",2025).put("v",1.0).put("n",1)
        val pack=java.io.File(c.filesDir,"stream.json.gz")
        java.util.zip.GZIPOutputStream(pack.outputStream()).use{it.write(org.json.JSONObject().put("items",org.json.JSONArray().put(dummy)).put("meta",rows).toString().toByteArray())}
        pack.setLastModified(System.currentTimeMillis()+3_600_000)
        val activity=startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        runningActivity=activity
        val vm=ViewModelProvider(activity)[MainViewModel::class.java]
        val until=SystemClock.elapsedRealtime()+90000
        var hero="" to ""
        var rect=Rect()
        var actualCount=0
        while(SystemClock.elapsedRealtime()<until){
            runOnMainSync{
                actualCount=vm.allFilms.count{f->films.any{it.name==f.name&&it.year==f.year}}
                val (_,root)=composeRoot(activity.window.decorView)?:return@runOnMainSync
                fun visit(n:SemanticsNode){
                    val tag=n.config.getOrNull(SemanticsProperties.TestTag)
                    if(tag=="ftv_hero_identity")hero=n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" "){it.text} to n.config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
                    if(tag=="ftv_phone_hero_frame"||tag=="ftv_tv_hero_frame"){
                        val b=n.boundsInWindow;rect=Rect(b.left.toInt(),b.top.toInt(),b.right.toInt(),b.bottom.toInt())
                    }
                    n.children.forEach(::visit)
                }
                visit(root.semanticsOwner.unmergedRootSemanticsNode)
            }
            if(actualCount>=7&&hero.second=="Afiş hazır"&&!rect.isEmpty)break
            SystemClock.sleep(200)
        }
        check(actualCount>=7&&hero.second=="Afiş hazır"&&!rect.isEmpty){"Actual native catalogue hero never painted official independent art"}
        val screenshot=requireNotNull(uiAutomation.takeScreenshot())
        var colors=0
        try{
            val sample=HashSet<Int>()
            for(y in (rect.top+rect.height()/12).coerceAtLeast(0) until (rect.top+rect.height()/2).coerceAtMost(screenshot.height) step 4)
                for(x in (rect.left+rect.width()/4).coerceAtLeast(0) until (rect.right-rect.width()/12).coerceAtMost(screenshot.width) step 4)sample+=screenshot.getPixel(x,y)
            colors=sample.size
            check(colors>=100){"Native hero upper region lacks real image colors"}
        }finally{screenshot.recycle()}
        sendStatus(2,Bundle().apply{putString("stream","OFFICIAL386 REAL ART PASSED: exact reported title/year matches $exactCount; actual Android official poster decodes, two backdrops, native home hero painted unique colors=$colors; no media or blocked-host requests.\n")})
    }


    private fun testRollback382(){
        val store=com.iptvplayer.app.data.PlaylistStore(targetContext)
        check(store.playlists().any{it.id==rollbackId&&it.source==rollbackSource()})
        check(File(targetContext.filesDir,"playlists/$rollbackId.m3u").readText()==rollbackM3u()){"Saved cached list changed during APK upgrade"}
        check(rollbackUrl(1) in store.favorites()&&store.myList().any{it.url==rollbackUrl(1)}&&store.recentChannels().any{it.url==rollbackUrl(1)})
        check(kotlin.math.abs((store.watchedFraction(rollbackUrl(1))?:0f)-0.3f)<0.01f)
        val server=java.net.ServerSocket(18632,50,java.net.InetAddress.getByName(if(artwork385)"0.0.0.0" else "127.0.0.1"))
        val artRequests=java.util.concurrent.atomic.AtomicInteger()
        val cdnRequests=java.util.concurrent.atomic.AtomicInteger()
        val deadProvider=java.util.concurrent.atomic.AtomicInteger()
        val cacheProbe=java.util.concurrent.atomic.AtomicInteger()
        val media=java.util.concurrent.atomic.AtomicInteger()
        val audioRequests=java.util.concurrent.atomic.AtomicInteger()
        fun art(w:Int,h:Int,id:Int=0)=java.io.ByteArrayOutputStream().use{out->
            val tint=if(!ftvHero388||id==0)Color.rgb(220,30,180) else Color.rgb(220,20+(id*13)%50,120+(id*37)%120)
            Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).apply{eraseColor(tint);compress(Bitmap.CompressFormat.PNG,100,out);recycle()};out.toByteArray()}
        val poster=art(144,216);val backdrop=art(256,144)
        val artByIdentity=java.util.concurrent.ConcurrentHashMap<String,ByteArray>()
        fun fixtureImage(path:java.net.URI,wide:Boolean):ByteArray{
            if(!ftvHero388)return if(wide)backdrop else poster
            val id=Regex("id=(\\d+)").find(path.rawQuery.orEmpty())?.groupValues?.get(1)?.toIntOrNull()?:0
            return artByIdentity.getOrPut("$wide:$id"){if(wide)art(256,144,id) else art(144,216,id)}
        }
        val executor=java.util.concurrent.Executors.newFixedThreadPool(8)
        val worker=Thread{
            while(!server.isClosed)try{val socket=server.accept();executor.execute{
                socket.use{sock->try{
                    val input=sock.getInputStream().bufferedReader();val line=input.readLine()?:""
                    generateSequence{input.readLine()}.takeWhile{it.isNotEmpty()}.toList()
                    val path=java.net.URI(line.split(' ').getOrElse(1){"/"})
                    var type="image/png"
                    val bytes=when(path.path){
                        "/cdn-poster.png","/cdn-backdrop.png","/cdn-probe-fail.png"->{cdnRequests.incrementAndGet();Thread.sleep(450);if(carousel386){type="text/html";"<html>access restriction fixture</html>".toByteArray()}else ByteArray(0)}
                        "/dead-provider.png"->{deadProvider.incrementAndGet();Thread.sleep(450);ByteArray(0)}
                        "/recovery-poster.png"->{artRequests.incrementAndGet();if(path.rawQuery=="id=cache385")cacheProbe.incrementAndGet();poster}
                        "/poster.png"->{artRequests.incrementAndGet();fixtureImage(path,false)}
                        "/backdrop.png"->{artRequests.incrementAndGet();fixtureImage(path,true)}
                        "/player_api.php"->{
                            audioRequests.incrementAndGet();type="application/json"
                            val id=Regex("vod_id=(\\d+)").find(path.rawQuery.orEmpty())?.groupValues?.get(1)?.toIntOrNull()?:0
                            val reply=when(if(unknown384)2 else id%3){
                                1->"""{"info":{"streams":[{"codec_type":"audio","tags":{"language":"eng"}},{"codec_type":"audio","tags":{"language":"deu"}},{"codec_type":"subtitle","tags":{"language":"tur"}}]}}"""
                                0->"""{"info":{"audio_tracks":[{"language":"tur"},{"language":"eng"}]}}"""
                                else->"""{"info":{"original_language":"tr","streams":[{"codec_type":"audio","tags":{"language":"eng"}},{"codec_type":"audio"},{"codec_type":"subtitle","tags":{"language":"tur"}}]}}"""
                            }
                            if(artwork385)org.json.JSONObject(reply).also{it.getJSONObject("info").put("movie_image","http://127.0.0.2:18632/recovery-poster.png?id=$id")}.toString().toByteArray() else reply.toByteArray()
                        }
                        else->{if(path.path.startsWith("/movie/"))media.incrementAndGet();ByteArray(0)}
                    }
                    val code=if(path.path.startsWith("/cdn-")&&!carousel386||path.path=="/dead-provider.png")503 else if(bytes.isEmpty())404 else 200
                    sock.getOutputStream().apply{write("HTTP/1.1 $code OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray());write(bytes);flush()}
                }catch(_:Exception){}}
            }}catch(_:java.net.SocketException){break}
        }.apply{isDaemon=true;start()}
        try{
            val activity=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            runningActivity=activity
            val vm=ViewModelProvider(activity)[MainViewModel::class.java]
            var ranked=emptyList<Channel>();val until=SystemClock.elapsedRealtime()+90_000
            val expectedRank=(1..1000).map(::rollbackUrl)
            while(SystemClock.elapsedRealtime()<until){
                var ready=false
                runOnMainSync{ranked=vm.topFilms.filter{it.url.startsWith(rollbackBase)};ready=vm.catalogReady&&!vm.browseLoading}
                // On a warm disk cache, the snapshot is shown before the asynchronous full
                // catalogue rebuild; keep the strict identity/order check once it settles.
                if(ranked.size>=1000&&(!ftvHeroReopened388||(ready&&(unknown384||ranked.map{it.url}==expectedRank))))break
                SystemClock.sleep(200)
            }
            check(ranked.size==1000){"TOP1000 did not rebuild from preserved list: ${ranked.size}"}
            val first50=ranked.take(50)
            val originalOrder=ranked.map{it.url}
            if(unknown384)check(originalOrder.toSet()==(1..1000).map(::rollbackUrl).toSet() && ranked.all{it.score==null&&it.language.isNullOrBlank()}){"Unknown films or metadata were lost/fabricated"} else check(originalOrder==(1..1000).map(::rollbackUrl)){"Exact old score ordering changed"}
            if(unknown384)check(first50.all{it.language.isNullOrBlank()}) else check(first50.any{it.language=="en"}&&first50.any{it.language=="tr"}&&first50.any{it.language.isNullOrBlank()}){"Old mixed-language ranking not restored"}
            // Real semantics on both phone (touch mode) and TV: no TV focus prerequisite for phone.
            fun actualLabels():Set<String>{
                val labels=linkedSetOf<String>()
                runOnMainSync{
                    val (_,root)=composeRoot(activity.window.decorView)?:return@runOnMainSync
                    fun visit(n:SemanticsNode){
                        val b=n.boundsInWindow
                        if(b.width>0&&b.height>0){
                            labels+=n.config.getOrNull(SemanticsProperties.Text).orEmpty().map{it.text}
                            labels+=n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                        }
                        n.children.forEach(::visit)
                    }
                    visit(root.semanticsOwner.rootSemanticsNode)
                }
                return labels
            }
            fun save(name:String){
                val bitmap=requireNotNull(uiAutomation.takeScreenshot())
                try{File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")),"ftv-fixture-$name.png").outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}}
                finally{bitmap.recycle()}
            }
            fun paintedRankCards():Int{
                val tags=tagged()
                val bm=uiAutomation.takeScreenshot()?:return 0
                try{
                    return (0 until 8).count{i->
                        val r=tags["ftv_top1000_card_$i"]?.bounds?:return@count false
                        var magenta=0
                        for(y in (r.top+r.height()/8).coerceAtLeast(0) until (r.bottom-r.height()/8).coerceAtMost(bm.height) step 4)
                            for(x in (r.left+r.width()/8).coerceAtLeast(0) until (r.right-r.width()/8).coerceAtMost(bm.width) step 4){
                                val color=bm.getPixel(x,y)
                                if(Color.red(color)>110&&Color.blue(color)>90&&Color.red(color)>Color.green(color)+45&&Color.blue(color)>Color.green(color)+40)magenta++
                            }
                        magenta>=8
                    }
                }finally{bm.recycle()}
            }
            val actualTv=targetContext.packageManager.hasSystemFeature("android.software.leanback")
            if(poster383){
                check(ranked.first().logo?.contains("/cdn-poster.png")==true){"The existing enriched CDN preference was not retained"}
                if(observeBroken382){
                    if(artwork385){
                        val deadline=SystemClock.elapsedRealtime()+24000L
                        while((cdnRequests.get()<2||deadProvider.get()<2||audioRequests.get()<4)&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(200)
                        SystemClock.sleep(1500)
                        val bitmap=requireNotNull(uiAutomation.takeScreenshot())
                        var real=0
                        try{for(y in bitmap.height/5 until bitmap.height step 5)for(x in 0 until bitmap.width step 5){val color=bitmap.getPixel(x,y);if(Color.red(color)>110&&Color.blue(color)>90&&Color.red(color)>Color.green(color)+45&&Color.blue(color)>Color.green(color)+40)real++}}finally{bitmap.recycle()}
                        save("385-old-blank")
                        check(real<30&&cdnRequests.get()>0&&deadProvider.get()>0&&audioRequests.get()>0&&artRequests.get()==0){"384 blank reproduction failed: pixels $real CDN ${cdnRequests.get()} provider ${deadProvider.get()} metadata ${audioRequests.get()} recovery ${artRequests.get()}"}
                        sendStatus(2,Bundle().apply{putString("stream","ARTWORK385 OLD BLANK REPRODUCED: inaccessible CDN + original source; only unused genuine metadata fallback available.\n")})
                        return
                    }
                    check(actualTv)
                    val deadline=SystemClock.elapsedRealtime()+15_000
                    while(cdnRequests.get()<4&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(100)
                    SystemClock.sleep(1200)
                    val visible=paintedRankCards()
                    save("383-before")
                    check(cdnRequests.get()>=4&&visible==0){"Old native failure not reproduced: CDN=${cdnRequests.get()}, painted=$visible"}
                    sendStatus(2,Bundle().apply{putString("stream","POSTER383 BASELINE REPRODUCED: existing enriched CDN failed, none of eight rank cards painted; original provider URL remains in saved M3U.\n")})
                    return
                }
                if(actualTv){
                    val deadline=SystemClock.elapsedRealtime()+60_000
                    var count=0
                    while(SystemClock.elapsedRealtime()<deadline){
                        count=paintedRankCards()
                        if(count==8)break
                        SystemClock.sleep(200)
                    }
                    save("383-eight-recovered")
                    check(count==8&&(ftvHeroReopened388||(cdnRequests.get()>0&&artRequests.get()>0))){"Native fallback did not paint all eight real rank cards: $count, CDN=${cdnRequests.get()} provider=${artRequests.get()}"}
                    sendStatus(2,Bundle().apply{putString("stream","POSTER383 EIGHT NATIVE CARDS PAINTED via original provider fallback; CDN failures ${cdnRequests.get()}, provider image requests ${artRequests.get()}.\n")})
                }
            }
            if(carousel386){
                val policy=com.iptvplayer.app.data.ArtworkAccessPolicy
                check(policy.blockedHost("images.justwatch.com")&&policy.blockedHost("justwatch.com")&&!policy.blockedHost("image.tmdb.org")&&!policy.blockedHost("notjustwatch.com"))
                // HTML notice is served only by the local fixture; no request is made to a blocked real host.
                val probe=runBlocking{com.iptvplayer.app.ui.ArtworkRetryPolicy.fetch(targetContext,"http://localhost:18632/cdn-poster.png?id=386",480)}
                check(probe==null){"HTTP 200 HTML must not be treated as artwork"}
                if(!actualTv&&!ftvHero388){
                    fun heroState():Pair<String,String>{
                        var value="" to ""
                        runOnMainSync{
                            val (_,root)=composeRoot(activity.window.decorView)?:return@runOnMainSync
                            fun visit(n:SemanticsNode){
                                if(n.config.getOrNull(SemanticsProperties.TestTag)=="ftv_hero_identity"){
                                    value=n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" "){it.text} to n.config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
                                }
                                n.children.forEach(::visit)
                            }
                            visit(root.semanticsOwner.unmergedRootSemanticsNode)
                        }
                        return value
                    }
                    fun tapDot(index:Int):Boolean{
                        var clicked=false
                        runOnMainSync{
                            val (_,root)=composeRoot(activity.window.decorView)?:return@runOnMainSync
                            fun visit(n:SemanticsNode){
                                if(n.config.getOrNull(SemanticsProperties.TestTag)=="ftv_hero_dot_$index"){
                                    clicked=n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.action?.invoke()==true
                                }
                                n.children.forEach(::visit)
                            }
                            visit(root.semanticsOwner.unmergedRootSemanticsNode)
                        }
                        return clicked
                    }
                    val before=heroState().first
                    check(tapDot(1)){"Existing phone carousel dots did not support manual navigation"}
                    val readyLimit=SystemClock.elapsedRealtime()+25000L
                    var current=heroState()
                    while((current.first.isBlank()||current.first==before||current.second!="Afiş hazır")&&SystemClock.elapsedRealtime()<readyLimit){SystemClock.sleep(100);current=heroState()}
                    check(current.first.isNotBlank()&&current.first!=before&&current.second=="Afiş hazır"){"Manual real hero image did not paint: "+current.second}
                    val identity=current.first
                    val start=SystemClock.elapsedRealtime()
                    repeat(16){
                        runOnMainSync{com.iptvplayer.app.ui.NoPoster.sourceArtworkChanged()}
                        SystemClock.sleep(300)
                        check(heroState().first==identity){"Hero changed from metadata churn before its timer"}
                    }
                    while(SystemClock.elapsedRealtime()-start<8000){SystemClock.sleep(100);check(heroState().first==identity){"Hero changed under 8 seconds"}}
                    val advanceLimit=start+16000L
                    while(heroState().first==identity&&SystemClock.elapsedRealtime()<advanceLimit)SystemClock.sleep(100)
                    val elapsed=SystemClock.elapsedRealtime()-start
                    check(heroState().first!=identity&&elapsed in 8000..16000){"Painted idle hero must advance around 10 seconds; actual $elapsed"}
                    // Pause while a real viewer holds the hero. No auto advance during touch.
                    val touchHero=heroState().first
                    val frame=tagged()["ftv_phone_hero_frame"]?.bounds?:error("Hero frame missing")
                    val now=SystemClock.uptimeMillis()
                    val down=android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_DOWN,frame.exactCenterX(),frame.top+frame.height()/4f,0)
                    down.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                    uiAutomation.injectInputEvent(down,true);down.recycle()
                    SystemClock.sleep(12000)
                    check(heroState().first==touchHero){"Hero rotated while user was touching it"}
                    val up=android.view.MotionEvent.obtain(now,SystemClock.uptimeMillis(),android.view.MotionEvent.ACTION_UP,frame.exactCenterX(),frame.top+frame.height()/4f,0)
                    up.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                    uiAutomation.injectInputEvent(up,true);up.recycle()
                    SystemClock.sleep(2500)
                    check(heroState().first==touchHero){"Touch release did not restart idle period"}
                    save("386-carousel")
                    sendStatus(2,Bundle().apply{putString("stream","CAROUSEL386 PASSED: stable identity during 16 metadata changes, real painted idle advance after $elapsed ms, manual existing dots, touch hold pause.\n")})
                }
                sendStatus(2,Bundle().apply{putString("stream","ARTWORK_POLICY386 PASSED: blocked hostname classifier, local HTTP200 HTML rejected, independently authorized fixture art. No blocked source request.\n")})
            }
            if(ftvHero388){
                check(targetContext.packageName=="com.fatihkoc.ftvplayer"){"Hero test must remain on Play F TV package"}
                fun heroState():Pair<String,String>{
                    var value="" to ""
                    runOnMainSync{
                        val (_,root)=composeRoot(activity.window.decorView)?:return@runOnMainSync
                        fun visit(n:SemanticsNode){
                            if(n.config.getOrNull(SemanticsProperties.TestTag)=="ftv_hero_identity"){
                                value=n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" "){it.text} to n.config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
                            }
                            n.children.forEach(::visit)
                        }
                        visit(root.semanticsOwner.unmergedRootSemanticsNode)
                    }
                    return value
                }
                fun waitForPaint(id:String):Pair<String,String>{
                    val end=SystemClock.elapsedRealtime()+8000L
                    var v=heroState()
                    while((v.first!=id||v.second!="Afiş hazır")&&SystemClock.elapsedRealtime()<end){SystemClock.sleep(80);v=heroState()}
                    check(v.first==id&&v.second=="Afiş hazır"){"Selected actual hero did not paint: $id / $v"}
                    return v
                }
                fun actualArtworkPixels():Int{
                    val frame=tagged()[if(actualTv)"ftv_tv_hero_frame" else "ftv_phone_hero_frame"]?.bounds?:error("Hero frame missing")
                    val bm=requireNotNull(uiAutomation.takeScreenshot())
                    try{
                        val x=(frame.left+frame.width()*0.82f).toInt().coerceIn(0,bm.width-1)
                        val y=(frame.top+frame.height()*0.29f).toInt().coerceIn(0,bm.height-1)
                        return bm.getPixel(x,y)
                    }finally{bm.recycle()}
                }
                val readyEnd=SystemClock.elapsedRealtime()+20000L
                var current=heroState()
                while((current.first.isBlank()||current.second!="Afiş hazır"||(actualTv&&!scene().heroFocused()))&&SystemClock.elapsedRealtime()<readyEnd){
                    SystemClock.sleep(100);current=heroState()
                }
                check(current.first.isNotBlank()&&current.second=="Afiş hazır"){"First home hero never painted $current"}
                if(actualTv)check(scene().heroFocused()){"Native TV should begin with initial real hero focus"}
                // No touches, no remote keys, no manual dots before or during these timings.
                // Synchronize at the first automatic transition, then measure two full cycles.
                val first=current.first
                val firstDeadline=SystemClock.elapsedRealtime()+15500L
                while(heroState().first==first&&SystemClock.elapsedRealtime()<firstDeadline)SystemClock.sleep(80)
                current=heroState()
                check(current.first.isNotBlank()&&current.first!=first){"F TV hero stayed fixed with default native focus: $first"}
                var changedAt=SystemClock.elapsedRealtime()
                val ids=linkedSetOf(current.first)
                val artworkColors=linkedSetOf<Int>()
                waitForPaint(current.first)
                artworkColors+=actualArtworkPixels()
                save("388-hero-auto-0")
                val intervals=mutableListOf<Long>()
                repeat(2){i->
                    val prior=current.first
                    val until=changedAt+14500L
                    while(heroState().first==prior&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(80)
                    val nextTime=SystemClock.elapsedRealtime()
                    val next=heroState()
                    check(next.first.isNotBlank()&&next.first!=prior){"F TV hero rotation stopped: $prior"}
                    val elapsed=nextTime-changedAt
                    check(elapsed in 8700L..12500L){"Expected previous 10-second interval; measured $elapsed ms"}
                    intervals+=elapsed;ids+=next.first;current=next;changedAt=nextTime
                    waitForPaint(current.first)
                    artworkColors+=actualArtworkPixels()
                    save("388-hero-auto-${i+1}")
                    if(actualTv)check(scene().heroFocused()){"Hero rotation displaced normal TV remote focus"}
                }
                check(ids.size>=3){"Expected three distinct timed film identities: $ids"}
                check(artworkColors.size>=2){"Hero film title changed but actual image pixels stayed identical: $artworkColors"}
                if(actualTv){
                    val down=key(KeyEvent.KEYCODE_DPAD_DOWN)
                    check(!down.heroFocused()&&down.focus?.label.orEmpty().contains("ROLLBACK-382-")){"Remote DOWN did not reach actual row after auto rotation"}
                    val up=key(KeyEvent.KEYCODE_DPAD_UP)
                    check(up.heroFocused()){"Remote UP did not restore hero after auto rotation"}
                }
                check(rollbackUrl(1) in store.favorites()&&store.myList().any{it.url==rollbackUrl(1)}&&store.recentChannels().any{it.url==rollbackUrl(1)})
                check(kotlin.math.abs((store.watchedFraction(rollbackUrl(1))?:0f)-0.3f)<0.01f)
                sendStatus(2,Bundle().apply{putString("stream","FTV388 HERO PASSED: 3 automatic native images and titles, 2 full untouched intervals ${intervals} ms, distinct actual image pixels ${artworkColors.size}, TV focus retained and real DOWN/UP, saved list/favorite/watch progress retained.\n")})
            }
            fun dismissLauncherAnr(){
                if(targetContext.packageManager.hasSystemFeature("android.software.leanback"))return
                val root=uiAutomation.rootInActiveWindow?:return
                fun findExact(n:AccessibilityNodeInfo,label:String):AccessibilityNodeInfo?{
                    if(n.text?.toString()==label)return n
                    for(i in 0 until n.childCount)n.getChild(i)?.let{findExact(it,label)}?.let{return it}
                    return null
                }
                if(findExact(root,"Pixel Launcher isn't responding")!=null){
                    findExact(root,"Close app")?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    SystemClock.sleep(300)
                }
            }
            val paintLimit=SystemClock.elapsedRealtime()+(if(artwork385)90_000 else 40_000);var painted=0
            while(SystemClock.elapsedRealtime()<paintLimit&&painted<150){
                dismissLauncherAnr()
                val bitmap=uiAutomation.takeScreenshot()
                if(bitmap!=null)try{
                    painted=0
                    for(y in bitmap.height/5 until bitmap.height step 6)for(x in 0 until bitmap.width step 6){
                        val c=bitmap.getPixel(x,y)
                        if(Color.red(c)>110&&Color.blue(c)>90&&Color.red(c)>Color.green(c)+45&&Color.blue(c)>Color.green(c)+40)painted++
                    }
                }finally{bitmap.recycle()}
                if(painted<150)SystemClock.sleep(250)
            }
            if(painted<150)save("382-artwork-failure")
            check((ftvHeroReopened388||artRequests.get()>0)&&painted>=150){"Provider artwork did not physically paint: image requests ${artRequests.get()}, pixels $painted"}
            check(actualLabels().any{it.contains("ROLLBACK-382-")}){"Saved synthetic title did not physically render"}
            if(unknown384){
                val state=com.iptvplayer.app.data.AudioBadgeEvidence.states.value
                check(ranked.none{state[com.iptvplayer.app.data.AudioBadgeEvidence.key(it.url)]==com.iptvplayer.app.data.AudioBadgeEvidence.MISSING}){"Unknown audio was mislabelled"}
                if(actualTv){
                    val deadline=SystemClock.elapsedRealtime()+60_000
                    var count=0
                    while(SystemClock.elapsedRealtime()<deadline){count=paintedRankCards();if(count==8)break;SystemClock.sleep(200)}
                    save("384-unknown-eight-painted")
                    check(count==8){"Eight real provider poster pixels not painted: $count"}
                }
            }else{
            val evidence=com.iptvplayer.app.data.AudioBadgeEvidence
            val badgeDeadline=SystemClock.elapsedRealtime()+40_000
            while(SystemClock.elapsedRealtime()<badgeDeadline){
                val state=evidence.states.value
                if((ftvHeroReopened388||audioRequests.get()>=8)&&state[evidence.key(rollbackUrl(1))]==evidence.MISSING&&
                    state[evidence.key(rollbackUrl(3))]==evidence.PRESENT)break
                SystemClock.sleep(200)
            }
            check(evidence.states.value[evidence.key(rollbackUrl(1))]==evidence.MISSING){"Known complete non-Turkish tracks did not mark"}
            check(evidence.states.value[evidence.key(rollbackUrl(3))]==evidence.PRESENT)
            check(evidence.states.value[evidence.key(rollbackUrl(2))]!=evidence.MISSING){"Unknown track or subtitle made a false negative claim"}
            var finalOrder=emptyList<String>()
            runOnMainSync{finalOrder=vm.topFilms.filter{it.url.startsWith(rollbackBase)}.map{it.url}}
            check(finalOrder==originalOrder){"Badge metadata altered ordering"}
            // Inspect actual unmerged presented badge bounds. Pixel oracle checks small neutral gray mark.
            fun badges():Map<String,Rect>{
                val out=linkedMapOf<String,Rect>()
                runOnMainSync{
                    val (view,root)=composeRoot(activity.window.decorView)?:return@runOnMainSync
                    val screen=IntArray(2).also(view::getLocationOnScreen);val window=IntArray(2).also(view::getLocationInWindow)
                    fun visit(n:SemanticsNode){
                        val tag=n.config.getOrNull(SemanticsProperties.TestTag)
                        if(tag?.startsWith("ftv_no_tr_")==true){
                            val b=n.boundsInWindow;val dx=screen[0]-window[0];val dy=screen[1]-window[1]
                            if(b.width>0&&b.height>0)out[tag]=Rect(b.left.toInt()+dx,b.top.toInt()+dy,b.right.toInt()+dx,b.bottom.toInt()+dy)
                        }
                        n.children.forEach(::visit)
                    }
                    visit(root.semanticsOwner.unmergedRootSemanticsNode)
                }
                return out
            }
            val wanted="ftv_no_tr_"+evidence.key(rollbackUrl(1)).take(12)
            val visibleDeadline=SystemClock.elapsedRealtime()+10_000
            while(wanted !in badges()&&SystemClock.elapsedRealtime()<visibleDeadline)SystemClock.sleep(150)
            val actual=badges()
            check(wanted in actual){"Non-Turkish badge not visible on first ranked movie: ${actual.keys}"}
            for(i in 1..24)if(i%3!=1)check("ftv_no_tr_"+evidence.key(rollbackUrl(i)).take(12) !in actual){"TR/unknown title has badge $i"}
            val rect=requireNotNull(actual[wanted])
            val artShot=requireNotNull(uiAutomation.takeScreenshot())
            try{
                check(rect.width() in 9..100&&rect.height() in 8..70){"Badge too large $rect"}
                var gray=0
                for(y in rect.top.coerceAtLeast(0) until rect.bottom.coerceAtMost(artShot.height))for(x in rect.left.coerceAtLeast(0) until rect.right.coerceAtMost(artShot.width)){
                    val color=artShot.getPixel(x,y)
                    if(Color.red(color) in 60..70&&Color.green(color) in 60..70&&Color.blue(color) in 64..74)gray++
                }
                check(gray>=12){"Neutral badge did not physically render: $gray"}
            }finally{artShot.recycle()}
            val tv=targetContext.packageManager.hasSystemFeature("android.software.leanback")
            if(tv){
                val rankedCard=tagged()["ftv_top1000_card_0"]?.bounds
                if(rankedCard!=null)check(rect.right<=rankedCard.right+3&&rect.top>=rankedCard.top-3&&rect.right>rankedCard.right-rankedCard.width()/3){"Badge was not upper right of actual movie card"}
            }
            }
            save("382-restored-home")
            if(actualTv){
                // Physical remote first focus from the navigation/header and into actual movie shelf.
                repeat(3){if(!scene().heroFocused()){sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);SystemClock.sleep(350)}}
                if(scene().heroFocused()){sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);SystemClock.sleep(550)}
                check(scene().focus?.label.orEmpty().contains("ROLLBACK-382-")){"TV DOWN did not reach a saved actual film row: ${scene().focus}"}
            }
            // Same category route as Tümü; verify native grid and first fifty include mixed entries.
            val action=ranked.filter{it.group.contains("Aksiyon",true)||"Aksiyon" in it.genres}
            check(action.size>=50)
            runOnMainSync{vm.openAll("Aksiyon",action,inTab=com.iptvplayer.app.ui.Tab.FILMS)}
            val categoryLimit=SystemClock.elapsedRealtime()+15_000
            while(actualLabels().none{it.contains("ROLLBACK-382-")}&&SystemClock.elapsedRealtime()<categoryLimit)SystemClock.sleep(200)
            check(actualLabels().any{it.contains("ROLLBACK-382-")}){"Actual category grid did not render"}
            var mixed=false
            runOnMainSync{mixed=vm.visibleChannels().take(50).any{it.language=="en"}&&vm.visibleChannels().take(50).any{it.language.isNullOrBlank()}}
            if(unknown384)check(!mixed) else check(mixed){"Old category first 50 mixed-language browsing not restored"}
            save("382-restored-category")
            check(media.get()==0&&audioRequests.get() in 0..24){"Unexpected media request or unbounded audio metadata scan"}
            if(poster383&&!ftvHeroReopened388)check(cdnRequests.get()>0&&artRequests.get()>0){"No genuine CDN failure / provider fallback observed"}
            if(artwork385){
                val url="http://127.0.0.2:18632/recovery-poster.png?id=cache385"
                val cached=runBlocking{com.iptvplayer.app.ui.ArtworkRetryPolicy.fetch(targetContext,url,512)}
                check(cached is android.graphics.drawable.BitmapDrawable)
                coil.Coil.imageLoader(targetContext).memoryCache?.clear()
                val before=cacheProbe.get()
                check(before==1){"Dedicated cache fixture was not actually fetched once"}
                val recovered=runBlocking{com.iptvplayer.app.ui.ArtworkRetryPolicy.cached(targetContext,url,512)}
                check(recovered is android.graphics.drawable.BitmapDrawable && cacheProbe.get()==before){"Offline disk cache must return previously downloaded real image without network"}
                val m=com.iptvplayer.app.data.TmdbPack.Meta("Exact title","https://image.tmdb.org/t/p/w342/a.jpg",null,null,emptyList(),2025,null)
                val id=com.iptvplayer.app.data.ArtworkFallback.uniqueIndex(listOf(m,m.copy(poster="https://image.tmdb.org/t/p/w342/b.jpg")))
                check(id.isEmpty()){"Ambiguous title/year must not show wrong poster"}
                check(com.iptvplayer.app.data.ArtworkFallback.uniqueIndex(listOf(m)).size==1)
                save("385-native-recovered")
                sendStatus(2,Bundle().apply{putString("stream","ARTWORK385 RECOVERY PASSED: old blank case repaired by exact stored/provider art, native pixels $painted, disk cache while host down, no media, ambiguous identity rejected.\n")})
            }

            sendStatus(2,Bundle().apply{putString("stream",if(unknown384)"CATALOG384 UNKNOWN PASSED: 1000 actual stored films with no rating/audio/backdrop metadata; genuine provider poster pixels $painted; native navigation and unchanged account.\n" else "ROLLBACK382 PASSED: actual preserved 381 config and history, 1000 saved films, mixed languages in first 50 home/category, native artwork pixels $painted, ${artRequests.get()} image requests, tiny verified no-TR badge only with unchanged rank; ${audioRequests.get()} bounded metadata-only queries, zero media.\n")})
        }finally{server.close();executor.shutdownNow();worker.join(1000)}
    }

    private fun testPlayer382(){
        val host=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        runningActivity=host
        val pc=com.iptvplayer.app.player.PlayerActivity::class.java
        val media=context.assets.open("fixture-silent.mp4").use{it.readBytes()}
        val tv=targetContext.packageManager.hasSystemFeature("android.software.leanback")
        val playerField=pc.getDeclaredField("player").apply{isAccessible=true}
        val controlsField=pc.getDeclaredField("cs").apply{isAccessible=true}
        val channelsField=pc.getDeclaredField("channels").apply{isAccessible=true}
        var activePlayer:Activity?=null
        fun nativeFind(label:String):AccessibilityNodeInfo? {
            fun visit(n:AccessibilityNodeInfo):AccessibilityNodeInfo? {
                if(n.text?.toString()==label||n.contentDescription?.toString()==label)return n
                for(i in 0 until n.childCount){n.getChild(i)?.let{visit(it)}?.let{return it}}
                return null
            }
            return uiAutomation.rootInActiveWindow?.let(::visit)
        }
        fun boundsFor(label:String):Rect?{
            var merged:Rect?=null
            val player=activePlayer
            if(player!=null)runOnMainSync{
                if(!player.hasWindowFocus())return@runOnMainSync
                val (view,root)=composeRoot(player.window.decorView)?:return@runOnMainSync
                val screen=IntArray(2).also(view::getLocationOnScreen);val win=IntArray(2).also(view::getLocationInWindow)
                val dx=screen[0]-win[0];val dy=screen[1]-win[1]
                fun visit(n:SemanticsNode){
                    val labels=n.config.getOrNull(SemanticsProperties.Text).orEmpty().map{it.text}+n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                    val b=n.boundsInWindow
                    if(label in labels&&b.width>0&&b.height>0){
                        val r=Rect(b.left.toInt()+dx,b.top.toInt()+dy,b.right.toInt()+dx,b.bottom.toInt()+dy)
                        if(merged==null)merged=r else merged!!.union(r)
                    }
                    n.children.forEach(::visit)
                }
                visit(root.semanticsOwner.unmergedRootSemanticsNode)
            }
            return merged?:nativeFind(label)?.let{Rect().also(it::getBoundsInScreen)}
        }
        fun focusLabel():String {
            fun visit(n:AccessibilityNodeInfo):String?{
                if(n.isFocused){
                    fun allText(x:AccessibilityNodeInfo):List<String> = listOfNotNull(x.text?.toString(),x.contentDescription?.toString())+
                        (0 until x.childCount).flatMap{i->x.getChild(i)?.let(::allText).orEmpty()}
                    return allText(n).joinToString(" ")
                }
                for(i in 0 until n.childCount){n.getChild(i)?.let{visit(it)}?.takeIf{it.isNotBlank()}?.let{return it}}
                return null
            }
            return uiAutomation.rootInActiveWindow?.let(::visit).orEmpty()
        }
        fun await(label:String):Rect {
            val deadline=SystemClock.elapsedRealtime()+8000
            while(SystemClock.elapsedRealtime()<deadline){boundsFor(label)?.let{return it};SystemClock.sleep(100)}
            uiAutomation.takeScreenshot()?.let{bm->try{File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")),"382-missing-control.png").outputStream().use{bm.compress(Bitmap.CompressFormat.PNG,100,it)}}finally{bm.recycle()}}
            error("Actual player control missing: $label")
        }
        fun tap(label:String){
            val b=await(label)
            val now=SystemClock.uptimeMillis()
            val down=android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_DOWN,b.exactCenterX(),b.exactCenterY(),0)
            val up=android.view.MotionEvent.obtain(now,now+75,android.view.MotionEvent.ACTION_UP,b.exactCenterX(),b.exactCenterY(),0)
            try{sendPointerSync(down);sendPointerSync(up)}finally{down.recycle();up.recycle()}
            SystemClock.sleep(250)
        }
        fun key(code:Int){sendKeyDownUpSync(code);SystemClock.sleep(250)}
        fun save(name:String){
            val shot=requireNotNull(uiAutomation.takeScreenshot())
            try{File(requireNotNull(targetContext.getExternalFilesDir("ftv-evidence")),"382-$name.png").outputStream().use{check(shot.compress(Bitmap.CompressFormat.PNG,100,it))}}
            finally{shot.recycle()}
        }
        fun ready(player:Activity,title:String){
            val until=SystemClock.elapsedRealtime()+25000;var ok=false
            while(!ok&&SystemClock.elapsedRealtime()<until){
                runOnMainSync{val p=playerField.get(player) as? androidx.media3.exoplayer.ExoPlayer
                    val cs=controlsField.get(player) as com.iptvplayer.app.player.ControlsState
                    ok=p!=null&&p.playbackState==androidx.media3.common.Player.STATE_READY&&cs.title==title}
                if(!ok)SystemClock.sleep(100)
            }
            check(ok){"Actual ordered player source did not become ready: $title"}
            activePlayer=player
            // Android phone's first immersive playback may show its own full-screen
            // instruction; acknowledge it via the actual visible system button.
            if(!tv && nativeFind("Got it")!=null){tap("Got it");SystemClock.sleep(350)}
            // Keep the actual control view visible for observation; this exercises real rendered controls,
            // not a synthetic scene. Hardware actions below still enter through real keys.
            runOnMainSync{
                val cs=controlsField.get(player) as com.iptvplayer.app.player.ControlsState
                cs.visible=true;cs.touch();cs.focus(com.iptvplayer.app.player.Zone.MID)
            }
            SystemClock.sleep(250)
            await("Ayarlar")
        }
        fun edges(player:Activity,episode:Boolean,prev:Boolean,next:Boolean){
            val left=if(episode)"Önceki bölüm"else"Önceki film";val right=if(episode)"Sonraki bölüm"else"Sonraki film"
            runOnMainSync{val cs=controlsField.get(player) as com.iptvplayer.app.player.ControlsState
                check(cs.hasPrev==prev&&cs.hasNext==next&&cs.isEpisode==episode)}
            if(prev)await(left)else check(boundsFor(left)==null){"Fake previous edge visible"}
            if(next)await(right)else check(boundsFor(right)==null){"Fake next edge visible"}
            await("Hız (1x)");await("Seslendirme ve Alt Yazı");await("Ayarlar")
            check(boundsFor("Ses bildir")==null){"Report escaped gear menu"}
            check(boundsFor("Sığdır")==null){"Unrequested fourth center control"}
            val bounds=listOf("Hız (1x)","Seslendirme ve Alt Yazı","Ayarlar").map(::await)
            check(bounds[0].centerX()<bounds[1].centerX()&&bounds[1].centerX()<bounds[2].centerX())
            check(kotlin.math.abs(bounds[1].centerX()-player.window.decorView.width/2)<player.window.decorView.width/10){"Center picker not centered: $bounds screen ${player.window.decorView.width}"}
        }
        fun gear(){
            if(tv){
                // Real DPAD from middle to speed, then audio, then settings.
                key(KeyEvent.KEYCODE_DPAD_DOWN)
                key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_RIGHT)
                key(KeyEvent.KEYCODE_DPAD_CENTER)
            }else tap("Ayarlar")
            await("Ses bildir");check(boundsFor("Sığdır")==null&&boundsFor("Alt yazıyı kapat")==null){"Gear contains an unrequested item"}
        }
        fun reportMissing(){
            if(tv){
                repeat(4){if(!focusLabel().contains("Ses bildir"))key(KeyEvent.KEYCODE_DPAD_UP)}
                if(!focusLabel().contains("Ses bildir"))key(KeyEvent.KEYCODE_DPAD_DOWN)
                key(KeyEvent.KEYCODE_DPAD_CENTER)
            }else tap("Ses bildir")
            await("Türkçe ses yok");save("report-choice")
            if(tv){
                repeat(4){if(!focusLabel().contains("Türkçe ses yok"))key(KeyEvent.KEYCODE_DPAD_DOWN)}
                if(!focusLabel().contains("Türkçe ses yok"))key(KeyEvent.KEYCODE_DPAD_UP)
                check(focusLabel().contains("Türkçe ses yok")){"D-pad did not focus exact report choice: ${focusLabel()}"}
                key(KeyEvent.KEYCODE_DPAD_CENTER)
            }else tap("Türkçe ses yok")
        }
        FixtureProvider(media).use{provider->
            val x=com.iptvplayer.app.data.XtreamSource
            val valid=com.iptvplayer.app.data.M3uParser.parse(x.buildM3u(x.encode(provider.base,provider.user,provider.pass,httpApproved=true))).single{it.name=="Synthetic Film"}
            for(episode in listOf(false,true)){
                val ids=if(episode)listOf(11,12,13)else listOf(7,9,10)
                val queue=ids.mapIndexed{i,id->valid.copy(name=if(episode)"Örnek dizi · ${i+1}. Bölüm"else"Örnek film ${i+1}",
                    group=if(episode)"Bölümler"else"Aksiyon",url=valid.url.substringBeforeLast('/')+"/$id.mp4",kind="movie")}
                val mon=addMonitor(pc.name,null,false)
                runOnMainSync{com.iptvplayer.app.player.PlayerActivity.start(host,queue,1)}
                val player=waitForMonitorWithTimeout(mon,10000)?:error("Player missing");removeMonitor(mon)
                ready(player,queue[1].name)
                save(if(episode)"series-player"else"film-player")
                edges(player,episode,true,true)
                if(!episode){
                    // The synthetic asset contains two silent audio tracks plus a test subtitle;
                    // central selector must open the real audio/subtitle picker, not a new fake menu.
                    var audio=false;var subtitles=false
                    runOnMainSync{val p=playerField.get(player) as androidx.media3.exoplayer.ExoPlayer
                        audio=p.currentTracks.groups.any{it.type==androidx.media3.common.C.TRACK_TYPE_AUDIO}
                        subtitles=p.currentTracks.groups.any{it.type==androidx.media3.common.C.TRACK_TYPE_TEXT}}
                    check(audio&&subtitles){"Synthetic native track fixture missing"}
                    if(tv){key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER)}
                    else tap("Seslendirme ve Alt Yazı")
                    await("Seslendirme");await("Alt yazı")
                    key(KeyEvent.KEYCODE_BACK)
                    ready(player,queue[1].name)
                    gear();save("player-settings")
                    reportMissing()
                    val verdict=com.iptvplayer.app.data.AudioBadgeEvidence
                    val reportDeadline=SystemClock.elapsedRealtime()+2000
                    while(verdict.manualVerdict(targetContext,queue[1])!=verdict.MISSING&&SystemClock.elapsedRealtime()<reportDeadline)SystemClock.sleep(100)
                    save("report-result")
                    check(verdict.manualVerdict(targetContext,queue[1])==verdict.MISSING){"Local audio report not saved"}
                    val k=verdict.key(queue[1].url)
                    check(targetContext.getSharedPreferences("audio_badge_manual_382",0).getString(k,null)==verdict.MISSING)
                    check(verdict.manualVerdict(targetContext,queue[0])==null&&verdict.manualVerdict(targetContext,queue[2])==null){"Report affected neighbors"}
                    targetContext.getSharedPreferences("fixture_report382",0).edit().putString("key",k).commit()
                    ready(player,queue[1].name)
                }
                runOnMainSync{(playerField.get(player) as androidx.media3.exoplayer.ExoPlayer).seekTo(20_000)}
                SystemClock.sleep(800)
                val next=if(episode)"Sonraki bölüm"else"Sonraki film"
                if(tv){
                    // Reset controls focus via physical up/down, then speed -> audio -> gear -> real next.
                    key(KeyEvent.KEYCODE_DPAD_DOWN)
                    repeat(3){key(KeyEvent.KEYCODE_DPAD_RIGHT)}
                    key(KeyEvent.KEYCODE_DPAD_CENTER);if(!episode)key(KeyEvent.KEYCODE_DPAD_CENTER)
                }else{tap(next);if(!episode)tap(next)}
                ready(player,queue[2].name);save(if(episode)"series-last-edge"else"film-last-edge")
                edges(player,episode,true,false)
                @Suppress("UNCHECKED_CAST")
                val actual=channelsField.get(player) as List<Channel>
                check(actual.map{it.url}==queue.map{it.url}){"Player silently replaced/reordered actual queue"}
                val progress=com.iptvplayer.app.data.PlaylistStore(targetContext).watchedFraction(queue[1].url)
                check((progress?:0f)>0f){"Previous item's playback position was lost"}
                val prev=if(episode)"Önceki bölüm"else"Önceki film"
                if(tv){
                    key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_LEFT)
                    key(KeyEvent.KEYCODE_DPAD_CENTER);if(!episode)key(KeyEvent.KEYCODE_DPAD_CENTER)
                }else{tap(prev);if(!episode)tap(prev)}
                ready(player,queue[1].name)
                if(tv){
                    key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_LEFT)
                    key(KeyEvent.KEYCODE_DPAD_CENTER);if(!episode)key(KeyEvent.KEYCODE_DPAD_CENTER)
                }else{tap(prev);if(!episode)tap(prev)}
                ready(player,queue[0].name);save(if(episode)"series-first-edge"else"film-first-edge")
                edges(player,episode,false,true)
                runOnMainSync{player.finish()};waitForIdleSync();SystemClock.sleep(500)
            }
        }
        sendStatus(2,Bundle().apply{putString("stream","PLAYER382 PASSED: centered real controls, actual film/episode neighbors only, true edge hiding, same ordered queue, saved position, settings report only and local verdict.\n")})
    }
    private fun reportPersistence382(){
        val key=targetContext.getSharedPreferences("fixture_report382",0).getString("key",null)?:error("Missing fixture report identity")
        check(targetContext.getSharedPreferences("audio_badge_manual_382",0).getString(key,null)=="missing")
        com.iptvplayer.app.data.AudioBadgeEvidence.initialize(targetContext)
        check(com.iptvplayer.app.data.AudioBadgeEvidence.states.value[key]=="missing")
        sendStatus(2,Bundle().apply{putString("stream","REPORT382 PERSISTED after process restart.\n")})
    }

    override fun onStart() {
        try {
            if(posterQueue383){
                val start=SystemClock.elapsedRealtime()
                val done=kotlinx.coroutines.runBlocking{
                    (0 until 24).map{i->async(kotlinx.coroutines.Dispatchers.Default){
                        com.iptvplayer.app.ui.ArtworkRetryPolicy.load(listOf("fixture-$i")){kotlinx.coroutines.delay(5500);it}
                    }}.map{it.await()}
                }
                check(done.all{it!=null}&&SystemClock.elapsedRealtime()-start>=30_000){"Queued visible art expired before real network attempt"}
                finish(Activity.RESULT_OK,Bundle().apply{putString("stream","POSTER383 QUEUE PASSED: 24 requests, only 4 concurrent, queued beyond 30s, all completed.\n")});return
            }
            if(player382){testPlayer382();finish(Activity.RESULT_OK,Bundle().apply{putString("stream","PLAYER382 ALL GATES PASSED.\n")});return}
            if(reportPersist382){reportPersistence382();finish(Activity.RESULT_OK,Bundle().apply{putString("stream","REPORT382 RESTART PASSED.\n")});return}
            if(official386){testOfficial386();finish(Activity.RESULT_OK,Bundle().apply{putString("stream","OFFICIAL386 NATIVE GATE PASSED.\n")});return}
            if(seed382){seedRollback382();finish(Activity.RESULT_OK,Bundle().apply{putString("stream","SEED382 PASSED.\n")});return}
            if(rollback382){testRollback382();finish(Activity.RESULT_OK,Bundle().apply{putString("stream","RESTORE382 PASSED.\n")});return}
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

