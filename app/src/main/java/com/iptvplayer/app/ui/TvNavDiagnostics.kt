package com.iptvplayer.app.ui

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.iptvplayer.app.Reporter

/** Explicit, bounded and content-free diagnostics. Never send without a user action. */
object TvNavDiagnostics {
    private val events = ArrayDeque<String>()
    var enabled by mutableStateOf(false)
        private set
    fun start() {
        events.clear(); enabled = true
    }
    fun record(tab: String, action: String, row: Int, offset: Int, target: Int, hero: Boolean) {
        if (!enabled) return
        val record = "tab=$tab action=$action row=$row offset=$offset target=$target hero=$hero"
        if (events.size >= 80) events.removeFirst()
        events.addLast(record)
        Log.i("FTV-TV-NAV", record)
    }
    fun snapshot(): List<String> = events.toList()
    fun stopAndSend(context: Context) {
        if (!enabled) return
        enabled = false
        val trace = events.joinToString("\n")
        events.clear()
        Reporter.report(context, "tv-odak", "FTV-TV-NAV\n$trace")
    }
}
