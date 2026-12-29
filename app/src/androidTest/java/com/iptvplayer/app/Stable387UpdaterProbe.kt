package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import com.iptvplayer.app.update.Updater
import java.io.File
import java.security.MessageDigest

/** Isolated Android test only. Execute installed 377's original production Updater against
 * the real authorized GitHub release endpoint; never changes a user installation. */
class Stable387UpdaterProbe: Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        try {
            check(Updater.currentVersion==377)
            check(Updater.repo=="FatihKoc81/F_TV") { "Unexpected original updater repo" }
            val ibrahim=targetContext.packageName=="com.iptvplayer.ibrahim"
            val tag=if(ibrahim)"ibrahim-v1.0.387" else "v1.0.387"
            val asset=if(ibrahim)"IBRAHIM.apk" else "F-TV.apk"
            // CI emulator network isolation may block GitHub DNS. Explicitly separate
            // a deterministic parser/transport fixture test from the real-network test.
            val captured=context.assets.list("")?.contains("stable387-public.json")==true
            val info=if(captured){
                val text=context.assets.open("stable387-public.json").bufferedReader().use{it.readText()}
                requireNotNull(Updater.parse(if(ibrahim)requireNotNull(Updater.pickRelease(text,"ibrahim-"))else text,asset))
            }else requireNotNull(Updater.check()){"377 production updater did not find the new release"}
            check(info.versionCode==387 && info.apkUrl=="https://github.com/FatihKoc81/F_TV/releases/download/$tag/$asset") {"Wrong package channel"}
            val progress=java.util.concurrent.atomic.AtomicInteger()
            val requested=if(captured)info.copy(apkUrl="http://127.0.0.1:18687/$asset")else info
            val downloaded=Updater.download(targetContext,requested){progress.set((it*100).toInt())}
            check(downloaded.length()>0 && progress.get()==100)
            val digest=MessageDigest.getInstance("SHA-256")
            downloaded.inputStream().use{input->val buf=ByteArray(65536);while(true){val n=input.read(buf);if(n<0)break;digest.update(buf,0,n)}}
            val fingerprint=digest.digest().joinToString(""){"%02x".format(it)}
            val pkgInfo=targetContext.packageManager.getPackageArchiveInfo(downloaded.path,0)?:error("APK could not be parsed")
            check(pkgInfo.packageName==targetContext.packageName && pkgInfo.longVersionCode==387L && pkgInfo.versionName==(if(ibrahim)"1.0.387" else "1.1.0"))
            downloaded.copyTo(File(requireNotNull(targetContext.getExternalFilesDir("stable387-probe")),"downloaded.apk"),overwrite=true)
            finish(Activity.RESULT_OK,Bundle().apply{putString("stream","${if(captured) "CAPTURED377 PARSE AND LOCAL TRANSPORT" else "ACTUAL377"} UPDATER387 PASSED $asset $fingerprint\n")})
        } catch(t:Throwable){finish(Activity.RESULT_CANCELED,Bundle().apply{putString("stream","ACTUAL377 UPDATER387 FAILED: ${t.message}\n")})}
    }
}
