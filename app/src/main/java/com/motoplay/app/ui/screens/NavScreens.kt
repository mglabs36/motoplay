package com.motoplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.Place
import com.motoplay.app.data.Store
import com.motoplay.app.data.TripPoint
import com.motoplay.app.net.OsmApi
import com.motoplay.app.ride.NavText
import com.motoplay.app.ride.Poi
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** runCatching, ama iptal edilen işi "hata" saymaz. */
suspend fun <T> safely(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

fun kindIcon(kind: String): ImageVector = when (kind) {
    "fuel" -> Icons.Filled.LocalGasStation
    "restaurant", "fast_food", "cafe" -> Icons.Filled.Restaurant
    "hospital", "clinic", "pharmacy" -> Icons.Filled.LocalHospital
    "parking" -> Icons.Filled.LocalParking
    "house", "residential", "apartments", "building" -> Icons.Filled.Home
    "city", "town", "village", "suburb", "neighbourhood", "district" -> Icons.Filled.LocationCity
    "primary", "secondary", "tertiary", "residential_road", "street", "road" -> Icons.Filled.Directions
    else -> Icons.Filled.Place
}

@Composable
private fun FloatingPanel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(26.dp)).background(p.bg.copy(alpha = 0.97f)).border(1.dp, p.stroke, RoundedCornerShape(26.dp)).padding(12.dp), content = content)
}

@Composable
private fun PlaceRow(icon: ImageVector, title: String, sub: String?, trailing: String?, iconColor: Color? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onClick() }.padding(horizontal = 6.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, iconColor, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, color = p.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) Text(trailing, color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SearchBox(q: String, onQ: (String) -> Unit, loading: Boolean, onBack: () -> Unit, placeholder: String) {
    val p = LocalPalette.current
    val focus = LocalFocusManager.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, size = 48.dp, desc = "Geri") { onBack() }
        Spacer(Modifier.width(10.dp))
        OutlinedTextField(
            value = q, onValueChange = onQ, singleLine = true, modifier = Modifier.weight(1f),
            placeholder = { Text(placeholder, color = p.muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            leadingIcon = { if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = p.accent) else Icon(Icons.Filled.Search, null, tint = p.muted) },
            trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { onQ("") }) { Icon(Icons.Filled.Close, "Temizle", tint = p.muted) } },
            shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = p.accent, unfocusedBorderColor = p.stroke, focusedContainerColor = p.surface, unfocusedContainerColor = p.surface,
                focusedTextColor = p.text, unfocusedTextColor = p.text, cursorColor = p.accent,
            ),
        )
    }
}

// ------------------------------------------------------------------ Navigasyon (arama + rota önizleme)
@Composable
fun NavigationScreen() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val s by RideRepo.state.collectAsState()
    val st by Store.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val ms = rememberMapState()
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<OsmApi.SearchResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<OsmApi.SearchResult?>(null) }
    var preview by remember { mutableStateOf<OsmApi.Route?>(null) }
    var previewLoading by remember { mutableStateOf(false) }

    // Yazarken otomatik arama
    LaunchedEffect(q) {
        searchError = false
        if (q.trim().length < 3) { results = emptyList(); searching = false; return@LaunchedEffect }
        delay(450)
        searching = true
        val r = safely { OsmApi.search(q.trim(), s.lat.takeIf { !it.isNaN() }, s.lon.takeIf { !it.isNaN() }) }
        results = r.getOrNull() ?: emptyList()
        searchError = r.isFailure
        searching = false
    }
    // Seçilen yer için rota önizleme
    LaunchedEffect(selected, st.routePref) {
        preview = null
        val sel = selected ?: return@LaunchedEffect
        ms.fit(listOfNotNull(sel.lat to sel.lon, if (!s.lat.isNaN()) s.lat to s.lon else null))
        if (s.lat.isNaN()) return@LaunchedEffect
        previewLoading = true
        preview = safely { OsmApi.route(s.lat, s.lon, sel.lat, sel.lon, pref = st.routePref) }.getOrNull()
        previewLoading = false
        preview?.let { r -> ms.fit(r.points) }
    }

    fun select(r: OsmApi.SearchResult) { selected = r; q = "" }
    fun start(pl: Place) {
        Store.addRecent(pl)
        RideRepo.send(RideRepo.Command.StartNav(pl)); a.back(); a.open(Screen.Drive)
    }
    val routePts = remember(preview, s.route) { (preview?.points ?: s.route).map { TripPoint(it.first, it.second, 0L, 0f, 0f) }.ifEmpty { null } }
    val pins = buildList {
        st.home?.let { add(MapPin(it, PinKind.FAV)) }
        st.work?.let { add(MapPin(it, PinKind.FAV)) }
        st.savedPlaces.forEach { add(MapPin(it, PinKind.FAV)) }
        s.destination?.let { add(MapPin(it, PinKind.DEST)) }
        s.waypoints.forEach { add(MapPin(it, PinKind.POI)) }
        selected?.let { add(MapPin(Place(it.title, it.lat, it.lon), PinKind.SELECTED)) }
        if (q.isNotBlank()) results.take(10).forEach { add(MapPin(Place(it.title, it.lat, it.lon), PinKind.POI)) }
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        OsmMap(Modifier.fillMaxSize(), s.lat, s.lon, dark = !p.isLight, accent = p.accent, interactive = true, state = ms, zoom = 15.0,
            bearing = s.bearing, moving = s.speedKmh > 4, accuracyM = s.accuracy, pins = pins, route = routePts,
            onPinClick = { pl -> select(OsmApi.SearchResult(pl.name, "", pl.lat, pl.lon)) },
            onLongPress = { la, lo ->
                scope.launch {
                    selected = OsmApi.SearchResult("Seçilen nokta", "Adres alınıyor…", la, lo)
                    safely { OsmApi.reverse(la, lo) }.getOrNull()?.let { r -> if (selected?.lat == la) selected = r }
                }
            })
        if (q.isEmpty() || landscape) MapControls(ms, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(14.dp), size = 50.dp)
        MapCredit(Modifier.align(Alignment.BottomEnd).padding(8.dp))

        val typing = q.isNotEmpty()
        val panelMod = if (landscape) Modifier.align(Alignment.TopStart).statusBarsPadding().imePadding().padding(12.dp).width(410.dp).fillMaxHeight()
        else if (typing) Modifier.align(Alignment.TopCenter).statusBarsPadding().imePadding().padding(10.dp).fillMaxWidth()
        else Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().padding(10.dp).fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.62f).dp)
        FloatingPanel(panelMod) {
            SearchBox(q, { q = it }, searching, onBack = { if (selected != null) selected = null else a.back() }, "Adres veya yer ara")
            Spacer(Modifier.height(8.dp))
            val sel = selected
            when {
                q.isNotBlank() -> {
                    if (q.trim().length < 3) Text("En az 3 harf yaz…", color = p.muted, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                    else if (searchError) Text("Arama yapılamadı. İnternet bağlantını kontrol et.", color = p.warn, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                    else if (!searching && results.isEmpty()) Text("Sonuç bulunamadı. Farklı yazmayı ya da haritada uzun basmayı dene.", color = p.muted, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(results) { r ->
                            val d = if (!s.lat.isNaN()) Fmt.km(Geo.distanceM(s.lat, s.lon, r.lat, r.lon).toDouble()) else null
                            PlaceRow(kindIcon(r.kind), r.title, r.subtitle, d) { select(r) }
                        }
                    }
                }
                sel != null -> {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(Icons.Filled.Flag, Color(0xFF1E8E3E), size = 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(sel.title, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (sel.subtitle.isNotBlank()) Text(sel.subtitle, color = p.muted, fontSize = 14.sp, maxLines = 2)
                            }
                        }
                        val pv = preview
                        if (pv != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("Mesafe", NavText.distText(pv.distanceM), Modifier.weight(1f))
                            StatTile("Süre", (pv.durationS / 60).roundToInt().let { if (it >= 60) "${it / 60} sa ${it % 60}" else "$it dk" }, Modifier.weight(1f))
                            StatTile("Varış", Fmt.time(System.currentTimeMillis() + (pv.durationS * 1000).toLong()), Modifier.weight(1f))
                        } else if (previewLoading) Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = p.accent)
                            Text("  Rota hesaplanıyor…", color = p.muted)
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OsmApi.routePrefs.forEach { (id, label) ->
                                val on = st.routePref == id
                                Text(label, color = if (on) p.onAccent else p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) p.accent else p.surface2)
                                        .clickable { Store.updateSettings { it.copy(routePref = id) } }.padding(horizontal = 12.dp, vertical = 7.dp))
                            }
                        }
                        if (pv != null && (pv.motorwayM > 500 || pv.tollM > 0)) Text(
                            listOfNotNull(if (pv.motorwayM > 500) "Otoyol: ${NavText.distText(pv.motorwayM)}" else null, if (pv.tollM > 0) "Paralı yol: ${NavText.distText(pv.tollM)}" else null).joinToString(" • "),
                            color = p.warn, fontSize = 12.sp)
                        if (s.destination != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BigButton("Durak ekle", Icons.Filled.AddLocationAlt, Modifier.weight(1f), height = 58.dp, filled = false) {
                                    RideRepo.send(RideRepo.Command.AddWaypoint(Place(sel.title, sel.lat, sel.lon))); a.back(); a.open(Screen.Drive)
                                }
                                BigButton("Yeni hedef", Icons.Filled.Navigation, Modifier.weight(1f), color = Color(0xFF1E8E3E), height = 58.dp) {
                                    start(Place(sel.title, sel.lat, sel.lon))
                                }
                            }
                        } else BigButton("Başlat", Icons.Filled.Navigation, Modifier.fillMaxWidth(), color = Color(0xFF1E8E3E), height = 62.dp) {
                            start(Place(sel.title, sel.lat, sel.lon))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BigButton("Google", Icons.Filled.Map, Modifier.weight(1f), filled = false, height = 50.dp) { Store.addRecent(Place(sel.title, sel.lat, sel.lon)); Nav.navigate(ctx, sel.lat, sel.lon) }
                            BigButton("Favori", Icons.Filled.Star, Modifier.weight(1f), filled = false, height = 50.dp) {
                                Store.updateSettings { it.copy(savedPlaces = it.savedPlaces + Place(sel.title, sel.lat, sel.lon)) }; ctx.toast("Favorilere eklendi")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BigButton("Ev olarak kaydet", Icons.Filled.Home, Modifier.weight(1f), filled = false, height = 46.dp) {
                                Store.updateSettings { it.copy(home = Place("Ev", sel.lat, sel.lon)) }; ctx.toast("Ev kaydedildi")
                            }
                            BigButton("İş olarak kaydet", Icons.Filled.Work, Modifier.weight(1f), filled = false, height = 46.dp) {
                                Store.updateSettings { it.copy(work = Place("İş", sel.lat, sel.lon)) }; ctx.toast("İş kaydedildi")
                            }
                        }
                    }
                }
                else -> {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        s.destination?.let { d ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF1E8E3E).copy(alpha = 0.18f))
                                .border(1.dp, Color(0xFF1E8E3E), RoundedCornerShape(18.dp)).clickable { a.back(); a.open(Screen.Drive) }.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Navigation, null, tint = Color(0xFF2EBD59))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Navigasyona dön: ${d.name}", color = p.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text((s.destRemainingM?.let { NavText.distText(it) } ?: "") + (s.destEtaMs?.let { " • varış " + Fmt.time(it) } ?: ""), color = p.muted, fontSize = 13.sp)
                                }
                                TextButton(onClick = { RideRepo.send(RideRepo.Command.ClearDestination) }) { Text("Bitir", color = p.danger) }
                            }
                            if (s.waypoints.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                                Icon(Icons.Filled.AddLocationAlt, null, tint = p.accent, modifier = Modifier.size(18.dp))
                                Text("  Duraklar: " + s.waypoints.joinToString(" → ") { it.name }, color = p.text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 2)
                                TextButton(onClick = { RideRepo.send(RideRepo.Command.ClearWaypoints) }) { Text("Temizle", color = p.muted) }
                            }
                            Text("Ara durak eklemek için bir yer ara ve \"Durak ekle\"ye bas.", color = p.muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BigButton("Eve git", Icons.Filled.Home, Modifier.weight(1f), height = 54.dp) {
                                st.home?.let { start(it) } ?: ctx.toast("Önce bir adres seçip \"Ev olarak kaydet\"e bas")
                            }
                            BigButton("İşe git", Icons.Filled.Work, Modifier.weight(1f), height = 54.dp, filled = false) {
                                st.work?.let { start(it) } ?: ctx.toast("Önce bir adres seçip \"İş olarak kaydet\"e bas")
                            }
                        }
                        Text("YAKINDA ARA", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(OsmApi.PoiKind.FUEL, OsmApi.PoiKind.MOTO_SHOP, OsmApi.PoiKind.CAFE, OsmApi.PoiKind.RESTAURANT, OsmApi.PoiKind.MOTO_PARK,
                                OsmApi.PoiKind.PHARMACY, OsmApi.PoiKind.HOSPITAL, OsmApi.PoiKind.ATM).forEach { k ->
                                Row(Modifier.clip(RoundedCornerShape(50)).background(p.surface2).border(1.dp, p.stroke, RoundedCornerShape(50))
                                    .clickable { a.back(); a.open(Screen.Nearby(k)) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(poiIcon(k), null, tint = p.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(k.label, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (st.recentPlaces.isNotEmpty()) {
                            Text("SON GİDİLENLER", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                            st.recentPlaces.forEach { pl ->
                                PlaceRow(Icons.Filled.History, pl.name, null, if (!s.lat.isNaN()) Fmt.km(Geo.distanceM(s.lat, s.lon, pl.lat, pl.lon).toDouble()) else null) {
                                    select(OsmApi.SearchResult(pl.name, "", pl.lat, pl.lon))
                                }
                            }
                        }
                        if (st.savedPlaces.isNotEmpty()) {
                            Text("FAVORİLER", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                            st.savedPlaces.forEach { pl ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) {
                                        PlaceRow(Icons.Filled.Star, pl.name, null, if (!s.lat.isNaN()) Fmt.km(Geo.distanceM(s.lat, s.lon, pl.lat, pl.lon).toDouble()) else null, Color(0xFFFFB300)) {
                                            select(OsmApi.SearchResult(pl.name, "", pl.lat, pl.lon))
                                        }
                                    }
                                    IconButton(onClick = { Store.updateSettings { it.copy(savedPlaces = it.savedPlaces - pl) } }) { Icon(Icons.Filled.Close, "Sil", tint = p.muted) }
                                }
                            }
                        }
                        Text("İpucu: haritada bir noktaya uzun basarak da hedef seçebilirsin.", color = p.muted, fontSize = 12.sp, modifier = Modifier.padding(4.dp))
                    }
                }
            }
        }
    }
}

fun poiIcon(k: OsmApi.PoiKind): ImageVector = when (k) {
    OsmApi.PoiKind.FUEL -> Icons.Filled.LocalGasStation
    OsmApi.PoiKind.CHARGE -> Icons.Filled.EvStation
    OsmApi.PoiKind.MOTO_PARK -> Icons.Filled.TwoWheeler
    OsmApi.PoiKind.PARKING -> Icons.Filled.LocalParking
    OsmApi.PoiKind.MOTO_SHOP -> Icons.Filled.Build
    OsmApi.PoiKind.REPAIR -> Icons.Filled.Handyman
    OsmApi.PoiKind.CAFE -> Icons.Filled.LocalCafe
    OsmApi.PoiKind.RESTAURANT -> Icons.Filled.Restaurant
    OsmApi.PoiKind.HOSPITAL -> Icons.Filled.LocalHospital
    OsmApi.PoiKind.PHARMACY -> Icons.Filled.LocalPharmacy
    OsmApi.PoiKind.ATM -> Icons.Filled.LocalAtm
}

// ------------------------------------------------------------------ Yakındakiler (harita + liste)
@Composable
fun NearbyScreen(initial: OsmApi.PoiKind) {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val s by RideRepo.state.collectAsState()
    val ms = rememberMapState()
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    var kind by remember { mutableStateOf(initial) }
    var list by remember { mutableStateOf<List<Poi>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var sel by remember { mutableStateOf<Poi?>(null) }
    val hasLoc = !s.lat.isNaN()
    LaunchedEffect(kind, hasLoc, retry) {
        if (!hasLoc) return@LaunchedEffect
        list = emptyList(); error = null; sel = null; loading = true
        val la = s.lat; val lo = s.lon
        val r = safely { OsmApi.nearby(la, lo, kind, onPartial = { partial -> list = partial }) }
        r.getOrNull()?.let { list = it }
        if (r.isFailure && list.isEmpty()) error = "Harita sunucularına ulaşılamadı. İnterneti kontrol edip tekrar dene."
        loading = false
        if (list.isNotEmpty()) ms.fit(list.take(12).map { it.lat to it.lon } + (la to lo))
    }
    fun go(poi: Poi) {
        val pl = Place(poi.name, poi.lat, poi.lon)
        Store.addRecent(pl)
        RideRepo.send(RideRepo.Command.StartNav(pl)); a.back(); a.open(Screen.Drive)
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        OsmMap(Modifier.fillMaxSize(), s.lat, s.lon, dark = !p.isLight, accent = p.accent, interactive = true, state = ms, zoom = 14.0,
            bearing = s.bearing, moving = s.speedKmh > 4, accuracyM = s.accuracy,
            pins = list.take(40).map { MapPin(Place(it.name, it.lat, it.lon), if (it == sel) PinKind.SELECTED else PinKind.POI) },
            onPinClick = { pl -> sel = list.firstOrNull { it.lat == pl.lat && it.lon == pl.lon } })
        MapControls(ms, Modifier.align(Alignment.TopEnd).padding(14.dp), size = 48.dp, showHeading = false)
        MapCredit(Modifier.align(Alignment.BottomEnd).padding(8.dp))
        val panelMod = if (landscape) Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp).width(400.dp).fillMaxHeight()
        else Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(10.dp).fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.55f).dp)
        FloatingPanel(panelMod) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, size = 48.dp, desc = "Geri") { a.back() }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Yakındakiler", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (loading && list.isEmpty()) "Aranıyor…" else "${list.size} ${kind.label.lowercase()} • 6 km", color = p.muted, fontSize = 13.sp)
                }
                if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = p.accent)
            }
            Row(Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OsmApi.PoiKind.entries.forEach { k ->
                    val on = k == kind
                    Row(Modifier.clip(RoundedCornerShape(50)).background(if (on) p.accent else p.surface2).border(1.dp, if (on) p.accent else p.stroke, RoundedCornerShape(50))
                        .clickable { kind = k }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(poiIcon(k), null, tint = if (on) p.onAccent else p.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(k.label, color = if (on) p.onAccent else p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            when {
                !hasLoc -> EmptyHint("Konum bekleniyor…", Icons.Filled.LocationSearching)
                error != null -> {
                    EmptyHint(error!!, Icons.Filled.CloudOff)
                    BigButton("Tekrar dene", Icons.Filled.Refresh, Modifier.fillMaxWidth(), filled = false) { retry++ }
                }
                !loading && list.isEmpty() -> EmptyHint("6 km içinde ${kind.label.lowercase()} bulunamadı", poiIcon(kind))
            }
            val selected = sel
            if (selected != null) {
                Column(Modifier.clip(RoundedCornerShape(18.dp)).background(p.surface).border(1.dp, p.accent.copy(alpha = 0.6f), RoundedCornerShape(18.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(selected.name, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Fmt.km(selected.distanceM.toDouble())} uzaklıkta • ${selected.kind}", color = p.muted, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BigButton("Başlat", Icons.Filled.Navigation, Modifier.weight(1.4f), color = Color(0xFF1E8E3E), height = 52.dp) { go(selected) }
                        BigButton("Google", Icons.Filled.Map, Modifier.weight(1f), filled = false, height = 52.dp) { Nav.navigate(ctx, selected.lat, selected.lon) }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(list.take(40)) { poi ->
                    PlaceRow(poiIcon(kind), poi.name, poi.kind, Fmt.km(poi.distanceM.toDouble()), if (poi == sel) p.good else null) {
                        sel = poi; ms.fit(listOf(poi.lat to poi.lon))
                    }
                }
            }
        }
    }
}
