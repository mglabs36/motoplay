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
    data class Tile(val title: String, val icon: ImageVector, val color: Color? = null, val act: () -> Unit)
    val tiles = listOf(
        Tile("Navigasyon", Icons.Filled.Navigation, Color(0xFF2F80ED)) { a.open(Screen.Navigation) },
        Tile("Yakındakiler", Icons.Filled.LocalGasStation, Color(0xFF00B894)) { a.open(Screen.Nearby()) },
        Tile("Müzik", Icons.Filled.MusicNote, Color(0xFFFF2D55)) { a.open(Screen.Music) },
        Tile("Sürüşlerim", Icons.Filled.Timeline, Color(0xFF5856D6)) { a.open(Screen.Trips) },
        Tile("Performans", Icons.Filled.Speed, Color(0xFFFF6A00)) { a.open(Screen.Performance) },
        Tile("HUD modu", Icons.Filled.Flip, Color(0xFF00C7BE)) { a.open(Screen.Hud) },
        Tile("Park yerim", Icons.Filled.LocalParking, Color(0xFF007AFF)) {
            val st = Store.settings.value
            st.parked?.let { Nav.navigate(ctx, it.lat, it.lon, walking = true) } ?: RideRepo.send(RideRepo.Command.SaveParking)
        },
        Tile("Konum paylaş", Icons.Filled.Share, Color(0xFF34C759)) {
            val s = RideRepo.state.value
            if (s.lat.isNaN()) ctx.toast("Konum henüz alınamadı") else Nav.share(ctx, "Konumum: " + Geo.mapsLink(s.lat, s.lon))
        },
        Tile("Yakıt", Icons.Filled.LocalGasStation, Color(0xFFFFB300)) { a.open(Screen.Fuel) },
        Tile("Bakım", Icons.Filled.Build, Color(0xFF8E8E93)) { a.open(Screen.Maintenance) },
        Tile("Motorum", Icons.Filled.TwoWheeler, Color(0xFFAF52DE)) { a.open(Screen.Bike) },
        Tile("Acil durum", Icons.Filled.Warning, Color(0xFFFF3B30)) { a.open(Screen.Emergency) },
        Tile("Kişiler", Icons.Filled.Contacts, Color(0xFF30B0C7)) { a.open(Screen.Contacts) },
        Tile("Temalar", Icons.Filled.Palette, Color(0xFFFF2BD6)) { a.open(Screen.Themes) },
        Tile("Düzen", Icons.Filled.Dashboard, Color(0xFF5AC8FA)) { a.open(Screen.Layout) },
        Tile("Düzenle", Icons.Filled.Edit, Color(0xFF64D2FF)) { a.back(); a.enterEdit() },
        Tile("Hızlı ayarlar", Icons.Filled.Tune, Color(0xFFFF9F0A)) { a.open(Screen.Quick) },
        Tile("Yedekleme", Icons.Filled.Backup, Color(0xFF32D74B)) { a.open(Screen.Backup) },
        Tile("Ayarlar", Icons.Filled.Settings, Color(0xFF636366)) { a.open(Screen.Settings) },
    )
    ScreenScaffold("Uygulamalar", onBack = a.back, scroll = false, maxWidth = 1200.dp) {
        LazyVerticalGrid(GridCells.Adaptive(118.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
            items(tiles) { t ->
                Column(Modifier.pressable { t.act() }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val c = t.color ?: p.accent
                    Box(Modifier.size(76.dp).clip(RoundedCornerShape(22.dp)).background(Brush.verticalGradient(listOf(lerpColor(c, Color.White, 0.12f), lerpColor(c, Color.Black, 0.22f)))),
                        contentAlignment = Alignment.Center) {
                        Icon(t.icon, null, tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(t.title, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Navigasyon
@Composable
fun NavigationScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val s by RideRepo.state.collectAsState()
    val st by Store.settings.collectAsState()
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<OsmApi.SearchResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<OsmApi.SearchResult?>(null) }
    var preview by remember { mutableStateOf<OsmApi.Route?>(null) }
    var previewLoading by remember { mutableStateOf(false) }
    val previewPts = remember(preview, s.route) {
        (preview?.points ?: s.route).map { TripPoint(it.first, it.second, 0L, 0f, 0f) }.ifEmpty { null }
    }
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp

    val favMarkers = listOfNotNull(st.home, st.work, st.parked) + st.savedPlaces + listOfNotNull(selected?.let { Place(it.name, it.lat, it.lon) })

    val map: @Composable (Modifier) -> Unit = { m ->
        Box(m.clip(RoundedCornerShape(20.dp))) {
            key(previewPts?.size ?: 0) {
                OsmMap(Modifier.fillMaxSize(), s.lat, s.lon, dark = !p.isLight, accent = p.accent, interactive = true, follow = selected == null && previewPts == null,
                    zoom = 15.0, markers = favMarkers + listOfNotNull(s.destination), route = previewPts, onMarkerClick = { pl -> Nav.navigate(ctx, pl.lat, pl.lon) })
            }
            Row(Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(12.dp)).background(p.bg.copy(alpha = 0.85f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${s.speedKmh.roundToInt()} km/sa", color = p.text, fontSize = 24.sp, fontWeight = FontWeight.Black)
                s.speedLimit?.let { Spacer(Modifier.width(10.dp)); LimitSign(it, Modifier.size(40.dp)) }
            }
        }
    }
    val panel: @Composable (Modifier) -> Unit = { m ->
        LazyColumn(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MotoTextField(q, { q = it }, "Adres veya yer ara", Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    RoundIconButton(Icons.Filled.Search, size = 60.dp, filled = true) {
                        if (q.isBlank()) return@RoundIconButton
                        loading = true
                        scope.launch {
                            results = runCatching { OsmApi.search(q, s.lat, s.lon) }.getOrElse { ctx.toast("Arama başarısız: internet bağlantısını kontrol et"); emptyList() }
                            loading = false
                        }
                    }
                }
            }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            items(results) { r ->
                val d = if (!s.lat.isNaN()) Fmt.km(Geo.distanceM(s.lat, s.lon, r.lat, r.lon).toDouble()) else ""
                SettingRow(r.name.split(",").take(2).joinToString(","), "$d • " + r.name.split(",").drop(2).take(2).joinToString(","), Icons.Filled.Place, onClick = { selected = r; preview = null }) {
                    RoundIconButton(Icons.Filled.Navigation, size = 52.dp, filled = true) { Nav.navigate(ctx, r.lat, r.lon) }
                }
            }
            s.destination?.let { d ->
                item {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.accent.copy(alpha = 0.14f)).border(1.dp, p.accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Filled.Flag)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Aktif rota: ${d.name}", color = p.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text((s.destRemainingM?.let { Fmt.km(it) } ?: "hesaplanıyor…") + (s.destEtaMs?.let { " • varış " + Fmt.time(it) } ?: ""), color = p.muted, fontSize = 13.sp)
                        }
                        TextButton(onClick = { RideRepo.send(RideRepo.Command.ClearDestination) }) { Text("İptal", color = p.danger) }
                    }
                }
            }
            selected?.let { sel ->
                item {
                    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(p.surface2).border(1.dp, p.stroke, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(sel.name.split(",").first(), color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sel.name.split(",").drop(1).take(3).joinToString(",").trim(), color = p.muted, fontSize = 13.sp, maxLines = 2)
                        val pv = preview
                        if (pv != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile("Mesafe", Fmt.km(pv.distanceM), Modifier.weight(1f))
                            StatTile("Süre", "${(pv.durationS / 60).roundToInt()} dk", Modifier.weight(1f))
                            StatTile("Varış", Fmt.time(System.currentTimeMillis() + (pv.durationS * 1000).toLong()), Modifier.weight(1f))
                        } else BigButton(if (previewLoading) "Hesaplanıyor…" else "Rotayı önizle", Icons.Filled.Route, Modifier.fillMaxWidth(), filled = false, height = 52.dp) {
                            if (s.lat.isNaN()) { ctx.toast("Konum bekleniyor"); return@BigButton }
                            previewLoading = true
                            scope.launch {
                                preview = runCatching { OsmApi.route(s.lat, s.lon, sel.lat, sel.lon) }.getOrElse { ctx.toast("Rota alınamadı"); null }
                                previewLoading = false
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BigButton("Panelde takip", Icons.Filled.Flag, Modifier.weight(1f), height = 52.dp) {
                                RideRepo.send(RideRepo.Command.SetDestination(Place(sel.name.split(",").first(), sel.lat, sel.lon)))
                                ctx.toast("Rota panele eklendi"); a.back()
                            }
                            BigButton("Sesli yol tarifi", Icons.Filled.Navigation, Modifier.weight(1f), height = 52.dp, filled = false) {
                                RideRepo.send(RideRepo.Command.SetDestination(Place(sel.name.split(",").first(), sel.lat, sel.lon)))
                                Nav.navigate(ctx, sel.lat, sel.lon)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BigButton("Ev", Icons.Filled.Home, Modifier.weight(1f), filled = false, height = 46.dp) {
                                Store.updateSettings { it.copy(home = Place("Ev", sel.lat, sel.lon)) }; ctx.toast("Ev kaydedildi")
                            }
                            BigButton("İş", Icons.Filled.Work, Modifier.weight(1f), filled = false, height = 46.dp) {
                                Store.updateSettings { it.copy(work = Place("İş", sel.lat, sel.lon)) }; ctx.toast("İş kaydedildi")
                            }
                            BigButton("Favori", Icons.Filled.Star, Modifier.weight(1f), filled = false, height = 46.dp) {
                                Store.updateSettings { it.copy(savedPlaces = it.savedPlaces + Place(sel.name.split(",").first(), sel.lat, sel.lon)) }
                                ctx.toast("Favorilere eklendi")
                            }
                        }
                    }
                }
            }
            item { SectionTitle("KISAYOLLAR") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Ev", Icons.Filled.Home, Modifier.weight(1f)) {
                        st.home?.let { Nav.navigate(ctx, it.lat, it.lon) } ?: ctx.toast("Önce bir adres arayıp \"Ev yap\" de")
                    }
                    BigButton("İş", Icons.Filled.Work, Modifier.weight(1f)) {
                        st.work?.let { Nav.navigate(ctx, it.lat, it.lon) } ?: ctx.toast("Önce bir adres arayıp \"İş yap\" de")
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Konumu ev yap", Icons.Filled.MyLocation, Modifier.weight(1f), filled = false, height = 52.dp) {
                        if (!s.lat.isNaN()) { Store.updateSettings { it.copy(home = Place("Ev", s.lat, s.lon)) }; ctx.toast("Ev = şu anki konum") }
                    }
                    BigButton("Yakındakiler", Icons.Filled.LocalGasStation, Modifier.weight(1f), filled = false, height = 52.dp) { a.open(Screen.Nearby()) }
                }
            }
            if (st.savedPlaces.isNotEmpty()) item { SectionTitle("FAVORİ YERLER") }
            items(st.savedPlaces) { pl ->
                SettingRow(pl.name, if (!s.lat.isNaN()) Fmt.km(Geo.distanceM(s.lat, s.lon, pl.lat, pl.lon).toDouble()) else null, Icons.Filled.Star, onClick = { Nav.navigate(ctx, pl.lat, pl.lon) }) {
                    IconButton(onClick = { Store.updateSettings { it.copy(savedPlaces = it.savedPlaces - pl) } }) { Icon(Icons.Filled.Delete, "Sil", tint = p.muted) }
                }
            }
            item { Text("Rota, seçtiğin navigasyon uygulamasında (Ayarlar) motosiklet modunda açılır.", color = p.muted, fontSize = 12.sp) }
        }
    }
    ScreenScaffold("Navigasyon", onBack = a.back, scroll = false) {
        if (landscape) Row(Modifier.fillMaxSize().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            map(Modifier.weight(1.3f).fillMaxHeight()); panel(Modifier.weight(1f).fillMaxHeight())
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            map(Modifier.fillMaxWidth().weight(1f)); panel(Modifier.fillMaxWidth().weight(1.1f))
        }
    }
}

// ------------------------------------------------------------------ Yakındakiler
@Composable
fun NearbyScreen(initial: OsmApi.PoiKind) {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val s by RideRepo.state.collectAsState()
    var kind by remember { mutableStateOf(initial) }
    var list by remember { mutableStateOf<List<Poi>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val hasLoc = !s.lat.isNaN()
    LaunchedEffect(kind, hasLoc) {
        if (!hasLoc) return@LaunchedEffect
        list = null; error = null
        val r = runCatching { OsmApi.nearby(s.lat, s.lon, kind) }
        list = r.getOrNull() ?: emptyList()
        if (r.isFailure) error = "Bağlantı hatası, tekrar dene"
    }
    ScreenScaffold("Yakındakiler", onBack = a.back) {
        ChoiceRow("Ne arıyorsun?", OsmApi.PoiKind.entries.toList(), kind, { it.label }) { kind = it }
        when {
            !hasLoc -> EmptyHint("Konum bekleniyor…")
            list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            error != null -> EmptyHint(error!!)
            list!!.isEmpty() -> EmptyHint("6 km içinde ${kind.label.lowercase()} bulunamadı")
            else -> list!!.take(30).forEach { poi ->
                SettingRow(poi.name, Fmt.km(poi.distanceM.toDouble()), Icons.Filled.Place, onClick = { Nav.navigate(ctx, poi.lat, poi.lon) }) {
                    RoundIconButton(Icons.Filled.Navigation, size = 52.dp, filled = true) { Nav.navigate(ctx, poi.lat, poi.lon) }
                }
            }
        }
        Text("Veriler OpenStreetMap'ten gelir.", color = p.muted, fontSize = 12.sp)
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
    val pos by produceState(np.livePosition(), np) { while (true) { value = np.livePosition(); delay(500) } }
    val apps = remember {
        listOf(
            "Spotify" to "com.spotify.music", "YouTube Music" to "com.google.android.apps.youtube.music",
            "Apple Music" to "com.apple.android.music", "Deezer" to "deezer.android.app", "Fizy" to "com.turkcell.gncplay",
            "Podcast" to "com.google.android.apps.podcasts", "Radyo (TuneIn)" to "tunein.player", "Muud" to "com.avea.muud",
        ).filter { ctx.packageManager.getLaunchIntentForPackage(it.second) != null }
    }
    ScreenScaffold("Müzik", onBack = a.back) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(180.dp).clip(RoundedCornerShape(24.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
                val art = np.art
                if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Filled.MusicNote, null, tint = p.muted, modifier = Modifier.size(80.dp))
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(if (np.hasMedia) np.title else "Müzik çalmıyor", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(np.artist, color = p.muted, fontSize = 18.sp, maxLines = 1)
                if (np.album.isNotBlank()) Text(np.album, color = p.muted, fontSize = 14.sp, maxLines = 1)
                if (np.appName.isNotBlank()) Text(np.appName, color = p.accent, fontSize = 14.sp, modifier = Modifier.clickable { Nav.openApp(ctx, np.pkg) })
            }
        }
        if (np.durationMs > 0) {
            Slider(value = (pos.toFloat() / np.durationMs).coerceIn(0f, 1f), onValueChange = { MediaHub.seekTo((it * np.durationMs).toLong()) })
            Row { Text(Fmt.duration(pos), color = p.muted, modifier = Modifier.weight(1f)); Text(Fmt.duration(np.durationMs), color = p.muted) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.VolumeDown, size = 64.dp) { MediaHub.volume(ctx, false) }
            RoundIconButton(Icons.Filled.SkipPrevious, size = 80.dp) { MediaHub.prev(ctx) }
            RoundIconButton(if (np.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, size = 100.dp, filled = true) { MediaHub.playPause(ctx) }
            RoundIconButton(Icons.Filled.SkipNext, size = 80.dp) { MediaHub.next(ctx) }
            RoundIconButton(Icons.AutoMirrored.Filled.VolumeUp, size = 64.dp) { MediaHub.volume(ctx, true) }
        }
        if (!access) {
            SettingRow("Bildirim erişimi ver", "Şarkı adı, kapak ve tam kontrol için gerekli. Ayarlarda MotoPlay'i aç.", Icons.Filled.NotificationsActive, onClick = {
                ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
            })
        }
        if (apps.isNotEmpty()) {
            SectionTitle("MÜZİK UYGULAMALARI")
            FlowRowCompat(spacing = 10.dp) {
                apps.forEach { (name, pkg) -> BigButton(name, Icons.Filled.LibraryMusic, filled = false, height = 56.dp) { Nav.openApp(ctx, pkg) } }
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
    ScreenScaffold("Sürüşlerim", onBack = a.back) {
        val week = Calc.period(trips, 7); val month = Calc.period(trips, 30)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Bu hafta", "%.0f".format(week.km), Modifier.weight(1f), "km")
            StatTile("Son 30 gün", "%.0f".format(month.km), Modifier.weight(1f), "km")
            StatTile("Toplam", "%.0f".format(st.totalTrackedM / 1000), Modifier.weight(1f), "km")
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
            SettingRow(Fmt.date(t.start), "%.1f km • %s • maks %d km/sa".format(t.distanceM / 1000, Fmt.duration(t.movingMs), t.maxSpeed.roundToInt()),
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
                    if (v > 0) Text("%.0f".format(v), color = p.text, fontSize = 11.sp)
                    Box(Modifier.fillMaxWidth().fillMaxHeight((v / max).toFloat().coerceIn(0.02f, 0.8f)).clip(RoundedCornerShape(6.dp)).background(if (v > 0) p.accent else p.track))
                    Text(labels[i], color = p.muted, fontSize = 11.sp)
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
    ScreenScaffold(Fmt.date(sm.start), onBack = a.back, actions = {
        RoundIconButton(Icons.Filled.Share, size = 52.dp) { shareGpx(ctx, trip) }
        Spacer(Modifier.width(8.dp))
        RoundIconButton(Icons.Filled.Delete, size = 52.dp, tint = p.danger) { confirmDelete = true }
    }) {
        if (trip.points.size > 1) {
            val c = trip.points[trip.points.size / 2]
            OsmMap(Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(20.dp)), c.lat, c.lon, dark = !p.isLight, accent = p.accent,
                interactive = true, follow = false, zoom = 13.0, route = trip.points)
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
            LineChart("Hız (km/sa)", trip.points.map { it.speed }, p.accent)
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
            drawPath(path, color, style = Stroke(4f))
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
                    Text("%d:%05.2f".format(l / 60000, (l % 60000) / 1000.0), color = if (l == s.bestLap) p.good else p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = p.digitFont)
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
            Text(text, color = p.text, fontSize = 52.sp, fontWeight = FontWeight.Black, fontFamily = p.digitFont, textAlign = TextAlign.Center)
            Text("${s.speedKmh.roundToInt()} km/sa", color = p.muted, fontSize = 18.sp)
            if (s.zeroBestMs > 0) Text("Oturum rekoru: ${Fmt.seconds(s.zeroBestMs)}", color = p.accent, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            if (s.zeroState == ZeroState.ARMED || s.zeroState == ZeroState.RUNNING)
                BigButton("İptal", Icons.Filled.Close, Modifier.fillMaxWidth(), color = p.danger) { RideRepo.send(RideRepo.Command.CancelZeroTo100) }
            else BigButton("Ölçümü başlat", Icons.Filled.Timer, Modifier.fillMaxWidth()) { RideRepo.send(RideRepo.Command.ArmZeroTo100) }
        }
        Text("Ölçüm GPS ile yapılır; sonuç yaklaşık değerdir. Sadece güvenli, kapalı alanlarda dene.", color = p.muted, fontSize = 12.sp)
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
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(s.speedKmh.roundToInt().toString(), color = if (s.overLimit) Color(0xFFFF3030) else p.accent,
                    fontSize = (minOf(maxWidth.value * 0.45f, 300f)).sp, fontWeight = FontWeight.Black, fontFamily = p.digitFont)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("km/sa", color = Color.White, fontSize = 28.sp)
                s.speedLimit?.let { Spacer(Modifier.width(24.dp)); Text("SINIR $it", color = Color(0xFFFF3030), fontSize = 28.sp, fontWeight = FontWeight.Bold) }
                s.cameraDistanceM?.let { Spacer(Modifier.width(24.dp)); Text("KAMERA ${it.roundToInt()} m", color = Color(0xFFFFC400), fontSize = 28.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Text("Çift dokun: çık • Uzun bas: ${if (mirror) "aynalamayı kapat" else "cama yansıt (aynala)"}", color = Color.DarkGray, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp))
    }
}
