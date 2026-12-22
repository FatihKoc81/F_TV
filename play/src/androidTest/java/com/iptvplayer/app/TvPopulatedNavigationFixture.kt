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
        val art = File(targetContext.cacheDir, "synthetic-focus-fixture.png")
        Bitmap.createBitmap(256, 144, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(88, 20, 33))
            art.outputStream().use { check(compress(Bitmap.CompressFormat.PNG, 100, it)) }
            recycle()
        }
        val image = android.net.Uri.fromFile(art).toString()
        val items = List(8) { row ->
            val group = "Fixture Sıra ${row + 1}"
            group to List(12) { index ->
                Channel(
                    name = "Fixture Film ${row + 1}-${index + 1}",
                    url = "https://fixture.invalid/movie/${row + 1}/${index + 1}.mp4",
                    logo = image, backdrop = image, group = group, genres = listOf(group),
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
    private data class Scene(val focus: Focus?, val labels: Set<String>, val playButtons: List<Rect> = emptyList()) {
        fun heroFocused() = focus?.let { f -> f.label.contains("Oynat") || playButtons.any { Rect.intersects(it, f.bounds) } } == true
    }
    private fun scene(): Scene {
        val root = uiAutomation.rootInActiveWindow ?: return Scene(null, emptySet())
        val labels = linkedSetOf<String>()
        var focus: Focus? = null
        val playButtons = mutableListOf<Rect>()
        fun walk(n: AccessibilityNodeInfo): List<String> {
            val own = listOfNotNull(n.text?.toString(), n.contentDescription?.toString())
            labels += own
            if ("Oynat" in own) playButtons += Rect().also(n::getBoundsInScreen)
            val descendants = (0 until n.childCount).flatMap { i -> n.getChild(i)?.let(::walk).orEmpty() }
            if (n.isFocused && n.packageName?.toString() == targetContext.packageName) {
                val bounds = Rect().also(n::getBoundsInScreen)
                if (!bounds.isEmpty) focus = Focus(bounds, (own + descendants).joinToString(" "))
            }
            return own + descendants
        }
        walk(root)
        return Scene(focus, labels, playButtons)
    }

    private fun until(check: (Scene) -> Boolean): Scene {
        val deadline = SystemClock.elapsedRealtime() + 5000L
        var result = scene()
        while (!check(result) && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(125)
            result = scene()
        }
        kotlin.check(check(result)) { "TV scene did not settle; focused=${result.focus}; labels=${result.labels.take(20)}" }
        return result
    }

    private fun key(code: Int): Scene {
        sendKeyDownUpSync(code)
        SystemClock.sleep(280)
        return until { it.focus != null }
    }

    override fun onStart() {
        try {
            check(targetContext.packageManager.hasSystemFeature("android.software.leanback"))
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            catalog(activity)
            until { it.labels.any { label -> label.contains("Oynat") } && it.focus != null }
            val heroLabel = { state: Scene -> state.labels.any { it == "Oynat" } }
            repeat(3) {
                var state = scene()
                val deep = linkedSetOf<String>()
                repeat(10) {
                    state = key(KeyEvent.KEYCODE_DPAD_DOWN)
                    state.labels.filterTo(deep) { it.startsWith("Fixture Sıra ") }
                }
                check(deep.size >= 4 && !heroLabel(state)) { "Did not scroll past recycled hero; rows=$deep" }
                val lower = requireNotNull(state.focus)
                val right = requireNotNull(key(KeyEvent.KEYCODE_DPAD_RIGHT).focus)
                check(right != lower && right.bounds.left > lower.bounds.left) { "RIGHT did not move among populated cards" }
                val left = requireNotNull(key(KeyEvent.KEYCODE_DPAD_LEFT).focus)
                check(left != right && left.bounds.left < right.bounds.left) { "LEFT did not move among populated cards" }
                repeat(12) {
                    if (!heroLabel(state) || !state.heroFocused())
                        state = key(KeyEvent.KEYCODE_DPAD_UP)
                }
                check(heroLabel(state) && state.heroFocused()) { "UP did not recover hero focus" }
            }
            finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "Populated TV navigation passed: three deep-row/recycled-hero cycles with horizontal navigation.\n") })
        } catch (error: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error)) })
        }
    }
}
