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
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.MutableState
import androidx.lifecycle.ViewModelProvider
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.ui.MainViewModel
import com.iptvplayer.app.ui.NoPoster
import com.iptvplayer.app.ui.TvFocus
import java.io.File

/** Android-test APK only. Never bundles a stream, real playlist, or catalog into F TV. */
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

    private data class Focus(val bounds: Rect, val label: String)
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
    private fun scene(): Scene {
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

    private fun focusedBounds(): Rect? {
        val node = uiAutomation.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return null
        if (!node.isFocused || node.packageName?.toString() != targetContext.packageName) return null
        return Rect().also(node::getBoundsInScreen).takeUnless { it.isEmpty }
    }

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
            sendStatus(2, Bundle().apply { putString("stream", "$transition; ${diagnostics().substringBefore(" history=")}\n") })
        }
    }

    override fun onStart() {
        try {
            check(targetContext.packageManager.hasSystemFeature("android.software.leanback"))
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            runningActivity = activity
            catalog(activity)
            until { it.labels.any { label -> label.contains("Oynat") } && it.focus != null }
            val heroLabel = { state: Scene -> state.labels.any { it == "Oynat" } }
            repeat(3) {
                var state = scene()
                val deep = linkedSetOf<String>()
                var horizontalVerified = false
                repeat(10) {
                    state = key(KeyEvent.KEYCODE_DPAD_DOWN)
                    state.labels.filterTo(deep) { it.startsWith("Fixture Sıra ") }
                    val lower = card(state)
                    val adjacentVisible = lower != null && state.filmLabels.any { (bounds, label) ->
                        !bounds.isEmpty && fixtureCardPattern.findAll(label).any { match ->
                            match.groupValues[1].toInt() == lower.row && match.groupValues[2].toInt() == lower.item + 1
                        }
                    }
                    if (!horizontalVerified && !heroLabel(state) && lower != null && adjacentVisible) {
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
            finish(Activity.RESULT_OK, Bundle().apply {
                putString("stream", "Populated TV navigation passed: three deep-row/recycled-hero cycles with horizontal navigation.\nAsynchronous bad poster removed; exact surviving neighbors remained navigable.\nRapid mixed keys did not lock focus; UP recovered the hero.\n")
            })
        } catch (error: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error)) })
        }
    }
}
