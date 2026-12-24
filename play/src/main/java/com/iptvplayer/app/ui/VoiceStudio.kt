package com.iptvplayer.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.iptvplayer.app.data.VoiceProfile
import com.iptvplayer.app.data.VoiceSample
import com.iptvplayer.app.data.WavRecorder
import kotlinx.coroutines.delay
import java.io.File

private enum class RecState { Idle, Recording, Recorded }

private val Good = Color(0xFF22C55E)
private val Warn = Color(0xFFF59E0B)
private val Bad = Color(0xFFEF4444)
private fun scoreColor(s: Int) = when { s >= 75 -> Good; s >= 50 -> Warn; else -> Bad }

/** Kendi sesini kaydedip F-STUDIO sunucusuna gönderdiğin ekran. */
@Composable
fun VoiceStudioScreen(vm: MainViewModel, openSettings: () -> Unit) {
    BackHandler { vm.showStudio = false }
    Column(Modifier.fillMaxSize().background(BackgroundGradient)) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.showStudio = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
            Column(Modifier.weight(1f)) {
                Text("Ses Stüdyosu", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(vm.studioProfile?.let { "${it.name} · ${it.samples.size} kayıt · ${"%.1f".format(it.minutes)} dk" } ?: "Sesini kaydet, dublajda kullan",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            if (vm.studioConnected) IconButton(onClick = { vm.loadStudio() }) { Icon(Icons.Default.Refresh, "Yenile", tint = Muted) }
            if (vm.dubConfig.hasKaggle && vm.studioProfile != null) TextButton(onClick = { vm.stopServer() }) { Text("Sunucuyu kapat", color = Muted) }
        }
        if (vm.studioBusy) LinearProgressIndicator(Modifier.fillMaxWidth())

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                vm.studioError?.let {
                    Text("⚠️ $it", color = Bad, modifier = Modifier.padding(vertical = 8.dp))
                }
                vm.studioProgress?.let {
                    Text("⏳ $it", color = Muted, modifier = Modifier.padding(vertical = 8.dp))
                }
                val profile = vm.studioProfile
                when {
                    !vm.studioConnected -> NotConnected(openSettings)
                    profile == null && vm.studioVoices != null -> ChooseOrCreate(vm)
                    profile == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        if (vm.studioBusy) CircularProgressIndicator() else TextButton(onClick = { vm.loadStudio() }) { Text("Tekrar dene") }
                    }
                    else -> Recorder(vm, profile)
                }
            }
        }
    }
}

@Composable
private fun NotConnected(openSettings: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🎙", fontSize = 48.sp)
        Spacer(Modifier.height(12.dp))
        Text("Önce dublaj sunucusuna bağlan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("⚙ Ayarlar → Dublaj ve Ses: Kaggle kullanıcı adını ve API anahtarını gir. Sunucu senin Kaggle hesabında açılır.",
            color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Button(onClick = openSettings) { Text("Bağlantı ayarları") }
    }
}

@Composable
private fun ChooseOrCreate(vm: MainViewModel) {
    var name by remember { mutableStateOf("Benim Sesim") }
    var consent by remember { mutableStateOf(false) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
        val voices = vm.studioVoices.orEmpty()
        if (voices.isNotEmpty()) {
            item { Text("Kayıtlı sesler", fontWeight = FontWeight.SemiBold) }
            items(voices) { v ->
                Row(
                    Modifier.fillMaxWidth().tvCard { vm.chooseVoice(v.slug) }.background(SurfaceColor).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(v.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text("Seç ›", color = Accent1)
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        item { Text("Yeni ses profili", fontWeight = FontWeight.SemiBold) }
        item {
            OutlinedTextField(name, { name = it }, label = { Text("Profil adı") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().tvCard(outline = false) { consent = !consent }) {
                Checkbox(consent, { consent = it })
                Text("Bu ses bana ait ya da sahibinden izin aldım.")
            }
        }
        item {
            Button(onClick = { vm.createVoice(name.trim()) }, enabled = consent && name.isNotBlank() && !vm.studioBusy,
                modifier = Modifier.fillMaxWidth()) { Text("Oluştur ve kayda başla") }
        }
    }
}

@Composable
private fun Recorder(vm: MainViewModel, profile: VoiceProfile) {
    val context = LocalContext.current
    val file = remember { File(context.cacheDir, "kayit.wav") }
    var state by remember { mutableStateOf(RecState.Idle) }
    var recorder by remember { mutableStateOf<WavRecorder?>(null) }
    var level by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var clipped by remember { mutableStateOf(false) }
    var scriptIndex by remember { mutableIntStateOf(0) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingId by remember { mutableStateOf<String?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }
    var lastAdded by remember { mutableStateOf<VoiceSample?>(null) }

    fun stopPlayer() {
        player?.runCatching { stop(); release() }
        player = null
        playingId = null
    }

    fun play(uri: Uri, id: String, headers: Map<String, String>? = null) {
        stopPlayer()
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(context, uri, headers)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { stopPlayer() }
                prepareAsync()
            }
            playingId = id
        }.onFailure { localError = "Çalınamadı: ${it.message}" }
    }

    fun startRec() {
        stopPlayer()
        localError = null
        lastAdded = null
        try {
            val r = WavRecorder(file)
            r.start()
            recorder = r
            state = RecState.Recording
        } catch (e: Exception) {
            localError = e.message
        }
    }

    fun stopRec() {
        recorder?.stop()
        clipped = recorder?.clipping == true
        elapsed = recorder?.durationMs ?: 0
        recorder = null
        state = RecState.Recorded
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRec() else localError = "Mikrofon izni verilmedi."
    }

    LaunchedEffect(state) {
        while (state == RecState.Recording) {
            recorder?.let { level = it.level; elapsed = it.durationMs }
            if (elapsed >= 60_000) stopRec()
            delay(50)
        }
    }
    DisposableEffect(Unit) { onDispose { recorder?.stop(); stopPlayer() } }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.importSample(uri) { lastAdded = vm.studioProfile?.added }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
        // İlerleme
        item {
            val goal = 3
            val n = profile.samples.count { it.score >= 50 }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SurfaceColor).padding(14.dp)) {
                Text(
                    if (n >= goal) "✅ Sesin dublaja hazır. İstersen daha fazla kayıt ekleyebilirsin."
                    else "Hedef: farklı metinlerle en az $goal iyi kayıt ($n/$goal)",
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { (n / goal.toFloat()).coerceAtMost(1f) },
                    modifier = Modifier.fillMaxWidth().clip(CircleShape), color = Good)
            }
        }

        // Okuma metni
        item {
            val (title, text) = READING_SCRIPTS[scriptIndex % READING_SCRIPTS.size]
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF1E1B4B), Color(0xFF172033))))
                    .border(1.dp, Accent2.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📖  Oku: $title", color = Accent1, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${scriptIndex % READING_SCRIPTS.size + 1}/${READING_SCRIPTS.size}", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                Text(text, fontSize = 20.sp, lineHeight = 30.sp)
                Spacer(Modifier.height(10.dp))
                Row {
                    TextButton(onClick = { scriptIndex = (scriptIndex - 1 + READING_SCRIPTS.size) % READING_SCRIPTS.size },
                        enabled = state != RecState.Recording) { Text("‹ Önceki") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { scriptIndex++ }, enabled = state != RecState.Recording) { Text("Sonraki metin ›") }
                }
            }
        }

        // Kayıt düğmesi
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val pulse by animateFloatAsState(if (state == RecState.Recording) 1f + level * 0.35f else 1f, label = "pulse")
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(140.dp)) {
                    if (state == RecState.Recording) {
                        Box(Modifier.size((96 * pulse).dp).clip(CircleShape).background(Bad.copy(alpha = 0.25f)))
                    }
                    Box(
                        Modifier.size(96.dp).tvCard(shape = CircleShape) {
                            when (state) {
                                RecState.Recording -> stopRec()
                                else -> if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRec()
                                else permission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }.clip(CircleShape).background(Brush.linearGradient(listOf(Bad, Color(0xFFDB2777)))),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state == RecState.Recording) Box(Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).background(Color.White))
                        else Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White))
                    }
                }
                val sec = elapsed / 1000
                Text(
                    when (state) {
                        RecState.Idle -> "Kayda başlamak için dokun"
                        RecState.Recording -> "Kaydediliyor  0:%02d  ·  bitirmek için dokun".format(sec)
                        RecState.Recorded -> "Kayıt: %d sn".format(sec)
                    },
                    color = if (state == RecState.Recording) Bad else Muted,
                )
                if (state == RecState.Recording) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { level }, modifier = Modifier.fillMaxWidth(0.7f).height(8.dp).clip(CircleShape),
                        color = if (level > 0.95f) Bad else if (level > 0.25f) Good else Warn)
                    Text(
                        when {
                            level > 0.95f -> "Çok yüksek! Mikrofondan biraz uzaklaş."
                            level < 0.05f -> "Ses çok düşük, biraz daha yakın konuş."
                            else -> "Ses seviyesi iyi"
                        },
                        style = MaterialTheme.typography.bodySmall, color = Muted,
                    )
                }
                if (state == RecState.Recorded) {
                    Spacer(Modifier.height(10.dp))
                    if (elapsed < 8000) Text("Kayıt çok kısa; en az 10-15 sn oku.", color = Warn, style = MaterialTheme.typography.bodySmall)
                    if (clipped) Text("Kayıtta patlama (aşırı yüksek ses) var; biraz uzaktan tekrar dene.", color = Warn, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = {
                            if (playingId == "local") stopPlayer() else play(Uri.fromFile(file), "local")
                        }) { Text(if (playingId == "local") "■ Durdur" else "▶ Dinle") }
                        OutlinedButton(onClick = { stopPlayer(); state = RecState.Idle }) { Text("Tekrar") }
                        Button(onClick = {
                            stopPlayer()
                            val title = READING_SCRIPTS[scriptIndex % READING_SCRIPTS.size].first
                            vm.uploadSample(file, title) {
                                lastAdded = vm.studioProfile?.added
                                state = RecState.Idle
                                scriptIndex++
                            }
                        }, enabled = !vm.studioBusy && elapsed >= 3000) { Text(if (vm.studioBusy) "Gönderiliyor…" else "Gönder") }
                    }
                }
                localError?.let { Text(it, color = Bad, modifier = Modifier.padding(top = 8.dp)) }
            }
        }

        // Son kaydın sonucu
        lastAdded?.let { s ->
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(scoreColor(s.score).copy(alpha = 0.12f))
                    .border(1.dp, scoreColor(s.score).copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(14.dp)) {
                    Text("Kalite puanı: ${s.score}/100", fontWeight = FontWeight.Bold, color = scoreColor(s.score))
                    if (s.warnings.isEmpty()) Text("Harika, sorun yok 👌")
                    s.warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        // Kayıtlar
        if (profile.samples.isNotEmpty()) {
            item { Text("Kayıtların", fontWeight = FontWeight.SemiBold) }
            items(profile.samples, key = { it.id }) { s ->
                val isRef = s.id == profile.referenceId
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceColor).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(scoreColor(s.score)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        Text((if (isRef) "⭐ " else "") + s.note.ifBlank { "Kayıt" }, fontWeight = FontWeight.Medium)
                        Text("${s.seconds.toInt()} sn · puan ${s.score}" + if (isRef) " · klon referansı" else "",
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    IconButton(onClick = {
                        if (playingId == s.id) stopPlayer()
                        else play(Uri.parse(vm.studioClient().sampleUrl(profile.slug, s.id)), s.id, mapOf("X-Api-Key" to vm.dubConfig.password))
                    }) { Icon(Icons.Default.PlayArrow, "Dinle", tint = if (playingId == s.id) Accent1 else Muted) }
                    if (!isRef) IconButton(onClick = { vm.makeReference(s.id) }) { Icon(Icons.Default.Star, "Referans yap", tint = Muted) }
                    IconButton(onClick = { vm.deleteSample(s.id) }) { Icon(Icons.Default.Delete, "Sil", tint = Muted) }
                }
            }
        }

        item {
            OutlinedButton(onClick = { pickFile.launch("audio/*") }, enabled = !vm.studioBusy && state != RecState.Recording,
                modifier = Modifier.fillMaxWidth()) { Text("📁 Telefondan ses dosyası ekle (wav, m4a, mp3)") }
        }

        item {
            Text(
                "İpuçları: Sessiz bir odada, telefondan 15-20 cm uzakta, sakin ve net konuş. Klima/fan kapalı olsun. " +
                    "Farklı metinler oku; ⭐ işaretli kayıt dublajda sesinin örneği olarak kullanılır.",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }
    }
}
