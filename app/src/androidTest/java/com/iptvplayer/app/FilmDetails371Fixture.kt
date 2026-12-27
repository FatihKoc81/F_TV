package com.iptvplayer.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.MutableState
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.PlaylistStore
import com.iptvplayer.app.player.PlayerActivity
import com.iptvplayer.app.ui.MainViewModel
import com.iptvplayer.app.ui.NoPoster
import com.iptvplayer.app.ui.goodPosters
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File

/** Real Android screen and real loopback-only missing movie; no provider/media credentials or content. */
class FilmDetails371Fixture:Instrumentation(){
    private var persistOnly=false
    override fun onCreate(arguments:Bundle?){super.onCreate(arguments);persistOnly=arguments?.getString("persistOnly")=="1";start()}
    @Suppress("UNCHECKED_CAST") private fun <T> state(vm:MainViewModel,name:String)=MainViewModel::class.java.getDeclaredField(name+"\$delegate").apply{isAccessible=true}.get(vm) as MutableState<T>
    private fun nodes(n:AccessibilityNodeInfo?):List<AccessibilityNodeInfo> = if(n==null)emptyList()else listOf(n)+(0 until n.childCount).flatMap{nodes(n.getChild(it))}
    private fun await(label:String,timeout:Long=12000):AccessibilityNodeInfo{
        val deadline=SystemClock.elapsedRealtime()+timeout
        do{nodes(uiAutomation.rootInActiveWindow).firstOrNull{it.text?.toString()?.contains(label)==true||it.contentDescription?.toString()?.contains(label)==true}?.let{return it};SystemClock.sleep(150)}while(SystemClock.elapsedRealtime()<deadline)
        error("Missing fixture label: $label")
    }
    private fun screenshot(name:String,poster:Boolean=false){
        val bitmap=checkNotNull(uiAutomation.takeScreenshot())
        val out=File(requireNotNull(targetContext.getExternalFilesDir(null)), "ftv-evidence").apply { mkdirs() }.let { File(it, "ftv371-$name.png") }
        out.outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
        if(poster){
            val pixels=IntArray(bitmap.width*bitmap.height);bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
            // The original portrait has unique bright edge bands. Both must appear with nonzero area.
            val top=pixels.count{Color.red(it)>235&&Color.green(it)<35&&Color.blue(it)>205}
            val bottom=pixels.count{Color.green(it)>235&&Color.red(it)<35&&Color.blue(it)>205}
            check(top>100&&bottom>100){"Original portrait edge bands cropped: top=$top bottom=$bottom"}
        }
        bitmap.recycle()
    }
    private fun awaitPoster(){
        val deadline=SystemClock.elapsedRealtime()+20_000
        var failure:Throwable?=null
        do{try{screenshot("detail",true);return}catch(e:Throwable){failure=e;SystemClock.sleep(500)}}while(SystemClock.elapsedRealtime()<deadline)
        throw checkNotNull(failure)
    }
    override fun onStart(){
        try{
            // Bright edge stripes, no real movie/picture copyrighted content.
            val art=File(targetContext.cacheDir,"portrait371.png")
            Bitmap.createBitmap(240,360,Bitmap.Config.ARGB_8888).apply{
                eraseColor(Color.rgb(48,65,91))
                val canvas=android.graphics.Canvas(this);val paint=android.graphics.Paint()
                paint.color=Color.MAGENTA;canvas.drawRect(0f,0f,240f,35f,paint)
                paint.color=Color.CYAN;canvas.drawRect(0f,325f,240f,360f,paint)
                art.outputStream().use{check(compress(Bitmap.CompressFormat.PNG,100,it))};recycle()
            }
            val poster=android.net.Uri.fromFile(art).toString()
            val film=Channel("Türkçe Deneme Filmi","http://127.0.0.1:8099/movie/missing371.mp4",poster,"Fantastik",year=2022,kind="movie",score=8.0,originalName="Original Fixture",genres=listOf("Fantastik","Suç"),runtime=93,description="Türkçe deneme konu özeti. Gerçek film kullanılmıyor.",language="en")
            val survivor=film.copy(name="Kalan Deneme Filmi",url="http://127.0.0.1:8099/movie/survivor371.mp4",originalName="Other Fixture",year=2023)
            val activity=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            waitForIdleSync()
            lateinit var vm:MainViewModel
            runOnMainSync{vm=ViewModelProvider(activity)[MainViewModel::class.java]}
            runBlocking{withTimeout(90_000){while(true){var jobs=emptyList<Job>();runOnMainSync{jobs=requireNotNull(vm.viewModelScope.coroutineContext[Job]).children.toList();jobs.forEach{it.cancel()}};if(jobs.isEmpty())break;jobs.joinAll()}}}
            runOnMainSync{
                vm.message=null
                for(name in listOf("homeLive","homeMovieChannels","homeSeries","youtubeFilms","freeFilms","freeSeries","steamyFilms","allSeries"))state<List<Channel>>(vm,name).value=emptyList()
                state<Boolean>(vm,"composing").value=false
                state<Boolean>(vm,"catalogTimedOut").value=false
                MainViewModel::class.java.getDeclaredField("homeSnapshotShown").apply{isAccessible=true}.setBoolean(vm,true)
                state<List<Channel>>(vm,"allFilms").value=listOf(film,survivor)
                state<List<Channel>>(vm,"topFilms").value=listOf(film,survivor)
                state<List<Channel>>(vm,"homeFilms").value=listOf(film,survivor)
                state<List<Pair<String,List<Channel>>>>(vm,"homeGenresState").value=listOf("Fantastik" to listOf(film,survivor),"Suç" to listOf(survivor))
                state<Boolean>(vm,"browseLoading").value=false;state<Boolean>(vm,"catalogReady").value=true
                if(persistOnly){vm.details=null;vm.searchQuery="Türkçe Deneme";vm.searchOpen=true}
                else vm.showDetails(film)
            }
            if(persistOnly){
                check(NoPoster.playbackHidden(film)){"Failure did not persist across process restart"}
                check(!NoPoster.playbackHidden(survivor))
                await("Türkçe Deneme Filmi",18000)
                screenshot("search")
                check(PlaylistStore(targetContext).myList().any{it.url==film.url})
                finish(Activity.RESULT_OK,Bundle().apply{putString("stream","PASS persistent display filter after process restart; actual search result and saved favorite.\n")});return
            }
            // Stop the TV's already-established auto-play timer before inspecting the detail.
            SystemClock.sleep(700);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            await("Türkçe Deneme Filmi");await("Original Fixture")
            awaitPoster()
            runOnMainSync{vm.details=null;vm.toggleMyList(film);PlayerActivity.start(activity,listOf(film),0)}
            // Only local HTTP server returns 404. The actual player listener must persist exclusion.
            val deadline=SystemClock.elapsedRealtime()+50_000
            while(!NoPoster.playbackHidden(film)&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(200)
            check(NoPoster.playbackHidden(film)){"Actual terminal missing-file response did not hide film"}
            check(!NoPoster.playbackHidden(survivor))
            val failures=targetContext.getSharedPreferences("film_display_failures",android.content.Context.MODE_PRIVATE).getStringSet("hashes",emptySet()).orEmpty()
            check(failures.isNotEmpty()&&failures.none{it.contains("127.0.0.1")}){"Failure persistence must use hashes"}
            check(listOf(film,survivor).goodPosters()==listOf(survivor))
            screenshot("404")
            // Search's actual model retains the item even after error. Phone players
            // may rotate and recreate MainActivity; the separate process-restart pass
            // above asserts the real UI on a fresh Activity, not a stale fixture reference.
            runOnMainSync{vm.searchQuery="Türkçe Deneme";check(vm.searchResults().any{it.url==film.url})}
            if(targetContext.packageManager.hasSystemFeature("android.software.leanback")){
                sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                var mainVisible=false
                fun waitMain():Boolean{
                    val until=SystemClock.elapsedRealtime()+5000
                    while(SystemClock.elapsedRealtime()<until){
                        runOnMainSync{mainVisible=activity.hasWindowFocus()&&!activity.isFinishing}
                        if(mainVisible)return true
                        SystemClock.sleep(150)
                    }
                    return false
                }
                if(!waitMain()){
                    // On a TV the first BACK can dismiss the real Player overlay.
                    // Only if MainActivity did not resume, send the next real BACK.
                    sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    check(waitMain()){"MainActivity did not regain window focus after player BACK"}
                }
                runOnMainSync{vm.details=null;vm.searchQuery="Türkçe Deneme";vm.searchOpen=true}
                try{await("Türkçe Deneme Filmi",18000)}catch(e:Throwable){screenshot("search-missing");throw e}
                screenshot("search")
            }
            check(PlaylistStore(targetContext).myList().any{it.url==film.url})
            finish(Activity.RESULT_OK,Bundle().apply{putString("stream","PASS intact poster edges; local 404 excluded only failed film, persistent hash, remaining category and search/favorite retained.\n")})
        }catch(e:Throwable){finish(Activity.RESULT_CANCELED,Bundle().apply{putString("stream",android.util.Log.getStackTraceString(e))})}
    }
}
