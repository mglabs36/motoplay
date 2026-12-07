package com.motoplay.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.motoplay.app.R
import com.motoplay.app.data.Store
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.util.Fmt
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Nav
import com.motoplay.app.util.toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ------------------------------------------------------------------ Hızlı ayarlar
@Composable
private fun ToggleTile(title: String, icon: ImageVector, on: Boolean, modifier: Modifier = Modifier, sub: String? = null, color: Color? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    val c = color ?: p.accent
    val fg = if (on) (if (c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f > 0.6f) Color.Black else Color.White) else p.text
    Key3D(
        modifier.height(118.dp), shape = RoundedCornerShape(24.dp),
        face = if (on) Brush.verticalGradient(listOf(lerpColor(c, Color.White, 0.12f), lerpColor(c, Color.Black, 0.1f))) else Brush.verticalGradient(listOf(p.surface2, p.surface)),
        side = if (on) lerpColor(c, Color.Black, 0.5f) else lerpColor(p.surface, Color.Black, 0.55f),
        border = if (on) Color.Transparent else p.stroke, depth = 5.dp, fill = true, onClick = onClick,
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, null, tint = if (on) fg else c, modifier = Modifier.size(30.dp))
            Column {
                Text(title, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (sub != null) Text(sub, color = if (on) fg.copy(alpha = 0.8f) else p.muted, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun QuickSettingsScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val s by RideRepo.state.collectAsState()
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    val perRow = if (landscape) 5 else 3
    ScreenScaffold("Hızlı ayarlar", onBack = a.back, subtitle = "Sürüşte en sık kullanılanlar") {
        data class T(val title: String, val icon: ImageVector, val on: Boolean, val sub: String? = null, val color: Color? = null, val act: () -> Unit)
        val tiles = listOf(
            T(if (s.recording) "Kaydı bitir" else "Kaydı başlat", if (s.recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, s.recording,
                if (s.recording) "%.1f km".format(s.distanceM / 1000) else null, p.danger) {
                RideRepo.send(if (s.recording) RideRepo.Command.StopRecording else RideRepo.Command.StartRecording)
            },
            T("Yön kilidi", Icons.Filled.ScreenLockRotation, st.orientationLock != 0, when (st.orientationLock) { 1 -> "Yatay kilitli"; 2 -> "Dikey kilitli"; else -> "Serbest" }) {
                if (st.orientationLock != 0) com.motoplay.app.OrientState.unlock() else com.motoplay.app.OrientState.lockCurrent(landscape)
            },
            T("Sesli uyarı", Icons.Filled.RecordVoiceOver, st.voiceAlerts) { Store.updateSettings { it.copy(voiceAlerts = !it.voiceAlerts) } },
            T("Bildirimler", Icons.Filled.Notifications, st.notifEnabled, "Uygulama içi") { Store.updateSettings { it.copy(notifEnabled = !it.notifEnabled) } },
            T("Güneş modu", Icons.Filled.WbSunny, st.sunMode, "Tam parlaklık", Color(0xFFFFB300)) { Store.updateSettings { it.copy(sunMode = !it.sunMode) } },
            T("Ekran açık", Icons.Filled.LightMode, st.keepScreenOn) { Store.updateSettings { it.copy(keepScreenOn = !it.keepScreenOn) } },
            T("Gece/gündüz", Icons.Filled.Brightness4, st.autoDayNight, "Otomatik tema") { Store.updateSettings { it.copy(autoDayNight = !it.autoDayNight) } },
            T("Hız sınırı", Icons.Filled.Block, st.speedLimitAlerts) { Store.updateSettings { it.copy(speedLimitAlerts = !it.speedLimitAlerts) } },
            T("Hız kamerası", Icons.Filled.CameraAlt, st.cameraAlerts) { Store.updateSettings { it.copy(cameraAlerts = !it.cameraAlerts) } },
            T("Oto. kayıt", Icons.Filled.Autorenew, st.autoRecord) { Store.updateSettings { it.copy(autoRecord = !it.autoRecord) } },
            T("Yağmur uyarısı", Icons.Filled.Umbrella, st.rainAlerts) { Store.updateSettings { it.copy(rainAlerts = !it.rainAlerts) } },
            T("Titreşim", Icons.Filled.Vibration, st.haptics) { Store.updateSettings { it.copy(haptics = !it.haptics) } },
            T("Park kaydet", Icons.Filled.LocalParking, false) { RideRepo.send(RideRepo.Command.SaveParking) },
            T("Dokunma kilidi", Icons.Filled.Lock, false, "Kilide basılı tutarak aç") { a.back(); com.motoplay.app.ui.TouchLock.toggle() },
            T("Oto. kilit", Icons.Filled.LockClock, st.touchLockAuto, "25 km/sa üstü") { Store.updateSettings { it.copy(touchLockAuto = !it.touchLockAuto) } },
            T("Viraj uyarısı", Icons.Filled.TurnSlightRight, st.curveAlerts) { Store.updateSettings { it.copy(curveAlerts = !it.curveAlerts) } },
            T("Grup sürüşü", Icons.Filled.Groups, st.groupCode != null, st.groupCode) { a.back(); a.open(Screen.Group) },
            T("Yatışı sıfırla", Icons.Filled.CenterFocusStrong, false) { RideRepo.send(RideRepo.Command.CalibrateLean) },
            T("HUD modu", Icons.Filled.Flip, false) { a.back(); a.open(Screen.Hud) },
            T("Konum paylaş", Icons.Filled.Share, false) {
                if (s.lat.isNaN()) ctx.toast("Konum henüz yok") else Nav.share(ctx, "Konumum: " + Geo.mapsLink(s.lat, s.lon))
            },
            T("Temalar", Icons.Filled.Palette, false) { a.back(); a.open(Screen.Themes) },
        )
        tiles.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t -> ToggleTile(t.title, t.icon, t.on, Modifier.weight(1f), t.sub, t.color, t.act) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        SettingsGroup("Kişisel hız alarmı", footer = "Hız sınırından bağımsız: bu hızı geçince sesli ve görsel uyarı alırsın.") {
            ChoiceRow("Alarm hızı", listOf(0, 90, 110, 120, 130, 150), st.speedAlarm, { if (it == 0) "Kapalı" else "$it km/sa" }) { v ->
                Store.updateSettings { it.copy(speedAlarm = v) }
            }
        }
    }
}

// ------------------------------------------------------------------ Yedekleme
@Composable
fun BackupScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val trips by Store.trips.collectAsState()
    val fuel by Store.fuel.collectAsState()
    var confirmText by remember { mutableStateOf<String?>(null) }
    val fileName = "MotoPlay-yedek-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(Store.backupJson().toByteArray()) } }
            .onSuccess { ctx.toast("Yedek kaydedildi") }.onFailure { ctx.toast("Kaydedilemedi: ${it.message}") }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
            .onSuccess { confirmText = it }.onFailure { ctx.toast("Dosya okunamadı") }
    }
    ScreenScaffold("Yedekleme", onBack = a.back, subtitle = "Telefon değiştirirken verilerini taşı") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Sürüş", trips.size.toString(), Modifier.weight(1f), icon = Icons.Filled.Route)
            StatTile("Yakıt kaydı", fuel.size.toString(), Modifier.weight(1f), icon = Icons.Filled.LocalGasStation)
            StatTile("Profil", Store.profiles.value.size.toString(), Modifier.weight(1f), icon = Icons.Filled.Dashboard)
        }
        SettingsGroup("Yedek al", footer = "Ayarlar, sayfa düzenleri, sürüşler (rotalarıyla), yakıt ve bakım kayıtları tek bir dosyaya yazılır.") {
            SettingRow("Dosyaya kaydet", "İndirilenler, Google Drive vb.", Icons.Filled.SaveAlt, onClick = {
                runCatching { saver.launch(fileName) }.onFailure { ctx.toast("Dosya seçici açılamadı") }
            })
            SettingRow("Paylaş", "E-posta, WhatsApp, Drive…", Icons.Filled.Share, onClick = {
                runCatching {
                    val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                    val f = File(dir, fileName).apply { writeText(Store.backupJson()) }
                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Yedeği paylaş"))
                }.onFailure { ctx.toast("Paylaşılamadı") }
            })
        }
        SettingsGroup("Geri yükle", footer = "Mevcut ayarların ve kayıtların yedektekilerle değiştirilir.") {
            SettingRow("Yedekten geri yükle", "MotoPlay yedek dosyası (.json) seç", Icons.Filled.Restore, iconColor = p.warn, onClick = {
                runCatching { opener.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }
            })
        }
    }
    confirmText?.let { txt ->
        AlertDialog(onDismissRequest = { confirmText = null },
            title = { Text("Yedek geri yüklensin mi?") },
            text = { Text("Bu cihazdaki MotoPlay verileri yedekteki verilerle değiştirilecek.") },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { Store.restore(txt) }.onSuccess { ctx.toast("Geri yüklendi: $it sürüş") }.onFailure { ctx.toast("Geçersiz yedek: ${it.message}") }
                    confirmText = null
                }) { Text("Geri yükle", color = p.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmText = null }) { Text("Vazgeç") } })
    }
}

// ------------------------------------------------------------------ İlk kurulum
@Composable
fun OnboardingFlow(onDone: () -> Unit) {
    val p = LocalPalette.current
    var step by remember { mutableIntStateOf(0) }
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    AnimatedContent(step, transitionSpec = { (slideInHorizontally { it / 4 } + fadeIn()) togetherWith fadeOut() }, label = "onb") { st ->
        when (st) {
            0 -> Box(Modifier.fillMaxSize().background(Color.Black)) {
                val content: @Composable () -> Unit = {
                    Image(painterResource(R.drawable.motoplay_logo), "MotoPlay", contentScale = ContentScale.Fit,
                        modifier = if (landscape) Modifier.fillMaxHeight(0.85f).aspectRatio(1f) else Modifier.fillMaxWidth(0.85f).aspectRatio(1f))
                    Column(Modifier.padding(24.dp), horizontalAlignment = if (landscape) Alignment.Start else Alignment.CenterHorizontally) {
                        Text("Motosikletin için akıllı sürüş paneli", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold,
                            textAlign = if (landscape) TextAlign.Start else TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text("Hız, yatış açısı, navigasyon, müzik ve güvenlik tek ekranda. Telefonunu tutucuya tak, gerisini MotoPlay halletsin.",
                            color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, textAlign = if (landscape) TextAlign.Start else TextAlign.Center)
                        Spacer(Modifier.height(24.dp))
                        BigButton("Başlayalım", Icons.Filled.ArrowForward, Modifier.widthIn(min = 220.dp)) { step = 1 }
                    }
                }
                if (landscape) Row(Modifier.fillMaxSize().padding(24.dp), verticalAlignment = Alignment.CenterVertically) { content() }
                else Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { content() }
            }
            1 -> Column(Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState()).padding(24.dp)) {
                Text("Neler yapabilirsin?", color = p.text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(16.dp))
                val feats = listOf(
                    Triple(Icons.Filled.Speed, "Akıllı panel", "Hız, yatış, G-kuvveti, trip sayaçları; kartları istediğin gibi diz"),
                    Triple(Icons.Filled.Navigation, "Navigasyon", "Adres ara, rota önizle, kalan km ve varış saati panelde"),
                    Triple(Icons.Filled.MusicNote, "Müzik", "Spotify, YouTube Music ve diğerlerini büyük tuşlarla kontrol et"),
                    Triple(Icons.Filled.Warning, "Güvenlik", "Düşme algılama, acil SMS, hız sınırı / kamera / yağmur uyarıları"),
                    Triple(Icons.Filled.Timeline, "Kayıtlar", "Her sürüş otomatik kaydedilir: rota, grafikler, istatistikler"),
                    Triple(Icons.Filled.Palette, "Kişiselleştir", "6 tema, vurgu rengi, gösterge stili, sayfa geçişleri, profiller"),
                )
                val perRow = if (landscape) 3 else 1
                feats.chunked(perRow).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                        row.forEach { (ic, t, d) ->
                            Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(p.surface).border(1.dp, p.stroke, RoundedCornerShape(20.dp)).padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                IconTile(ic, size = 48.dp)
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text(t, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                    Text(d, color = p.muted, fontSize = 13.sp)
                                }
                            }
                        }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                BigButton("Devam", Icons.Filled.ArrowForward, Modifier.fillMaxWidth()) { step = 2 }
            }
            else -> PermissionsScreen(onboarding = true, onDone = onDone)
        }
    }
}
