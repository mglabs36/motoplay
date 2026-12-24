package com.motoplay.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.R
import com.motoplay.app.data.*
import com.motoplay.app.media.MediaHub
import com.motoplay.app.media.MusicApps
import com.motoplay.app.media.NotifHub
import com.motoplay.app.net.OsmApi
import com.motoplay.app.ride.NavText
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.map.OsmMap
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.ui.widgets.LimitSign
import com.motoplay.app.ui.widgets.NavBanner
import com.motoplay.app.ui.widgets.weatherIcon
import com.motoplay.app.util.Fmt
import com.motoplay.app.util.Nav
import com.motoplay.app.util.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val trLocale = Locale("tr", "TR")

// ------------------------------------------------------------------ Uygulama içi navigasyon (sürüş ekranı)
@Composable
fun DriveScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val s by RideRepo.state.collectAsState()
    var overview by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    val dest = s.destination
    val group by com.motoplay.app.net.GroupRide.state.collectAsState()
    val route = remember(s.route) { s.route.map { TripPoint(it.first, it.second, 0L, 0f, 0f) }.ifEmpty { null } }
    LaunchedEffect(dest) { if (dest == null) { delay(1500); if (RideRepo.state.value.destination == null) a.back() } }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        val ms = com.motoplay.app.ui.map.rememberMapState()
        LaunchedEffect(Unit) { ms.headingUp = true }
        LaunchedEffect(overview) { if (overview && s.route.isNotEmpty()) ms.fit(s.route) else if (!overview) ms.recenter() }
        LaunchedEffect(ms.follow) { if (ms.follow) overview = false }
        OsmMap(Modifier.fillMaxSize(), s.lat, s.lon, dark = !p.isLight, accent = p.accent, interactive = true, state = ms, zoom = 17.5,
            bearing = s.bearing, moving = s.speedKmh > 4, accuracyM = s.accuracy,
            pins = listOfNotNull(dest?.let { com.motoplay.app.ui.map.MapPin(it, com.motoplay.app.ui.map.PinKind.DEST) }) +
                s.waypoints.map { com.motoplay.app.ui.map.MapPin(it, com.motoplay.app.ui.map.PinKind.POI) } +
                group.members.map { com.motoplay.app.ui.map.MapPin(com.motoplay.app.data.Place(it.name, it.lat, it.lon), com.motoplay.app.ui.map.PinKind.FRIEND) },
            route = route)
        com.motoplay.app.ui.map.MapCredit(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 92.dp))
        if (s.lat.isNaN()) Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(p.surface).padding(16.dp)) { Text("Konum bekleniyor…", color = p.text) }

        // Üst: manevra
        Column(Modifier.align(Alignment.TopStart).padding(14.dp).widthIn(max = if (landscape) 460.dp else 600.dp)) {
            val g = s.nav
            when {
                g != null -> {
                    NavBanner(g, Modifier.fillMaxWidth(), big = true)
                    g.nextInstruction?.let { nx ->
                        Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF125C2F))
                            .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Sonra", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                            Spacer(Modifier.width(8.dp))
                            com.motoplay.app.ui.widgets.ManeuverArrow(g.nextType ?: "turn", g.nextModifier, null, 22.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(nx, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
                s.routeLoading -> Row(Modifier.clip(RoundedCornerShape(18.dp)).background(p.surface.copy(alpha = 0.95f)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = p.accent, strokeWidth = 3.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Rota hesaplanıyor…", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                else -> {}
            }
            s.curveAheadM?.let { d ->
                Row(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFFFB300)).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.TurnSlightRight, null, tint = Color.Black)
                    Text("  Keskin viraj • ${d.roundToInt()} m", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
            }
            s.cameraDistanceM?.let { d ->
                Row(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(p.danger).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CameraAlt, null, tint = Color.White)
                    Text("  Hız kamerası • ${d.roundToInt()} m", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
            }
            if (s.waypoints.isNotEmpty()) Text("Durak: ${s.waypoints.first().name}" + (if (s.waypoints.size > 1) " (+${s.waypoints.size - 1})" else ""),
                color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(p.surface.copy(alpha = 0.92f)).padding(horizontal = 12.dp, vertical = 6.dp))
            when {
                s.nav != null || s.routeLoading -> {}
                dest == null -> Text("Navigasyon bitti", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(p.surface).padding(16.dp))
            }
            // rota üstünde beklenen ilk kötü hava
            s.routeWx.firstOrNull { it.bad != null }?.let { w ->
                Row(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(p.surface.copy(alpha = 0.95f)).clickable { a.open(Screen.Weather) }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(com.motoplay.app.ui.widgets.weatherIcon(w.code), null, tint = p.warn, modifier = Modifier.size(20.dp))
                    Text("  ${w.bad}, ${(w.distM / 1000).roundToInt()} km sonra", color = p.text, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                }
            }
        }
        // Sağ: hız ve sınır
        Column(Modifier.align(if (landscape) Alignment.TopEnd else Alignment.CenterEnd).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (landscape) 6.dp else 10.dp)) {
            Box(Modifier.size(92.dp).clip(CircleShape).background(p.surface.copy(alpha = 0.95f)).border(3.dp, if (s.overLimit) p.danger else p.stroke, CircleShape),
                contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${s.speedKmh.roundToInt()}", color = if (s.overLimit) p.danger else p.text, fontSize = 36.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = 36.sp)
                    Text("km/sa", color = p.muted, fontSize = 13.sp)
                }
            }
            s.speedLimit?.let { LimitSign(it, Modifier.size(64.dp)) }
            if (!landscape) RoundIconButton(if (s.navVoice) Icons.AutoMirrored.Filled.VolumeUp else Icons.Filled.VolumeOff, size = 58.dp, desc = "Ses") { RideRepo.send(RideRepo.Command.ToggleNavVoice) }
            RoundIconButton(Icons.Filled.AddLocationAlt, size = 58.dp, desc = "Durak ekle") { a.open(Screen.Navigation) }
            RoundIconButton(if (overview || !ms.follow) Icons.Filled.MyLocation else Icons.Filled.ZoomOutMap, size = 58.dp, desc = "Genel bakış",
                filled = overview || !ms.follow) { if (overview || !ms.follow) { overview = false; ms.recenter() } else overview = true }
        }
        // Alt bar
        Row(
            Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth().widthIn(max = 900.dp).clip(RoundedCornerShape(26.dp))
                .background(p.surface.copy(alpha = 0.96f)).border(1.dp, p.stroke, RoundedCornerShape(26.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundIconButton(Icons.Filled.Close, size = 56.dp, tint = p.danger, desc = "Bitir") { confirmEnd = true }
            Spacer(Modifier.width(14.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val mins = s.destEtaMs?.let { ((it - System.currentTimeMillis()) / 60000).coerceAtLeast(0) }
                DriveStat(mins?.let { if (it >= 60) "${it / 60} sa ${it % 60}" else "$it" } ?: "--", if ((mins ?: 0) >= 60) "dk" else "dakika", p.good)
                DriveStat(s.destRemainingM?.let { NavText.distText(it).substringBefore(' ') } ?: "--", s.destRemainingM?.let { NavText.distText(it).substringAfter(' ') } ?: "km", p.text)
                DriveStat(s.destEtaMs?.let { Fmt.time(it) } ?: "--:--", "varış", p.text)
            }
            Spacer(Modifier.width(14.dp))
            if (landscape) { RoundIconButton(if (s.navVoice) Icons.AutoMirrored.Filled.VolumeUp else Icons.Filled.VolumeOff, size = 56.dp, desc = "Ses") { RideRepo.send(RideRepo.Command.ToggleNavVoice) }; Spacer(Modifier.width(8.dp)) }
            if (dest != null) RoundIconButton(Icons.Filled.Map, size = 56.dp, desc = "Google Haritalar") { Nav.navigate(ctx, dest.lat, dest.lon) }
        }
        if (s.navRecording || s.recording) Pill("Kayıt %.1f km".format(s.distanceM / 1000), p.danger, Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 100.dp), filled = true)
    }
    if (confirmEnd) AlertDialog(onDismissRequest = { confirmEnd = false },
        title = { Text("Navigasyon bitirilsin mi?") },
        text = { Text("Sürüş kaydı devam eder; motoru durdurunca kaydedilir. Kaydı şimdi bitirmek için \"Bitir ve kaydet\"i seç.") },
        confirmButton = {
            TextButton(onClick = {
                RideRepo.send(RideRepo.Command.ClearDestination); RideRepo.send(RideRepo.Command.StopRecording); confirmEnd = false; a.back()
            }) { Text("Bitir ve kaydet", color = p.danger) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { confirmEnd = false }) { Text("Vazgeç") }
                TextButton(onClick = { RideRepo.send(RideRepo.Command.ClearDestination); confirmEnd = false; a.back() }) { Text("Sadece bitir") }
            }
        })
}

@Composable
private fun DriveStat(value: String, unit: String, color: Color) {
    val p = LocalPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = 30.sp, maxLines = 1)
        Text(unit, color = p.muted, fontSize = 14.sp)
    }
}

// ------------------------------------------------------------------ Hava durumu
@Composable
fun WeatherScreen() {
    val a = LocalActions.current
    val p = LocalPalette.current
    val s by RideRepo.state.collectAsState()
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val w = s.weather
    ScreenScaffold("Hava durumu", onBack = a.back, subtitle = w?.let { "Güncelleme ${Fmt.time(it.time)}" }, actions = {
        RoundIconButton(Icons.Filled.Refresh, size = 52.dp, desc = "Yenile") {
            if (s.lat.isNaN()) { ctx.toast("Konum bekleniyor"); return@RoundIconButton }
            loading = true
            scope.launch {
                runCatching { OsmApi.weather(s.lat, s.lon) }.onSuccess { nw -> RideRepo.update { it.copy(weather = nw) } }.onFailure { ctx.toast("Hava durumu alınamadı") }
                loading = false
            }
        }
    }) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent)
        RouteWeatherGroup()
        if (w == null) { EmptyHint("Hava durumu bekleniyor. Konum ve internet gerekli.", Icons.Filled.Cloud); return@ScreenScaffold }
        // Üst kart
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(p.surface).border(1.dp, p.stroke, RoundedCornerShape(26.dp)).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(weatherIcon(w.code), null, tint = p.text, modifier = Modifier.size(64.dp))
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text("${w.tempC.roundToInt()}°", color = p.text, fontSize = 72.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = 72.sp)
                Text(OsmApi.weatherText(w.code) + " • Hissedilen ${w.feelsC.roundToInt()}°", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                w.daily.firstOrNull()?.let { Text("En yüksek ${it.maxC.roundToInt()}° • En düşük ${it.minC.roundToInt()}°", color = p.muted, fontSize = 14.sp) }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val c = when { w.rideScore >= 75 -> p.good; w.rideScore >= 50 -> p.warn; else -> p.danger }
                Box(Modifier.size(86.dp).clip(CircleShape).border(6.dp, c, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${w.rideScore}", color = c, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                }
                Spacer(Modifier.height(6.dp))
                Text(w.rideText, color = c, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
        // Detay ızgarası
        val tiles = listOf(
            Triple("Rüzgar", "${w.windKmh.roundToInt()} km/sa", Icons.Filled.Air),
            Triple("Ani rüzgar", "${w.gustKmh.roundToInt()} km/sa", Icons.Filled.Air),
            Triple("Yön", com.motoplay.app.util.Geo.compassName(((w.windDir + 180) % 360).toFloat()) + " yönüne", Icons.Filled.Explore),
            Triple("Nem", "%${w.humidity}", Icons.Filled.Opacity),
            Triple("Yağış ihtimali", "%${w.rainProb}", Icons.Filled.Umbrella),
            Triple("Yağış", "%.1f mm".format(trLocale, w.precipMm), Icons.Filled.Grain),
            Triple("UV indeksi", "%.0f".format(w.uv), Icons.Filled.WbSunny),
            Triple("Basınç", "${w.pressure.roundToInt()} hPa", Icons.Filled.Speed),
            Triple("Görüş", w.visibilityKm?.let { "%.0f km".format(it) } ?: "--", Icons.Filled.Visibility),
            Triple("Gün doğumu", w.sunrise ?: "--", Icons.Filled.WbTwilight),
            Triple("Gün batımı", w.sunset ?: "--", Icons.Filled.NightsStay),
            Triple("Yağmur ne zaman", w.rainInMin?.let { if (it == 0) "Şimdi" else "$it dk içinde" } ?: "Beklenmiyor", Icons.Filled.Schedule),
        )
        val perRow = if (LocalConfiguration.current.screenWidthDp > 600) 4 else 2
        tiles.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (l, v, ic) -> StatTile(l, v, Modifier.weight(1f), icon = ic) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        // Saatlik
        if (w.hourly.isNotEmpty()) {
            SectionTitle("Saatlik")
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.surface).border(1.dp, p.stroke, RoundedCornerShape(20.dp))
                .horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                w.hourly.forEachIndexed { i, h ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(54.dp)) {
                        Text(if (i == 0) "Şimdi" else SimpleDateFormat("HH:mm", trLocale).format(Date(h.time)), color = p.muted, fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        Icon(weatherIcon(h.code), null, tint = p.accent, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.height(6.dp))
                        Text("${h.tempC.roundToInt()}°", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                        Text("%${h.rainProb}", color = if (h.rainProb >= 50) p.warn else p.muted, fontSize = 13.sp)
                        Text("${h.windKmh.roundToInt()}", color = p.muted, fontSize = 13.sp)
                    }
                }
            }
        }
        // Günlük
        if (w.daily.isNotEmpty()) {
            SettingsGroup("7 günlük") {
                w.daily.forEachIndexed { i, d ->
                    Row(Modifier.fillMaxWidth().background(p.surface).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (i == 0) "Bugün" else SimpleDateFormat("EEEE", trLocale).format(Date(d.time)), color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(110.dp))
                        Icon(weatherIcon(d.code), null, tint = p.accent, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("%${d.rainProb}", color = if (d.rainProb >= 50) p.warn else p.muted, fontSize = 13.sp, modifier = Modifier.width(48.dp))
                        Text("${d.windMax.roundToInt()} km/sa", color = p.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("${d.minC.roundToInt()}°", color = p.muted, fontSize = 17.sp, fontFamily = p.digitFont)
                        Text("  /  ", color = p.muted)
                        Text("${d.maxC.roundToInt()}°", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                    }
                }
            }
        }
        Text("Kaynak: Open-Meteo. Sürüş puanı sıcaklık, yağış, rüzgar ve görüşe göre hesaplanır.", color = p.muted, fontSize = 13.sp)
    }
}

// ------------------------------------------------------------------ Bildirim merkezi
@Composable
fun NotificationsScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val list by NotifHub.list.collectAsState()
    val access by MediaHub.access.collectAsState()
    var replyTo by remember { mutableStateOf<com.motoplay.app.media.InAppNotif?>(null) }
    LaunchedEffect(Unit) { NotifHub.markAllSeen() }
    ScreenScaffold("Bildirimler", onBack = a.back, subtitle = "${list.size} bildirim", actions = {
        RoundIconButton(Icons.Filled.Tune, size = 52.dp, desc = "Uygulamalar") { a.open(Screen.NotifApps) }
        Spacer(Modifier.width(8.dp))
        RoundIconButton(Icons.Filled.ClearAll, size = 52.dp, desc = "Temizle") { NotifHub.clear() }
    }) {
        if (!access && !MediaHub.hasAccess(ctx)) {
            SettingRow("Bildirim erişimi ver", "WhatsApp vb. bildirimleri MotoPlay'de görmek için gerekli", Icons.Filled.NotificationsActive, iconColor = p.warn, onClick = {
                ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
            })
        }
        if (list.isEmpty()) EmptyHint("Seçtiğin uygulamalardan gelen bildirimler burada görünür", Icons.Filled.NotificationsNone)
        list.forEach { n ->
            val ic = remember(n.pkg) { NotifHub.icon(ctx, n.pkg) }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.surface).border(1.dp, p.stroke, RoundedCornerShape(20.dp))
                .pressable { NotifHub.open(ctx, n) }.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ic != null) Image(ic.asImageBitmap(), null, Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text(n.appName, color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(Fmt.time(n.time), color = p.muted, fontSize = 13.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(n.title, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(n.text, color = p.text.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Aç", Icons.Filled.OpenInNew, height = 46.dp, filled = false) { NotifHub.open(ctx, n) }
                    if (n.replyAction != null) BigButton("Hızlı yanıt", Icons.Filled.Reply, height = 46.dp) { replyTo = n }
                    BigButton("", Icons.Filled.Close, height = 46.dp, filled = false, color = p.muted) { NotifHub.remove(n.key) }
                }
            }
        }
    }
    replyTo?.let { n -> QuickReplyDialog(n) { replyTo = null } }
}

@Composable
fun QuickReplyDialog(n: com.motoplay.app.media.InAppNotif, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    var custom by remember { mutableStateOf("") }
    val presets = listOf("Motordayım, sonra dönerim 🏍️", "Yoldayım, birazdan ararım", "Tamam 👍", "10 dakikaya oradayım", "Şu an cevap veremiyorum")
    com.motoplay.app.ui.Dialog(onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.bg).border(1.dp, p.stroke, RoundedCornerShape(26.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${n.title} kişisine yanıt", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            presets.forEach { t ->
                BigButton(t, Icons.AutoMirrored.Filled.Send, Modifier.fillMaxWidth(), filled = false, height = 52.dp) {
                    if (NotifHub.reply(ctx, n, t)) ctx.toast("Gönderildi") else ctx.toast("Gönderilemedi")
                    onDismiss()
                }
            }
            MotoTextField(custom, { custom = it }, "Kendi mesajın")
            BigButton("Gönder", Icons.AutoMirrored.Filled.Send, Modifier.fillMaxWidth()) {
                if (custom.isNotBlank()) { if (NotifHub.reply(ctx, n, custom)) ctx.toast("Gönderildi") else ctx.toast("Gönderilemedi"); onDismiss() }
            }
        }
    }
}

@Composable
fun NotifAppsScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    var q by remember { mutableStateOf("") }
    val apps = remember { NotifHub.launcherApps(ctx) }
    ScreenScaffold("Bildirim uygulamaları", onBack = a.back, subtitle = "${st.notifApps.count { pk -> apps.any { it.pkg == pk } }} uygulama seçili", scroll = false) {
        SettingsGroup {
            SwitchRow("Uygulama içi bildirimler", "Seçilen uygulamalardan gelen bildirimler MotoPlay'de gösterilir", st.notifEnabled, Icons.Filled.Notifications) { v ->
                Store.updateSettings { it.copy(notifEnabled = v) }
            }
            SwitchRow("Sürüşte sesli oku", "Kayıt sırasında gelen bildirimi kulaklıktan oku", st.notifRead, Icons.Filled.RecordVoiceOver) { v ->
                Store.updateSettings { it.copy(notifRead = v) }
            }
        }
        MotoTextField(q, { q = it }, "Uygulama ara")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(1.dp), modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(p.stroke)) {
            items(apps.filter { q.isBlank() || it.name.contains(q, true) }, key = { it.pkg }) { app ->
                val on = app.pkg in st.notifApps
                val ic = remember(app.pkg) { NotifHub.icon(ctx, app.pkg) }
                Row(Modifier.fillMaxWidth().background(p.surface).pressable(haptic = false) {
                    Store.updateSettings { it.copy(notifApps = if (on) it.notifApps - app.pkg else it.notifApps + app.pkg) }
                }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (ic != null) Image(ic.asImageBitmap(), null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.name, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        if (app.pkg in NotifHub.suggested) Text("Önerilen", color = p.accent, fontSize = 13.sp)
                    }
                    Switch(checked = on, onCheckedChange = { v -> Store.updateSettings { it.copy(notifApps = if (v) it.notifApps + app.pkg else it.notifApps - app.pkg) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent, uncheckedTrackColor = p.track, uncheckedBorderColor = p.track))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Müzik
@Composable
fun MusicScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val np by MediaHub.now.collectAsState()
    val access by MediaHub.access.collectAsState()
    val st by Store.settings.collectAsState()
    val pos by produceState(np.livePosition(), np) { while (true) { value = np.livePosition(); delay(500) } }
    val apps = remember { MusicApps.list(ctx) }
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    var vol by remember { mutableFloatStateOf(MediaHub.volumeLevel(ctx)) }
    val source = st.musicApp ?: np.pkg
    val art = np.art

    val cover: @Composable (Modifier) -> Unit = { m ->
        Box(m.aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.7f), p.surface2)))
            .border(1.dp, p.stroke, RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
            if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else {
                val ic = remember(np.pkg) { np.pkg?.let { NotifHub.icon(ctx, it) } }
                if (ic != null) Image(ic.asImageBitmap(), null, Modifier.fillMaxSize(0.38f).clip(RoundedCornerShape(22.dp)))
                else Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.fillMaxSize(0.4f))
            }
        }
    }
    val info: @Composable (Boolean) -> Unit = { center ->
        Text(if (np.hasMedia) np.title else "Müzik çalmıyor", color = p.text, fontSize = if (landscape) 28.sp else 30.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            textAlign = if (center) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2000))
        Text(listOf(np.artist, np.album).filter { it.isNotBlank() }.joinToString(" • ").ifBlank {
            if (!access) "Şarkı bilgisi için bildirim erişimi ver" else if (apps.isEmpty()) "Müzik uygulaması bulunamadı" else "Aşağıdan müzik kaynağını seç ve çal"
        }, color = p.muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (center) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth())
    }
    val progress: @Composable () -> Unit = {
        if (np.durationMs > 0) {
            MotoSlider((pos.toFloat() / np.durationMs).coerceIn(0f, 1f), { MediaHub.seekTo((it * np.durationMs).toLong()) })
            Row(Modifier.fillMaxWidth()) {
                Text(Fmt.duration(pos), color = p.muted, fontFamily = p.digitFont, modifier = Modifier.weight(1f))
                Text("-" + Fmt.duration((np.durationMs - pos).coerceAtLeast(0)), color = p.muted, fontFamily = p.digitFont)
            }
        }
    }
    val controls: @Composable (Boolean) -> Unit = { withVol ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            if (withVol) RoundIconButton(Icons.AutoMirrored.Filled.VolumeDown, size = 52.dp) { MediaHub.volume(ctx, false); vol = MediaHub.volumeLevel(ctx) }
            RoundIconButton(Icons.Filled.SkipPrevious, size = if (landscape) 64.dp else 76.dp) { MediaHub.prev(ctx) }
            RoundIconButton(if (np.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, size = if (landscape) 82.dp else 100.dp, filled = true) {
                if (np.hasMedia) MediaHub.playPause(ctx) else source?.let { MusicApps.play(ctx, it) } ?: MediaHub.playPause(ctx)
            }
            RoundIconButton(Icons.Filled.SkipNext, size = if (landscape) 64.dp else 76.dp) { MediaHub.next(ctx) }
            if (withVol) RoundIconButton(Icons.AutoMirrored.Filled.VolumeUp, size = 52.dp) { MediaHub.volume(ctx, true); vol = MediaHub.volumeLevel(ctx) }
        }
    }
    val sources: @Composable () -> Unit = {
        if (apps.isNotEmpty()) Column {
            Text("Müzik kaynağı (dokun: çal, basılı tut: uygulamayı aç)", color = p.muted, fontSize = 13.sp,
                modifier = Modifier.padding(start = 20.dp, bottom = 6.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                apps.forEach { app ->
                    val sel = app.pkg == source
                    Column(Modifier.width(76.dp).clip(RoundedCornerShape(16.dp)).combinedClickable(
                        onClick = { MusicApps.play(ctx, app.pkg); ctx.toast("${app.name} çalınıyor") },
                        onLongClick = { Nav.openApp(ctx, app.pkg) },
                    ).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(if (landscape) 54.dp else 62.dp).clip(RoundedCornerShape(18.dp)).background(if (sel) p.accent.copy(alpha = 0.18f) else p.surface2)
                            .border(if (sel) 3.dp else 1.dp, if (sel) p.accent else p.stroke, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                            if (app.icon != null) Image(app.icon.asImageBitmap(), app.name, Modifier.fillMaxSize(0.74f).clip(RoundedCornerShape(12.dp)))
                            else Icon(Icons.Filled.LibraryMusic, null, tint = p.accent)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(app.name, color = if (sel) p.accent else p.text, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        if (art != null) {
            Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.4f; scaleX = 1.3f; scaleY = 1.3f })
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg.copy(alpha = 0.55f), p.bg.copy(alpha = 0.97f)))))
        } else Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.16f), Color.Transparent), radius = 1400f)))
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, size = 52.dp, desc = "Geri") { a.back() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Şimdi çalıyor", color = p.muted, fontSize = 14.sp)
                    com.motoplay.app.ui.widgets.AppChip(np.pkg, np.appName.ifBlank { "Müzik" }, p.accent)
                }
                if (np.pkg != null) RoundIconButton(Icons.Filled.OpenInNew, size = 52.dp, desc = "Uygulamayı aç") { Nav.openApp(ctx, np.pkg) }
                if (!access) { Spacer(Modifier.width(8.dp)); RoundIconButton(Icons.Filled.NotificationsActive, size = 52.dp, tint = p.warn, desc = "Erişim") {
                    ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                } }
            }
            if (landscape) {
                Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    cover(Modifier.fillMaxHeight(0.95f))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        info(false)
                        Spacer(Modifier.height(4.dp))
                        progress()
                        Spacer(Modifier.height(6.dp))
                        controls(true)
                    }
                }
                Spacer(Modifier.height(6.dp))
                sources()
                Spacer(Modifier.height(10.dp))
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    cover(Modifier.fillMaxWidth(0.82f).padding(vertical = 10.dp))
                    info(true)
                    Spacer(Modifier.height(12.dp))
                    progress()
                    Spacer(Modifier.height(10.dp))
                    controls(false)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.VolumeDown, null, tint = p.muted)
                        MotoSlider(vol, onValueChange = { v ->
                            vol = v
                            val am = ctx.getSystemService(android.media.AudioManager::class.java)
                            am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (v * am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)).roundToInt(), 0)
                        }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), color = p.text)
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = p.muted)
                    }
                }
                sources()
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ Motorum (profil)
/** Motora ait bütün sayfalar tek yerde. */
@Composable
private fun BikeLinks() {
    val a = LocalActions.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val fuel by Store.fuel.collectAsState()
    val go: @Composable (String, String?, androidx.compose.ui.graphics.vector.ImageVector, Screen) -> Unit = { t, d, ic, s -> SettingRow(t, d, ic, onClick = { a.open(s) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) } }
    SettingsGroup("Takip") {
        go("Yakıt defteri", "${fuel.size} kayıt", Icons.Filled.LocalGasStation, Screen.Fuel)
        go("Masraflar", "Sigorta, parça, yıkama ve diğerleri", Icons.Filled.Receipt, Screen.Expenses)
        go("Belgeler", "Muayene, sigorta ve ruhsat tarihleri", Icons.Filled.Description, Screen.Docs)
        go("Motor verisi (OBD)", st.obdName ?: "Adaptör seçilmedi", Icons.Filled.Bluetooth, Screen.Obd)
        go("Garaj", "Motor ekle ya da değiştir", Icons.Filled.Garage, Screen.Garage)
    }
}

@Composable
fun BikeProfileScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val trips by Store.trips.collectAsState()
    val fuel by Store.fuel.collectAsState()
    val maint by Store.maint.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val photo = remember(st.bikePhotoPath) { st.bikePhotoPath?.let { runCatching { android.graphics.BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { copyImage(ctx, it, "bike_${System.currentTimeMillis()}.jpg") }?.let { path ->
            st.bikePhotoPath?.let { File(it).delete() }
            Store.updateSettings { it.copy(bikePhotoPath = path) }
        }
    }
    val empty = st.bikeModel.isBlank() && st.bikePhotoPath == null && st.bikeName == "Motorum"
    if (empty) {
        ScreenScaffold("Motorum", onBack = a.back) {
            Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.TwoWheeler, null, tint = p.accent, modifier = Modifier.size(96.dp))
                Text("Motorunu ekle", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text("Marka, model, yıl, fotoğraf ve kilometre bilgilerini gir; yakıt ve bakım takibi bunlara göre çalışsın.", color = p.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                BigButton("Motor bilgilerini gir", Icons.Filled.Add) { a.open(Screen.BikeEdit) }
            }
            SettingRow("Bakım", "Yapılan bakımları işaretle", Icons.Filled.Build, onClick = { a.open(Screen.Maintenance) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) }
            BikeLinks()
        }
        return
    }
    val odo = Store.odometerKm()
    val stats = remember(fuel) { Calc.fuel(fuel) }
    val nextMaint = maint.map { Calc.maint(it, odo) }.filter { !it.never }.maxByOrNull { it.progress }
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // Kapak
            Box(Modifier.fillMaxWidth().height(320.dp)) {
                if (photo != null) Image(photo, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.5f), p.surface))), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.TwoWheeler, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(140.dp))
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent, p.bg), startY = 0f)))
                Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                    Text(st.bikeName, color = p.text, fontSize = 38.sp, fontWeight = FontWeight.SemiBold)
                    Text(listOf(st.bikeModel, st.bikeYear).filter { it.isNotBlank() }.joinToString(" • "), color = p.text.copy(alpha = 0.8f), fontSize = 18.sp)
                }
            }
            Column(Modifier.padding(horizontal = 16.dp).widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Kilometre", "%,.0f".format(trLocale, odo), Modifier.weight(1f), "km", Icons.Filled.Speed)
                    StatTile("MotoPlay ile", "%,.0f".format(trLocale, st.totalTrackedM / 1000), Modifier.weight(1f), "km", Icons.Filled.Route)
                    StatTile("Sürüş", trips.size.toString(), Modifier.weight(1f), icon = Icons.Filled.Timeline)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Depo", "%.1f".format(trLocale, st.tankLiters), Modifier.weight(1f), "L", Icons.Filled.LocalGasStation)
                    StatTile("Tüketim", stats.avgL100?.let { "%.1f".format(trLocale, it) } ?: "--", Modifier.weight(1f), "L/100", Icons.Filled.Opacity)
                    StatTile("Menzil", Calc.rangeKm(st.tankLiters, stats, odo)?.roundToInt()?.toString() ?: "--", Modifier.weight(1f), "km", Icons.Filled.EvStation)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Rekor hız", (trips.maxOfOrNull { it.maxSpeed } ?: 0f).roundToInt().toString(), Modifier.weight(1f), "km/sa", Icons.Filled.Bolt)
                    StatTile("Rekor yatış", "${(trips.maxOfOrNull { maxOf(it.maxLeanLeft, it.maxLeanRight) } ?: 0f).roundToInt()}°", Modifier.weight(1f), icon = Icons.Filled.SportsMotorsports)
                    StatTile("Yakıt harcaması", Fmt.money(stats.totalSpent), Modifier.weight(1f), icon = Icons.Filled.Payments)
                }
                SettingsGroup("Bakım") {
                    SettingRow(nextMaint?.item?.name ?: "Bakım kayıtlarını başlat",
                        nextMaint?.let { m -> listOfNotNull(m.kmLeft?.let { if (it <= 0) "km doldu" else "${it.roundToInt()} km kaldı" }, m.daysLeft?.let { if (it <= 0) "süre doldu" else "$it gün kaldı" }).joinToString(" • ") }
                            ?: "Yapılan bakımları işaretle", Icons.Filled.Build, iconColor = if (nextMaint?.due == true) p.danger else null, onClick = { a.open(Screen.Maintenance) }) {
                        Icon(Icons.Filled.ChevronRight, null, tint = p.muted)
                    }
                }
                BikeLinks()
                Spacer(Modifier.height(30.dp))
            }
        }
        // Üst çubuk: geri + üç nokta menü
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, size = 52.dp, desc = "Geri") { a.back() }
            Spacer(Modifier.weight(1f))
            Box {
                RoundIconButton(Icons.Filled.MoreVert, size = 52.dp, desc = "Menü") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = p.surface2) {
                    DropdownMenuItem(text = { Text("Düzenle", color = p.text) }, leadingIcon = { Icon(Icons.Filled.Edit, null, tint = p.accent) },
                        onClick = { menu = false; a.open(Screen.BikeEdit) })
                    DropdownMenuItem(text = { Text("Fotoğrafı değiştir", color = p.text) }, leadingIcon = { Icon(Icons.Filled.AddAPhoto, null, tint = p.accent) },
                        onClick = { menu = false; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    if (st.bikePhotoPath != null) DropdownMenuItem(text = { Text("Fotoğrafı kaldır", color = p.text) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = p.muted) },
                        onClick = { menu = false; st.bikePhotoPath?.let { File(it).delete() }; Store.updateSettings { it.copy(bikePhotoPath = null) } })
                    DropdownMenuItem(text = { Text("Motoru sil", color = p.danger) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = p.danger) },
                        onClick = { menu = false; confirmDelete = true })
                }
            }
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Motor bilgileri silinsin mi?") },
        text = { Text("Ad, model, yıl, fotoğraf ve depo bilgisi silinir. Sürüş, yakıt ve bakım kayıtların korunur.") },
        confirmButton = {
            TextButton(onClick = {
                st.bikePhotoPath?.let { File(it).delete() }
                Store.updateSettings { it.copy(bikeName = "Motorum", bikeModel = "", bikeYear = "", bikePhotoPath = null, tankLiters = 14f) }
                confirmDelete = false
            }) { Text("Sil", color = p.danger) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") } })
}

@Composable
fun BikeEditScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    var name by remember { mutableStateOf(if (st.bikeName == "Motorum") "" else st.bikeName) }
    var model by remember { mutableStateOf(st.bikeModel) }
    var year by remember { mutableStateOf(st.bikeYear) }
    var tank by remember { mutableStateOf(st.tankLiters.toString()) }
    var odo by remember { mutableStateOf("%.0f".format(Locale.US, Store.odometerKm())) }
    var photoPath by remember { mutableStateOf(st.bikePhotoPath) }
    val photo = remember(photoPath) { photoPath?.let { runCatching { android.graphics.BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { copyImage(ctx, it, "bike_${System.currentTimeMillis()}.jpg") }?.let { photoPath = it }
    }
    ScreenScaffold("Motor bilgileri", onBack = a.back) {
        Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(24.dp)).background(p.surface).border(1.dp, p.stroke, RoundedCornerShape(24.dp))
            .pressable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, contentAlignment = Alignment.Center) {
            if (photo != null) Image(photo, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.AddAPhoto, null, tint = p.accent, modifier = Modifier.size(48.dp))
                Text("Fotoğraf ekle", color = p.muted)
            }
            if (photo != null) Pill("Değiştirmek için dokun", Color.White, Modifier.align(Alignment.BottomEnd).padding(10.dp), Icons.Filled.Edit)
        }
        MotoTextField(name, { name = it }, "Ad / takma ad (ör. Kara Şimşek)")
        MotoTextField(model, { model = it }, "Marka ve model (ör. Yamaha MT-07)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MotoTextField(year, { year = it }, "Model yılı", Modifier.weight(1f), number = true)
            MotoTextField(tank, { tank = it }, "Depo (litre)", Modifier.weight(1f), number = true)
        }
        MotoTextField(odo, { odo = it }, "Güncel kilometre", number = true)
        BigButton("Kaydet", Icons.Filled.Check, Modifier.fillMaxWidth()) {
            if (photoPath != st.bikePhotoPath) st.bikePhotoPath?.let { File(it).delete() }
            Store.updateSettings {
                it.copy(bikeName = name.ifBlank { model.ifBlank { "Motorum" } }, bikeModel = model.trim(), bikeYear = year.trim(),
                    tankLiters = tank.replace(',', '.').toFloatOrNull() ?: it.tankLiters, bikePhotoPath = photoPath)
            }
            odo.replace(',', '.').toDoubleOrNull()?.let { if (kotlin.math.abs(it - Store.odometerKm()) > 0.5) Store.setOdometer(it) }
            ctx.toast("Kaydedildi")
            a.back()
        }
    }
}

// ------------------------------------------------------------------ Hakkında
@Composable
fun AboutScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    ScreenScaffold("Hakkında", onBack = a.back) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.surface)
            .border(1.dp, p.stroke, RoundedCornerShape(26.dp)).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.motoplay_logo), null, modifier = Modifier.size(120.dp).clip(RoundedCornerShape(26.dp)))
            Spacer(Modifier.width(18.dp))
            Column {
                Text("MotoPlay", color = p.text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                Text("Sürüm $version", color = p.muted, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Text("Motosikletler için akıllı sürüş paneli", color = p.text, fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(p.surface2).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Code, null, tint = p.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Geliştirici", color = p.muted, fontSize = 13.sp)
                        Text("MGLabs by Mahsun", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, softWrap = true)
                    }
                }
            }
        }
        SettingsGroup("Geliştirici") {
            SettingRow("MGLabs by Mahsun", "Tasarım ve geliştirme", Icons.Filled.Code)
        }
        SettingsGroup("Neler yapabilir?") {
            listOf(
                Triple(Icons.Filled.Dashboard, "Akıllı panel", "Hız, yatış, G-kuvveti, trip, menzil ve 30'a yakın kart; sürükle-bırak düzen, profiller"),
                Triple(Icons.Filled.Navigation, "Navigasyon", "Uygulama içi adım adım sesli yol tarifi, rota önizleme, rotadan çıkınca yeniden hesaplama"),
                Triple(Icons.Filled.Timeline, "Sürüş kayıtları", "Her sürüş rotası, mesafesi, hız ve yatış grafikleriyle kaydedilir; GPX paylaşımı"),
                Triple(Icons.Filled.MusicNote, "Müzik", "Spotify, YouTube Music vb. büyük tuşlarla kontrol"),
                Triple(Icons.Filled.Notifications, "Bildirimler", "Seçtiğin uygulamaların bildirimleri ve hızlı yanıt"),
                Triple(Icons.Filled.Warning, "Güvenlik", "Düşme algılama, acil SMS, hız sınırı / kamera / yağmur uyarıları"),
                Triple(Icons.Filled.Cloud, "Hava durumu", "Saatlik ve 7 günlük tahmin, sürüş uygunluk puanı"),
                Triple(Icons.Filled.Videocam, "Yol kamerası", "Parça parça kayıt, hız ve konum yazısı, kaza anında koruma"),
                Triple(Icons.Filled.Bluetooth, "Motor verisi", "OBD adaptöründen devir, hararet ve arıza kodu"),
                Triple(Icons.Filled.DownloadForOffline, "Çevrimdışı", "Türkiye haritası ve hız kamerası listesi internetsiz çalışır"),
                Triple(Icons.Filled.TwoWheeler, "Motor takibi", "Yakıt defteri, bakım hatırlatıcıları, kilometre sayacı"),
            ).forEach { (ic, t, d) -> SettingRow(t, d, ic) }
        }
        SettingsGroup("Gizlilik") {
            SettingRow("Verilerin telefonunda kalır", "Sürüşler, ayarlar ve kayıtlar sadece bu cihazda saklanır; hesap veya sunucu yoktur. Grup sürüşünde konumlar grup koduyla şifrelenip ntfy.sh üzerinden iletilir.", Icons.Filled.Lock)
            SettingRow("İnternet kullanımı", "Harita, rota, hız sınırı ve hava durumu için konumun yalnızca ilgili açık servislere gönderilir.", Icons.Filled.Public)
        }
        SettingsGroup("Kullanılan servisler ve lisanslar") {
            SettingRow("OpenStreetMap", "Harita, hız sınırı ve yakındaki yerler © OpenStreetMap katkıcıları (ODbL)", Icons.Filled.Map)
            SettingRow("OSRM", "Rota ve adım adım yönlendirme", Icons.Filled.Route)
            SettingRow("Open-Meteo", "Hava durumu (CC BY 4.0)", Icons.Filled.Cloud)
            SettingRow("Photon / Nominatim", "Adres ve yer arama", Icons.Filled.Search)
            SettingRow("Barlow ve Rajdhani yazı tipleri", "SIL Open Font License", Icons.Filled.TextFields)
            SettingRow("mapsforge", "Çevrimdışı harita çizimi ve harita dosyası (LGPL 3.0, veri ODbL)", Icons.Filled.Map)
            SettingRow("osmdroid, Jetpack Compose", "Apache 2.0", Icons.Filled.Code)
        }
        Text("Uyarı: Sürüş sırasında ekranla etkileşimi en aza indir. Hız sınırı, kamera, rota ve düşme algılama yardımcı özelliklerdir; doğrulukları garanti edilmez. Trafik kurallarına her zaman uy.",
            color = p.muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        Text("© ${SimpleDateFormat("yyyy", Locale.US).format(Date())} MGLabs by Mahsun", color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}
