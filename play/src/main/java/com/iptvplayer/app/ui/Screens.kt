package com.iptvplayer.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.iptvplayer.app.data.XtreamHttpsEndpoint
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.iptvplayer.app.data.ArchiveSource
import com.iptvplayer.app.update.Updater
import androidx.compose.material3.ButtonDefaults
import com.iptvplayer.app.data.Channel
import com.iptvplayer.app.data.TurkishBrowse
import com.iptvplayer.app.data.M3uParser
import androidx.compose.material3.Switch
import com.iptvplayer.app.data.DubConfig
import com.iptvplayer.app.data.Playlist
import com.iptvplayer.app.player.PlayerActivity


// ---------------------------------------------------------------- Listeler

const val SAMPLE_PLAYLIST = "https://iptv-org.github.io/iptv/countries/tr.m3u"

/** Marka logosu (film şeridi + oynat). */
@Composable
fun Logo(size: Int = 40) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(com.iptvplayer.app.R.drawable.logo),
        contentDescription = "Logo", modifier = Modifier.size(size.dp),
    )
}

/** TV üst menüsündeki yatay, "F TV" yazılı logo; genişliği görselin oranından gelir. */
@Composable
fun WideLogo(height: Int = 40) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(com.iptvplayer.app.R.drawable.logo_wide),
        contentDescription = "Logo", modifier = Modifier.height(height.dp),
    )
}


/** Güncelleme şeridi: tamamı tek düğme (dokun / OK = güncelle, basılı tut = yenilikler). */
@Composable
internal fun UpdateCard(version: String, notes: String, progress: Float?, onInstall: () -> Unit) {
    var showNotes by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .tvCard(shape = RoundedCornerShape(18.dp), onLongClick = { showNotes = !showNotes }) { if (progress == null) onInstall() }
            .background(Brush.horizontalGradient(listOf(Color(0xFF14532D), Color(0xFF0B2A20))))
            .border(1.dp, Color(0xFF22C55E).copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⬆️", fontSize = 20.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Yeni sürüm: v$version", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Text(if (showNotes) "Yenilikleri gizlemek için basılı tut" else "Yenilikler için basılı tut",
                    style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
            }
            if (progress == null) Text(
                "Güncelle", fontWeight = FontWeight.Bold, color = Color(0xFF052E16),
                modifier = Modifier.clip(CircleShape).background(Color(0xFF22C55E)).padding(horizontal = 18.dp, vertical = 9.dp),
            )
            else Text(if (progress >= 1f) "Kuruluyor…" else "%${(progress * 100).toInt()}", fontWeight = FontWeight.Bold, color = Color(0xFF86EFAC))
        }
        if (progress != null) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = Color(0xFF22C55E))
        }
        if (showNotes && notes.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(notes, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
internal fun ArchiveCard(icon: String, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.tvCard(onClick = onClick)
            .background(Brush.horizontalGradient(listOf(Accent2.copy(alpha = 0.28f), SurfaceColor)))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, fontSize = 26.sp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun LiveTvCard(@Suppress("UNUSED_PARAMETER") tr: com.iptvplayer.app.data.Country?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .tvCard(onClick = onClick)
            .background(Brush.horizontalGradient(listOf(Accent1.copy(alpha = 0.35f), Color(0xFF0EA5E9).copy(alpha = 0.12f))))
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Text("📺", fontSize = 24.sp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Canlı TV", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text("Tüm ülkeler · haber, spor, belgesel, çocuk…", style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("İzle ›", color = Accent1, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun DubCard(cfg: DubConfig, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .tvCard(onClick = onClick)
            .background(Brush.horizontalGradient(listOf(Accent2.copy(alpha = 0.35f), Accent1.copy(alpha = 0.18f))))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Text("🎙", fontSize = 22.sp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Kendi sesinle dublaj", fontWeight = FontWeight.SemiBold)
            Text(
                if (cfg.isComplete) "Hazır · Ses: ${cfg.voice} · Ses Stüdyosu" else "Filmleri kendi sesinle Türkçe izle · Ayarla",
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.clip(CircleShape).background(if (cfg.isComplete) Color(0xFF22C55E).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.12f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) { Text(if (cfg.isComplete) "Bağlı" else "Kur", style = MaterialTheme.typography.labelMedium) }
    }
}


@Composable
internal fun PlaylistRow(p: Playlist, onOpen: () -> Unit, onRefresh: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().tvCard(onLongClick = { menu = true }, onClick = onOpen)
            .background(MaterialTheme.colorScheme.surface).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(AccentGradient),
            contentAlignment = Alignment.Center,
        ) { Text(p.name.take(1).uppercase(java.util.Locale.forLanguageTag("tr")), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.White) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val date = DateFormat.getDateFormat(context).format(p.updatedAt)
            Text("${p.channelCount} kanal · $date", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Text("›", color = Muted, fontSize = 22.sp)
    }
    if (menu) {
        AlertDialog(
            onDismissRequest = { menu = false },
            title = { Text(p.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { menu = false; onOpen() }, modifier = Modifier.fillMaxWidth()) { Text("Aç") }
                    OutlinedButton(onClick = { menu = false; onRefresh() }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Listeyi yenile")
                    }
                    OutlinedButton(onClick = { menu = false; onDelete() }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Delete, null); Spacer(Modifier.width(8.dp)); Text("Sil")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menu = false }) { Text("Kapat") } },
        )
    }
}

/** HTTP ile giriş açıkça seçilir: uyarı adres yazılınca görünür, düğmenin adı da değişir. */
private const val HTTP_NOTICE = "HTTP bağlantısı şifrelenmez: kullanıcı adın, şifren ve izlediklerin ağdaki başkalarınca görülebilir. Sağlayıcın HTTPS veriyorsa adresi https:// ile yaz."

@Composable
internal fun AddPlaylistDialog(onDismiss: () -> Unit, startXtream: Boolean = true, onAdd: (String, String) -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var xtream by remember { mutableStateOf(startXtream) }
    var server by remember { mutableStateOf("") }
    var xuser by remember { mutableStateOf("") }
    var xpass by remember { mutableStateOf("") }
    var checkedServer by remember { mutableStateOf<String?>(null) }
    var checkedInput by remember { mutableStateOf<String?>(null) }
    var requiresExplicitHttpsApproval by remember { mutableStateOf(false) }
    var preflightInput by remember { mutableStateOf<String?>(null) }
    var verifiedHelp by remember { mutableStateOf<String?>(null) }
    // Başında protokol olmayan adres http sayılır (F TV 1.0.367 ile aynı); uyarı ve düğme yine görünür
    val address = server.trim().let { if (it.isEmpty() || "://" in it || "https://".startsWith(it, true) || "http://".startsWith(it, true)) it else "http://$it" }
    val httpLogin = address.startsWith("http://", true)

    LaunchedEffect(preflightInput) {
        val input = preflightInput ?: return@LaunchedEffect
        val result = withContext(Dispatchers.IO) { runCatching { XtreamHttpsEndpoint.inspect(input) } }
        if (preflightInput != input || server.trim() != input) return@LaunchedEffect
        preflightInput = null
        val verification = result.getOrNull()
        if (verification == null) {
            checkedServer = null
            checkedInput = null
            requiresExplicitHttpsApproval = false
            error = result.exceptionOrNull()?.message ?: "Girilen adres ve port korunuyor. Bu adreste HTTPS yanıtı alınamadı; kullanıcı adı ve şifre gönderilmedi. Sunucun yalnız HTTP veriyorsa adresi http:// ile yaz."
        } else {
            checkedInput = input
            checkedServer = verification.endpoint
            requiresExplicitHttpsApproval = verification.alternate || verification.status == XtreamHttpsEndpoint.ApiStatus.AUTH_REQUIRED_UNKNOWN || !input.startsWith("https://", true)
            verifiedHelp = when {
                verification.status == XtreamHttpsEndpoint.ApiStatus.AUTH_REQUIRED_UNKNOWN ->
                    "HTTPS bağlantısı güvenli, ancak sunucu kimlik bilgisi olmadan IPTV API yanıtını göstermedi. Sağlayıcının adresi olduğundan eminsen HTTPS adresini onayla ve girişi dene. Giriş henüz doğrulanmadı: ${verification.endpoint}"
                verification.alternate ->
                    "Girilen adres değiştirilmedi. Alternatif HTTPS portunda IPTV API yanıtı bulundu: ${verification.endpoint}. Bu alternatif adresi açıkça onaylamadan giriş bilgileri gönderilmez. Giriş henüz doğrulanmadı."
                else -> "IPTV API HTTPS üzerinden yanıt verdi: ${verification.endpoint}. Kullanıcı adı ve şifre henüz doğrulanmadı; giriş için devam et."
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onAdd(name, uri.toString())
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Liste / IPTV hesabı ekle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true to "Xtream Codes", false to "M3U").forEach { (x, label) ->
                        val sel = xtream == x
                        Text(label, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            color = if (sel) Color.Black else Color.White,
                            modifier = Modifier.tvCard(outline = false, shape = CircleShape) { xtream = x; error = null; preflightInput = null }
                                .background(if (sel) Color.White else Color.White.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
                if (xtream) {
                    OutlinedTextField(xuser, { xuser = it }, label = { Text("Kullanıcı adı") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(xpass, { xpass = it }, label = { Text("Şifre") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    OutlinedTextField(server, { server = it; error = null; checkedServer = null; checkedInput = null; requiresExplicitHttpsApproval = false; verifiedHelp = null; preflightInput = null }, label = { Text("Sunucu (ör. http://ornek.com:8080)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(), isError = error != null,
                        supportingText = error?.let { { Text(it) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    if (httpLogin) Text(HTTP_NOTICE, style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFB74D))
                    if (preflightInput != null) Text("HTTPS IPTV API yanıtı kontrol ediliyor; giriş bilgileri gönderilmiyor.", style = MaterialTheme.typography.bodySmall)
                    verifiedHelp?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("Ad (isteğe bağlı)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Bu bilgileri IPTV sağlayıcın verir. Uygulama sadece oynatıcıdır.", style = MaterialTheme.typography.bodySmall, color = Muted)
                } else {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Ad (isteğe bağlı)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url, onValueChange = { url = it; error = null },
                    label = { Text("M3U adresi (http:// ya da https://)") }, singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (url.trim().startsWith("http://", true)) Text(HTTP_NOTICE, style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFB74D))
                OutlinedButton(
                    onClick = {
                        try {
                            picker.launch(arrayOf("*/*"))
                        } catch (e: ActivityNotFoundException) {
                            error = "Bu cihazda dosya seçici yok. Adres girin."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Cihazdan .m3u dosyası seç") }
                Text("Listedeki http:// yayınlar şifrelenmeden açılır.", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = preflightInput == null, onClick = {
                if (xtream) {
                    if (server.isBlank()) error = "Sunucu adresi gerekli."
                    else if (httpLogin) {
                        val u = runCatching { java.net.URI(address) }.getOrNull()
                        if (u?.host == null || u.userInfo != null || u.rawQuery != null || u.rawFragment != null || u.port == 0 || u.port > 65535) error = "Geçerli bir sunucu adresi gir (ör. http://ornek.com:8080)."
                        else if (xuser.isBlank() || xpass.isBlank()) error = "Kullanıcı adı ve şifre gerekli."
                        else onAdd(name.ifBlank { "IPTV hesabım" }, com.iptvplayer.app.data.XtreamSource.encode(address, xuser, xpass, httpApproved = true))
                    }
                    else if (checkedInput != server.trim() || checkedServer == null) { error = null; verifiedHelp = null; preflightInput = server.trim() }
                    else if (xuser.isBlank() || xpass.isBlank()) error = "Kullanıcı adı ve şifre gerekli."
                    else onAdd(name.ifBlank { "IPTV hesabım" }, com.iptvplayer.app.data.XtreamSource.encode(checkedServer!!, xuser, xpass))
                } else {
                    val u = url.trim()
                    if (u.startsWith("https://", true) || u.startsWith("http://", true)) onAdd(name, u)
                    else error = "M3U adresi http:// ya da https:// ile başlamalı."
                }
            }) { Text(when {
                !xtream -> if (url.trim().startsWith("http://", true)) "HTTP ile ekle" else "Ekle"
                httpLogin -> "HTTP ile giriş yap"
                checkedInput != server.trim() || checkedServer == null -> "Bağlantıyı doğrula"
                requiresExplicitHttpsApproval -> "HTTPS adresini onayla ve giriş yap"
                else -> "Girişi doğrula ve ekle"
            }) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

@Composable
internal fun HelpDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
        title = { Text("Yardım ve güncelleme") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(
                        "• Kanala uzun bas: menü (izle, dublajlı izle, favori).\n" +
                            "• İzlerken: kumandada YUKARI/AŞAĞI veya CH+/CH−, telefonda yukarı/aşağı kaydır.\n" +
                            "• 🎬 Film arşivi: Internet Archive'daki yasal, telif süresi dolmuş filmler.\n" +
                            "• Dublaj: ⚙ Ayarlar → Dublaj ve Ses: Kaggle kullanıcı adı + API anahtarı gir, Ses Stüdyosu'nda sesini kaydet.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                item { Text("Sürüm: v${Updater.currentName}", fontWeight = FontWeight.SemiBold) }
                item { Text("Film afişleri ve bilgileri TMDB'den alınır. Bu ürün TMDB API'sini kullanır ancak TMDB tarafından onaylanmamış ya da sertifikalandırılmamıştır.",
                    style = MaterialTheme.typography.bodySmall, color = Muted) }
                item {
                    Button(onClick = { vm.checkUpdate(); onDismiss() },
                        modifier = Modifier.fillMaxWidth()) { Text("Google Play’de güncelle") }
                }
            }
        },
    )
}

// ---------------------------------------------------------------- Kanallar

internal val TV_MOVIE_CATALOGUE_GAP = 12.dp
private val TV_MOVIE_FILTER_HEIGHT = 40.dp

/** Dedicated TV film catalogue, not phone, series, home hero or live TV. */
@Composable
internal fun isTvMovieCatalogue(vm: MainViewModel, wide: Boolean): Boolean {
    val context = LocalContext.current
    val mode = LocalConfiguration.current.uiMode
    val television = (mode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
        android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    return wide && television && vm.isArchive && vm.channels.isNotEmpty() &&
        remember(vm.channels) { vm.channels.all { it.isVod && !it.isSeries } }
}

@Composable
internal fun ChannelsScreen(vm: MainViewModel, playlist: Playlist) {
    val context = LocalContext.current
    val groups = remember(vm.channels, vm.broken) { vm.groups() }
    // Afişi olmayan yok; afişi düzgün olmayan ilk 20'de yok, sonra gelir (sahip 2026-12-20)
    val pv = NoPoster.version
    var allLanguages by remember(playlist.id, vm.selectedGroup, vm.explicitAllLanguages) { mutableStateOf(vm.explicitAllLanguages) }
    val explicitSelection = vm.query.isNotBlank() || vm.selectedGroup in setOf(MainViewModel.FAVORITES, MainViewModel.RECENT, MainViewModel.BROKEN) || vm.liveCountry?.code?.let { it != "TR" } == true
    val catalogue = remember(vm.channels, vm.selectedGroup, vm.query, vm.favorites, vm.sortMode, vm.recent, vm.broken, pv, allLanguages) {
        vm.visibleChannels().let{items->
            if(vm.query.isNotBlank()||vm.selectedGroup in listOf(MainViewModel.FAVORITES,MainViewModel.RECENT,MainViewModel.BROKEN))items
            else items.withPosters().widesAfter(20).let{withArt->if(allLanguages&&withArt.isEmpty())items else withArt}
        }
    }
    val restricted = !allLanguages && !explicitSelection
    val visible = remember(catalogue, restricted) { if(restricted) TurkishBrowse.defaultOrder(catalogue) else catalogue }
    var searching by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Int?>(null) }
    var pickCountry by remember { mutableStateOf(false) }
    if (pickCountry) CountryPicker(vm.countries, onDismiss = { pickCountry = false }) { code ->
        pickCountry = false
        vm.openLive(code)
    }

    val play: (Int) -> Unit = { index ->
        val c = visible[index]
        if (c.isVod) vm.showDetails(c)
        else PlayerActivity.start(context, visible, index, dub = vm.shouldAutoDub(c))
    }

    menuFor?.let { i ->
        val c = visible.getOrNull(i)
        if (c == null) {
            menuFor = null
        } else {
            ChannelMenu(
                c, c.url in vm.favorites,
                onDismiss = { menuFor = null },
                onPlay = { menuFor = null; play(i) },
                onDub = if (!vm.dubEnabled) null else ({
                    menuFor = null
                    if (vm.dubConfig.isComplete) PlayerActivity.start(context, visible, i, dub = true)
                    else vm.message = "Önce ⚙ Ayarlar'dan dublaj sunucusunu bağlayın (ana ekran, sağ üst)."
                }),
                onFavorite = { menuFor = null; vm.toggleFavorite(c) },
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(BackgroundGradient)) {
        val wide = maxWidth >= 720.dp
        val tvMovie = isTvMovieCatalogue(vm, wide)
        Column(Modifier.fillMaxSize()) {
            // Equal measured gap: nav pill bottom → filter top → first poster.
            val header = if (tvMovie && !searching) Modifier.height(TV_MOVIE_FILTER_HEIGHT).testTag("ftv_tv_movie_filter_row").padding(horizontal = 12.dp)
                else Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            Row(header, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
                if (searching) {
                    val fr = remember { FocusRequester() }
                    OutlinedTextField(
                        value = vm.query, onValueChange = { vm.query = it },
                        placeholder = { Text("Kanal ara") }, singleLine = true,
                        modifier = Modifier.weight(1f).focusRequester(fr),
                    )
                    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
                    IconButton(onClick = { vm.query = ""; searching = false }) { Icon(Icons.Default.Close, "Kapat") }
                } else {
                    val country = vm.liveCountry
                    if (country != null) {
                        Row(
                            Modifier.padding(start = 4.dp).tvCard(outline = false) { pickCountry = true }
                                .background(SurfaceColor).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(country.flag.ifBlank { "🌐" }, fontSize = 22.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(country.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("  ▾", color = Muted)
                        }
                    }
                    val inline = wide && (vm.isArchive || playlist.source.startsWith("youtube:"))
                    Column((if (inline) Modifier.widthIn(max = 260.dp) else Modifier.weight(1f)).padding(start = 8.dp)) {
                        if (country == null) Text(playlist.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${visible.size} " + (when { playlist.source == ArchiveSource.SOURCE -> "film"; playlist.source == ArchiveSource.SOURCE_SERIES -> "dizi"
                            playlist.source.startsWith("youtube:") -> if (vm.tab == Tab.SERIES) "dizi" else "film"; else -> "kanal" }) + " · ${vm.selectedGroup}", style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1)
                    }
                    // TV (sahip 2026-12-14): türler ve sıralama başlığın yanında tek satırda, altta 3 sıra film sığar
                    if (inline) LazyRow(Modifier.weight(1f).padding(start = 12.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = if (tvMovie) 0.dp else 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        items(groups) { g -> GroupItem(g, g == vm.selectedGroup,
                            if (tvMovie) Modifier.height(TV_MOVIE_FILTER_HEIGHT).then(if (g == MainViewModel.ALL) Modifier.testTag("ftv_tv_movie_filter_all") else Modifier) else Modifier,
                            compact = tvMovie) { vm.selectedGroup = g } }
                        if (!explicitSelection) item(key = "turkish_browse_switch") { GroupItem(if (allLanguages) "Tüm diller • Türkçe önceliğe dön" else "Türkçe öncelikli • Tüm diller", allLanguages, if (tvMovie) Modifier.height(TV_MOVIE_FILTER_HEIGHT) else Modifier, compact = tvMovie) { allLanguages = !allLanguages } }
                        if (vm.isArchive) {
                            item { Text("Sırala:", color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp)) }
                            items(SortMode.entries) { m -> SortChip(m, vm, tvMovie) }
                        }
                    }
                    IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, "Ara") }
                    if (!playlist.source.startsWith("youtube:")) IconButton(onClick = { vm.refresh(playlist) }) { Icon(Icons.Default.Refresh, "Güncelle") }
                }
            }
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            val inline = wide && !searching && vm.liveCountry == null && (vm.isArchive || playlist.source.startsWith("youtube:"))
            if (vm.isArchive && !inline) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item { Text("Sırala:", color = Muted, style = MaterialTheme.typography.bodySmall) }
                    items(SortMode.entries) { m -> SortChip(m, vm) }
                }
            }

            // "Tümü" (film/dizi) sayfasında türler solda değil üstte (sahip 2026-12-12); canlı TV'de sol liste kalır
            if (wide && !(vm.isArchive || playlist.source.startsWith("youtube:"))) {
                Row(Modifier.fillMaxSize()) {
                    LazyColumn(
                        Modifier.width(240.dp).fillMaxHeight(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(groups) { g -> GroupItem(g, g == vm.selectedGroup, Modifier.fillMaxWidth()) { vm.selectedGroup = g } }
                        if (!explicitSelection) item(key = "turkish_browse_switch") { GroupItem(if (allLanguages) "Tüm diller • Türkçe önceliğe dön" else "Türkçe öncelikli • Tüm diller", allLanguages, Modifier.fillMaxWidth()) { allLanguages = !allLanguages } }
                    }
                    androidx.compose.runtime.key(playlist.id) {
                        ChannelGrid(visible, vm, play, { menuFor = it }, Modifier.weight(1f), restricted)
                    }
                }
            } else {
                if (!inline) LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(groups) { g -> GroupItem(g, g == vm.selectedGroup) { vm.selectedGroup = g } }
                    if (!explicitSelection) item(key = "turkish_browse_switch") { GroupItem(if (allLanguages) "Tüm diller • Türkçe önceliğe dön" else "Türkçe öncelikli • Tüm diller", allLanguages) { allLanguages = !allLanguages } }
                }
                androidx.compose.runtime.key(playlist.id) {
                        ChannelGrid(visible, vm, play, { menuFor = it }, Modifier.weight(1f), restricted)
                    }
            }
        }
    }
}

@Composable
private fun SortChip(m: SortMode, vm: MainViewModel, compact: Boolean = false) {
    val sel = m == vm.sortMode
    Box(
        (if (compact) Modifier.height(TV_MOVIE_FILTER_HEIGHT) else Modifier)
            .tvCard(selected = sel, outline = false, shape = CircleShape, focusScale = if (compact) 1f else 1.08f, focusShadow = if (compact) 0.dp else 20.dp) { vm.sortMode = m }
            .background(if (sel) Accent1.copy(alpha = 0.25f) else SurfaceColor)
            .padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart
    ) { Text(m.label, style = MaterialTheme.typography.labelLarge, color = if (sel) Accent1 else MaterialTheme.colorScheme.onSurface) }
}

@Composable
private fun GroupItem(name: String, selected: Boolean, modifier: Modifier = Modifier, compact: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier
            .tvCard(selected = selected, focusScale = if (compact) 1f else 1.08f, focusShadow = if (compact) 0.dp else 20.dp, onClick = onClick)
            .background(if (selected) AccentGradient else Brush.linearGradient(listOf(SurfaceColor, SurfaceColor)))
            .padding(horizontal = 16.dp, vertical = if (compact) 0.dp else 10.dp), contentAlignment = if (compact) Alignment.CenterStart else Alignment.TopStart
    ) {
        Text(
            name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ChannelGrid(list: List<Channel>, vm: MainViewModel, play: (Int) -> Unit, menu: (Int) -> Unit, modifier: Modifier, restricted: Boolean) {
    // User explicitly opened all languages: if every artwork is missing, provide an honest text list
    // of the saved titles rather than fake poster tiles or a second blank screen.
    if(!restricted&&list.isNotEmpty()&&list.none(NoPoster::ok)){
        val first=LocalFirstItemFocus.current
        LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            item{Text("Afiş bilgisi bulunamadı · Tüm diller",color=Color.White,fontWeight=FontWeight.Bold)}
            items(list.size,key={i->"$i|${list[i].url}"}){i->
                if(i==0)androidx.compose.runtime.DisposableEffect(Unit){first.second.value=true;onDispose{first.second.value=false}}
                val c=list[i]
                Row(Modifier.fillMaxWidth().then(if(i==0)Modifier.focusRequester(first.first)else Modifier)
                    .tvCard(shape=RoundedCornerShape(10.dp),focusScale=1f,focusShadow=0.dp,onClick={play(i)},onLongClick={menu(i)})
                    .background(MaterialTheme.colorScheme.surface).padding(14.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(c.name,Modifier.weight(1f),color=Color.White,fontWeight=FontWeight.SemiBold,maxLines=2)
                    Text(if(TurkishBrowse.verified(c))"Türkçe ses" else "Ses doğrulanmadı",color=Muted,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        return
    }
    if (list.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                if (vm.selectedGroup == MainViewModel.FAVORITES) "Favori yok. Kanala uzun basıp favorilere ekleyin." else if (restricted) "Türkçe dili doğrulanmış içerik yok. Tüm diller seçilebilir." else "Kanal bulunamadı",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
        return
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
    // Afişsiz film/dizi kartı yok (sahip 2026-12-19, kalıcı kural; NoPoster)
    // Oynatma sırası değişmesin diye asıl sıra numaraları korunur
    val pv = NoPoster.version
    val preserve=vm.query.isNotBlank()||vm.selectedGroup in listOf(MainViewModel.FAVORITES,MainViewModel.RECENT,MainViewModel.BROKEN)
    val keep = remember(list,pv,preserve,restricted) {
        val available = if(preserve) list.indices.toList() else list.indices.filter { NoPoster.ok(list[it]) }
        val filtered = if(restricted) {
            val position=available.associateBy { list[it].url }
            TurkishBrowse.defaultOrder(available.map(list::get)).mapNotNull { position[it.url] }
        } else available
        if(filtered.size == list.size && filtered.indices.all { filtered[it]==it }) null else filtered
    }
    val vod = list.firstOrNull()?.isVod == true
    // TV (2026-12-23): kategori/Tümü ekranında 8 sütun, 3 tam sıra.
    // Yükseklik ızgaranın gerçek görünür alanından hesaplanır; üst menü veya
    // başlık yüksekliği değişse de dördüncü sıranın üstü ekrana sızmaz.
    // Telefon, tablet, ana sayfa rafları, arama ve canlı TV aynen kalır.
    val context = LocalContext.current
    val uiMode = LocalConfiguration.current.uiMode
    val television = (uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
        android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    val tvPosterGrid = television && vod && remember(list) { list.all { it.isVod } }
    val tvMovie = isTvMovieCatalogue(vm, maxWidth >= 720.dp)
    val tvTop = if (tvMovie) TV_MOVIE_CATALOGUE_GAP else 12.dp
    val tvBottom = 8.dp
    val tvRowGap = 14.dp
    // Exact physical pixels for film catalogue; the fourth row starts below
    // the viewport even with display-density rounding.
    val tvPosterHeight = if (tvMovie && tvPosterGrid) with(LocalDensity.current) {
        ((constraints.maxHeight - tvTop.roundToPx() - tvBottom.roundToPx() -
            tvRowGap.roundToPx() * 2 - 2) / 3).coerceAtLeast(1).toDp()
    } else if (tvPosterGrid) ((maxHeight - tvTop - tvBottom - tvRowGap * 2 - 2.dp) / 3).coerceAtLeast(1.dp)
    else null
    val cols = if (tvPosterGrid) GridCells.Fixed(8)
    else if (vod && maxWidth >= 720.dp) {
        val cardH = (maxHeight - 24.dp - 20.dp) / 3
        val cardW = cardH * 2 / 3
        GridCells.Fixed(kotlin.math.ceil(((maxWidth - 24.dp + 10.dp) / (cardW + 10.dp)).toDouble()).toInt().coerceAtLeast(1))
    } else GridCells.Adaptive(if (vod) 104.dp else 112.dp)
    LazyVerticalGrid(
        columns = cols,
        modifier = Modifier.fillMaxSize().then(if (tvMovie) Modifier.clipToBounds() else Modifier).then(if (tvPosterGrid) Modifier.testTag("ftv_tv_vod_grid") else Modifier),
        contentPadding = if (tvPosterGrid) PaddingValues(start = 12.dp, top = tvTop, end = 12.dp, bottom = tvBottom)
            else PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(if (tvPosterGrid) tvRowGap else 10.dp),
    ) {
        items(keep?.size ?: list.size, key = { k -> (keep?.get(k) ?: k).let { i -> if (restricted) list[i].url else "$i|${list[i].url}" } }) { k ->
            val i = keep?.get(k) ?: k
            val c = list[i]
            val hideFilmTitle = tvPosterGrid && vm.tab == Tab.FILMS && !c.isSeries
            val cardModifier = if (tvPosterGrid) Modifier.testTag("ftv_tv_vod_card_$k") else Modifier
            if (k == 0) {
                // Üst bardan aşağı basınca seçici ilk kanala gelir (sahip isteği 2026-11-30)
                val first = LocalFirstItemFocus.current
                androidx.compose.runtime.DisposableEffect(Unit) { first.second.value = true; onDispose { first.second.value = false } }
                ChannelCard(c, c.url in vm.favorites, onClick = { play(i) }, onLongClick = { menu(i) },
                    modifier = cardModifier.focusRequester(first.first), tvPosterHeight = tvPosterHeight, hideFilmTitle = hideFilmTitle, fixedMovieFocus = tvMovie)
            } else ChannelCard(c, c.url in vm.favorites, onClick = { play(i) }, onLongClick = { menu(i) },
                modifier = cardModifier, tvPosterHeight = tvPosterHeight, hideFilmTitle = hideFilmTitle, fixedMovieFocus = tvMovie)
        }
    }
    }
}

@Composable
internal fun ChannelCard(c: Channel, favorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier,
    tvPosterHeight: Dp? = null, hideFilmTitle: Boolean = false, fixedMovieFocus: Boolean = false) {
    if (c.isVod) { PosterCard(c, favorite, onClick, onLongClick, modifier = modifier, tvPosterHeight = tvPosterHeight, hideFilmTitle = hideFilmTitle, fixedMovieFocus = fixedMovieFocus); return }
    Column(
        modifier
            .tvCard(onLongClick = onLongClick, onClick = onClick)
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                .background(Brush.verticalGradient(listOf(Color(0xFF1F2937), Color(0xFF111827)))),
            contentAlignment = Alignment.Center,
        ) {
            val letter: @Composable () -> Unit = {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(AccentGradient),
                    contentAlignment = Alignment.Center,
                ) { Text(c.name.take(1).uppercase(java.util.Locale.forLanguageTag("tr")), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            }
            if (c.logo != null) {
                SubcomposeAsyncImage(
                    model = c.logo, contentDescription = null,
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(14.dp),
                    loading = { letter() }, error = { letter() },
                )
            } else letter()
            if (favorite) {
                Icon(
                    Icons.Default.Favorite, "Favori", tint = Color(0xFFFF5370),
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp),
                )
            }
        }
        Text(
            c.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).height(34.dp),
        )
    }
}

@Composable
private fun ChannelMenu(
    c: Channel, favorite: Boolean, onDismiss: () -> Unit,
    onPlay: () -> Unit, onDub: (() -> Unit)?, onFavorite: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(c.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPlay, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("İzle")
                }
                if (onDub != null) OutlinedButton(onClick = onDub, modifier = Modifier.fillMaxWidth()) { Text("🎙  Dublajlı izle (kendi sesimle)") }
                OutlinedButton(onClick = onFavorite, modifier = Modifier.fillMaxWidth()) {
                    Text(if (favorite) "★  Favorilerden çıkar" else "☆  Favorilere ekle")
                }
                if (onDub != null) Text(
                    "Dublaj yalnızca film/dizi gibi süresi belli videolarda çalışır, canlı kanallarda çalışmaz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

private const val KAGGLE_IDLE = com.iptvplayer.app.data.KaggleServer.IDLE_MINUTES

@Composable
internal fun DubSettingsDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val cur = vm.dubConfig
    var pair by remember { mutableStateOf(cur.pairCode) }
    var url by remember { mutableStateOf(cur.url) }
    var pass by remember { mutableStateOf(cur.password) }
    var voice by remember { mutableStateOf(cur.voice) }
    var kUser by remember { mutableStateOf(cur.kaggleUser) }
    var kKey by remember { mutableStateOf(cur.kaggleKey) }
    var elKey by remember { mutableStateOf(cur.elevenKey) }
    var advanced by remember { mutableStateOf(cur.kaggleUser.isBlank() && cur.pairCode.isNotBlank()) }
    val config = DubConfig(pair.trim(), url.trim(), pass, voice.trim(), kUser.trim(), kKey.trim(), elKey.trim())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dublaj sunucusu (F-STUDIO)") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(
                        "Dublaj, senin ücretsiz Kaggle hesabının GPU'sunda yapılır (haftada ~30 saat). Kaggle kullanıcı adını ve " +
                            "API anahtarını bir kez gir; sunucu gerektiğinde kendiliğinden açılır, kullanılmayınca $KAGGLE_IDLE dk sonra kapanır.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                item {
                    Text(
                        "Anahtar: kaggle.com → profil resmi → Settings → API → Create New Token. Hesap telefonla doğrulanmış olmalı.",
                        style = MaterialTheme.typography.bodySmall, color = Muted,
                    )
                }
                item {
                    OutlinedTextField(kUser, { kUser = it }, label = { Text("Kaggle kullanıcı adı") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                }
                item {
                    OutlinedTextField(kKey, { kKey = it }, label = { Text("Kaggle API anahtarı") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth())
                }
                item {
                    // İsteğe bağlı ElevenLabs (2026-12-01): varsa sesin ElevenLabs'te klonlanır, kota dolunca ücretsiz Chatterbox
                    OutlinedTextField(elKey, { elKey = it }, label = { Text("ElevenLabs API anahtarı (isteğe bağlı)") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        supportingText = {
                            Text(when {
                                kKey.trim().startsWith("sk_") -> "Dikkat: Kaggle alanında ElevenLabs anahtarı var; yerlerini değiştir."
                                elKey.isNotBlank() && !elKey.trim().startsWith("sk_") -> "ElevenLabs anahtarları genelde \"sk_\" ile başlar; doğru anahtarı mı yazdın?"
                                else -> "Girersen dublaj önce ElevenLabs ile okunur; kota dolunca ücretsiz sese geçer."
                            }, color = if (kKey.trim().startsWith("sk_")) Accent1 else Color.Unspecified)
                        },
                        modifier = Modifier.fillMaxWidth())
                }
                item {
                    TextButton(onClick = { advanced = !advanced }) {
                        Text(if (advanced) "▾ Colab / elle bağlantı" else "▸ Colab / elle bağlantı (isteğe bağlı)")
                    }
                }
                if (advanced) {
                    item {
                        OutlinedTextField(pair, { pair = it }, label = { Text("Eşleşme kodu") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth())
                    }
                    item {
                        OutlinedTextField(url, { url = it }, label = { Text("ya da sunucu adresi (isteğe bağlı)") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    }
                    item {
                        OutlinedTextField(pass, { pass = it }, label = { Text("Şifre") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth())
                    }
                }
                item {
                    OutlinedButton(onClick = { vm.testDub(config) }, modifier = Modifier.fillMaxWidth(),
                        enabled = config.hasKaggle || config.canConnect) {
                        Text(if (config.hasKaggle) "▶ Sunucuyu aç ve sesleri getir" else "Bağlan ve sesleri getir")
                    }
                }
                vm.dubTestMessage?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall) } }
                item {
                    Button(
                        onClick = { vm.saveDubConfig(config); onDismiss(); vm.openStudio() },
                        enabled = config.hasKaggle || config.canConnect,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("🎙  Ses Stüdyosu: sesimi kaydet") }
                }
                vm.dubVoices?.let { voices ->
                    items(voices) { v ->
                        GroupItem(
                            v.name + if (v.ready) "" else "  (kayıt yok)", v.slug == voice, Modifier.fillMaxWidth(),
                        ) { voice = v.slug }
                    }
                }
                item {
                    OutlinedTextField(voice, { voice = it }, label = { Text("Ses (profil adı)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().tvCard(outline = false) { vm.setAutoDubPref(!vm.autoDub) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Yabancı filmleri otomatik dublajla aç")
                            Text("Türkçe olmayan film/diziye dokununca dublajlı başlar", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        Switch(checked = vm.autoDub, onCheckedChange = { vm.setAutoDubPref(it) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.saveDubConfig(config); onDismiss() }) { Text("Kaydet") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

@Composable
private fun CountryPicker(countries: List<com.iptvplayer.app.data.Country>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val shown = remember(q, countries) {
        countries.filter { q.isBlank() || it.name.contains(q.trim(), true) || it.code.equals(q.trim(), true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ülke seç") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Ara") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shown, key = { it.code }) { c ->
                        Row(
                            Modifier.fillMaxWidth().tvCard(outline = false) { onPick(c.code) }
                                .background(SurfaceColor).padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(c.flag.ifBlank { "🌐" }, fontSize = 22.sp)
                            Spacer(Modifier.width(12.dp))
                            Text(c.name, Modifier.weight(1f))
                            Text(c.code, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

/** Film/dizi afişi: dil rozeti (Türkçe değilse), yıl, puan, izlenme. */
@Composable
internal fun PosterCard(c: Channel, favorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, showTitle: Boolean = true,
    modifier: Modifier = Modifier, tvPosterHeight: Dp? = null, hideFilmTitle: Boolean = false, fixedMovieFocus: Boolean = false) {
    Box(
        modifier.fillMaxWidth().then(if (tvPosterHeight != null) Modifier.height(tvPosterHeight) else Modifier.aspectRatio(2f / 3f))
            .then(if (hideFilmTitle) Modifier.semantics { contentDescription = c.name } else Modifier)
            .tvCard(outline = false, shape = RoundedCornerShape(6.dp), focusScale = if (fixedMovieFocus) 1f else 1.08f,
                focusShadow = if (fixedMovieFocus) 0.dp else 20.dp, onLongClick = onLongClick, onClick = onClick)
            .background(Brush.verticalGradient(listOf(Color(0xFF2A2A2A), Color(0xFF141414))))
    ) {
        val title = M3uParser.cleanName(c.name).replace(Regex("\\s*\\(\\d{4}\\)$"), "")
        ReliableArtwork(c,Modifier.fillMaxSize(),title=title,scale=ContentScale.Fit,shelf=false)
        if (showTitle) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.92f))))
        val lang = c.language
        if (Lang.isForeign(lang)) {
            Text(Lang.badge(lang!!) + " 🎙", style = MaterialTheme.typography.labelSmall, color = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 5.dp, vertical = 2.dp))
        } else if (lang == "tr") {
            Text("🇹🇷 TR", style = MaterialTheme.typography.labelSmall, color = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 5.dp, vertical = 2.dp))
        }
        if (favorite) Icon(Icons.Default.Favorite, "Favori", tint = Accent1,
            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(16.dp))
        if (showTitle) Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
            if (!hideFilmTitle) Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White,
                style = if (tvPosterHeight != null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold)
            val meta = listOfNotNull(c.year?.toString(), c.score?.let { "★ %.1f".format(it) } ?: c.rating?.let { "★ %.1f".format(it) }).joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, style = if (tvPosterHeight != null) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                color = Color(0xFF46D369))
        }
    }
}
