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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.iptvplayer.app.player.PlayerActivity
import com.iptvplayer.app.update.Updater

/** Ayarlar: bölümler listesi ve alt sayfalar. */
@Composable
fun SettingsScreen(vm: MainViewModel, openDubSettings: () -> Unit, openHelp: () -> Unit) {
    BackHandler { vm.back() }
    val privacyContext = LocalContext.current
    if (vm.adultOpen) { AdultScreen(vm); return }
    Column(Modifier.fillMaxSize().background(Background)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = Color.White) }
            Text(when (vm.settingsPage) { "parental" -> "Ebeveyn denetimi"; else -> "Ayarlar" },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (vm.settingsPage) {
                    "parental" -> parentalItems(vm)
                    else -> {
                        item { SettingRow(Icons.Rounded.ViewList, "Listeler ve hesaplar", "Kendi M3U listelerin ve IPTV hesapların") { vm.settingsOpen = false; vm.selectTab(Tab.LISTS) } }
                        item { SettingRow(Icons.Rounded.Info, "Gizlilik Politikası", "F TV verileri nasıl kullanır?") { openPlayPrivacy(privacyContext) } }
                        if (com.fk.playpresence.FkPlayPresence.available()) item { SettingRow(Icons.Rounded.Shield, "Anonim kullanım ölçümü", "İsteğe bağlı · Varsayılan kapalı") { (privacyContext as? android.app.Activity)?.let { com.fk.playpresence.FkPlayPresence.showConsent(it) } } }
                        item { SettingRow(Icons.Rounded.SystemUpdate, "Güncelleme", "Sürüm v${com.iptvplayer.app.BuildConfig.VERSION_NAME} · denetle") { openPlayUpdateListing(privacyContext) } }
                        item { Text("Film adı, puan ve resim bilgileri TMDB'den alınır. Bu ürün TMDB API'sini kullanır ancak TMDB tarafından onaylanmamış ya da sertifikalandırılmamıştır.",
                            color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) }
                    }
                }
            }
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
            action = if (vm.hasAdultPin) "Aç" else "Kaydet ve aç",
            onDismiss = { ask = false },
        ) { pin -> val ok = vm.unlockAdult(pin, newPin = !vm.hasAdultPin); if (ok) ask = false; ok }
    }
    if (vm.hasAdultPin) item {
        var change by remember { mutableStateOf(false) }
        var old by remember { mutableStateOf<String?>(null) }
        SettingRow(Icons.Rounded.Password, "Şifreyi değiştir", null) { change = true; old = null }
        if (change && old == null) PinDialog("Mevcut şifre", false, "Devam", { change = false }) { p ->
            if (vm.changeAdultPin(p, p)) { old = p; true } else false
        }
        if (change && old != null) PinDialog("Yeni şifre (4-8 rakam)", true, "Kaydet", { change = false }) { p ->
            vm.changeAdultPin(old!!, p).also { if (it) { change = false; vm.message = "Şifre değişti." } }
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

/**
 * Şifre girişi; yeni şifrede iki kez sorar. onPin true dönerse kapanır, false ise şifre yanlıştır.
 * Hatada iki kutu birden boşalır ve yazma üst kutudan başlar: yalnız üstteki silinince sonraki rakamlar alta gidiyordu (sahip 2026-12-24).
 */
@Composable
private fun PinDialog(title: String, confirmNew: Boolean, action: String, onDismiss: () -> Unit, onPin: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val fr = remember { FocusRequester() }
    val fr2 = remember { FocusRequester() }
    val okFocus = remember { FocusRequester() }
    fun submit() {
        val problem = when {
            pin.length < 4 -> "En az 4 rakam gir."
            confirmNew && pin2.isEmpty() -> { error = "Aynı şifreyi alttaki kutuya da yaz."; runCatching { fr2.requestFocus() }; return }
            confirmNew && pin != pin2 -> "İki şifre aynı değil. Baştan yaz."
            !onPin(pin) -> if (confirmNew) "Şifre kaydedilemedi. Yeniden dene." else "Şifre yanlış."
            else -> null
        }
        error = problem
        if (problem != null) { pin = ""; pin2 = ""; runCatching { fr.requestFocus() } }
    }
    // Kumanda: tek satırlık kutuda yukarı/aşağı ok imleci değil kutuyu değiştirir
    fun Modifier.arrows(up: FocusRequester?, down: FocusRequester) = onPreviewKeyEvent { e ->
        val target = when (e.key) { Key.DirectionDown -> down; Key.DirectionUp -> up; else -> return@onPreviewKeyEvent false }
        if (e.type == KeyEventType.KeyDown) target?.let { runCatching { it.requestFocus() } }
        true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, null) },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(pin, { if (it.length <= 8 && it.all(Char::isDigit)) { pin = it; error = null } },
                    label = { Text("Şifre") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(fr).arrows(null, if (confirmNew) fr2 else okFocus),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = if (confirmNew) ImeAction.Next else ImeAction.Done),
                    keyboardActions = KeyboardActions(onNext = { runCatching { fr2.requestFocus() } }, onDone = { submit() }))
                if (confirmNew) OutlinedTextField(pin2, { if (it.length <= 8 && it.all(Char::isDigit)) { pin2 = it; error = null } },
                    label = { Text("Şifre (tekrar)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(fr2).arrows(fr, okFocus),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }))
                error?.let { Text(it, color = Color(0xFFEF4444)) }
            }
        },
        confirmButton = { TextButton(onClick = { submit() }, modifier = Modifier.focusRequester(okFocus)) { Text(action) } },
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

internal fun openPlayPrivacy(context: android.content.Context) {
    val policy = android.net.Uri.parse("https://fk-game-gizlilik.bluechipmunk4.chatgpt.site/f-tv/")
    try {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, policy).addCategory(android.content.Intent.CATEGORY_BROWSABLE))
    } catch (_: android.content.ActivityNotFoundException) {
        android.app.AlertDialog.Builder(context).setTitle("Gizlilik Politikası")
            .setMessage(policy.toString()).setPositiveButton("Kapat", null).show()
    } catch (_: SecurityException) {
        android.app.AlertDialog.Builder(context).setTitle("Gizlilik Politikası")
            .setMessage(policy.toString()).setPositiveButton("Kapat", null).show()
    }
}

internal fun openPlayUpdateListing(context: android.content.Context) {
    val id = context.packageName
    val market = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$id"))
        .setPackage("com.android.vending")
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(market)
    } catch (_: android.content.ActivityNotFoundException) {
        val website = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=$id"))
            .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(website)
        } catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(context, "Google Play'i açıp F TV sayfasından güncellemeleri denetleyin.",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
