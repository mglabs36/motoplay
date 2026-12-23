package com.motoplay.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.DocItem
import com.motoplay.app.data.Expense
import com.motoplay.app.data.Place
import com.motoplay.app.data.Store
import com.motoplay.app.data.TripSummary
import com.motoplay.app.data.imported
import com.motoplay.app.net.GroupRide
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.map.*
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.util.Fmt
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Nav
import com.motoplay.app.util.toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val tr = Locale("tr")

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, number: Boolean = false) {
    val p = LocalPalette.current
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = if (number) androidx.compose.ui.text.input.KeyboardType.Decimal else androidx.compose.ui.text.input.KeyboardType.Text),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.accent, unfocusedBorderColor = p.stroke, focusedTextColor = p.text, unfocusedTextColor = p.text,
            focusedLabelColor = p.accent, unfocusedLabelColor = p.muted, cursorColor = p.accent,
        ),
    )
}

// =================================================================== Grup sürüşü + canlı konum
@Composable
fun GroupScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val g by GroupRide.state.collectAsState()
    val st by Store.settings.collectAsState()
    val s by RideRepo.state.collectAsState()
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(st.riderName) }
    ScreenScaffold("Grup sürüşü", onBack = a.back, subtitle = "Arkadaşlarını haritada canlı gör") {
        SettingsGroup("Sürücü adın") {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Field("Adın (grupta görünür)", name, { name = it.take(20) }, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                BigButton("Kaydet", Icons.Filled.Check, height = 54.dp, filled = false) { Store.updateSettings { it.copy(riderName = name.trim()) }; ctx.toast("Kaydedildi") }
            }
        }
        if (g.code == null) {
            SettingsGroup("Grup kur", "Kodu arkadaşlarınla paylaş; aynı kodu giren herkes birbirini haritada görür.") {
                Column(Modifier.padding(12.dp)) {
                    BigButton("Yeni grup oluştur", Icons.Filled.GroupAdd, Modifier.fillMaxWidth(), height = 60.dp) {
                        if (name.isBlank()) { ctx.toast("Önce adını yaz"); return@BigButton }
                        Store.updateSettings { it.copy(riderName = name.trim()) }
                        GroupRide.join(GroupRide.newCode())
                    }
                }
            }
            SettingsGroup("Gruba katıl") {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Field("Grup kodu", code, { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(12) }, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    BigButton("Katıl", Icons.Filled.Login, height = 54.dp) {
                        if (name.isBlank()) { ctx.toast("Önce adını yaz"); return@BigButton }
                        if (code.length < 10) { ctx.toast("Kod 10 karakter olmalı"); return@BigButton }
                        Store.updateSettings { it.copy(riderName = name.trim()) }
                        GroupRide.join(code)
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.surface)
                .border(1.dp, p.accent.copy(alpha = 0.5f), RoundedCornerShape(22.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Grup kodu", color = p.muted, fontSize = 14.sp)
                    Text(g.code!!, color = p.text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, letterSpacing = 2.sp)
                    Text(if (g.connected) "Bağlı • ${g.members.size} arkadaş" else (g.error ?: "Bağlanıyor…"), color = if (g.connected) p.good else p.warn, fontSize = 13.sp)
                }
                RoundIconButton(Icons.Filled.Share, size = 52.dp, desc = "Paylaş") {
                    Nav.share(ctx, "MotoPlay grup sürüşüne katıl! Uygulamada Grup sürüşü > Gruba katıl bölümüne bu kodu yaz: ${g.code}")
                }
                Spacer(Modifier.width(8.dp))
                RoundIconButton(Icons.Filled.Logout, size = 52.dp, tint = p.danger, desc = "Ayrıl") { GroupRide.leave() }
            }
            Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(22.dp))) {
                val ms = rememberMapState()
                LaunchedEffect(g.members.size) {
                    val pts = g.members.map { it.lat to it.lon } + (if (!s.lat.isNaN()) listOf(s.lat to s.lon) else emptyList())
                    if (pts.size > 1) ms.fit(pts)
                }
                OsmMap(Modifier.fillMaxSize(), s.lat, s.lon, dark = !p.isLight, accent = p.accent, interactive = true, state = ms, zoom = 13.0,
                    bearing = s.bearing, moving = s.speedKmh > 4, pins = g.members.map { MapPin(Place(it.name, it.lat, it.lon), PinKind.FRIEND) })
                MapControls(ms, Modifier.align(Alignment.TopEnd).padding(10.dp), size = 42.dp, showHeading = false)
                MapCredit(Modifier.align(Alignment.BottomEnd).padding(6.dp))
            }
            SectionTitle("GRUPTAKİLER")
            if (g.members.isEmpty()) EmptyHint("Henüz kimse yok. Kodu paylaş; arkadaşların katılınca burada görünecek.", Icons.Filled.Groups)
            g.members.forEach { m ->
                val d = if (!s.lat.isNaN()) Geo.distanceM(s.lat, s.lon, m.lat, m.lon).toDouble() else null
                SettingRow(m.name, (d?.let { Fmt.km(it) + " uzakta • " } ?: "") + "${m.speed.roundToInt()} km/sa" +
                    (if (m.stale) " • sinyal yok (${(System.currentTimeMillis() - m.time) / 60000} dk)" else ""),
                    Icons.Filled.Person, if (m.stale || (d ?: 0.0) > 3000) p.warn else Color(0xFF1E88E5),
                    onClick = { RideRepo.send(RideRepo.Command.StartNav(Place(m.name, m.lat, m.lon))); a.open(Screen.Drive) }) {
                    Icon(Icons.Filled.Navigation, "Yanına git", tint = p.accent)
                }
            }
            Text("Biri 3 km'den fazla geride kalırsa ya da sinyali 7 dakika kesilirse sesli uyarı alırsın. Bir arkadaşa dokunursan yanına rota çizilir. Konumlar grup koduyla şifrelenir. Ücretsiz servis sınırı nedeniyle konumlar başta 40 sn'de bir, uzun sürüşlerde daha seyrek yenilenir.",
                color = p.muted, fontSize = 13.sp)
        }

        SectionTitle("CANLI KONUM PAYLAŞIMI")
        SettingsGroup(footer = "Ailen bağlantıyı tarayıcıda ya da ücretsiz ntfy uygulamasında açarak konumunu, hızını ve varış saatini canlı görür. Bağlantıyı yalnızca güvendiğin kişilerle paylaş.") {
            if (g.liveTopic == null) {
                Column(Modifier.padding(12.dp)) {
                    ChoiceRow("Güncelleme sıklığı", listOf(40, 60, 120), st.liveIntervalSec, { if (it < 60) "$it sn" else "${it / 60} dk" }) { v ->
                        Store.updateSettings { it.copy(liveIntervalSec = v) }
                    }
                    BigButton("Canlı paylaşımı başlat", Icons.Filled.ShareLocation, Modifier.fillMaxWidth(), color = Color(0xFF1E8E3E), height = 58.dp) {
                        val t = st.liveTopic ?: GroupRide.newLiveTopic()
                        GroupRide.startLive(t)
                        Nav.share(ctx, "Motordayım, konumumu buradan canlı takip edebilirsin: ${GroupRide.liveLink(t)}")
                    }
                }
            } else {
                SettingRow("Paylaşım açık", if (g.liveSentAt > 0) "Son gönderim ${Fmt.time(g.liveSentAt)}" else "İlk konum gönderiliyor…", Icons.Filled.ShareLocation, p.good)
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Bağlantıyı gönder", Icons.Filled.Share, Modifier.weight(1f), height = 52.dp, filled = false) {
                        Nav.share(ctx, "Konumumu buradan canlı takip edebilirsin: ${GroupRide.liveLink(g.liveTopic!!)}")
                    }
                    BigButton("Durdur", Icons.Filled.Stop, Modifier.weight(1f), height = 52.dp, color = p.danger) { GroupRide.stopLive() }
                }
            }
        }
    }
}

// =================================================================== İstatistik + rozetler
data class Badge(val title: String, val desc: String, val icon: ImageVector, val earned: Boolean, val progress: Float)

fun badges(trips: List<TripSummary>, totalKm: Double): List<Badge> {
    val maxTrip = trips.maxOfOrNull { it.distanceM / 1000 } ?: 0.0
    val maxLean = trips.maxOfOrNull { maxOf(it.maxLeanLeft, it.maxLeanRight) } ?: 0f
    val corners = trips.sumOf { it.corners }
    val night = trips.count { Calendar.getInstance().apply { timeInMillis = it.start }.get(Calendar.HOUR_OF_DAY).let { h -> h >= 21 || h < 5 } }
    val early = trips.count { Calendar.getInstance().apply { timeInMillis = it.start }.get(Calendar.HOUR_OF_DAY) in 5..6 }
    val days = trips.map { (it.start / 86_400_000L) }.toSet()
    var streak = 0; var best = 0; var prev = -10L
    days.sorted().forEach { d -> streak = if (d == prev + 1) streak + 1 else 1; best = maxOf(best, streak); prev = d }
    val best0100 = trips.filter { it.best0100Ms > 0 }.minOfOrNull { it.best0100Ms }
    fun b(t: String, d: String, i: ImageVector, v: Double, goal: Double) = Badge(t, d, i, v >= goal, (v / goal).toFloat().coerceIn(0f, 1f))
    return listOf(
        b("İlk sürüş", "İlk sürüşünü kaydet", Icons.Filled.Flag, trips.size.toDouble(), 1.0),
        b("100 km", "Toplam 100 km", Icons.Filled.Route, totalKm, 100.0),
        b("1.000 km", "Toplam 1.000 km", Icons.Filled.Route, totalKm, 1000.0),
        b("10.000 km", "Toplam 10.000 km", Icons.Filled.EmojiEvents, totalKm, 10000.0),
        b("Uzun yol", "Tek seferde 200 km", Icons.Filled.Map, maxTrip, 200.0),
        b("Demir popo", "Tek seferde 500 km", Icons.Filled.Chair, maxTrip, 500.0),
        b("Viraj ustası", "Toplam 1.000 viraj", Icons.Filled.TurnSlightRight, corners.toDouble(), 1000.0),
        b("Diz yere", "45° yatış", Icons.Filled.SportsMotorsports, maxLean.toDouble(), 45.0),
        b("Gece kuşu", "Gece 5 sürüş", Icons.Filled.DarkMode, night.toDouble(), 5.0),
        b("Erkenci", "Sabah 5-7 arası 3 sürüş", Icons.Filled.WbTwilight, early.toDouble(), 3.0),
        b("Seri sürücü", "7 gün üst üste sürüş", Icons.Filled.LocalFireDepartment, best.toDouble(), 7.0),
        b("Roket", "0-100 km/sa 5 sn altı", Icons.Filled.Bolt, if (best0100 != null && best0100 < 5000) 1.0 else 0.0, 1.0),
        b("Sadık", "50 sürüş", Icons.Filled.Favorite, trips.size.toDouble(), 50.0),
    )
}

@Composable
fun StatsScreen() {
    val a = LocalActions.current
    val p = LocalPalette.current
    val allTrips by Store.trips.collectAsState()
    val trips = remember(allTrips) { allTrips.filter { !it.imported } }
    val st by Store.settings.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    ScreenScaffold("İstatistik ve rozetler", onBack = a.back) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).padding(4.dp)) {
            listOf("Hafta", "Ay", "Yıl").forEachIndexed { i, t ->
                Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (tab == i) p.accent else Color.Transparent).clickable { tab = i }.padding(10.dp),
                    contentAlignment = Alignment.Center) { Text(t, color = if (tab == i) p.onAccent else p.text, fontWeight = FontWeight.SemiBold) }
            }
        }
        val cal = Calendar.getInstance()
        // dönem kovaları
        data class Bucket(val label: String, val from: Long, val to: Long)
        val buckets: List<Bucket> = remember(tab, trips.size) {
            val out = ArrayList<Bucket>()
            val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            when (tab) {
                0 -> { c.add(Calendar.DAY_OF_YEAR, -6); repeat(7) { val f = c.timeInMillis; val l = SimpleDateFormat("EEE", tr).format(Date(f)); c.add(Calendar.DAY_OF_YEAR, 1); out.add(Bucket(l, f, c.timeInMillis)) } }
                1 -> { c.add(Calendar.DAY_OF_YEAR, -29); repeat(30) { val f = c.timeInMillis; val l = c.get(Calendar.DAY_OF_MONTH).toString(); c.add(Calendar.DAY_OF_YEAR, 1); out.add(Bucket(l, f, c.timeInMillis)) } }
                else -> { c.set(Calendar.DAY_OF_MONTH, 1); c.add(Calendar.MONTH, -11); repeat(12) { val f = c.timeInMillis; val l = SimpleDateFormat("MMM", tr).format(Date(f)); c.add(Calendar.MONTH, 1); out.add(Bucket(l, f, c.timeInMillis)) } }
            }
            out
        }
        val inRange = trips.filter { it.start >= buckets.first().from }
        val km = buckets.map { b -> trips.filter { it.start >= b.from && it.start < b.to }.sumOf { it.distanceM } / 1000.0 }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Mesafe", "%.0f".format(inRange.sumOf { it.distanceM } / 1000), Modifier.weight(1f), "km")
            StatTile("Süre", Fmt.duration(inRange.sumOf { it.movingMs }), Modifier.weight(1f))
            StatTile("Sürüş", inRange.size.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Maks. hız", (inRange.maxOfOrNull { it.maxSpeed } ?: 0f).roundToInt().toString(), Modifier.weight(1f), "km/sa")
            StatTile("Maks. yatış", (inRange.maxOfOrNull { maxOf(it.maxLeanLeft, it.maxLeanRight) } ?: 0f).roundToInt().toString() + "°", Modifier.weight(1f))
            StatTile("Viraj", inRange.sumOf { it.corners }.toString(), Modifier.weight(1f))
        }
        // çubuk grafik
        val mx = (km.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface).padding(14.dp)) {
            Text("Mesafe (km)", color = p.muted, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(if (tab == 1) 2.dp else 6.dp), verticalAlignment = Alignment.Bottom) {
                km.forEachIndexed { i, v ->
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (v > 0 && tab != 1) Text("%.0f".format(v), color = p.text, fontSize = 13.sp)
                        Box(Modifier.fillMaxWidth().fillMaxHeight((v / mx).toFloat().coerceIn(0.02f, 0.82f)).clip(RoundedCornerShape(4.dp))
                            .background(if (v > 0) Brush.verticalGradient(listOf(p.accent, p.accent.copy(alpha = 0.55f))) else Brush.verticalGradient(listOf(p.track, p.track))))
                        if (tab != 1 || i % 5 == 0) Text(buckets[i].label, color = p.muted, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
        val total = st.totalTrackedM / 1000
        val list = badges(trips, total)
        SectionTitle("ROZETLER • ${list.count { it.earned }}/${list.size}")
        FlowRowCompat(spacing = 10.dp) {
            list.forEach { b ->
                Column(Modifier.width(150.dp).clip(RoundedCornerShape(18.dp)).background(p.surface)
                    .border(1.dp, if (b.earned) p.accent2.copy(alpha = 0.7f) else p.stroke, RoundedCornerShape(18.dp)).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(58.dp).clip(CircleShape).background(if (b.earned) Brush.linearGradient(listOf(Color(0xFFFFD54F), Color(0xFFFF8F00)))
                        else Brush.linearGradient(listOf(p.surface2, p.track))), contentAlignment = Alignment.Center) {
                        Icon(b.icon, null, tint = if (b.earned) Color(0xFF3E2723) else p.muted, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(b.title, color = if (b.earned) p.text else p.muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Text(b.desc, color = p.muted, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2)
                    if (!b.earned) LinearProgressIndicator(progress = { b.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = p.accent, trackColor = p.track)
                }
            }
        }
    }
}

// =================================================================== Masraflar
val expenseCats = listOf("Yakıt", "Bakım", "Parça", "Ekipman", "Sigorta", "Vergi", "Otopark", "Diğer")
private val catColors = listOf(0xFFFFB300, 0xFF42A5F5, 0xFF66BB6A, 0xFFAB47BC, 0xFFEF5350, 0xFF8D6E63, 0xFF26C6DA, 0xFF9E9E9E).map { Color(it) }

@Composable
fun ExpensesScreen() {
    val a = LocalActions.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val fuel by Store.fuel.collectAsState()
    var adding by remember { mutableStateOf(false) }
    // yakıt kayıtları otomatik masraf sayılır
    val all = remember(st.expenses, fuel) {
        (st.expenses + fuel.map { Expense(it.id, it.time, "Yakıt", it.liters * it.price, "%.1f L".format(it.liters)) }).sortedByDescending { it.time }
    }
    val c = Calendar.getInstance()
    val months = (11 downTo 0).map { back ->
        val k = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); add(Calendar.MONTH, -back) }
        val from = k.timeInMillis; k.add(Calendar.MONTH, 1)
        Triple(SimpleDateFormat("MMM", tr).format(Date(from)), from, k.timeInMillis)
    }
    ScreenScaffold("Masraflar", onBack = a.back, actions = { RoundIconButton(Icons.Filled.Add, size = 52.dp, filled = true) { adding = true } }) {
        val yearFrom = months.first().second
        val year = all.filter { it.time >= yearFrom }
        val thisMonth = all.filter { it.time >= months.last().second }.sumOf { it.amount.toDouble() }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Bu ay", Fmt.money(thisMonth.toFloat()), Modifier.weight(1f))
            StatTile("Son 12 ay", Fmt.money(year.sumOf { it.amount.toDouble() }.toFloat()), Modifier.weight(1f))
            val km = (st.totalTrackedM / 1000).coerceAtLeast(1.0)
            StatTile("Km başı", Fmt.money((all.sumOf { it.amount.toDouble() } / km).toFloat()), Modifier.weight(1f))
        }
        // aylık yığılmış çubuk
        val per = months.map { (_, f, t) -> expenseCats.map { cat -> all.filter { it.time in f until t && it.category == cat }.sumOf { it.amount.toDouble() } } }
        val mx = (per.maxOfOrNull { it.sum() } ?: 0.0).coerceAtLeast(1.0)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface).padding(14.dp)) {
            Text("Aylık masraf", color = p.muted, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                per.forEachIndexed { i, cats ->
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.fillMaxWidth().weight(1f)) {
                            var y = size.height
                            cats.forEachIndexed { ci, v ->
                                if (v > 0) { val h = (v / mx * size.height * 0.95).toFloat(); drawRect(catColors[ci], Offset(0f, y - h), Size(size.width, h)); y -= h }
                            }
                        }
                        Text(months[i].first, color = p.muted, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
        // kategori dağılımı
        val byCat = expenseCats.mapIndexed { i, cat -> Triple(cat, year.filter { it.category == cat }.sumOf { it.amount.toDouble() }, catColors[i]) }.filter { it.second > 0 }
        if (byCat.isNotEmpty()) {
            val tot = byCat.sumOf { it.second }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(120.dp)) {
                    var start = -90f
                    byCat.forEach { (_, v, col) ->
                        val sw = (v / tot * 360).toFloat()
                        drawArc(col, start, sw - 1f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(size.minDimension * 0.18f))
                        start += sw
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    byCat.forEach { (cat, v, col) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(col))
                            Text("  $cat", color = p.text, fontSize = 14.sp, modifier = Modifier.width(100.dp))
                            Text(Fmt.money(v.toFloat()) + " (%${(v / tot * 100).roundToInt()})", color = p.muted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        SectionTitle("KAYITLAR")
        if (all.isEmpty()) EmptyHint("Henüz masraf yok. Sağ üstteki + ile ekle. Yakıt kayıtların otomatik buraya gelir.", Icons.Filled.Receipt)
        all.take(100).forEach { e ->
            val ci = expenseCats.indexOf(e.category).coerceAtLeast(0)
            SettingRow("${e.category} • ${Fmt.money(e.amount)}", Fmt.date(e.time) + (if (e.note.isNotBlank()) " • ${e.note}" else ""), Icons.Filled.Receipt, catColors[ci]) {
                if (st.expenses.any { it.id == e.id }) IconButton(onClick = { Store.updateSettings { it.copy(expenses = it.expenses.filter { x -> x.id != e.id }) } }) {
                    Icon(Icons.Filled.Delete, "Sil", tint = p.muted)
                }
            }
        }
    }
    if (adding) {
        var cat by remember { mutableStateOf("Bakım") }
        var amount by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { adding = false }, containerColor = p.surface,
            title = { Text("Masraf ekle", color = p.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRowCompat(spacing = 6.dp) {
                        expenseCats.filter { it != "Yakıt" }.forEach { c2 ->
                            Text(c2, color = if (cat == c2) p.onAccent else p.text, fontSize = 13.sp,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (cat == c2) p.accent else p.surface2).clickable { cat = c2 }.padding(horizontal = 12.dp, vertical = 7.dp))
                        }
                    }
                    Field("Tutar (₺)", amount, { amount = it.replace(',', '.') }, Modifier.fillMaxWidth(), number = true)
                    Field("Not (isteğe bağlı)", note, { note = it }, Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = amount.toFloatOrNull()
                    if (v != null && v > 0) { Store.updateSettings { it.copy(expenses = it.expenses + Expense(time = System.currentTimeMillis(), category = cat, amount = v, note = note.trim())) }; adding = false }
                }) { Text("Ekle", color = p.accent) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Vazgeç", color = p.muted) } })
    }
}

// =================================================================== Belgeler
@Composable
fun DocsScreen() {
    val a = LocalActions.current
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    var edit by remember { mutableStateOf<DocItem?>(null) }
    ScreenScaffold("Belgeler", onBack = a.back, subtitle = "Sigorta, muayene, ehliyet hatırlatıcıları",
        actions = { RoundIconButton(Icons.Filled.Add, size = 52.dp, filled = true) { edit = DocItem(name = "", expiry = System.currentTimeMillis() + 365L * 86_400_000) } }) {
        if (st.docs.isEmpty()) {
            EmptyHint("Belge ekle; bitişine 30 gün kala ve son hafta her gün hatırlatılır.", Icons.Filled.Description)
            FlowRowCompat(spacing = 8.dp) {
                listOf("Trafik sigortası", "Kasko", "Araç muayenesi", "Ehliyet", "MTV (vergi)", "Egzoz emisyon").forEach { n ->
                    Text("+ $n", color = p.text, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(p.surface2).border(1.dp, p.stroke, RoundedCornerShape(50))
                        .clickable { edit = DocItem(name = n, expiry = System.currentTimeMillis() + 365L * 86_400_000) }.padding(horizontal = 14.dp, vertical = 9.dp))
                }
            }
        }
        st.docs.sortedBy { it.expiry }.forEach { d ->
            val days = ((d.expiry - System.currentTimeMillis()) / 86_400_000L).toInt()
            val col = when { days < 0 -> p.danger; days <= 30 -> p.warn; else -> p.good }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface).border(1.dp, col.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                .clickable { edit = d }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Filled.Description, col, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.name, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Bitiş: ${Fmt.day(d.expiry)}" + (if (d.note.isNotBlank()) " • ${d.note}" else ""), color = p.muted, fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (days < 0) "${-days}" else "$days", color = col, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                    Text(if (days < 0) "gün geçti" else "gün kaldı", color = col, fontSize = 13.sp)
                }
            }
        }
    }
    edit?.let { d0 ->
        var name by remember(d0.id) { mutableStateOf(d0.name) }
        var note by remember(d0.id) { mutableStateOf(d0.note) }
        var date by remember(d0.id) { mutableLongStateOf(d0.expiry) }
        var pick by remember { mutableStateOf(false) }
        val exists = st.docs.any { it.id == d0.id }
        AlertDialog(onDismissRequest = { edit = null }, containerColor = p.surface,
            title = { Text(if (exists) "Belgeyi düzenle" else "Belge ekle", color = p.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("Belge adı", name, { name = it }, Modifier.fillMaxWidth())
                    BigButton("Bitiş: ${Fmt.day(date)}", Icons.Filled.Event, Modifier.fillMaxWidth(), filled = false, height = 52.dp) { pick = true }
                    Field("Not (poliçe no vb.)", note, { note = it }, Modifier.fillMaxWidth())
                    if (exists) TextButton(onClick = { Store.updateSettings { it.copy(docs = it.docs.filter { x -> x.id != d0.id }) }; edit = null }) { Text("Sil", color = p.danger) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isBlank()) { ctx.toast("Ad gerekli"); return@TextButton }
                    val item = d0.copy(name = name.trim(), note = note.trim(), expiry = date)
                    Store.updateSettings { s -> s.copy(docs = s.docs.filter { it.id != item.id } + item, docsWarnedDay = 0) }
                    edit = null
                }) { Text("Kaydet", color = p.accent) }
            },
            dismissButton = { TextButton(onClick = { edit = null }) { Text("Vazgeç", color = p.muted) } })
        if (pick) {
            val dp = rememberDatePickerState(initialSelectedDateMillis = date)
            DatePickerDialog(onDismissRequest = { pick = false },
                confirmButton = { TextButton(onClick = { dp.selectedDateMillis?.let { date = it }; pick = false }) { Text("Tamam") } },
                dismissButton = { TextButton(onClick = { pick = false }) { Text("Vazgeç") } }) { DatePicker(dp) }
        }
    }
}

/** Uygulama açılışında süresi yaklaşan belgeleri uyarır (günde bir kez). */
object DocReminder {
    fun check() {
        val st = Store.settings.value
        val today = (System.currentTimeMillis() / 86_400_000L).toInt()
        if (st.docsWarnedDay == today) return
        val soon = st.docs.map { it to ((it.expiry - System.currentTimeMillis()) / 86_400_000L).toInt() }
            .filter { (_, d) -> d < 0 || d <= 7 || d == 30 || d == 14 }
        if (soon.isEmpty()) return
        val (doc, days) = soon.minBy { it.second }
        RideRepo.alert(if (days < 0) "${doc.name} süresi ${-days} gün önce doldu!" else "${doc.name} bitimine $days gün kaldı",
            if (days <= 7) com.motoplay.app.ride.AlertKind.WARN else com.motoplay.app.ride.AlertKind.INFO)
        Store.updateSettings { it.copy(docsWarnedDay = today) }
    }
}
