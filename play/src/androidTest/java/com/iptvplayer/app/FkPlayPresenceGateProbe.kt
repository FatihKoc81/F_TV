package com.iptvplayer.app
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import com.fk.playpresence.FkPlayPresence
import com.google.firebase.FirebaseApp
class FkPlayPresenceGateProbe:Instrumentation(){
 override fun onCreate(args:Bundle?){super.onCreate(args);start()}
 override fun onStart(){
  val out=Bundle()
  try{
   check(targetContext.packageName=="com.fatihkoc.ftvplayer")
   check(targetContext.assets.list("")!!.contains("fk-play-presence.json"))
   val a=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
   try{
    runOnMainSync{FkPlayPresence.install(a,"ftv","com.fatihkoc.ftvplayer");FkPlayPresence.foreground(true)}
    check(!FkPlayPresence.available());check(!targetContext.getSharedPreferences("fk_play_presence_v1",0).getBoolean("consent",false))
    check(FirebaseApp.getApps(targetContext).none{it.name=="FkPlayPresence"})
   }finally{runOnMainSync{a.finish()}}
   out.putString("result","PASS configured Play package sideload fails closed, no named Firebase");finish(Activity.RESULT_OK,out)
  }catch(e:Throwable){out.putString("result","FAIL presence gate");finish(Activity.RESULT_CANCELED,out)}
 }
}
