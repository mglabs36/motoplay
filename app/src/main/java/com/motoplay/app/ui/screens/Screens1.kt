package com.motoplay.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.motoplay.app.data.*
import com.motoplay.app.media.MediaHub
import com.motoplay.app.net.OsmApi
import com.motoplay.app.ride.Poi
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.ZeroState
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.map.OsmMap
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.ui.widgets.BigNumber
import com.motoplay.app.ui.widgets.LeanGauge
import com.motoplay.app.ui.widgets.LimitSign
import com.motoplay.app.util.Fmt
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Nav
import com.motoplay.app.util.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

// ------------------------------------------------------------------ Uygulamalar menüsü
@Composable
fun AppsScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    data class Tile(val title: String, val icon: ImageVector, val act: () -> Unit)
    val groups = listOf(
        "Yol" to listOf(
            Tile("Navigasyon", Icons.Filled.Navigation) { a.open(Screen.Navigation) },
            Tile("Yakındakiler", Icons.Filled.LocalGasStation) { a.open(Screen.Nearby()) },
            Tile("Hava durumu", Icons.Filled.WbSunny) { a.open(Screen.Weather) },
            Tile("Grup sürüşü", Icons.Filled.Groups) { a.open(Screen.Group) },
            Tile("Park yerim", Icons.Filled.LocalParking) {
                val st = Store.settings.value
                st.parked?.let { Nav.navigate(ctx, it.lat, it.lon, walking = true) } ?: RideRepo.send(RideRepo.Command.SaveParking)
            },
            Tile("Konum paylaş", Icons.Filled.Share) {
                val s = RideRepo.state.value
                if (s.lat.isNaN()) ctx.toast("Konum henüz alınamadı") else Nav.share(ctx, "Konumum: " + Geo.mapsLink(s.lat, s.lon))
            },
        ),
        "Sürüş" to listOf(
            Tile("Sürüşlerim", Icons.Filled.Timeline) { a.open(Screen.Trips) },
            Tile("Geçtiğin yollar", Icons.Filled.Map) { a.open(Screen.Heatmap) },
            Tile("İstatistik", Icons.Filled.EmojiEvents) { a.open(Screen.Stats) },
            Tile("Performans", Icons.Filled.Speed) { a.open(Screen.Performance) },
            Tile("Yol kamerası", Icons.Filled.Videocam) { a.open(Screen.Cam) },
            Tile("HUD modu", Icons.Filled.Flip) { a.open(Screen.Hud) },
        ),
        "Motor" to listOf(
            Tile("Motorum", Icons.Filled.TwoWheeler) { a.open(Screen.Bike) },
            Tile("Garaj", Icons.Filled.Garage) { a.open(Screen.Garage) },
            Tile("Yakıt", Icons.Filled.LocalGasStation) { a.open(Screen.Fuel) },
            Tile("Bakım", Icons.Filled.Build) { a.open(Screen.Maintenance) },
            Tile("Motor verisi", Icons.Filled.Bluetooth) { a.open(Screen.Obd) },
            Tile("Masraflar", Icons.Filled.Receipt) { a.open(Screen.Expenses) },
            Tile("Belgeler", Icons.Filled.Description) { a.open(Screen.Docs) },
        ),
        "İletişim ve güvenlik" to listOf(
            Tile("Müzik", Icons.Filled.MusicNote) { a.open(Screen.Music) },
            Tile("Bildirimler", Icons.Filled.Notifications) { a.open(Screen.Notifications) },
            Tile("Kişiler", Icons.Filled.Contacts) { a.open(Screen.Contacts) },
            Tile("Acil durum", Icons.Filled.Warning) { a.open(Screen.Emergency) },
            Tile("Kaza kayıtları", Icons.Filled.VerifiedUser) { a.open(Screen.Incidents) },
        ),
        "Uygulama" to listOf(
            Tile("Paneli düzenle", Icons.Filled.Edit) { a.back(); a.enterEdit() },
            Tile("Düzenler", Icons.Filled.Dashboard) { a.open(Screen.Layout) },
            Tile("Temalar", Icons.Filled.Palette) { a.open(Screen.Themes) },
            Tile("Çevrimdışı", Icons.Filled.DownloadForOffline) { a.open(Screen.Offline) },
            Tile("Yedekleme", Icons.Filled.Backup) { a.open(Screen.Backup) },
            Tile("Hızlı ayarlar", Icons.Filled.Tune) { a.open(Screen.Quick) },
            Tile("Ayarlar", Icons.Filled.Settings) { a.open(Screen.Settings) },
            Tile("Hakkında", Icons.Filled.Info) { a.open(Screen.About) },
        ),
    )
    ScreenScaffold("Uygulamalar", onBack = a.back, scroll = false, maxWidth = 1200.dp) {
        LazyVerticalGrid(GridCells.Adaptive(168.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)) {
            groups.forEach { (name, tiles) ->
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { SectionTitle(name) }
                items(tiles) { t ->
                    FlatKey(Modifier.fillMaxWidth().height(68.dp), color = p.surface, border = p.stroke, fill = true, onClick = t.act) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(t.icon, null, tint = if (t.title == "Acil durum") p.danger else p.text, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(t.title, color = p.text, fontSize = 16.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Sürüşler
@Composable
fun TripsScreen() {
    val a = LocalActions.current
    val p = LocalPalette.current
    val trips by Store.trips.collectAsState()
    val st by Store.settings.collectAsState()
    val ctx = LocalContext.current
    val gpxPick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val t = com.motoplay.app.util.TripTools.importGpx(ctx, uri)
            if (t == null) ctx.toast("GPX okunamadı") else { ctx.toast("Rota içe aktarıldı: ${t.summary.title}"); a.open(Screen.TripDetail(t.summary.id)) }
        }
    }
    ScreenScaffold("Sürüşlerim", onBack = a.back, actions = {
        RoundIconButton(Icons.Filled.FileOpen, size = 52.dp, desc = "GPX içe aktar") { gpxPick.launch(arrayOf("*/*")) }
        Spacer(Modifier.width(8.dp))
        RoundIconButton(Icons.Filled.Map, size = 52.dp, desc = "Geçtiğin yollar") { a.open(Screen.Heatmap) }
        Spacer(Modifier.width(8.dp))
        RoundIconButton(Icons.Filled.EmojiEvents, size = 52.dp, desc = "İstatistik") { a.open(Screen.Stats) }
    }) {
        val week = Calc.period(trips, 7); val month = Calc.period(trips, 30)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Bu hafta", "%.0f".format(week.km), Modifier.weight(1f), "km")
            StatTile("Son 30 gün", "%.0f".format(month.km), Modifier.weight(1f), "km")
            StatTile("Toplam", "%.0f".format(trips.filter { !it.imported }.sumOf { it.distanceM } / 1000), Modifier.weight(1f), "km")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Sürüş sayısı", trips.size.toString(), Modifier.weight(1f))
            StatTile("30 gün süre", Fmt.duration(month.movingMs), Modifier.weight(1f))
            StatTile("Rekor hız", (trips.maxOfOrNull { it.maxSpeed } ?: 0f).roundToInt().toString(), Modifier.weight(1f), "km/sa")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Rekor yatış", (trips.maxOfOrNull { maxOf(it.maxLeanLeft, it.maxLeanRight) } ?: 0f).roundToInt().toString() + "°", Modifier.weight(1f))
            StatTile("En iyi 0-100", trips.filter { it.best0100Ms > 0 }.minOfOrNull { it.best0100Ms }?.let { Fmt.seconds(it) } ?: "--", Modifier.weight(1f))
        }
        WeeklyChart(trips)
        SectionTitle("TÜM SÜRÜŞLER")
        if (trips.isEmpty()) EmptyHint("Henüz sürüş yok. 12 km/sa üstüne çıkınca kayıt otomatik başlar.")
        trips.forEach { t ->
            SettingRow(if (t.title.isNotBlank()) t.title else Fmt.date(t.start), (if (t.title.isNotBlank()) Fmt.date(t.start) + ", " else "") + "%.1f km, %s, en çok %d km/sa".format(t.distanceM / 1000, Fmt.duration(t.movingMs), t.maxSpeed.roundToInt()),
                Icons.Filled.Route, onClick = { a.open(Screen.TripDetail(t.id)) }) {
                Icon(Icons.Filled.ChevronRight, null, tint = p.muted)
            }
        }
    }
}

@Composable
private fun WeeklyChart(trips: List<TripSummary>) {
    val p = LocalPalette.current
    val days = 7
    val dayMs = 86_400_000L
    val tz = TimeZone.getDefault()
    val today = (System.currentTimeMillis() + tz.getOffset(System.currentTimeMillis())) / dayMs
    val km = (0 until days).map { i ->
        val d = today - (days - 1 - i)
        trips.filter { (it.start + tz.getOffset(it.start)) / dayMs == d }.sumOf { it.distanceM } / 1000.0
    }
    val max = (km.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    val labels = (0 until days).map { i -> SimpleDateFormat("EEE", Locale("tr")).format(Date(System.currentTimeMillis() - (days - 1 - i) * dayMs)) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).padding(14.dp)) {
        Text("Son 7 gün (km)", color = p.muted, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            km.forEachIndexed { i, v ->
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (v > 0) Text("%.0f".format(v), color = p.text, fontSize = 13.sp)
                    Box(Modifier.fillMaxWidth().fillMaxHeight((v / max).toFloat().coerceIn(0.02f, 0.8f)).clip(RoundedCornerShape(6.dp)).background(if (v > 0) p.accent else p.track))
                    Text(labels[i], color = p.muted, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun TripDetailScreen(id: String) {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val trip = remember(id) { Store.loadTrip(id) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (trip == null) { ScreenScaffold("Sürüş", onBack = a.back) { EmptyHint("Sürüş bulunamadı") }; return }
    val sm = trip.summary
    ScreenScaffold(if (sm.title.isNotBlank()) sm.title else Fmt.date(sm.start), onBack = a.back, subtitle = if (sm.title.isNotBlank()) Fmt.date(sm.start) else null, actions = {
        RoundIconButton(Icons.Filled.Image, size = 52.dp, desc = "Paylaşım kartı") { com.motoplay.app.util.TripTools.shareCard(ctx, trip, p.accent.toArgb()) }
        Spacer(Modifier.width(8.dp))
        RoundIconButton(Icons.Filled.Share, size = 52.dp, desc = "GPX") { shareGpx(ctx, trip) }
        Spacer(Modifier.width(8.dp))
        RoundIconButton(Icons.Filled.Delete, size = 52.dp, tint = p.danger) { confirmDelete = true }
    }) {
        var replay by remember { mutableStateOf(false) }
        var rIdx by remember { mutableIntStateOf(0) }
        var rSpeed by remember { mutableIntStateOf(1) }
        LaunchedEffect(replay, rSpeed) {
            if (!replay) return@LaunchedEffect
            val n = trip.points.size
            val stepMs = (12_000L / n.coerceAtLeast(1)).coerceIn(8L, 120L)
            while (replay && rIdx < n - 1) { delay(stepMs); rIdx = (rIdx + rSpeed).coerceAtMost(n - 1) }
            replay = false
        }
        if (trip.points.size > 1) {
            val c = trip.points[trip.points.size / 2]
            val ms = com.motoplay.app.ui.map.rememberMapState()
            LaunchedEffect(Unit) { ms.follow = false; delay(300); ms.fit(trip.points.map { it.lat to it.lon }) }
            Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(22.dp))) {
                OsmMap(Modifier.fillMaxSize(), Double.NaN, Double.NaN, dark = !p.isLight, accent = p.accent, interactive = true, state = ms, zoom = 13.0,
                    route = trip.points, pins = (if (replay || rIdx > 0) listOf(com.motoplay.app.ui.map.MapPin(
                        com.motoplay.app.data.Place("", trip.points[rIdx].lat, trip.points[rIdx].lon), com.motoplay.app.ui.map.PinKind.FRIEND)) else emptyList()) + listOf(
                        com.motoplay.app.ui.map.MapPin(com.motoplay.app.data.Place("Başlangıç", trip.points.first().lat, trip.points.first().lon), com.motoplay.app.ui.map.PinKind.FAV),
                        com.motoplay.app.ui.map.MapPin(com.motoplay.app.data.Place("Bitiş", trip.points.last().lat, trip.points.last().lon), com.motoplay.app.ui.map.PinKind.DEST)))
                com.motoplay.app.ui.map.MapControls(ms, Modifier.align(Alignment.TopEnd).padding(10.dp), size = 44.dp, showHeading = false)
                com.motoplay.app.ui.map.MapCredit(Modifier.align(Alignment.BottomEnd).padding(6.dp))
                if (replay || rIdx > 0) {
                    val pt = trip.points[rIdx]
                    Column(Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("${pt.speed.roundToInt()} km/sa", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                        Text("Yatış ${kotlin.math.abs(pt.lean).roundToInt()}° • ${if (pt.t > 0) Fmt.time(pt.t) else ""}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundIconButton(if (replay) Icons.Filled.Pause else Icons.Filled.PlayArrow, size = 52.dp, filled = true, desc = "Tekrar oynat") {
                    if (!replay && rIdx >= trip.points.size - 1) rIdx = 0
                    replay = !replay
                }
                MotoSlider(rIdx.toFloat(), { rIdx = it.toInt(); replay = false }, Modifier.weight(1f), 0f..(trip.points.size - 1).toFloat())
                Text("${rSpeed}x", color = p.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(p.surface2)
                    .clickable { rSpeed = when (rSpeed) { 1 -> 2; 2 -> 4; 4 -> 8; else -> 1 } }.padding(horizontal = 12.dp, vertical = 8.dp))
            }
            BigButton("Bu rotayı sür", Icons.Filled.Navigation, Modifier.fillMaxWidth(), color = Color(0xFF1E8E3E), height = 56.dp) {
                val last = trip.points.last()
                RideRepo.send(RideRepo.Command.StartNav(com.motoplay.app.data.Place(sm.title.ifBlank { "Rota sonu" }, last.lat, last.lon),
                    com.motoplay.app.util.TripTools.viaPoints(trip.points)))
                a.open(Screen.Drive)
            }
            if (!sm.imported) BigButton("Başka bir sürüşle karşılaştır", Icons.Filled.CompareArrows, Modifier.fillMaxWidth(), filled = false, height = 56.dp) { a.open(Screen.Compare(id)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Mesafe", "%.1f".format(sm.distanceM / 1000), Modifier.weight(1f), "km")
            StatTile("Hareket", Fmt.duration(sm.movingMs), Modifier.weight(1f))
            StatTile("Toplam", Fmt.duration(sm.end - sm.start), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Ort. hız", sm.avgSpeed.roundToInt().toString(), Modifier.weight(1f), "km/sa")
            StatTile("Maks. hız", sm.maxSpeed.roundToInt().toString(), Modifier.weight(1f), "km/sa")
            StatTile("Viraj", sm.corners.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Sol yatış", "${sm.maxLeanLeft.roundToInt()}°", Modifier.weight(1f))
            StatTile("Sağ yatış", "${sm.maxLeanRight.roundToInt()}°", Modifier.weight(1f))
            StatTile("0-100", if (sm.best0100Ms > 0) Fmt.seconds(sm.best0100Ms) else "--", Modifier.weight(1f))
        }
        if (trip.points.size > 2) {
            LineChart("Hız (km/sa)", trip.points.map { it.speed }, p.text)
            LineChart("Yatış açısı (°)", trip.points.map { it.lean }, p.accent2, symmetric = true)
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Sürüş silinsin mi?") },
        confirmButton = { TextButton(onClick = { Store.deleteTrip(id); confirmDelete = false; a.back() }) { Text("Sil") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") } })
}

@Composable
fun LineChart(title: String, values: List<Float>, color: Color, symmetric: Boolean = false) {
    val p = LocalPalette.current
    val mx = values.maxOrNull() ?: 1f
    val mn = values.minOrNull() ?: 0f
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).padding(14.dp)) {
        Text(title, color = p.muted, fontSize = 13.sp)
        Canvas(Modifier.fillMaxWidth().height(130.dp).padding(top = 8.dp)) {
            val top = if (symmetric) maxOf(kotlin.math.abs(mx), kotlin.math.abs(mn), 1f) else mx.coerceAtLeast(1f)
            val bottom = if (symmetric) -top else 0f
            fun y(v: Float) = size.height - (v - bottom) / (top - bottom) * size.height
            if (symmetric) drawLine(p.track, Offset(0f, y(0f)), Offset(size.width, y(0f)), 2f)
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = i * size.width / (values.size - 1)
                if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
            }
            drawPath(path, color, style = Stroke(2.dp.toPx()))
        }
    }
}

private fun shareGpx(ctx: android.content.Context, trip: Trip) {
    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"MotoPlay\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n<trk><name>MotoPlay ")
        .append(Fmt.date(trip.summary.start)).append("</name><trkseg>\n")
    trip.points.forEach { pt ->
        sb.append(String.format(Locale.US, "<trkpt lat=\"%.6f\" lon=\"%.6f\"><time>%s</time></trkpt>\n", pt.lat, pt.lon, fmt.format(Date(pt.t))))
    }
    sb.append("</trkseg></trk></gpx>\n")
    val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
    val f = File(dir, "motoplay-${trip.summary.id}.gpx")
    f.writeText(sb.toString())
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val i = Intent(Intent.ACTION_SEND).setType("application/gpx+xml").putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TEXT, "MotoPlay sürüşü: %.1f km".format(trip.summary.distanceM / 1000))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Sürüşü paylaş"))
}

// ------------------------------------------------------------------ Performans
@Composable
fun PerformanceScreen() {
    val a = LocalActions.current
    val p = LocalPalette.current
    val s by RideRepo.state.collectAsState()
    val now by produceState(System.currentTimeMillis(), s.zeroState) { while (s.zeroState == ZeroState.RUNNING) { value = System.currentTimeMillis(); delay(30) } }
    ScreenScaffold("Performans", onBack = a.back) {
        Row(Modifier.fillMaxWidth().height(280.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            com.motoplay.app.ui.widgets.WidgetContent(WidgetType.LEAN, 2, 2, false, Modifier.weight(1f).fillMaxHeight())
            com.motoplay.app.ui.widgets.WidgetContent(WidgetType.GFORCE, 2, 2, false, Modifier.weight(1f).fillMaxHeight())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Maks. sol", "${s.sessionMaxLeft.roundToInt()}°", Modifier.weight(1f))
            StatTile("Maks. sağ", "${s.sessionMaxRight.roundToInt()}°", Modifier.weight(1f))
            StatTile("Viraj", s.corners.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Yatışı sıfırla", Icons.Filled.CenterFocusStrong, Modifier.weight(1f), filled = false) { RideRepo.send(RideRepo.Command.CalibrateLean) }
            BigButton("Maks. temizle", Icons.Filled.Refresh, Modifier.weight(1f), filled = false) { RideRepo.send(RideRepo.Command.ResetMaxLean) }
        }
        Text("Kalibrasyon: motor dik dururken (yan sehpada değil) \"Yatışı sıfırla\"ya bas.", color = p.muted, fontSize = 13.sp)
        SectionTitle("Tur zamanlayıcı")
        com.motoplay.app.ui.widgets.WidgetContent(WidgetType.LAP_TIMER, 2, 2, false, Modifier.fillMaxWidth().height(300.dp))
        if (s.laps.isNotEmpty()) SettingsGroup("Turlar") {
            s.laps.forEachIndexed { i, l ->
                SettingRow("Tur ${i + 1}", null, Icons.Filled.Flag, iconColor = if (l == s.bestLap) p.good else null) {
                    Text("%d:%05.2f".format(l / 60000, (l % 60000) / 1000.0), color = if (l == s.bestLap) p.good else p.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                }
            }
        }
        SectionTitle("0-100 km/sa")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.surface).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val text = when (s.zeroState) {
                ZeroState.IDLE -> "Hazır"
                ZeroState.ARMED -> "Dur ve kalkışa hazırlan"
                ZeroState.RUNNING -> Fmt.seconds((now - s.zeroStart).coerceAtLeast(0))
                ZeroState.DONE -> Fmt.seconds(s.zeroResultMs)
            }
            Text(text, color = p.text, fontSize = 52.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, textAlign = TextAlign.Center)
            Text("${s.speedKmh.roundToInt()} km/sa", color = p.muted, fontSize = 18.sp)
            if (s.zeroBestMs > 0) Text("Oturum rekoru: ${Fmt.seconds(s.zeroBestMs)}", color = p.accent, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            if (s.zeroState == ZeroState.ARMED || s.zeroState == ZeroState.RUNNING)
                BigButton("İptal", Icons.Filled.Close, Modifier.fillMaxWidth(), color = p.danger) { RideRepo.send(RideRepo.Command.CancelZeroTo100) }
            else BigButton("Ölçümü başlat", Icons.Filled.Timer, Modifier.fillMaxWidth()) { RideRepo.send(RideRepo.Command.ArmZeroTo100) }
        }
        Text("Ölçüm GPS ile yapılır; sonuç yaklaşık değerdir. Sadece güvenli, kapalı alanlarda dene.", color = p.muted, fontSize = 13.sp)
    }
}

// ------------------------------------------------------------------ HUD
@Composable
fun HudScreen() {
    val a = LocalActions.current
    val s by RideRepo.state.collectAsState()
    val st by Store.settings.collectAsState()
    val p = LocalPalette.current
    var mirror by remember { mutableStateOf(st.hudMirror) }
    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { a.back() }, onLongPress = {
                mirror = !mirror; Store.updateSettings { it.copy(hudMirror = mirror) }
            })
        }
    ) {
        Column(
            Modifier.fillMaxSize().graphicsLayer { scaleY = if (mirror) -1f else 1f },
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val fs = minOf(maxWidth.value * 0.5f, maxHeight.value * 0.92f).sp
                Text(s.speedKmh.roundToInt().toString(), color = if (s.overLimit) Color(0xFFFF3030) else p.accent,
                    fontSize = fs, lineHeight = fs, maxLines = 1, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
            }
            Row(Modifier.padding(bottom = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("km/sa", color = Color.White, fontSize = 28.sp)
                s.speedLimit?.let { Spacer(Modifier.width(24.dp)); Text("Sınır $it", color = Color(0xFFFF3030), fontSize = 28.sp, fontWeight = FontWeight.SemiBold) }
                s.cameraDistanceM?.let { Spacer(Modifier.width(24.dp)); Text("Kamera ${it.roundToInt()} m", color = Color(0xFFFFC400), fontSize = 28.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        Text("Çift dokun: çık • Uzun bas: ${if (mirror) "aynalamayı kapat" else "cama yansıt (aynala)"}", color = Color.DarkGray, fontSize = 13.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp))
    }
}
