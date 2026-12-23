package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import com.iptvplayer.app.data.PlaylistStore
import com.iptvplayer.app.data.XtreamSource
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Real signed 350 -> 356 emulator upgrade, with only invented account and playlist data. */
class PersonalUpgradeFixture : Instrumentation() {
    private var mode: String = ""
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        mode = arguments?.getString("mode").orEmpty()
        start()
    }

    private val id = "fixture-upgrade-only"
    private val url = "http://127.0.0.1:9/live/fixture/fixture/1.ts"
    private val m3u = "#EXTM3U\n#EXTINF:-1 group-title=\"Fixture\",Fixture channel\n$url\n"

    private fun version(): Int {
        @Suppress("DEPRECATION")
        return targetContext.packageManager.getPackageInfo(targetContext.packageName, 0).versionCode
    }

    override fun onStart() {
        try {
            check(targetContext.packageName == "com.iptvplayer.app")
            val prefs = targetContext.getSharedPreferences("iptv", Context.MODE_PRIVATE)
            val f = File(File(targetContext.filesDir, "playlists"), "$id.m3u")
            val source = XtreamSource.encode("http://127.0.0.1:9", "fixture-user", "fixture-pass")
            when (mode) {
                "seed350" -> {
                    check(version() == 350) { "Expected original 350 APK to be installed" }
                    check(f.parentFile!!.mkdirs() || f.parentFile!!.isDirectory)
                    f.writeText(m3u)
                    val entry = JSONArray().put(JSONObject().put("id", id).put("name", "Fixture migration list")
                        .put("source", source).put("updatedAt", 123456L).put("count", 1))
                    val member = JSONObject().put("n", "Fixture channel").put("u", url).put("g", "Fixture").put("k", "live")
                    check(prefs.edit().putString("playlists", entry.toString())
                        .putStringSet("favorites", setOf(url)).putString("recent", url)
                        .putString("my_list", JSONArray().put(member).toString())
                        .putBoolean("builtin_catalog", false).putBoolean("redirect_catalog", false).commit())
                    val pos = JSONObject().put(url, JSONArray().put(1234L).put(60000L).put(123456L))
                    check(targetContext.getSharedPreferences("watch_pos", Context.MODE_PRIVATE).edit()
                        .putString("watch_pos", pos.toString()).commit())
                    finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "Original signed 350 seeded with synthetic lists, Xtream, favorites, recent, My List and watch position.\n") })
                }
                "verify356" -> {
                    check(version() == 356) { "Expected personal 356 APK after in-place upgrade" }
                    val store = PlaylistStore(targetContext)
                    val saved = store.playlists().single { it.id == id }
                    check(saved.name == "Fixture migration list" && saved.channelCount == 1 && saved.updatedAt == 123456L)
                    val account = XtreamSource.decode(saved.source)
                    check(account.server == "http://127.0.0.1:9" && account.user == "fixture-user" && account.pass == "fixture-pass")
                    check(f.readText() == m3u && store.channelsNow(saved).single().url == url)
                    check(url in store.favorites() && url in store.recent())
                    check(store.myList().any { it.url == url })
                    check(store.resumePosition(url) == 1234L)
                    check(!store.builtInCatalog() && !store.redirectCatalog())
                    finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "SIGNED 350 -> 356 UPGRADE DATA PRESERVED: account, playlist file, favorites, recent, My List, position and catalog preferences.\n") })
                }
                "prepare356" -> {
                    check(version() == 356)
                    check(prefs.edit().putBoolean("builtin_catalog", false).putBoolean("redirect_catalog", false).commit())
                    finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "Clean synthetic D-pad test configuration ready.\n") })
                }
                else -> error("Expected seed350, verify356 or prepare356")
            }
        } catch (error: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", android.util.Log.getStackTraceString(error)) })
        }
    }
}
