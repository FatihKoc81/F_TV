package com.iptvplayer.app

import com.iptvplayer.app.data.Channel

/** F TV: kataloğa dokunmaz (İBRAHİM'in kendi Brand.kt'si app/src/ibrahim altında). */
object Brand {
    fun pinRows(rows: List<Pair<String, List<Channel>>>, @Suppress("UNUSED_PARAMETER") stream: List<Channel>) = rows
}
