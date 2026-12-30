package com.iptvplayer.app
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import com.fk.presence.FkPresenceAndroid
import com.google.firebase.FirebaseApp
class FkPresenceConfigFreeProbe:Instrumentation(){
 override fun onCreate(args:Bundle?){super.onCreate(args);start()}
 override fun onStart(){
  val out=Bundle()
  try{
   check(targetContext.packageName=="com.fatihkoc.ftvtest")
   check(targetContext.assets.list("")!!.contains("fk-presence-test.json"))
   val a=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
   try{
    runOnMainSync{FkPresenceAndroid.install(a,"ftv");FkPresenceAndroid.foreground(true)}
    check(FkPresenceAndroid.available());check(!targetContext.getSharedPreferences("fk_presence_v1",0).getBoolean("consent",false))
    check(FirebaseApp.getApps(targetContext).none{it.name=="fkPresence"})
    runOnMainSync{FkPresenceAndroid.foreground(false);FkPresenceAndroid.foreground(true)}
    check(FirebaseApp.getApps(targetContext).none{it.name=="fkPresence"})
   }finally{runOnMainSync{a.finish()}}
   out.putString("result","PASS: FTV configured consent-off no metrics SDK initialization");finish(Activity.RESULT_OK,out)
  }catch(e:Throwable){out.putString("result","FAIL: presence gate");finish(Activity.RESULT_CANCELED,out)}
 }
}
