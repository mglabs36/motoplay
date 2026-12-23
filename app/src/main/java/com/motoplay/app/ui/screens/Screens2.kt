package com.motoplay.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.motoplay.app.R
import com.motoplay.app.data.*
import com.motoplay.app.media.MediaHub
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.RideService
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.ui.theme.MotoPalette
import com.motoplay.app.ui.theme.Palettes
import com.motoplay.app.util.Fmt
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Nav
import com.motoplay.app.util.has
import com.motoplay.app.util.toast
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

// ------------------------------------------------------------------ yardımcılar
class PickPhone : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit) =
        Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE)
    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = if (resultCode == Activity.RESULT_OK) intent?.data else null
}

fun readPickedContact(ctx: Context, uri: Uri): Contact? = runCatching {
    ctx.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
        if (c.moveToFirst()) Contact(c.getString(0) ?: "Kişi", c.getString(1) ?: "") else null
    }
}.getOrNull()

fun copyToFiles(ctx: Context, uri: Uri, name: String): String? = copyImage(ctx, uri, name)

/**
 * Seçilen fotoğrafı EXIF yönüne göre düzeltip (ters/yan görünmesin) küçülterek JPEG olarak kaydeder.
 */
fun copyImage(ctx: Context, uri: Uri, name: String, maxSide: Int = 1600): String? = runCatching {
    val cr = ctx.contentResolver
    val orientation = cr.openInputStream(uri)?.use { androidx.exifinterface.media.ExifInterface(it).getAttributeInt(
        androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL) }
        ?: androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) } ?: return null
    val m = android.graphics.Matrix()
    when (orientation) {
        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
        androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
    }
    var scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
    if (scale < 1f) m.postScale(scale, scale)
    val out = if (m.isIdentity) bmp else android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    val f = File(ctx.filesDir, name.substringBeforeLast('.') + ".jpg")
    f.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
    f.absolutePath
}.getOrNull()

@Composable
private fun ContactList(title: String, list: List<Contact>, onChange: (List<Contact>) -> Unit, max: Int = 8) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    var manualName by remember { mutableStateOf("") }
    var manualPhone by remember { mutableStateOf("") }
    var showManual by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickPhone()) { uri ->
        uri?.let { readPickedContact(ctx, it) }?.let { c -> if (list.none { it.phone == c.phone }) onChange(list + c) }
    }
    SectionTitle(title)
    list.forEach { c ->
        SettingRow(c.name, c.phone, Icons.Filled.Person) {
            IconButton(onClick = { onChange(list - c) }) { Icon(Icons.Filled.Delete, "Sil", tint = p.muted) }
        }
    }
    if (list.size < max) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton("Rehberden seç", Icons.Filled.Contacts, Modifier.weight(1f), filled = false, height = 56.dp) {
            runCatching { picker.launch(Unit) }.onFailure { ctx.toast("Rehber açılamadı") }
        }
        BigButton("Elle ekle", Icons.Filled.Dialpad, Modifier.weight(1f), filled = false, height = 56.dp) { showManual = !showManual }
    }
    if (showManual) {
        MotoTextField(manualName, { manualName = it }, "Ad")
        MotoTextField(manualPhone, { manualPhone = it }, "Telefon (+90…)", number = true)
        BigButton("Ekle", Icons.Filled.Check, Modifier.fillMaxWidth(), height = 56.dp) {
            if (manualPhone.isNotBlank()) {
                onChange(list + Contact(manualName.ifBlank { manualPhone }, manualPhone.trim()))
                manualName = ""; manualPhone = ""; showManual = false
            }
        }
    }
}

// ------------------------------------------------------------------ Yakıt
@Composable
fun FuelScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val fuel by Store.fuel.collectAsState()
    val st by Store.settings.collectAsState()
    val stats = remember(fuel) { Calc.fuel(fuel) }
    val odo = Store.odometerKm()
    var liters by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var km by remember { mutableStateOf("%.0f".format(odo)) }
    var full by remember { mutableStateOf(true) }
    ScreenScaffold("Yakıt", onBack = a.back) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Ortalama", stats.avgL100?.let { "%.1f".format(it) } ?: "--", Modifier.weight(1f), "L/100km")
            StatTile("Km maliyeti", stats.costPerKm?.let { "%.2f".format(it) } ?: "--", Modifier.weight(1f), "₺/km")
            StatTile("Menzil", Calc.rangeKm(st.tankLiters, stats, odo)?.let { it.roundToInt().toString() } ?: "--", Modifier.weight(1f), "km")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Bu ay", Fmt.money(stats.monthSpent), Modifier.weight(1f))
            StatTile("Toplam", Fmt.money(stats.totalSpent), Modifier.weight(1f))
            StatTile("Ort. litre fiyatı", stats.avgPricePerL?.let { Fmt.money(it) } ?: "--", Modifier.weight(1f))
        }
        SectionTitle("YAKIT EKLE")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MotoTextField(liters, { liters = it }, "Litre", Modifier.weight(1f), number = true)
            MotoTextField(price, { price = it }, "Tutar (₺)", Modifier.weight(1f), number = true)
        }
        MotoTextField(km, { km = it }, "Kilometre sayacı", number = true)
        SwitchRow("Depo tamamen dolduruldu", "Tüketim hesabı için depo dolu olmalı", full) { full = it }
        BigButton("Kaydet", Icons.Filled.Check, Modifier.fillMaxWidth()) {
            val l = liters.replace(',', '.').toFloatOrNull(); val pr = price.replace(',', '.').toFloatOrNull(); val k = km.replace(',', '.').toDoubleOrNull()
            if (l == null || pr == null || k == null) { ctx.toast("Litre, tutar ve km gir"); return@BigButton }
            Store.setFuel(fuel + FuelEntry(time = System.currentTimeMillis(), liters = l, price = pr, odoKm = k, full = full))
            if (k > odo) Store.setOdometer(k)
            liters = ""; price = ""
            ctx.toast("Yakıt kaydedildi")
        }
        SectionTitle("GEÇMİŞ")
        if (fuel.isEmpty()) EmptyHint("Henüz yakıt kaydı yok")
        fuel.sortedByDescending { it.time }.forEach { f ->
            SettingRow("%.2f L • %s".format(f.liters, Fmt.money(f.price)), "${Fmt.day(f.time)} • ${f.odoKm.roundToInt()} km" + if (f.full) " • dolu" else "", Icons.Filled.LocalGasStation) {
                IconButton(onClick = { Store.setFuel(fuel.filter { it.id != f.id }) }) { Icon(Icons.Filled.Delete, "Sil", tint = p.muted) }
            }
        }
    }
}

// ------------------------------------------------------------------ Bakım
@Composable
fun MaintenanceScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val maint by Store.maint.collectAsState()
    val odo = Store.odometerKm()
    var odoText by remember { mutableStateOf("%.0f".format(odo)) }
    var newName by remember { mutableStateOf("") }
    var newKm by remember { mutableStateOf("") }
    var newDays by remember { mutableStateOf("") }
    ScreenScaffold("Bakım", onBack = a.back) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MotoTextField(odoText, { odoText = it }, "Motorun güncel km'si", Modifier.weight(1f), number = true)
            BigButton("Güncelle", Icons.Filled.Check, height = 56.dp) {
                odoText.replace(',', '.').toDoubleOrNull()?.let { Store.setOdometer(it); ctx.toast("Kilometre güncellendi") }
            }
        }
        Text("Km sayacı, girdiğin değerin üzerine GPS ile ölçülen sürüşleri ekler.", color = p.muted, fontSize = 13.sp)
        maint.map { Calc.maint(it, odo) }.sortedByDescending { if (it.never) -1f else it.progress }.forEach { ms ->
            val col = when { ms.due -> p.danger; ms.soon -> p.accent2; else -> p.good }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ms.item.name, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        val every = listOfNotNull(
                            ms.item.intervalKm.takeIf { it > 0 }?.let { "$it km" }, ms.item.intervalDays.takeIf { it > 0 }?.let { "$it gün" }
                        ).joinToString(" / ")
                        Text(
                            if (ms.never) "Her $every • henüz işaretlenmedi"
                            else "Her $every • son: ${Fmt.day(ms.item.lastTime)}" + listOfNotNull(
                                ms.kmLeft?.let { if (it <= 0) "km doldu" else "${it.roundToInt()} km kaldı" },
                                ms.daysLeft?.let { if (it <= 0) "süre doldu" else "$it gün kaldı" }
                            ).joinToString(" • ", prefix = " • "),
                            color = if (ms.due) p.danger else p.muted, fontSize = 13.sp
                        )
                    }
                    BigButton("Yapıldı", Icons.Filled.Done, height = 46.dp, filled = false) {
                        Store.setMaint(maint.map { if (it.id == ms.item.id) it.copy(lastKm = odo, lastTime = System.currentTimeMillis()) else it })
                    }
                    IconButton(onClick = { Store.setMaint(maint.filter { it.id != ms.item.id }) }) { Icon(Icons.Filled.Delete, "Sil", tint = p.muted) }
                }
                if (!ms.never) {
                    Spacer(Modifier.height(8.dp))
                    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                        drawRoundRect(p.track, cornerRadius = CornerRadius(4f))
                        drawRoundRect(col, size = Size(size.width * ms.progress.coerceAtLeast(0.03f), size.height), cornerRadius = CornerRadius(4f))
                    }
                }
            }
        }
        SectionTitle("YENİ BAKIM KALEMİ")
        MotoTextField(newName, { newName = it }, "Ad (ör. Debriyaj ayarı)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MotoTextField(newKm, { newKm = it }, "Her … km", Modifier.weight(1f), number = true)
            MotoTextField(newDays, { newDays = it }, "Her … gün", Modifier.weight(1f), number = true)
        }
        BigButton("Ekle", Icons.Filled.Add, Modifier.fillMaxWidth()) {
            val k = newKm.toIntOrNull() ?: 0; val d = newDays.toIntOrNull() ?: 0
            if (newName.isBlank() || (k == 0 && d == 0)) { ctx.toast("Ad ve en az bir aralık gir"); return@BigButton }
            Store.setMaint(maint + MaintItem(name = newName, intervalKm = k, intervalDays = d))
            newName = ""; newKm = ""; newDays = ""
        }
    }
}

// ------------------------------------------------------------------ Acil durum
@Composable
fun EmergencyScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val s by RideRepo.state.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf(st.sosMessage) }
    ScreenScaffold("Acil durum", onBack = a.back) {
        BigButton("Acil SMS gönder", Icons.Filled.Warning, Modifier.fillMaxWidth(), color = p.danger, height = 80.dp) { confirm = true }
        SosStatusList()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("112'yi ara", Icons.Filled.Call, Modifier.weight(1f), color = p.danger, filled = false) {
                ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))
            }
            BigButton("Konumu paylaş", Icons.Filled.Share, Modifier.weight(1f), filled = false) {
                if (s.lat.isNaN()) ctx.toast("Konum yok") else Nav.share(ctx, "Konumum: " + Geo.mapsLink(s.lat, s.lon))
            }
        }
        if (!ctx.has(Manifest.permission.SEND_SMS)) Text("SMS izni verilmemiş: Ayarlar > İzinler'den ver, yoksa acil mesaj gönderilemez.", color = p.danger, fontSize = 13.sp)
        ContactList("ACİL DURUM KİŞİLERİ", st.emergencyContacts, { l -> Store.updateSettings { it.copy(emergencyContacts = l) } }, 5)
        SettingsGroup("Düşme algılama", footer = "Düşük eşik daha hassastır ama bozuk yolda yanlış alarm verebilir. Önerilen: 4-5 g.") {
            SwitchRow("Düşme algılama", "Sert darbe + hareketsizlik veya motorun yerde kalması", st.crashDetection, Icons.Filled.Warning) { v ->
                Store.updateSettings { it.copy(crashDetection = v) }
            }
            SliderRow("Darbe eşiği", st.crashG, 3f..8f, 0, { "%.1f g".format(it) }) { v -> Store.updateSettings { it.copy(crashG = (v * 2).roundToInt() / 2f) } }
            SliderRow("İptal için geri sayım", st.crashCountdownSec.toFloat(), 10f..90f, 0, { "${it.roundToInt()} sn" }) { v -> Store.updateSettings { it.copy(crashCountdownSec = v.roundToInt()) } }
            SwitchRow("SMS'ten sonra otomatik ara", "Geri sayım bitince ilk acil kişi hoparlörden aranır. 112 kendiliğinden aranmaz.", st.autoCall, Icons.Filled.Call) { v ->
                if (v && !ctx.has(Manifest.permission.CALL_PHONE)) { ctx.toast("Önce İzinler'den Telefon izni ver"); a.open(Screen.Permissions) } else Store.updateSettings { it.copy(autoCall = v) }
            }
            SettingRow("Kaza anı kayıtları", "Düşmeden önceki 60 saniyenin verisi", Icons.Filled.VerifiedUser, onClick = { a.open(Screen.Incidents) })
            SettingRow("Alarmı test et", "Geri sayımı gösterir, SMS gönderilmez", Icons.Filled.PlayArrow, onClick = { RideRepo.send(RideRepo.Command.TestCrash) })
        }
        MotoTextField(msg, { msg = it; Store.updateSettings { s2 -> s2.copy(sosMessage = it) } }, "Acil mesaj metni (sonuna konum linki eklenir)", singleLine = false)
        SettingsGroup("Canlı konum") {
            SwitchRow("Sürüşte konumu periyodik gönder", "Kayıt sırasında acil kişilere SMS ile konum linki", st.periodicLocationSms, Icons.Filled.LocationOn) { v ->
                Store.updateSettings { it.copy(periodicLocationSms = v) }
            }
            if (st.periodicLocationSms) SliderRow("Gönderim aralığı", st.periodicLocationMin.toFloat(), 10f..120f, 0, { "${(it / 10).roundToInt() * 10} dk" }) { v ->
                Store.updateSettings { it.copy(periodicLocationMin = (v / 10).roundToInt() * 10) }
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Acil SMS gönderilsin mi?") },
        text = { Text("${st.emergencyContacts.size} kişiye konumunla birlikte mesaj gidecek.") },
        confirmButton = { TextButton(onClick = { com.motoplay.app.ride.Sos.send(ctx); confirm = false }) { Text("GÖNDER", color = p.danger) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Vazgeç") } })
}

// ------------------------------------------------------------------ Kişiler ve iletişim
@Composable
fun ContactsScreen() {
    val a = LocalActions.current
    val st by Store.settings.collectAsState()
    var reply by remember { mutableStateOf(st.autoReplyText) }
    ScreenScaffold("Kişiler ve iletişim", onBack = a.back) {
        ContactList("FAVORİ KİŞİLER (tek dokunuşla ara)", st.favoriteContacts, { l -> Store.updateSettings { it.copy(favoriteContacts = l) } }, 8)
        SettingsGroup("Aramalar") {
            SwitchRow("Gelen arama kartı", "Büyük Aç / Reddet düğmeleri", st.callCard, Icons.Filled.Call) { v -> Store.updateSettings { it.copy(callCard = v) } }
        }
        SettingsGroup("Sürüşteyken mesajlar") {
            SwitchRow("Otomatik yanıt", "Kayıt sırasında gelen SMS ve cevapsız aramalara yanıt ver (kişi başı 15 dk'da bir)", st.autoReply, Icons.Filled.Reply) { v ->
                Store.updateSettings { it.copy(autoReply = v) }
            }
            SwitchRow("Gelen SMS'i sesli oku", "Kaskındaki kulaklıktan duyarsın", st.readMessages, Icons.Filled.RecordVoiceOver) { v ->
                Store.updateSettings { it.copy(readMessages = v) }
            }
        }
        MotoTextField(reply, { reply = it; Store.updateSettings { s2 -> s2.copy(autoReplyText = it) } }, "Otomatik yanıt metni", singleLine = false)
    }
}

// ------------------------------------------------------------------ Temalar
@Composable
fun ThemesScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val wallPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { copyToFiles(ctx, it, "wallpaper_${System.currentTimeMillis()}.img") }?.let { path ->
            st.wallpaperPath?.let { old -> File(old).delete() }
            Store.updateSettings { it.copy(wallpaperPath = path) }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            val txt = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            Store.updateSettings { Json.applyTheme(it, JSONObject(txt)) }
        }.onSuccess { ctx.toast("Tema yüklendi") }.onFailure { ctx.toast("Geçersiz tema dosyası") }
    }
    ScreenScaffold("Temalar", onBack = a.back, subtitle = "${Palettes.all.size} hazır tema • ${st.customThemes.size} kendi temam") {
        SectionTitle("TEMALARIM")
        FlowRowCompat(spacing = 10.dp) {
            Column(
                Modifier.width(150.dp).height(122.dp).clip(RoundedCornerShape(18.dp)).background(p.accent.copy(alpha = 0.1f))
                    .border(2.dp, p.accent.copy(alpha = 0.6f), RoundedCornerShape(18.dp)).clickable { a.open(Screen.ThemeEditor(null)) }.padding(12.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.AddCircle, null, tint = p.accent, modifier = Modifier.size(36.dp))
                Text("Sıfırdan tema", color = p.accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            st.customThemes.forEach { ct ->
                val pal = Palettes.fromCustom(ct)
                Box {
                    ThemePreview(pal, selected = st.themeId == ct.id) {
                        Store.updateSettings { it.copy(themeId = ct.id, accentArgb = 0L, gaugeStyle = pal.defaultGauge) }
                    }
                    Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                        .clickable { a.open(Screen.ThemeEditor(ct.id)) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Edit, "Düzenle", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        SectionTitle("HAZIR TEMALAR")
        FlowRowCompat(spacing = 10.dp) {
            Palettes.all.forEach { pal -> ThemePreview(pal, selected = st.themeId == pal.id) { Store.updateSettings { it.copy(themeId = pal.id, gaugeStyle = pal.defaultGauge) } } }
        }
        BigButton("Bu temayı düzenleyerek kendi temanı yap", Icons.Filled.Brush, Modifier.fillMaxWidth(), filled = false) {
            val base = Palettes.find(st.themeId, st.customThemes)
            val ct = Palettes.toCustom(base, base.name + " (benim)")
            Store.updateSettings { it.copy(customThemes = it.customThemes + ct) }
            a.open(Screen.ThemeEditor(ct.id))
        }
        SectionTitle("VURGU RENGİ")
        FlowRowCompat(spacing = 10.dp) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(p.surface2).border(if (st.accentArgb == 0L) 3.dp else 0.dp, p.text, CircleShape)
                .clickable { Store.updateSettings { it.copy(accentArgb = 0L) } }, contentAlignment = Alignment.Center) { Text("Tema", color = p.text, fontSize = 13.sp) }
            Palettes.accents.forEach { c ->
                Box(Modifier.size(52.dp).clip(CircleShape).background(Color(c.toInt())).border(if (st.accentArgb == c) 3.dp else 0.dp, p.text, CircleShape)
                    .clickable { Store.updateSettings { it.copy(accentArgb = c) } })
            }
        }
        SectionTitle("HIZ GÖSTERGESİ (${GaugeStyle.entries.size} STİL)")
        com.motoplay.app.ui.widgets.GaugePicker(st.gaugeStyle) { g -> Store.updateSettings { it.copy(gaugeStyle = g) } }
        SliderRow("Gösterge üst sınırı", st.gaugeMax.toFloat(), 120f..320f, 9, { "${it.roundToInt()} km/sa" }) { v -> Store.updateSettings { it.copy(gaugeMax = (v / 20).roundToInt() * 20) } }
        SectionTitle("GECE / GÜNDÜZ")
        SwitchRow("Otomatik gece-gündüz", "Gün doğumu/batımına göre gündüz teması ile seçili tema arasında geçer", st.autoDayNight, Icons.Filled.Brightness4) { v ->
            Store.updateSettings { it.copy(autoDayNight = v) }
        }
        if (st.autoDayNight) ChoiceRow("Gündüz teması", Palettes.all.filter { it.isLight } + st.customThemes.map { Palettes.fromCustom(it) },
            Palettes.find(st.dayThemeId, st.customThemes), { it.name }) { pal -> Store.updateSettings { it.copy(dayThemeId = pal.id) } }
        SectionTitle("HAREKETLİ ARKA PLAN")
        ChoiceRow("Arka plan efekti", listOf("none", "particles", "lines", "aurora", "grid"), st.bgAnim,
            { when (it) { "particles" -> "Parçacıklar"; "lines" -> "Hız çizgileri"; "aurora" -> "Aurora"; "grid" -> "Retro ızgara"; else -> "Kapalı" } }) { v -> Store.updateSettings { it.copy(bgAnim = v) } }
        SwitchRow("Kart açılış animasyonu", "Sayfa açılınca kartlar sırayla belirir", st.cardAnim, Icons.Filled.Animation) { v -> Store.updateSettings { it.copy(cardAnim = v) } }
        SectionTitle("SAYFA GEÇİŞLERİ")
        ChoiceRow("Geçiş animasyonu", Transition.entries.toList(), st.transition, { it.label }) { t -> Store.updateSettings { it.copy(transition = t) } }
        ChoiceRow("Sayfa göstergesi", IndicatorStyle.entries.toList(), st.indicator, { it.label }) { t -> Store.updateSettings { it.copy(indicator = t) } }
        SliderRow("Kaydırma hassasiyeti", st.swipeSensitivity, 0f..1f, 0, { if (it > 0.66f) "Yüksek" else if (it > 0.33f) "Orta" else "Düşük" }) { v ->
            Store.updateSettings { it.copy(swipeSensitivity = v) }
        }
        Text("Eldivenle kullanırken yüksek hassasiyet kısa bir kaydırmayla sayfa değiştirir.", color = p.muted, fontSize = 13.sp)
        SectionTitle("ARKA PLAN")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Fotoğraf seç", Icons.Filled.Image, Modifier.weight(1f), filled = false, height = 56.dp) {
                wallPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            if (st.wallpaperPath != null) BigButton("Kaldır", Icons.Filled.Delete, Modifier.weight(1f), filled = false, height = 56.dp) {
                st.wallpaperPath?.let { File(it).delete() }; Store.updateSettings { it.copy(wallpaperPath = null) }
            }
        }
        if (st.wallpaperPath != null) SliderRow("Karartma", st.wallpaperDim, 0f..0.9f, 0, { "%${(it * 100).roundToInt()}" }) { v -> Store.updateSettings { it.copy(wallpaperDim = v) } }
        SectionTitle("PAYLAŞ")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Temayı dışa aktar", Icons.Filled.Upload, Modifier.weight(1f), filled = false, height = 56.dp) {
                val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                val f = File(dir, "motoplay-tema.json").apply { writeText(Json.themeOnly(st).toString(2)) }
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Temayı paylaş"))
            }
            BigButton("Tema yükle", Icons.Filled.Download, Modifier.weight(1f), filled = false, height = 56.dp) {
                importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
            }
        }
    }
}

@Composable
private fun ThemePreview(pal: MotoPalette, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(18.dp)).background(pal.bg)
            .border(if (selected) 3.dp else 1.dp, if (selected) pal.accent else pal.track, RoundedCornerShape(18.dp))
            .clickable { onClick() }.padding(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape((pal.radius / 2.6f).dp)).background(pal.surface), contentAlignment = Alignment.Center) {
                Text("88", color = pal.text, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, fontFamily = pal.digitFont)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(56.dp, 25.dp).clip(RoundedCornerShape(8.dp)).background(pal.accent))
                Box(Modifier.size(56.dp, 25.dp).clip(RoundedCornerShape(8.dp)).background(pal.surface2))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(pal.name, color = pal.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

// ------------------------------------------------------------------ Düzen / profiller
@Composable
fun LayoutScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val profiles by Store.profiles.collectAsState()
    val st by Store.settings.collectAsState()
    val active = profiles.firstOrNull { it.id == st.activeProfileId } ?: profiles.first()
    var newName by remember { mutableStateOf("") }
    var presetConfirm by remember { mutableStateOf<Pair<String, () -> List<DashPage>>?>(null) }
    ScreenScaffold("Düzen ve profiller", onBack = a.back) {
        Text("Profil = sayfaların ve kartların bütün bir düzeni. Ör. \"Şehir içi\" ve \"Uzun yol\" arasında tek dokunuşla geç.", color = p.muted, fontSize = 13.sp)
        SectionTitle("PROFİLLER")
        profiles.forEach { pr ->
            SettingRow(pr.name, "${pr.pages.size} sayfa" + if (pr.id == active.id) " • etkin" else "", Icons.Filled.Dashboard,
                onClick = { Store.updateSettings { it.copy(activeProfileId = pr.id) } }) {
                Row {
                    IconButton(onClick = {
                        Store.setProfiles(profiles + pr.copy(id = newId(), name = pr.name + " (kopya)", pages = pr.pages.map { pg -> pg.copy(id = newId(), widgets = pg.widgets.map { it.copy(id = newId()) }) }))
                    }) { Icon(Icons.Filled.ContentCopy, "Kopyala", tint = p.muted) }
                    if (profiles.size > 1) IconButton(onClick = { Store.setProfiles(profiles.filter { it.id != pr.id }) }) { Icon(Icons.Filled.Delete, "Sil", tint = p.muted) }
                    if (pr.id == active.id) Icon(Icons.Filled.CheckCircle, null, tint = p.accent, modifier = Modifier.padding(12.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MotoTextField(newName, { newName = it }, "Yeni profil adı", Modifier.weight(1f))
            BigButton("Oluştur", Icons.Filled.Add, height = 56.dp) {
                if (newName.isBlank()) return@BigButton
                val pr = LayoutProfile(name = newName, pages = Defaults.cityPages())
                Store.setProfiles(profiles + pr); Store.updateSettings { it.copy(activeProfileId = pr.id) }
                newName = ""; ctx.toast("Profil oluşturuldu")
            }
        }
        SectionTitle("\"${active.name}\" SAYFALARI")
        active.pages.forEachIndexed { i, pg ->
            SettingRow(pg.name, "${pg.widgets.size} kart", com.motoplay.app.ui.pageIcon(pg.icon)) {
                Row {
                    IconButton(onClick = { if (i > 0) Store.updateActiveProfile { pr -> pr.copy(pages = pr.pages.toMutableList().apply { add(i - 1, removeAt(i)) }) } }) {
                        Icon(Icons.Filled.ArrowUpward, "Yukarı", tint = p.muted)
                    }
                    IconButton(onClick = { if (i < active.pages.size - 1) Store.updateActiveProfile { pr -> pr.copy(pages = pr.pages.toMutableList().apply { add(i + 1, removeAt(i)) }) } }) {
                        Icon(Icons.Filled.ArrowDownward, "Aşağı", tint = p.muted)
                    }
                    if (active.pages.size > 1) IconButton(onClick = { Store.updateActiveProfile { pr -> pr.copy(pages = pr.pages.filter { it.id != pg.id }) } }) {
                        Icon(Icons.Filled.Delete, "Sil", tint = p.muted)
                    }
                }
            }
        }
        BigButton("Sayfaları düzenle (kart ekle, taşı, boyutlandır)", Icons.Filled.Edit, Modifier.fillMaxWidth(), filled = false) { a.back(); a.enterEdit() }
        SectionTitle("HAZIR DÜZENLER")
        Defaults.presets().forEach { pre ->
            SettingRow(pre.first, "Etkin profilin sayfalarını bununla değiştir", Icons.Filled.AutoAwesome, onClick = { presetConfirm = pre })
        }
    }
    presetConfirm?.let { pre ->
        AlertDialog(onDismissRequest = { presetConfirm = null },
            title = { Text("\"${pre.first}\" uygulansın mı?") },
            text = { Text("\"${active.name}\" profilindeki sayfalar değişecek.") },
            confirmButton = { TextButton(onClick = { Store.updateActiveProfile { it.copy(pages = pre.second()) }; presetConfirm = null; a.back() }) { Text("Uygula") } },
            dismissButton = { TextButton(onClick = { presetConfirm = null }) { Text("Vazgeç") } })
    }
}

// ------------------------------------------------------------------ Ayarlar
@SuppressLint("MissingPermission")
@Composable
fun SettingsScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    var btList by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    ScreenScaffold("Ayarlar", onBack = a.back) {
        // Profil kartı
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.surface)
            .border(1.dp, p.stroke, RoundedCornerShape(22.dp)).clickable { a.open(Screen.Bike) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.motoplay_logo), null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(st.bikeName, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(listOf(st.bikeModel, st.bikeYear).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "Motor bilgilerini ekle" } +
                    "  •  %.0f km".format(Store.odometerKm()), color = p.muted, fontSize = 14.sp)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = p.muted)
        }
        SettingsGroup("Sürüş") {
            SwitchRow("Otomatik sürüş kaydı", "12 km/sa üstünde başlar, 3 dk durunca biter ve park yeri kaydedilir", st.autoRecord, Icons.Filled.FiberManualRecord) { v -> Store.updateSettings { it.copy(autoRecord = v) } }
            SwitchRow("Sesli uyarılar", "Kask interkomu / kulaklıktan", st.voiceAlerts, Icons.Filled.RecordVoiceOver) { v -> Store.updateSettings { it.copy(voiceAlerts = v) } }
            SliderRow("Mola hatırlatıcısı", st.breakReminderMin.toFloat(), 0f..240f, 0, { if (it < 1f) "Kapalı" else "${((it / 15).roundToInt() * 15)} dk" }) { v ->
                Store.updateSettings { it.copy(breakReminderMin = (v / 15).roundToInt() * 15) }
            }
            ChoiceRow("Kişisel hız alarmı", listOf(0, 90, 110, 120, 130, 150), st.speedAlarm, { if (it == 0) "Kapalı" else "$it" }) { v -> Store.updateSettings { it.copy(speedAlarm = v) } }
        }
        SettingsGroup("Yol uyarıları", footer = "Hız sınırı ve kamera verileri OpenStreetMap'ten gelir; her yerde eksiksiz olmayabilir.") {
            SwitchRow("Hız sınırı uyarısı", "İnternet gerekir", st.speedLimitAlerts, Icons.Filled.Block) { v -> Store.updateSettings { it.copy(speedLimitAlerts = v) } }
            if (st.speedLimitAlerts) SliderRow("Uyarı toleransı", st.speedTolerance.toFloat(), 0f..20f, 0, { "+${it.roundToInt()} km/sa" }) { v -> Store.updateSettings { it.copy(speedTolerance = v.roundToInt()) } }
            SwitchRow("Hız kamerası uyarısı", "Yaklaşınca sesli ve görsel uyarı", st.cameraAlerts, Icons.Filled.CameraAlt) { v -> Store.updateSettings { it.copy(cameraAlerts = v) } }
            SwitchRow("Yalnız gidiş yönündeki kameralar", "Yan yoldaki ve arkada kalan kameralar için uyarmaz", st.cameraDirection, Icons.Filled.Explore) { v -> Store.updateSettings { it.copy(cameraDirection = v) } }
            SwitchRow("Yan rüzgar ve buzlanma uyarısı", "Gidiş yönüne göre hesaplanır", st.roadAlerts, Icons.Filled.AcUnit) { v -> Store.updateSettings { it.copy(roadAlerts = v) } }
            SwitchRow("Rota üstü hava uyarısı", "Varacağın saatte yağmur, kar ya da fırtına varsa söyler", st.routeWxAlerts, Icons.Filled.Route) { v -> Store.updateSettings { it.copy(routeWxAlerts = v) } }
            SettingRow("Çevrimdışı harita ve kameralar", null, Icons.Filled.DownloadForOffline, onClick = { a.open(Screen.Offline) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SwitchRow("Yağmur uyarısı", "Sürüşteyken 2 saat içinde yağmur bekleniyorsa", st.rainAlerts, Icons.Filled.Umbrella) { v -> Store.updateSettings { it.copy(rainAlerts = v) } }
            SwitchRow("Keskin viraj uyarısı", "Navigasyon açıkken, 35 km/sa üstünde önceden sesli uyarı", st.curveAlerts, Icons.Filled.TurnSlightRight) { v -> Store.updateSettings { it.copy(curveAlerts = v) } }
        }
        SettingsGroup("Yatış ve G-kuvveti", footer = "Kalibrasyon: telefon tutucudayken ve motor dik dururken (yan sehpada değil) yap.") {
            SettingRow("Yatış açısını sıfırla", "Şu anki duruşu 0° kabul et", Icons.Filled.CenterFocusStrong, onClick = { RideRepo.send(RideRepo.Command.CalibrateLean); ctx.toast("Sıfırlandı") })
            SwitchRow("Yönü ters çevir", "Sola yatınca SAĞ gösteriyorsa aç", st.leanInvert, Icons.Filled.SwapHoriz) { v -> Store.updateSettings { it.copy(leanInvert = v) } }
        }
        SettingsGroup("Ekran", footer = "Kilitliyken telefonu çevirsen de ekran seçtiğin yönde kalır. Üst çubuktaki \"Kilitli\" etiketine dokunarak da açabilirsin.") {
            ChoiceRow("Ekran yönü", listOf(0, 1, 2), st.orientationLock, { when (it) { 1 -> "Yatayda kilitli"; 2 -> "Dikeyde kilitli"; else -> "Serbest" } }) { v ->
                if (v == 0) com.motoplay.app.OrientState.unlock() else Store.updateSettings { it.copy(orientationLock = v) }
            }
            SwitchRow("Döndürünce kilit önerisi", "Ekran dönünce kısa süre \"Bu yönde kilitle\" düğmesi göster", st.rotationHint, Icons.Filled.ScreenRotation) { v -> Store.updateSettings { it.copy(rotationHint = v) } }
            SwitchRow("Küçük pencere", "Kayıt ya da navigasyon sürerken başka uygulamaya geçince hız ve dönüş köşede kalır", st.pip, Icons.Filled.PictureInPicture) { v -> Store.updateSettings { it.copy(pip = v) } }
            SwitchRow("Ekranı açık tut", null, st.keepScreenOn, Icons.Filled.LightMode) { v -> Store.updateSettings { it.copy(keepScreenOn = v) } }
            SwitchRow("Güneş modu", "Parlaklığı en yükseğe çıkarır", st.sunMode, Icons.Filled.WbSunny) { v -> Store.updateSettings { it.copy(sunMode = v) } }
            SwitchRow("Dokunsal titreşim", "Düğmelere basınca hafif titreşim", st.haptics, Icons.Filled.Vibration) { v -> Store.updateSettings { it.copy(haptics = v) } }
            SettingRow("Temalar ve geçişler", null, Icons.Filled.Palette, onClick = { a.open(Screen.Themes) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("Düzen ve profiller", null, Icons.Filled.Dashboard, onClick = { a.open(Screen.Layout) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
        }
        SettingsGroup("Navigasyon") {
            ChoiceRow("Rota tercihi", com.motoplay.app.net.OsmApi.routePrefs.map { it.first }, st.routePref,
                { id -> com.motoplay.app.net.OsmApi.routePrefs.first { it.first == id }.second }) { v -> Store.updateSettings { it.copy(routePref = v) } }
            ChoiceRow("Yol tarifi uygulaması", NavApp.entries.toList(), st.navApp, { it.label }) { n -> Store.updateSettings { it.copy(navApp = n) } }
        }
        SettingsGroup("Kumanda ve dokunma", footer = "Gidon kumandası: sağ/sol = sayfa, orta = sesli komut, yukarı = oynat/duraklat, aşağı = sonraki şarkı, X/F1 = dokunma kilidi.") {
            SwitchRow("Bluetooth gidon kumandası", "Yön tuşlu kumandalar ve klavyeler", st.remoteKeys, Icons.Filled.SettingsRemote) { v -> Store.updateSettings { it.copy(remoteKeys = v) } }
            SwitchRow("Ses tuşlarıyla sayfa değiştir", "Panel açıkken ses + / − sayfa çevirir", st.volumeKeysPages, Icons.Filled.VolumeUp) { v -> Store.updateSettings { it.copy(volumeKeysPages = v) } }
            SwitchRow("Sürüşte otomatik dokunma kilidi", "25 km/sa üstünde ekran kilitlenir, durunca açılır", st.touchLockAuto, Icons.Filled.LockClock) { v -> Store.updateSettings { it.copy(touchLockAuto = v) } }
        }
        SettingsGroup("Bluetooth (kask interkomu)") {
            SwitchRow("Bağlanınca MotoPlay'i aç", st.btDeviceName?.let { "Cihaz: $it" } ?: "Önce cihaz seç", st.btAutoOpen, Icons.Filled.Bluetooth) { v ->
                Store.updateSettings { it.copy(btAutoOpen = v) }
            }
            SettingRow("Cihaz seç", st.btDeviceName ?: "Seçilmedi", Icons.Filled.BluetoothSearching, onClick = {
                if (Build.VERSION.SDK_INT >= 31 && !ctx.has(Manifest.permission.BLUETOOTH_CONNECT)) { ctx.toast("Önce İzinler'den Bluetooth izni ver"); a.open(Screen.Permissions); return@SettingRow }
                btList = runCatching {
                    ctx.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices?.map { (it.name ?: it.address) to it.address } ?: emptyList()
                }.getOrDefault(emptyList())
            })
            btList?.let { list ->
                if (list.isEmpty()) SettingRow("Eşleşmiş cihaz yok", null)
                list.forEach { (name, addr) ->
                    SettingRow(name, addr, Icons.Filled.Headset, onClick = {
                        Store.updateSettings { it.copy(btDeviceAddress = addr, btDeviceName = name, btAutoOpen = true) }; btList = null
                    })
                }
            }
        }
        SettingsGroup("Akıllı saat", footer = "Uyarılar bildirim olarak gönderilir. Zepp ya da saatinin uygulamasında MotoPlay bildirimlerine izin ver; saat titreyerek gösterir.") {
            SwitchRow("Uyarıları saate gönder", "Dönüş, hız kamerası, yol koşulu ve hararet", st.watchAlerts, Icons.Filled.Watch) { v ->
                Store.updateSettings { it.copy(watchAlerts = v) }
                if (v) com.motoplay.app.ride.WatchAlerts.show(ctx, "MotoPlay", "Saat uyarıları açık")
            }
        }
        SettingsGroup("Motor") {
            SettingRow("Garaj", "Birden fazla motor", Icons.Filled.Garage, onClick = { a.open(Screen.Garage) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("Motor verisi (OBD)", st.obdName ?: "Adaptör seçilmedi", Icons.Filled.Bluetooth, onClick = { a.open(Screen.Obd) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("Yol kamerası", null, Icons.Filled.Videocam, onClick = { a.open(Screen.Cam) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SwitchRow("Bakım ve belge hatırlatmaları", "Uygulama kapalıyken de bildirim gelir", st.bgReminders, Icons.Filled.NotificationsActive) { v -> Store.updateSettings { it.copy(bgReminders = v) } }
        }
        SettingsGroup("Diğer") {
            SettingRow("Güncellemeler", null, Icons.Filled.SystemUpdate, onClick = { a.open(Screen.Update) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("Bildirimler", "${st.notifApps.size} uygulama seçili", Icons.Filled.Notifications, onClick = { a.open(Screen.NotifApps) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("Kişiler ve otomatik yanıt", null, Icons.Filled.Contacts, onClick = { a.open(Screen.Contacts) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("Acil durum", null, Icons.Filled.Warning, iconColor = p.danger, onClick = { a.open(Screen.Emergency) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("Yedekleme ve geri yükleme", null, Icons.Filled.Backup, onClick = { a.open(Screen.Backup) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("İzinler", "Konum, bildirim, SMS, telefon, rehber, Bluetooth", Icons.Filled.Security, onClick = { a.open(Screen.Permissions) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("Hakkında", null, Icons.Filled.Info, onClick = { a.open(Screen.About) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            SettingRow("MotoPlay'i kapat", "Arka plandaki sürüş servisini durdurur", Icons.Filled.PowerSettingsNew, iconColor = p.danger, onClick = {
                RideService.stop(ctx); (ctx as? Activity)?.finishAffinity()
            })
        }
        Text("MotoPlay • MGLabs by Mahsun", color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

// ------------------------------------------------------------------ İzinler
data class PermItem(val title: String, val desc: String, val perms: List<String>, val icon: androidx.compose.ui.graphics.vector.ImageVector, val required: Boolean = false)

fun permItems(): List<PermItem> = buildList {
    add(PermItem("Konum", "Hız, harita, sürüş kaydı ve acil konum için (zorunlu)", listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), Icons.Filled.LocationOn, true))
    if (Build.VERSION.SDK_INT >= 33) add(PermItem("Bildirimler", "Sürüş durumu ve acil uyarılar", listOf(Manifest.permission.POST_NOTIFICATIONS), Icons.Filled.Notifications))
    add(PermItem("SMS", "Acil durum mesajı, otomatik yanıt, mesaj okuma", listOf(Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS), Icons.Filled.Sms))
    add(PermItem("Telefon", "Gelen arama kartı, aramayı açma/reddetme, favorileri arama",
        listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.CALL_PHONE), Icons.Filled.Call))
    add(PermItem("Rehber", "Arayanın adını göstermek için", listOf(Manifest.permission.READ_CONTACTS), Icons.Filled.Contacts))
    if (Build.VERSION.SDK_INT >= 31) add(PermItem("Bluetooth", "Kask interkomuna bağlanınca otomatik açılma", listOf(Manifest.permission.BLUETOOTH_CONNECT), Icons.Filled.Bluetooth))
}

@Composable
fun PermissionsScreen(onboarding: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    var tick by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val access by MediaHub.access.collectAsState()
    // Ekrana geri dönüldüğünde durumları tazele
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); tick++ } }
    val items = remember { permItems() }
    val locOk = remember(tick) { ctx.has(Manifest.permission.ACCESS_FINE_LOCATION) }
    ScreenScaffold(if (onboarding) "Hoş geldin!" else "İzinler", onBack = onDone) {
        if (onboarding) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.motoplay_logo), null, modifier = Modifier.size(110.dp).clip(RoundedCornerShape(22.dp)))
                Spacer(Modifier.width(16.dp))
                Text("MotoPlay'in tüm özellikleri için izinleri ver. İstediğin zaman Ayarlar > İzinler'den değiştirebilirsin.", color = p.text, fontSize = 16.sp)
            }
        }
        items.forEach { it2 ->
            val ok = remember(tick) { it2.perms.all { ctx.has(it) } }
            SettingRow(it2.title + if (it2.required) " *" else "", it2.desc, it2.icon, onClick = { if (!ok) launcher.launch(it2.perms.toTypedArray()) }) {
                if (ok) Icon(Icons.Filled.CheckCircle, null, tint = p.good, modifier = Modifier.size(30.dp))
                else BigButton("İzin ver", null, height = 44.dp, filled = it2.required) { launcher.launch(it2.perms.toTypedArray()) }
            }
        }
        SettingRow("Müzik kontrolü (bildirim erişimi)", "Şarkı adı, kapak ve kontrol için. Açılan listede MotoPlay'i aç.", Icons.Filled.MusicNote,
            onClick = { ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }) {
            if (access || MediaHub.hasAccess(ctx)) Icon(Icons.Filled.CheckCircle, null, tint = p.good, modifier = Modifier.size(30.dp))
            else Icon(Icons.Filled.ChevronRight, null, tint = p.muted)
        }
        SettingRow("Pil optimizasyonu", "Uzun sürüşlerde kaydın kesilmemesi için MotoPlay'i kısıtlamasız yap", Icons.Filled.BatteryAlert, onClick = {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        })
        if (Build.VERSION.SDK_INT >= 34) SettingRow("Tam ekran uyarılar", "Düşme algılandığında kilit ekranında uyarı göstermek için", Icons.Filled.Fullscreen, onClick = {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + ctx.packageName))) }
        })
        BigButton(if (onboarding) "Başla" else "Tamam", Icons.Filled.ArrowForward, Modifier.fillMaxWidth()) {
            if (onboarding && !locOk) ctx.toast("Konum izni olmadan hız ve harita çalışmaz")
            onDone()
        }
        Text("* zorunlu", color = p.muted, fontSize = 13.sp)
    }
}

