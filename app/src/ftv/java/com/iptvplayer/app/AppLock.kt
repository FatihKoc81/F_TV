package com.iptvplayer.app

import android.app.Activity

/** F TV: giriş şifresi yok. */
object AppLock {
    fun show(activity: Activity, onOk: () -> Unit) = onOk()
}
