package com.iptvplayer.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.iptvplayer.app.player.PlayerActivity
import com.iptvplayer.app.update.Updater

/** Ayarlar: bölümler listesi ve alt sayfalar. */
@Composable
fun SettingsScreen(vm: MainViewModel, openDubSettings: () -> Unit, openHelp: () -> Unit) {
    BackHandler { vm.back() }
    if (vm.adultOpen) { AdultScreen(vm); return }
    Column(Modifier.fillMaxSize().background(Background)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = Color.White) }
            Text(when (vm.settingsPage) { "parental" -> "Ebeveyn denetimi"; "members" -> "Üyelikler"; "content" -> "Filmler ve diziler"; else -> "Ayarlar" },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (vm.settingsPage) {
                    "parental" -> parentalItems(vm)
                    "members" -> memberItems(vm)
                    "content" -> contentItems(vm)
                    else -> {
                        item { SettingRow(Icons.Rounded.Mic, "Dublaj ve Ses", "Kaggle sunucusu, otomatik dublaj, Ses Stüdyosu", openDubSettings) }
                        item { SettingRow(Icons.Rounded.SystemUpdate, "Güncelleme", "Sürüm v${Updater.currentName} · denetle") { vm.checkUpdate() } }
                        item { SettingRow(Icons.Rounded.ViewList, "Listeler ve hesaplar", "M3U listeleri ve IPTV (Xtream) hesapları") { vm.settingsOpen = false; vm.selectTab(Tab.LISTS) } }
                        item { SettingRow(Icons.Rounded.ViewList, "Filmler ve diziler",
                            if (vm.builtInCatalog) "IPTV + hazır filmler ve diziler" else "Yalnızca IPTV filmleri ve dizileri") { vm.settingsPage = "content" } }
                        item { SettingRow(Icons.Rounded.Subscriptions, "Üyelikler", com.iptvplayer.app.data.StreamSource.Platform.values().filterNot { it.free }
                            .joinToString(" · ") { it.label + if (vm.isMember(it)) " açık" else " kapalı" }) { vm.settingsPage = "members" } }
                        item { SettingRow(Icons.Rounded.Shield, "Ebeveyn denetimi", "Şifreli Özel Kanallar") { vm.settingsPage = "parental" } }
                        item { SettingRow(Icons.Rounded.Info, "Hakkında ve yardım", "Kullanım, TMDB bilgisi", openHelp) }
                    }
                }
            }
        }
    }
}

/** Hazır filmler açık/kapalı (sahip 2026-12-12). IPTV hesaplarının içeriği her iki durumda da görünür. */
private fun androidx.compose.foundation.lazy.LazyListScope.contentItems(vm: MainViewModel) {
    item {
        Text("Eklediğin IPTV (Xtream / M3U) hesaplarının filmleri ve dizileri Filmler ve Diziler sekmelerinde her zaman görünür. Hazır filmleri (Netflix, Prime Video, HBO Max, ücretsiz siteler, YouTube) buradan açıp kapatabilirsin.",
            color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp))
    }
    item { SettingRow(if (vm.builtInCatalog) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, "IPTV + hazır filmler ve diziler",
        "Hepsi birlikte (${vm.iptvFilms.size} IPTV filmi + hazır filmler)") { vm.chooseBuiltInCatalog(true) } }
    item { SettingRow(if (!vm.builtInCatalog) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, "Yalnızca IPTV filmleri ve dizileri",
        "Hazır filmler kapalı (${vm.iptvFilms.size} film, ${vm.iptvSeries.size} dizi)") { vm.chooseBuiltInCatalog(false) } }
}

private fun androidx.compose.foundation.lazy.LazyListScope.memberItems(vm: MainViewModel) {
    item {
        Text("Üyeliğin açık olan platformun filmleri ve dizileri ana sayfada, Filmler ve Diziler sekmelerinde görünür; dokununca o platformun kendi uygulamasında açılır (uygulama kurulu değilse Chrome'da filmin sayfası açılır). Üyeliği kapatınca hepsi kalkar, yeniden açınca geri gelir. Katalog her gün yenilenir.",
            color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp))
    }
    com.iptvplayer.app.data.StreamSource.Platform.values().filterNot { it.free }.forEach { p ->
        item(key = "m_${p.key}") {
            val context = LocalContext.current
            val on = vm.isMember(p)
            val app = remember(p) { com.iptvplayer.app.data.StreamSource.installed(context, p) }
            SettingRow(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, "${p.label} üyeliğim " + if (on) "açık" else "kapalı",
                (if (on) "İçerikler gösteriliyor · kapatmak için bas" else "İçerikler gizli · açmak için bas") +
                    if (app || p.packages.isEmpty()) "" else " · ${p.label} uygulaması kurulu değil, Chrome'da açılır") { vm.setMember(p, !on) }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.parentalItems(vm: MainViewModel) {
    item {
        Text("Yetişkin içerikli kanallar (XXX, +18, Adult…) uygulamanın hiçbir yerinde görünmez. Yalnızca buradan, şifreyle açılır; çıkınca yeniden kilitlenir ve izleme geçmişine kaydedilmez.",
            color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp))
    }
    item {
        var ask by remember { mutableStateOf(false) }
        SettingRow(Icons.Rounded.Lock, "Özel Kanal", if (vm.hasAdultPin) "Şifre ile aç" else "İlk girişte şifre belirle") { ask = true }
        if (ask) PinDialog(
            title = if (vm.hasAdultPin) "Özel Kanal şifresi" else "Yeni şifre belirle (4-8 rakam)",
            confirmNew = !vm.hasAdultPin,
            onDismiss = { ask = false },
        ) { pin -> val ok = vm.unlockAdult(pin, newPin = !vm.hasAdultPin); if (ok) ask = false; ok }
    }
    if (vm.hasAdultPin) item {
        var change by remember { mutableStateOf(false) }
        var old by remember { mutableStateOf<String?>(null) }
        SettingRow(Icons.Rounded.Password, "Şifreyi değiştir", null) { change = true; old = null }
        if (change && old == null) PinDialog("Mevcut şifre", false, { change = false }) { p ->
            if (vm.changeAdultPin(p, p)) { old = p; true } else false
        }
        if (change && old != null) PinDialog("Yeni şifre (4-8 rakam)", true, { change = false }) { p ->
            vm.changeAdultPin(old!!, p); change = false; true
        }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, sub: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tvCard(outline = false, shape = RoundedCornerShape(14.dp), onClick = onClick)
            .background(SurfaceColor).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            sub?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Muted)
    }
}

/** Şifre girişi; yeni şifrede iki kez sorar. onPin true dönerse kapanır. */
@Composable
private fun PinDialog(title: String, confirmNew: Boolean, onDismiss: () -> Unit, onPin: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val fr = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(pin, { if (it.length <= 8 && it.all(Char::isDigit)) { pin = it; error = null } },
                    label = { Text("Şifre") }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(fr),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (confirmNew) OutlinedTextField(pin2, { if (it.length <= 8 && it.all(Char::isDigit)) { pin2 = it; error = null } },
                    label = { Text("Şifre (tekrar)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                error?.let { Text(it, color = Color(0xFFEF4444)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    pin.length < 4 -> "En az 4 rakam girin."
                    confirmNew && pin != pin2 -> "Şifreler aynı değil."
                    !onPin(pin) -> "Şifre yanlış."
                    else -> null
                }
                if (error != null) pin = ""
            }) { Text("Aç") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
}

/** Şifreyle açılan Özel Kanal ekranı; çıkınca kilitlenir. */
@Composable
private fun AdultScreen(vm: MainViewModel) {
    val context = LocalContext.current
    BackHandler { vm.lockAdult() }
    Column(Modifier.fillMaxSize().background(Background)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.lockAdult() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kilitle ve çık", tint = Color.White) }
            Text("Özel Kanal", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.lockAdult() }) { Icon(Icons.Rounded.Lock, null); Spacer(Modifier.width(6.dp)); Text("Kilitle") }
        }
        val list = vm.adultList
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent1) }
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Eklediğin listelerde ya da IPTV hesaplarında özel kanal bulunamadı.", color = Muted)
            }
            else -> LazyVerticalGrid(GridCells.Adaptive(130.dp), contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(list, key = { i, c -> "$i|${c.url}" }) { i, c ->
                    ChannelCard(c, false, { PlayerActivity.start(context, list, i) }, {})
                }
            }
        }
    }
}
