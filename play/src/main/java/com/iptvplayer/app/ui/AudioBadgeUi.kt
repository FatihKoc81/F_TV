package com.iptvplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.iptvplayer.app.data.AudioBadgeEvidence
import com.iptvplayer.app.data.Channel

/** Annotation only: no card size, source language, order, or focus change. */
@Composable
internal fun BoxScope.NoTurkishAudioBadge(c:Channel,extraEnd:Int=0){
    if(c.isSeries||!c.isVod)return
    val states by AudioBadgeEvidence.states.collectAsState()
    val key=remember(c.url){AudioBadgeEvidence.key(c.url)}
    if(states[key]!=AudioBadgeEvidence.MISSING)return
    Text("TR×",color=Color.White,fontSize=8.sp,lineHeight=9.sp,fontWeight=FontWeight.Bold,
        modifier=Modifier.align(Alignment.TopEnd).padding(top=4.dp,end=(4+extraEnd).dp)
            .testTag("ftv_no_tr_"+key.take(12)).semantics{contentDescription="Türkçe ses desteği yok"}
            .clip(RoundedCornerShape(3.dp)).background(Color(0xFF414145)).padding(horizontal=3.dp,vertical=1.dp))
}

