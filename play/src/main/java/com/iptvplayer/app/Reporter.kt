package com.iptvplayer.app
import android.content.Context
@Suppress("UNUSED_PARAMETER")
object Reporter {
    internal fun clean(text: String): String = ""
    fun report(context: Context, kind: String, text: String) = Unit
    fun flush(context: Context) = Unit
}
