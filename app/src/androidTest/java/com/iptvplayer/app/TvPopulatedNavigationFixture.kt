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
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.ui.MainViewModel
import com.iptvplayer.app.ui.NoPoster
import com.iptvplayer.app.ui.TvFocus
import java.io.File

/** Android-test APK only. Never bundles a stream, real playlist, or catalog into F TV. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class TvPopulatedNavigationFixture : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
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
        val poster = artwork("synthetic-focus-poster.png", 144, 216)
        val backdrop = artwork("synthetic-focus-backdrop.png", 256, 144)
        val items = List(8) { row ->
            val group = "Fixture Sıra ${row + 1}"
            group to List(12) { index ->
                Channel(
                    name = "Fixture Film ${row + 1}-${index + 1}",
                    url = "https://fixture.invalid/movie/${row + 1}/${index + 1}.mp4",
                    logo = poster, backdrop = backdrop, group = group, genres = listOf(group),
                    kind = "movie", year = 2025, score = 8.1, votes = 40_000
                )
            }
        }
        runOnMainSync {
            val vm = ViewModelProvider(activity)[MainViewModel::class.java]
            MainViewModel::class.java.getDeclaredField("homeSnapshotShown").apply { isAccessible = true }.setBoolean(vm, true)
            state<List<Channel>>(vm, "allFilms").value = items.flatMap { it.second }
            state<List<Channel>>(vm, "topFilms").value = items.first().second
            state<List<Channel>>(vm, "homeFilms").value = items.first().second
            state<List<Pair<String,List<Channel>>>>(vm, "homeGenresState").value = items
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

    private fun testLargeCategoryGrid(activity: MainActivity) {
        // Same openAll route used by the category/Tümü buttons, with the populated
        // 96-title synthetic catalog (no accounts, network streams, or real IPTV).
        runOnMainSync {
            val vm = ViewModelProvider(activity)[MainViewModel::class.java]
            val series = vm.allFilms.mapIndexed { index, film ->
                film.copy(name = film.name.replace("Fixture Film", "Fixture Dizi"),
                    url = "archive-series://fixture/$index", kind = "series")
            }
            check(series.size >= 32 && series.all { it.isSeries && it.isVod })
            vm.openAll("Fixture Dizileri", series, inTab = com.iptvplayer.app.ui.Tab.SERIES)
        }
        val deadline = SystemClock.elapsedRealtime() + 5000L
        var view = gridScene()
        while (view.visible.size < 24 && SystemClock.elapsedRealtime() < deadline) {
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
        // Capture physical rendering before selecting or scrolling a card.
        screenshotEvidence("category-8x3", scene())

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
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
        waitIndex(16)
        sendStatus(2, Bundle().apply { putString("stream", "TV category grid verified: 8 columns, 3 fully visible rows, fourth row initially hidden; hardware D-pad scrolled to item 24 and returned.\n") })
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
            File(targetContext.cacheDir, "ftv-fixture-$name.png").outputStream().use {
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

    private fun testHttpPolicy() {
        val xtream = com.iptvplayer.app.data.XtreamSource
        // Personal 350 accepts both explicit HTTP and HTTPS. Keep the original
        // encoding and verify the saved account schema with synthetic values.
        val secure = xtream.encode("https://fixture.invalid", "fixture-user", "fixture password")
        check(xtream.decode(secure).server == "https://fixture.invalid")
        check(xtream.decode(secure).pass == "fixture password")
        java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            val base = "http://127.0.0.1:${server.localPort}"
            val source = xtream.encode(base, "fixture-user", "fixture password")
            check(xtream.decode(source).server == base)
            check(xtream.decode(source).pass == "fixture password")
            val requests = java.util.concurrent.atomic.AtomicInteger(0)
            val worker = Thread {
                while (!server.isClosed) {
                    try {
                        server.accept().use { socket ->
                            val input = socket.getInputStream().bufferedReader()
                            val line = input.readLine() ?: ""
                            while (!input.readLine().isNullOrEmpty()) { }
                            requests.incrementAndGet()
                            val body = when {
                                !line.contains("action=") -> """{"user_info":{"auth":1}}"""
                                line.contains("get_live_streams") -> """[{"stream_id":"1","name":"Synthetic Fixture","category_id":"1"}]"""
                                else -> "[]"
                            }
                            val bytes = body.toByteArray(Charsets.UTF_8)
                            socket.getOutputStream().apply {
                                write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                write(bytes)
                                flush()
                            }
                        }
                    } catch (_: java.net.SocketException) { break }
                }
            }.apply { isDaemon = true; start() }
            try {
                val m3u = xtream.buildM3u(source)
                check(m3u.contains("Synthetic Fixture") && m3u.contains(base + "/live/"))
                check(requests.get() >= 7) { "Synthetic Xtream endpoints were not queried" }
            } finally {
                server.close()
                worker.join(2000)

            }
        }
        sendStatus(2, Bundle().apply { putString("stream", "Personal HTTP and HTTPS account encoding; synthetic local HTTP Xtream authentication and catalog passed.\n") })
    }

    override fun onStart() {
        try {
            testHttpPolicy()
            check(targetContext.packageManager.hasSystemFeature("android.software.leanback"))
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            runningActivity = activity
            catalog(activity)
            until { it.labels.any { label -> label.contains("Oynat") } && it.focus != null }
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
                            check("Tümü" in state.labels && "TOP 1000" in state.labels) { "Horizontal TOP 1000 / Tümü labels missing" }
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
                    url = "https://fixture.invalid/movie/${rejected.row}/${rejected.item}.mp4", kind = "movie"),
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
            testLargeCategoryGrid(activity)
            finish(Activity.RESULT_OK, Bundle().apply {
                putString("stream", "Populated TV navigation passed: three deep-row/recycled-hero cycles with horizontal navigation.\nAsynchronous bad poster removed; exact surviving neighbors remained navigable.\nRapid mixed keys did not lock focus; UP recovered the hero.\nReal CENTER opened exact selected card; BACK closed details and recovered remote focus.\nRendered white focus outlines verified in TOP1000 and deep genre.\nNative accessibility mismatches against real Compose focus: $staleAccessibilitySamples (separate signal).\n")
            })
        } catch (error: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error)) })
        }
    }
}

