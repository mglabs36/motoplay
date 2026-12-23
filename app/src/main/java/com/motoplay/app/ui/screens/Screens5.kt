package com.motoplay.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.motoplay.app.cam.Dashcam
import com.motoplay.app.data.*
import com.motoplay.app.net.OfflineData
import com.motoplay.app.net.OsmApi
import com.motoplay.app.obd.ObdLink
import com.motoplay.app.ride.*
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.map.MapControls
import com.motoplay.app.ui.map.MapCredit
import com.motoplay.app.ui.map.OsmMap
import com.motoplay.app.ui.map.rememberMapState
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.ui.widgets.weatherIcon
import com.motoplay.app.util.Fmt
import com.motoplay.app.util.Geo
import com.motoplay.app.util.has
import com.motoplay.app.util.toast
import com.motoplay.app.work.AutoBackup
import com.motoplay.app.work.Updates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val tr = Locale("tr", "TR")

private fun shareFile(ctx: Context, f: File, type: String, title: String) = runCatching {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), title)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.onFailure { ctx.toast("Paylaşılamadı") }

/** Birden çok seriyi aynı eksende çizer. */
@Composable
fun MultiChart(title: String, series: List<Triple<String, List<Float>, Color>>, unit: String, markAt: Float? = null, symmetric: Boolean = false) {
    val p = LocalPalette.current
    val all = series.flatMap { it.second }
    val hi = if (symmetric) maxOf(all.maxOfOrNull { abs(it) } ?: 1f, 10f) else (all.maxOrNull() ?: 1f).coerceAtLeast(1f)
    val lo = if (symmetric) -hi else 0f
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface).border(1.dp, p.stroke, RoundedCornerShape(18.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, color = p.muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (series.size > 1) series.forEach { (n, _, c) -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp, 3.dp).background(c)); Text(" $n", color = p.text, fontSize = 13.sp, maxLines = 1) } }
            Text("en çok ${hi.roundToInt()} $unit", color = p.muted, fontSize = 13.sp)
        }
        Canvas(Modifier.fillMaxWidth().height(140.dp).padding(top = 10.dp)) {
            fun y(v: Float) = size.height - (v - lo) / (hi - lo) * size.height
            for (k in 0..2) drawLine(p.track, Offset(0f, size.height * k / 2), Offset(size.width, size.height * k / 2), 1f)
            markAt?.let { drawLine(p.danger, Offset(size.width * it, 0f), Offset(size.width * it, size.height), 3f) }
            series.forEach { (_, v, c) ->
                if (v.size < 2) return@forEach
                val path = Path()
                v.forEachIndexed { i, f -> val x = i * size.width / (v.size - 1); if (i == 0) path.moveTo(x, y(f)) else path.lineTo(x, y(f)) }
                drawPath(path, c, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

// ------------------------------------------------------------------ Kaza anı kayıtları
@Composable
fun IncidentsScreen(startOpen: String? = null) {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    var tick by remember { mutableIntStateOf(0) }
    val list by produceState<List<Incident>?>(null, tick) { value = withContext(Dispatchers.IO) { BlackBox.list(ctx.filesDir) } }
    var open by remember { mutableStateOf(startOpen) }
    ScreenScaffold("Kaza anı kayıtları", onBack = a.back) {
        val l = list
        if (l == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent, trackColor = p.track)
        else if (l.isEmpty()) EmptyHint("Kayıt yok. Düşme algılanırsa, öncesindeki 60 saniyenin hız, yatış ve G verisi burada saklanır.", Icons.Filled.VerifiedUser)
        l?.forEach { i ->
            SettingRow(Fmt.date(i.time), "${i.kind}, en yüksek %.1f g".format(tr, i.peakG), Icons.Filled.Warning, p.danger, onClick = { open = if (open == i.id) null else i.id }) {
                Icon(if (open == i.id) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = p.muted)
            }
            if (open == i.id && i.samples.size > 1) {
                val t0 = i.samples.first().t; val span = (i.samples.last().t - t0).coerceAtLeast(1)
                val mark = ((i.time - t0).toFloat() / span).coerceIn(0f, 1f)
                MultiChart("Hız", listOf(Triple("Hız", i.samples.map { it.speed }, p.text)), "km/sa", mark)
                MultiChart("Yatış", listOf(Triple("Yatış", i.samples.map { it.lean }, p.text)), "°", mark, symmetric = true)
                MultiChart("G-kuvveti", listOf(Triple("G", i.samples.map { it.g }, p.text)), "g", mark)
                Text("Kırmızı çizgi darbe anıdır. Ölçümler telefon sensörlerinden gelir, resmi kanıt sayılmaz.", color = p.muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("CSV paylaş", Icons.Filled.Share, Modifier.weight(1f), filled = false, height = 52.dp) {
                        val f = File(File(ctx.cacheDir, "share").apply { mkdirs() }, "kaza-${i.id}.csv"); f.writeText(BlackBox.csv(i)); shareFile(ctx, f, "text/csv", "Kaydı paylaş")
                    }
                    BigButton("Sil", Icons.Filled.Delete, Modifier.weight(1f), color = p.danger, filled = false, height = 52.dp) { BlackBox.delete(ctx.filesDir, i.id); tick++ }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Isı haritası
@Composable
fun HeatmapScreen() {
    val a = LocalActions.current
    val p = LocalPalette.current
    val trips by Store.trips.collectAsState()
    val tracks by produceState<List<List<Pair<Double, Double>>>?>(null, trips.size) {
        value = withContext(Dispatchers.IO) {
            trips.filter { !it.imported }.take(400).mapNotNull { t -> Store.loadTrip(t.id)?.points?.let { pts ->
                val st = (pts.size / 400).coerceAtLeast(1); pts.filterIndexed { i, _ -> i % st == 0 || i == pts.size - 1 }.map { it.lat to it.lon } }?.takeIf { it.size > 1 } }
        }
    }
    Box(Modifier.fillMaxSize().background(p.bg)) {
        val ms = rememberMapState()
        val tk = tracks
        LaunchedEffect(tk) { if (!tk.isNullOrEmpty()) { ms.follow = false; delay(400); ms.fit(tk.flatten()) } }
        OsmMap(Modifier.fillMaxSize(), Double.NaN, Double.NaN, dark = !p.isLight, accent = p.accent, interactive = true, state = ms, zoom = 9.0, tracks = tk ?: emptyList(), showScale = false)
        Row(Modifier.align(Alignment.TopStart).padding(14.dp).clip(RoundedCornerShape(18.dp)).background(p.surface.copy(alpha = 0.95f)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.Filled.ArrowBack, size = 48.dp, desc = "Geri", onClick = a.back)
            Column(Modifier.padding(horizontal = 14.dp)) {
                Text("Geçtiğin yollar", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(if (tk == null) "Yükleniyor…" else if (tk.isEmpty()) "Henüz sürüş kaydı yok" else "${tk.size} sürüş, %,.0f km".format(tr, trips.filter { !it.imported }.sumOf { it.distanceM } / 1000), color = p.muted, fontSize = 14.sp)
            }
        }
        MapControls(ms, Modifier.align(Alignment.CenterEnd).padding(14.dp), showHeading = false)
        MapCredit(Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
}

// ------------------------------------------------------------------ Sürüş karşılaştırma
@Composable
fun CompareScreen(id: String, startWith: String? = null) {
    val a = LocalActions.current
    val p = LocalPalette.current
    val trips by Store.trips.collectAsState()
    var other by remember { mutableStateOf(startWith) }
    var showAll by remember { mutableStateOf(false) }
    val base = remember(id) { Store.loadTrip(id) }
    if (base == null || base.points.size < 2) { ScreenScaffold("Karşılaştır", onBack = a.back) { EmptyHint("Bu sürüşün rota verisi yok") }; return }
    val similar by produceState<List<TripSummary>?>(null, id, trips.size) {
        value = withContext(Dispatchers.IO) { trips.filter { it.id != id && !it.imported && abs(it.distanceM - base.summary.distanceM) < maxOf(it.distanceM, base.summary.distanceM) * 0.15 }.filter { t ->
            val o = Store.loadTrip(t.id)?.points ?: return@filter false
            o.size > 1 && TripAlign.similar(base.points.first().let { it.lat to it.lon }, base.points.last().let { it.lat to it.lon }, base.summary.distanceM,
                o.first().let { it.lat to it.lon }, o.last().let { it.lat to it.lon }, t.distanceM)
        } }
    }
    val o = remember(other) { other?.let { Store.loadTrip(it) } }
    ScreenScaffold("Sürüş karşılaştırma", onBack = { if (other != null) other = null else a.back() }, subtitle = Fmt.date(base.summary.start)) {
        if (o == null) {
            val list = if (showAll) trips.filter { it.id != id && !it.imported } else similar
            Text(if (showAll) "Karşılaştırılacak sürüşü seç." else "Aynı rotadaki sürüşlerin. Biri seçilince süre, hız ve yatış yan yana gelir.", color = p.muted, fontSize = 15.sp)
            if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent, trackColor = p.track)
            else if (list.isEmpty()) EmptyHint(if (showAll) "Başka sürüş yok" else "Bu rotada başka sürüş bulunamadı", Icons.Filled.CompareArrows)
            list?.forEach { t -> SettingRow(t.title.ifBlank { Fmt.date(t.start) }, "%.1f km, %s".format(tr, t.distanceM / 1000, Fmt.duration(t.movingMs)), Icons.Filled.Route, onClick = { other = t.id }) }
            if (!showAll) BigButton("Bütün sürüşlerden seç", Icons.Filled.List, Modifier.fillMaxWidth(), filled = false) { showAll = true }
            return@ScreenScaffold
        }
        val x = base.summary; val y = o.summary
        val cB = p.accent; val cO = Color(0xFF5AA9FF)
        SettingsGroup {
            @Composable fun line(label: String, v1: String, v2: String, diff: String, better: Boolean?) = Row(Modifier.fillMaxWidth().background(p.surface).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = p.muted, fontSize = 15.sp, modifier = Modifier.weight(1.2f))
                Text(v1, color = p.text, fontSize = 19.sp, fontFamily = p.digitFont, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(v2, color = p.text, fontSize = 19.sp, fontFamily = p.digitFont, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(diff, color = when (better) { true -> p.good; false -> p.warn; null -> p.muted }, fontSize = 15.sp, modifier = Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().background(p.surface2).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("", Modifier.weight(1.2f)); Text(Fmt.day(x.start), color = cB, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text(Fmt.day(y.start), color = cO, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text("Fark", color = p.muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
            }
            val dt = x.movingMs - y.movingMs
            line("Hareket süresi", Fmt.duration(x.movingMs), Fmt.duration(y.movingMs), (if (dt < 0) "−" else "+") + Fmt.duration(abs(dt)), null)
            line("Ortalama hız", "${x.avgSpeed.roundToInt()}", "${y.avgSpeed.roundToInt()}", "%+d km/sa".format((x.avgSpeed - y.avgSpeed).roundToInt()), null)
            line("En yüksek hız", "${x.maxSpeed.roundToInt()}", "${y.maxSpeed.roundToInt()}", "%+d km/sa".format((x.maxSpeed - y.maxSpeed).roundToInt()), null)
            val lx = maxOf(x.maxLeanLeft, x.maxLeanRight); val ly = maxOf(y.maxLeanLeft, y.maxLeanRight)
            line("En çok yatış", "${lx.roundToInt()}°", "${ly.roundToInt()}°", "%+d°".format((lx - ly).roundToInt()), null)
            line("Viraj", "${x.corners}", "${y.corners}", "%+d".format(x.corners - y.corners), null)
        }
        fun res(t: Trip, f: (TripPoint) -> Float): List<Float> {
            val d = DoubleArray(t.points.size)
            for (i in 1 until t.points.size) d[i] = d[i - 1] + GeoMath.distanceM(t.points[i - 1].lat, t.points[i - 1].lon, t.points[i].lat, t.points[i].lon)
            return TripAlign.resample(d, FloatArray(t.points.size) { f(t.points[it]) }, 240)
        }
        val sp = remember(other) { res(base) { it.speed } to res(o) { it.speed } }
        val le = remember(other) { res(base) { it.lean } to res(o) { it.lean } }
        MultiChart("Yol boyunca hız", listOf(Triple(Fmt.day(x.start), sp.first, cB), Triple(Fmt.day(y.start), sp.second, cO)), "km/sa")
        MultiChart("Yol boyunca yatış", listOf(Triple(Fmt.day(x.start), le.first, cB), Triple(Fmt.day(y.start), le.second, cO)), "°", symmetric = true)
        Text("Grafikler zamana değil, gidilen mesafeye göre hizalanır.", color = p.muted, fontSize = 13.sp)
    }
}

// ------------------------------------------------------------------ Garaj
@Composable
fun GarageScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val garage by Store.garage.collectAsState()
    var name by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var odo by remember { mutableStateOf("") }
    var del by remember { mutableStateOf<GarageBike?>(null) }
    val busy = "Önce süren kaydı bitir"
    ScreenScaffold("Garaj", onBack = a.back, subtitle = "Her motorun km'si, yakıtı, bakımı ve belgeleri ayrı tutulur") {
        SettingRow(st.bikeName, listOf(st.bikeModel, "%,.0f km".format(tr, Store.odometerKm()), "Etkin").filter { it.isNotBlank() }.joinToString(", "), Icons.Filled.TwoWheeler, p.accent, onClick = { a.open(Screen.Bike) }) {
            Icon(Icons.Filled.CheckCircle, "Etkin", tint = p.accent)
        }
        garage.forEach { b ->
            SettingRow(b.name, listOf(b.model, "%,.0f km".format(tr, b.odoKm)).filter { it.isNotBlank() }.joinToString(", "), Icons.Filled.TwoWheeler, onClick = {
                ctx.toast(if (Store.switchBike(b.id)) "${b.name} seçildi" else busy)
            }) { IconButton(onClick = { del = b }) { Icon(Icons.Filled.Delete, "Sil", tint = p.muted) } }
        }
        SectionTitle("Motor ekle")
        MotoTextField(name, { name = it }, "Ad (ör. Kara Şimşek)")
        MotoTextField(model, { model = it }, "Marka ve model")
        MotoTextField(odo, { odo = it }, "Güncel kilometre", number = true)
        BigButton("Ekle ve seç", Icons.Filled.Add, Modifier.fillMaxWidth()) {
            if (name.isBlank()) { ctx.toast("Motora bir ad ver"); return@BigButton }
            val km = if (odo.isBlank()) 0.0 else odo.replace(".", "").replace(',', '.').toDoubleOrNull()
            if (km == null) { ctx.toast("Kilometreyi sayı olarak yaz"); return@BigButton }
            if (Store.addBike(name.trim(), model.trim(), km)) { ctx.toast("${name.trim()} eklendi"); name = ""; model = ""; odo = "" } else ctx.toast(busy)
        }
    }
    del?.let { b -> AlertDialog(onDismissRequest = { del = null }, containerColor = p.surface, title = { Text("${b.name} silinsin mi?") },
        text = { Text("Bu motorun yakıt, bakım, masraf ve belge kayıtları da silinir. Geri alınamaz. Sürüş geçmişin kalır.") },
        confirmButton = { TextButton(onClick = { Store.removeBike(b.id); del = null }) { Text("Sil", color = p.danger) } },
        dismissButton = { TextButton(onClick = { del = null }) { Text("Vazgeç") } }) }
}

// ------------------------------------------------------------------ OBD
@SuppressLint("MissingPermission")
@Composable
fun ObdScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val o by ObdLink.state.collectAsState()
    val st by Store.settings.collectAsState()
    var list by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    fun load() { list = runCatching { ctx.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices?.map { (it.name ?: it.address) to it.address } }.getOrNull() ?: emptyList() }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) load() else ctx.toast("Bluetooth izni verilmedi") }
    ScreenScaffold("Motor verisi (OBD)", onBack = a.back, subtitle = o.status) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Devir", o.rpm?.let { "%,d".format(tr, it) } ?: "--", Modifier.weight(1f), "dev/dk")
            StatTile("Hararet", o.coolant?.toString() ?: "--", Modifier.weight(1f), "°C")
            StatTile("Akü", o.volt?.let { "%.1f".format(tr, it) } ?: "--", Modifier.weight(1f), "V")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Motorun hızı", o.speed?.toString() ?: "--", Modifier.weight(1f), "km/sa")
            StatTile("Gaz", o.throttle?.toString() ?: "--", Modifier.weight(1f), "%")
            StatTile("Yük", o.load?.toString() ?: "--", Modifier.weight(1f), "%")
        }
        if (st.obdAddress != null) BigButton(if (o.active) "Bağlantıyı kes" else "Bağlan", if (o.active) Icons.Filled.BluetoothDisabled else Icons.Filled.Bluetooth, Modifier.fillMaxWidth(), filled = !o.active) {
            if (o.active) ObdLink.stop() else ObdLink.start(ctx)
        }
        SettingsGroup("Arıza kodları") {
            SettingRow("Kodları oku", when { o.readingDtc -> "Okunuyor…"; o.dtcs == null -> "Motor bağlıyken okunur. Kodlar silinmez."; o.dtcs!!.isEmpty() -> "Kayıtlı arıza kodu yok"; else -> o.dtcs!!.joinToString(", ") },
                Icons.Filled.Build, if (!o.dtcs.isNullOrEmpty()) p.danger else null, onClick = { if (o.connected) ObdLink.readDtcs() else ctx.toast("Önce motora bağlan") })
        }
        SettingsGroup("Adaptör", footer = "Klasik Bluetooth ELM327 adaptörü gerekir. Önce telefonun Bluetooth ayarlarından eşleştir (PIN genelde 1234 ya da 0000). Yalnız BLE çalışan adaptörler desteklenmez; bazı motorlar OBD verisi vermez.") {
            SettingRow(st.obdName ?: "Adaptör seç", if (st.obdAddress != null) "Değiştirmek için dokun" else "Eşleşmiş cihazları göster", Icons.Filled.BluetoothSearching, onClick = {
                if (Build.VERSION.SDK_INT >= 31 && !ctx.has(Manifest.permission.BLUETOOTH_CONNECT)) perm.launch(Manifest.permission.BLUETOOTH_CONNECT) else load()
            })
            list?.let { l ->
                if (l.isEmpty()) SettingRow("Eşleşmiş cihaz yok", "Telefonun Bluetooth ayarlarından adaptörü eşleştir")
                l.forEach { (n, ad) -> SettingRow(n, ad, Icons.Filled.Bluetooth, onClick = { Store.updateSettings { it.copy(obdAddress = ad, obdName = n) }; list = null; ObdLink.start(ctx) }) }
            }
            SwitchRow("Sürüş başlayınca bağlan", null, st.obdAuto) { v -> Store.updateSettings { it.copy(obdAuto = v) } }
            SliderRow("Hararet uyarısı", st.obdMaxTemp.toFloat(), 90f..130f, 0, { "${it.roundToInt()}°" }) { v -> Store.updateSettings { it.copy(obdMaxTemp = v.roundToInt()) } }
        }
    }
}

// ------------------------------------------------------------------ Yol kamerası
@Composable
fun DashcamScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val c by Dashcam.state.collectAsState()
    val st by Store.settings.collectAsState()
    var ver by remember { mutableIntStateOf(0) }
    val files = remember(c, ver) { Dashcam.files(ctx) }
    var del by remember { mutableStateOf<File?>(null) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.CAMERA] == true || ctx.has(Manifest.permission.CAMERA)) { if (!Dashcam.start(ctx)) ctx.toast("Kamera başlatılamadı") } else ctx.toast("Kamera izni verilmedi")
    }
    ScreenScaffold("Yol kamerası", onBack = a.back) {
        if (c.recording) Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black)) {
            AndroidView(factory = { PreviewView(it).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; Dashcam.surface.value = surfaceProvider } }, modifier = Modifier.fillMaxSize())
            DisposableEffect(Unit) { onDispose { Dashcam.surface.value = null } }
            Pill("Kaydediyor", p.danger, Modifier.align(Alignment.TopStart).padding(12.dp), filled = true)
        }
        c.error?.let { Text(it, color = p.danger, fontSize = 15.sp) }
        BigButton(if (c.recording) "Kaydı durdur" else "Kaydı başlat", if (c.recording) Icons.Filled.Stop else Icons.Filled.Videocam, Modifier.fillMaxWidth(), color = if (c.recording) p.danger else null, height = 66.dp) {
            if (c.recording) Dashcam.stop(ctx)
            else perm.launch(if (st.camAudio) arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO) else arrayOf(Manifest.permission.CAMERA))
        }
        SettingsGroup("Ayarlar", footer = "Video kaydı telefonu ısıtır ve pili hızlı bitirir; şarja takılı kullan. Telefon çok ısınırsa kayıt kendiliğinden durur. Kaza algılanırsa o anki parçalar silinmeye karşı korunur.") {
            SwitchRow("Sürüş başlayınca kaydet", "Uygulama ekrandayken", st.camAuto) { v -> Store.updateSettings { it.copy(camAuto = v) } }
            SwitchRow("Hız, konum ve saati yaz", null, st.camOverlay) { v -> Store.updateSettings { it.copy(camOverlay = v) } }
            SwitchRow("Ses kaydet", null, st.camAudio) { v -> Store.updateSettings { it.copy(camAudio = v) } }
            ChoiceRow("Kalite", listOf(true, false), st.camHd, { if (it) "1080p" else "720p" }) { v -> Store.updateSettings { it.copy(camHd = v) } }
            ChoiceRow("Parça süresi", listOf(1, 3, 5, 10), st.camSegmentMin, { "$it dk" }) { v -> Store.updateSettings { it.copy(camSegmentMin = v) } }
            SliderRow("En fazla yer", st.camMaxGb.toFloat(), 2f..64f, 0, { "${it.roundToInt()} GB" }) { v -> Store.updateSettings { it.copy(camMaxGb = v.roundToInt()) } }
        }
        SectionTitle("Kayıtlar (%.1f GB)".format(tr, files.sumOf { it.length() } / 1e9))
        if (files.isEmpty()) EmptyHint("Henüz video yok", Icons.Filled.Videocam)
        files.take(60).forEach { f ->
            SettingRow(Fmt.date(f.lastModified()), "%.0f MB".format(tr, f.length() / 1e6) + if (Dashcam.isProtected(f)) ", korunuyor" else "", Icons.Filled.Movie, onClick = {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f), "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                    .onFailure { ctx.toast("Video oynatıcı bulunamadı") }
            }) {
                Row {
                    IconButton(onClick = { Dashcam.toggleProtect(f); ver++ }) { Icon(if (Dashcam.isProtected(f)) Icons.Filled.Lock else Icons.Filled.LockOpen, "Koru", tint = if (Dashcam.isProtected(f)) p.accent else p.muted) }
                    IconButton(onClick = { shareFile(ctx, f, "video/mp4", "Videoyu paylaş") }) { Icon(Icons.Filled.Share, "Paylaş", tint = p.muted) }
                    IconButton(onClick = { del = f }) { Icon(Icons.Filled.Delete, "Sil", tint = p.muted) }
                }
            }
        }
    }
    del?.let { f -> AlertDialog(onDismissRequest = { del = null }, containerColor = p.surface, title = { Text("Video silinsin mi?") }, text = { Text(Fmt.date(f.lastModified())) },
        confirmButton = { TextButton(onClick = { f.delete(); del = null; ver++ }) { Text("Sil", color = p.danger) } }, dismissButton = { TextButton(onClick = { del = null }) { Text("Vazgeç") } }) }
}

// ------------------------------------------------------------------ Çevrimdışı veriler
@Composable
fun OfflineScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    var failed by remember { mutableStateOf(false) }
    val dl = remember(tick) { runCatching { OfflineData.mapProgress(ctx) }.getOrNull() }
    if (dl?.failed == true) failed = true
    val has = remember(tick) { OfflineData.hasMap(ctx) }
    var camBusy by remember { mutableStateOf(false) }
    val cams = remember(tick, camBusy) { OfflineData.cameraInfo(ctx) }
    ScreenScaffold("Çevrimdışı veriler", onBack = a.back) {
        SettingsGroup("Türkiye haritası", footer = "Dosya mapsforge.org'dan iner ve yalnız Wi-Fi'de indirilir. İndikten sonra internet kesilince harita kendiliğinden bu dosyaya geçer. Rota hesaplama ve adres arama için yine internet gerekir.") {
            SettingRow("Bütün Türkiye, yaklaşık ${OfflineData.MAP_MB} MB", when {
                dl != null && !dl.failed -> if (dl.waiting) "Wi-Fi bekleniyor, %${dl.pct}" else "İndiriliyor, %${dl.pct}"
                has -> "Hazır"
                failed -> "İndirilemedi, tekrar dene"
                else -> "İndirilmedi"
            }, Icons.Filled.Map)
            if (dl != null && !dl.failed) Box(Modifier.fillMaxWidth().background(p.surface).padding(horizontal = 16.dp, vertical = 10.dp)) {
                LinearProgressIndicator(progress = { dl.pct / 100f }, modifier = Modifier.fillMaxWidth(), color = p.accent, trackColor = p.track)
            }
        }
        if (dl != null && !dl.failed) BigButton("İndirmeyi iptal et", Icons.Filled.Close, Modifier.fillMaxWidth(), filled = false) { OfflineData.cancelMap(ctx); tick++ }
        else if (has) BigButton("Haritayı sil", Icons.Filled.Delete, Modifier.fillMaxWidth(), color = p.danger, filled = false) { OfflineData.cancelMap(ctx); tick++ }
        else BigButton("Haritayı indir", Icons.Filled.Download, Modifier.fillMaxWidth()) {
            failed = false
            if (ctx.getExternalFilesDir(null)?.usableSpace ?: 0L < 900L * 1024 * 1024) ctx.toast("En az 900 MB boş yer gerekir")
            else if (!OfflineData.startMapDownload(ctx)) ctx.toast("İndirme başlatılamadı")
            tick++
        }
        SettingsGroup("Hız kameraları", footer = "OpenStreetMap'teki kayıtlı kameralar. Liste eksik ya da eski olabilir; ayda bir yenile.") {
            SettingRow("Türkiye kamera listesi", cams?.let { "${it.first} kamera, ${Fmt.day(it.second)}" } ?: "İndirilmedi", Icons.Filled.CameraAlt)
        }
        BigButton(if (camBusy) "İndiriliyor…" else if (cams == null) "Kameraları indir" else "Listeyi yenile", Icons.Filled.Download, Modifier.fillMaxWidth(), filled = false) {
            if (camBusy) return@BigButton
            camBusy = true
            scope.launch {
                safely { OfflineData.downloadCameras(ctx) }.onSuccess { ctx.toast("$it kamera indirildi") }.onFailure { ctx.toast("İndirilemedi, birazdan tekrar dene") }
                camBusy = false
            }
        }
    }
}

// ------------------------------------------------------------------ Otomatik yedek + güncelleme
@Composable
fun AutoBackupGroup() {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val st by Store.settings.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        u ?: return@rememberLauncherForActivityResult
        runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        Store.updateSettings { it.copy(backupFolder = u.toString()) }
        scope.launch { ctx.toast(if (AutoBackup.run(ctx)) "Otomatik yedek açık, ilk yedek alındı" else "Bu klasöre yazılamadı") }
    }
    SettingsGroup("Otomatik yedek", footer = "Her gün seçtiğin klasöre yazılır, son 7 yedek tutulur. Telefon kaybolursa diye buluta eşitlenen bir klasör seç.") {
        SettingRow(if (st.backupFolder == null) "Klasör seç ve aç" else "Açık", if (st.backupFolder == null) "Kapalı" else if (st.lastBackupAt > 0) "Son yedek: ${Fmt.date(st.lastBackupAt)}" else "Henüz yedek alınmadı",
            Icons.Filled.CloudUpload, if (st.backupFolder != null) p.good else null, onClick = { runCatching { pick.launch(null) }.onFailure { ctx.toast("Klasör seçici açılamadı") } })
        if (st.backupFolder != null) {
            SettingRow("Şimdi yedekle", null, Icons.Filled.Backup, onClick = { scope.launch { ctx.toast(if (AutoBackup.run(ctx)) "Yedek alındı" else "Yedek alınamadı: klasörü yeniden seç") } })
            SettingRow("Kapat", null, Icons.Filled.Close, onClick = { Store.updateSettings { it.copy(backupFolder = null) } })
        }
    }
}

@Composable
fun UpdateScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val u by Updates.state.collectAsState()
    var token by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(Store.updateToken.isNotBlank()) }
    ScreenScaffold("Güncellemeler", onBack = a.back, subtitle = "Yüklü sürüm: ${com.motoplay.app.BuildConfig.VERSION_NAME}") {
        val i = u.info
        if (i != null) MotoCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("MotoPlay ${i.tag}", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(when (u.phase) {
                    Updates.Phase.DOWNLOADING -> "İndiriliyor, %${(u.progress * 100).roundToInt()}"
                    Updates.Phase.READY -> "İndirildi, kuruluma hazır"
                    else -> if (i.size > 0) "Yeni sürüm, ${(i.size / 1_000_000f).roundToInt()} MB" else "Yeni sürüm"
                }, color = p.muted, fontSize = 16.sp)
                if (u.phase == Updates.Phase.DOWNLOADING) {
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.surface2)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(u.progress.coerceIn(0f, 1f)).background(p.accent))
                    }
                    BigButton("İptal", Icons.Filled.Close, Modifier.fillMaxWidth(), filled = false) { Updates.cancel() }
                } else if (i.apkUrl != null) BigButton(if (u.phase == Updates.Phase.READY) "Kur" else "İndir ve kur", Icons.Filled.SystemUpdate, Modifier.fillMaxWidth()) { Updates.start(ctx) }
                else BigButton("İndirme sayfasını aç", Icons.Filled.OpenInNew, Modifier.fillMaxWidth()) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(i.page))) } }
            }
        } else BigButton(if (u.phase == Updates.Phase.CHECKING) "Denetleniyor…" else "Şimdi denetle", Icons.Filled.Refresh, Modifier.fillMaxWidth()) { Updates.checkNow() }
        u.message?.let { Text(it, color = p.text, fontSize = 16.sp) }
        SettingsGroup { SwitchRow("Yeni sürümü haber ver", "Uygulama açılınca ve günde bir denetler", st.updateCheck, Icons.Filled.Notifications) { v -> Store.updateSettings { it.copy(updateCheck = v) } } }
        SectionTitle("GitHub anahtarı (isteğe bağlı)")
        Text("Depo herkese açıkken gerekmez. Depoyu yeniden özel yaparsan, yalnız okuma izinli bir anahtar gir (Contents: Read-only). Anahtar bu telefonda kalır, yedeğe yazılmaz.", color = p.muted, fontSize = 14.sp)
        if (saved) BigButton("Kayıtlı anahtarı sil", Icons.Filled.Delete, Modifier.fillMaxWidth(), color = p.danger, filled = false) { Store.updateToken = ""; saved = false }
        else {
            OutlinedTextField(token, { token = it }, label = { Text("Anahtar") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            BigButton("Kaydet", Icons.Filled.Check, Modifier.fillMaxWidth(), filled = false) { if (token.isNotBlank()) { Store.updateToken = token; token = ""; saved = true; ctx.toast("Kaydedildi") } }
        }
    }
}

// ------------------------------------------------------------------ Rota üstü hava
@Composable
fun RouteWeatherGroup() {
    val s by RideRepo.state.collectAsState()
    val p = LocalPalette.current
    if (s.routeWx.isEmpty()) return
    SettingsGroup("Rotandaki hava", footer = "Her satır, oraya varacağın saatteki tahmindir.") {
        s.routeWx.forEach { w ->
            SettingRow("${(w.distM / 1000).roundToInt()} km sonra, ${Fmt.time(w.etaMs)}",
                w.bad ?: "${OsmApi.weatherText(w.code)}, yağış %${w.rainProb}", weatherIcon(w.code), if (w.bad != null) p.warn else null) {
                Text("${w.tempC.roundToInt()}°", color = p.text, fontSize = 24.sp, fontFamily = p.digitFont, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Acil SMS'in kişi kişi gerçek gönderim durumu. */
@Composable
fun SosStatusList(onDark: Boolean = false) {
    val s by Sos.state.collectAsState()
    val p = LocalPalette.current
    val base = if (onDark) Color.White else p.text
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        s.error?.let { Text("Gönderilemedi: $it", color = if (onDark) Color.White else p.danger, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        s.rows.forEach { r ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(when (r.status) { SosStatus.SENT -> Icons.Filled.CheckCircle; SosStatus.FAILED -> Icons.Filled.Error; else -> Icons.Filled.Schedule }, null,
                    tint = if (onDark) Color.White else when (r.status) { SosStatus.SENT -> p.good; SosStatus.FAILED -> p.danger; else -> p.warn }, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(r.contact.name, color = base, fontSize = 16.sp, modifier = Modifier.weight(1f)); Text(r.status.label, color = base.copy(alpha = 0.8f), fontSize = 15.sp)
            }
        }
    }
}
