package com.iptvplayer.app.update
import android.content.Context
import com.iptvplayer.app.BuildConfig
import java.io.File
data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String, val sizeBytes: Long)
@Suppress("UNUSED_PARAMETER")
object Updater {
    val currentName: String get() = BuildConfig.VERSION_NAME
    val currentVersion: Int get() = BuildConfig.VERSION_CODE
    var customRepo: String = ""
    var onError: ((String) -> Unit)? = null
    fun check(): UpdateInfo? = null
    fun canInstall(context: Context): Boolean = false
    fun openInstallPermission(context: Context) = Unit
    fun download(context: Context, info: UpdateInfo, progress: (Float) -> Unit): File = error("Google Play güncellemesi")
    fun install(context: Context, apk: File) = Unit
}
