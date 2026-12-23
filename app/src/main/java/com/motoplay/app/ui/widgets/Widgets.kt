package com.motoplay.app.ui.widgets

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.Calc
import com.motoplay.app.data.Place
import com.motoplay.app.data.Store
import com.motoplay.app.data.TripPoint
import com.motoplay.app.data.WidgetType
import com.motoplay.app.media.MediaHub
import com.motoplay.app.net.OsmApi
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.RideState
import com.motoplay.app.ride.ZeroState
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.map.OsmMap
import com.motoplay.app.ui.theme.LocalGauge
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.util.Fmt
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Nav
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Bir kartın içeriği. w/h: kartın ızgaradaki boyutu. */
@Composable
fun WidgetContent(type: WidgetType, w: Int, h: Int, editing: Boolean, modifier: Modifier = Modifier) {
    val small = w == 1 && h == 1
    when (type) {
        WidgetType.SPEED -> SpeedCard(small, modifier)
        WidgetType.LEAN -> LeanCard(small, modifier)
        WidgetType.MAX_LEAN -> MaxLeanCard(modifier)
        WidgetType.MUSIC -> MusicCard(w, h, modifier)
        WidgetType.MAP -> MapCard(editing, modifier)
        WidgetType.CLOCK -> ClockCard(w, modifier)
        WidgetType.WEATHER -> WeatherCard(w, modifier)
        WidgetType.BATTERY -> BatteryCard(modifier)
        WidgetType.RIDE_TIME -> RideTimeCard(modifier)
        WidgetType.DISTANCE -> ValueCard("Mesafe", Icons.Filled.Route, modifier) { s -> "%.1f".format(s.distanceM / 1000) to "km" }
        WidgetType.AVG_SPEED -> ValueCard("Ort. hız", Icons.Filled.Speed, modifier) { s -> s.avgSpeed.roundToInt().toString() to SPEED_UNIT }
        WidgetType.MAX_SPEED -> ValueCard("Maks. hız", Icons.Filled.Bolt, modifier) { s -> s.maxSpeed.roundToInt().toString() to SPEED_UNIT }
        WidgetType.ALTITUDE -> ValueCard("Rakım", Icons.Filled.Terrain, modifier) { s -> s.altitudeM.roundToInt().toString() to "m" }
        WidgetType.SPEED_LIMIT -> SpeedLimitCard(modifier)
        WidgetType.COMPASS -> CompassCard(small, modifier)
        WidgetType.ZERO_TO_100 -> ZeroCard(small, modifier)
        WidgetType.NAV_SHORTCUTS -> NavShortcutsCard(w, h, modifier)
        WidgetType.PARK -> ParkCard(modifier)
        WidgetType.FUEL -> FuelCard(w, modifier)
        WidgetType.MAINTENANCE -> MaintCard(w, modifier)
        WidgetType.CONTACTS -> ContactsCard(w, h, modifier)
        WidgetType.RECORD -> RecordCard(w, modifier)
        WidgetType.SOS -> SosCard(modifier)
        WidgetType.TRIP_METER -> TripMeterCard(w, modifier)
        WidgetType.ODOMETER -> OdometerCard(w, modifier)
        WidgetType.GFORCE -> GForceCard(w, h, modifier)
        WidgetType.LAP_TIMER -> LapCard(h, modifier)
        WidgetType.NAV_ETA -> EtaCard(w, h, modifier)
        WidgetType.SUN -> SunCard(modifier)
        WidgetType.NOTIFICATIONS -> NotificationsCard(w, h, modifier)
        WidgetType.SPEED_SPORT -> SpeedCard(small, modifier, com.motoplay.app.data.GaugeStyle.SPORT)
        WidgetType.SPEED_CLASSIC -> SpeedCard(small, modifier, com.motoplay.app.data.GaugeStyle.CLASSIC)
        WidgetType.SPEED_RING -> SpeedCard(small, modifier, com.motoplay.app.data.GaugeStyle.RING)
        WidgetType.SPEED_LCD -> SpeedCard(small, modifier, com.motoplay.app.data.GaugeStyle.LCD)
        WidgetType.SPEED_HUD -> SpeedCard(small, modifier, com.motoplay.app.data.GaugeStyle.TAPE)
        WidgetType.SPEED_NEON -> SpeedCard(small, modifier, com.motoplay.app.data.GaugeStyle.NEON)
        WidgetType.SPEED_CHRONO -> SpeedCard(small, modifier, com.motoplay.app.data.GaugeStyle.CHRONO)
        WidgetType.SPEED_RACE -> SpeedCard(small, modifier, com.motoplay.app.data.GaugeStyle.RACE)
        WidgetType.SPEED_GRAPH -> SpeedGraphCard(w, h, modifier)
        WidgetType.LEAN_GRAPH -> LeanGraphCard(w, h, modifier)
        WidgetType.ACCEL -> AccelCard(small, modifier)
        WidgetType.ELEVATION -> ElevationCard(w, h, modifier)
        WidgetType.TEMP -> TempCard(w, modifier)
        WidgetType.WIND -> WindCard(small, modifier)
        WidgetType.HEADING_TAPE -> HeadingTapeCard(modifier)
        WidgetType.NEXT_TURN -> NextTurnCard(small, modifier)
        WidgetType.CORNERS -> CornersCard(w, modifier)
        WidgetType.TODAY -> TodayCard(w, modifier)
        WidgetType.RANGE_GAUGE -> RangeGaugeCard(small, modifier)
        WidgetType.GROUP -> GroupCard(w, h, modifier)
        WidgetType.ROAD -> RoadCard(modifier)
        WidgetType.RPM -> RpmCard(small, modifier)
        WidgetType.ENGINE_TEMP -> EngineTempCard(modifier)
        WidgetType.DASHCAM -> DashcamCard(modifier)
    }
}

@Composable
private fun ride() = RideRepo.state.collectAsState().value

@Composable
private fun ticker(periodMs: Long = 1000): Long {
    val t by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(periodMs) } }
    return t
}

/** Kart içi standart düzen: üstte etiket, altta sola hizalı büyük değer ve açıklama. */
@Composable
internal fun Metric(label: String, icon: ImageVector?, value: String, unit: String?, color: Color? = null, sub: String? = null, size: TextUnit = 44.sp) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        CardLabel(label, icon)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = color ?: p.text, fontSize = size, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = size, maxLines = 1, softWrap = false)
            if (unit != null) Text(unit, color = p.muted, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 5.dp, bottom = size.value.dp * 0.12f), maxLines = 1)
        }
        if (sub != null) Text(sub, color = p.muted, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SpeedCard(small: Boolean, modifier: Modifier, forced: com.motoplay.app.data.GaugeStyle? = null) {
    val s = ride()
    val st by Store.settings.collectAsState()
    val p = LocalPalette.current
    MotoCard(modifier, highlight = if (s.overLimit) p.danger else null) {
        val style = forced ?: LocalGauge.current
        SpeedGauge(s.speedKmh, st.gaugeMax, style, s.speedLimit,
            Modifier.fillMaxSize().padding(top = if (!small && !style.round) 50.dp else 0.dp),
            compact = small, maxSpeed = if (s.recording) s.maxSpeed else 0f)
        if (!small) {
            if (!s.hasFix) Pill("GPS aranıyor", p.warn, Modifier.align(Alignment.TopStart), Icons.Filled.GpsNotFixed)
            s.speedLimit?.let { LimitSign(it, Modifier.align(Alignment.TopEnd).size(50.dp)) }
            if (s.cameraDistanceM != null) Pill("Kamera ${s.cameraDistanceM.roundToInt()} m", p.danger, Modifier.align(Alignment.BottomStart), Icons.Filled.CameraAlt, filled = true)
        }
    }
}

@Composable
fun LimitSign(limit: Int?, modifier: Modifier) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.White)
            drawCircle(Color(0xFFD50000), style = Stroke(size.minDimension * 0.13f), radius = size.minDimension / 2 * 0.9f)
        }
        Text(limit?.toString() ?: "--", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = (maxWidth.value * 0.42f).sp, fontFamily = p.digitFont)
    }
}

@Composable
private fun LeanCard(small: Boolean, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    MotoCard(modifier) {
        if (small) {
            Metric("Yatış", Icons.Filled.SportsMotorsports, "${abs(s.leanDeg).roundToInt()}°", null,
                color = if (abs(s.leanDeg) > 45) p.danger else null, sub = if (s.leanDeg < -1) "Sola" else if (s.leanDeg > 1) "Sağa" else "Dik")
        } else {
            LeanGauge(s.leanDeg, s.sessionMaxLeft, s.sessionMaxRight, Modifier.fillMaxSize().padding(top = 26.dp, bottom = 4.dp))
            CardLabel("Yatış açısı", Icons.Filled.SportsMotorsports, Modifier.align(Alignment.TopStart))
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LeanMax("En çok sol", s.sessionMaxLeft, Alignment.Start)
                LeanMax("En çok sağ", s.sessionMaxRight, Alignment.End)
            }
            Box(Modifier.align(Alignment.TopEnd).size(40.dp).clip(CircleShape).background(p.surface2).pressable { RideRepo.send(RideRepo.Command.CalibrateLean) },
                contentAlignment = Alignment.Center) { Icon(Icons.Filled.CenterFocusStrong, "Kalibre et", tint = p.muted, modifier = Modifier.size(22.dp)) }
        }
    }
}

@Composable
private fun LeanMax(label: String, v: Float, align: Alignment.Horizontal) {
    val p = LocalPalette.current
    Column(horizontalAlignment = align) {
        Text("${v.roundToInt()}°", color = p.text, fontSize = 24.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
        Text(label, color = p.muted, fontSize = 13.sp)
    }
}

@Composable
private fun MaxLeanCard(modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    MotoCard(modifier, onClick = { RideRepo.send(RideRepo.Command.ResetMaxLean) }) {
        Column(Modifier.fillMaxSize()) {
            CardLabel("Maks. yatış", Icons.Filled.Moving)
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                BigNumber("${s.sessionMaxLeft.roundToInt()}°", "sol", p.text, 40.sp)
                Box(Modifier.width(1.dp).fillMaxHeight(0.6f).background(p.stroke))
                BigNumber("${s.sessionMaxRight.roundToInt()}°", "sağ", p.text, 40.sp)
            }
        }
    }
}

@Composable
private fun EqualizerBars(playing: Boolean, color: Color, modifier: Modifier) {
    val inf = rememberInfiniteTransition(label = "eq")
    val a by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "a")
    val b by inf.animateFloat(1f, 0.25f, infiniteRepeatable(tween(530), RepeatMode.Reverse), label = "b")
    val c by inf.animateFloat(0.5f, 0.9f, infiniteRepeatable(tween(350), RepeatMode.Reverse), label = "c")
    Canvas(modifier) {
        val hs = if (playing) listOf(a, b, c) else listOf(0.3f, 0.3f, 0.3f)
        val w = size.width / 5
        hs.forEachIndexed { i, h ->
            drawRoundRect(color, Offset(i * w * 2, size.height * (1 - h)), Size(w, size.height * h), CornerRadius(w / 2))
        }
    }
}

@Composable
private fun p0() = LocalPalette.current.muted

@Composable
fun AppChip(pkg: String?, name: String, color: Color) {
    val ctx = LocalContext.current
    val icon = remember(pkg) { pkg?.let { com.motoplay.app.media.NotifHub.icon(ctx, it) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)))
        else Icon(Icons.Filled.MusicNote, null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(name, color = p0(), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MusicCard(w: Int, h: Int, modifier: Modifier) {
    val ctx = LocalContext.current
    val np by MediaHub.now.collectAsState()
    val access by MediaHub.access.collectAsState()
    val p = LocalPalette.current
    val actions = LocalActions.current
    val big = h >= 2
    val art = np.art
    MotoCard(modifier, padding = 0.dp) {
        // kapaktan türetilen koyu arka plan
        if (art != null) {
            Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().graphicsLayer { alpha = 0.35f; scaleX = 1.4f; scaleY = 1.4f })
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(p.surface.copy(alpha = 0.55f), p.surface.copy(alpha = 0.92f)))))
        }
        if (!big) {
            // Kısa kart: solda kapak, sağda bilgiler ve altında kontroller
            BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
                val tight = maxHeight < 118.dp
                val roomy = maxWidth >= maxHeight + 178.dp
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    // Dar kartta kapak gizlenir, yoksa düğmeler taşar
                    if (roomy) Box(Modifier.fillMaxHeight().aspectRatio(1f).pressable { actions.open(Screen.Music) }.clip(RoundedCornerShape(12.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
                        if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Icon(Icons.Filled.MusicNote, null, tint = p.muted, modifier = Modifier.fillMaxSize(0.38f))
                    }
                    if (roomy) Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Column(Modifier.weight(1f).fillMaxWidth().pressable { actions.open(Screen.Music) }) {
                            if (!tight) AppChip(np.pkg, if (np.appName.isNotBlank()) np.appName else "Müzik", p.accent)
                            Text(if (np.hasMedia) np.title else "Müzik çalmıyor", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 3000))
                            Text(if (np.hasMedia) np.artist.ifBlank { np.album } else if (!access) "Bildirim erişimi ver" else "Bir müzik uygulaması aç",
                                color = p.muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            RoundIconButton(Icons.Filled.SkipPrevious, size = 46.dp, desc = "Önceki") { MediaHub.prev(ctx) }
                            RoundIconButton(if (np.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, size = 50.dp, filled = true, tint = p.text, desc = "Oynat / duraklat") { MediaHub.playPause(ctx) }
                            RoundIconButton(Icons.Filled.SkipNext, size = 46.dp, desc = "Sonraki") { MediaHub.next(ctx) }
                        }
                    }
                }
            }
            return@MotoCard
        }
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Row(Modifier.fillMaxWidth().weight(1f).pressable { actions.open(Screen.Music) }, verticalAlignment = Alignment.CenterVertically) {
                val artSize = if (big) 128.dp else 66.dp
                Box(Modifier.size(artSize).clip(RoundedCornerShape(if (big) 18.dp else 14.dp))
                    .background(Brush.linearGradient(listOf(p.surface2, p.track))), contentAlignment = Alignment.Center) {
                    if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(artSize * 0.45f))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EqualizerBars(np.playing, p.accent, Modifier.size(14.dp, 12.dp))
                        Spacer(Modifier.width(8.dp))
                        AppChip(np.pkg, if (np.appName.isNotBlank()) np.appName else "Müzik", p.accent)
                    }
                    Spacer(Modifier.height(if (big) 6.dp else 2.dp))
                    Text(if (np.hasMedia) np.title else "Müzik çalmıyor", color = p.text, fontSize = if (big) 26.sp else 19.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500))
                    Text(if (np.hasMedia) np.artist.ifBlank { np.album } else if (!access) "Tam kontrol için bildirim erişimi ver" else "Bir müzik uygulaması aç",
                        color = p.muted, fontSize = if (big) 17.sp else 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (np.durationMs > 0 && (big || w >= 4)) {
                val pos by produceState(np.livePosition(), np) { while (true) { value = np.livePosition(); delay(1000) } }
                Spacer(Modifier.height(10.dp))
                Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                    drawRoundRect(p.track, cornerRadius = CornerRadius(3f))
                    drawRoundRect(p.accent, size = Size(size.width * (pos.toFloat() / np.durationMs).coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(3f))
                }
                Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                    Text(Fmt.duration(pos), color = p.muted, fontSize = 13.sp, fontFamily = p.digitFont, modifier = Modifier.weight(1f))
                    Text("-" + Fmt.duration((np.durationMs - pos).coerceAtLeast(0)), color = p.muted, fontSize = 13.sp, fontFamily = p.digitFont)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = if (big) 8.dp else 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val bs = if (big) 60.dp else 48.dp
                if (big || w >= 4) RoundIconButton(Icons.AutoMirrored.Filled.VolumeDown, size = bs * 0.8f) { MediaHub.volume(ctx, false) }
                RoundIconButton(Icons.Filled.SkipPrevious, size = bs) { MediaHub.prev(ctx) }
                RoundIconButton(if (np.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, size = bs * 1.2f, filled = true) { MediaHub.playPause(ctx) }
                RoundIconButton(Icons.Filled.SkipNext, size = bs) { MediaHub.next(ctx) }
                if (big || w >= 4) RoundIconButton(Icons.AutoMirrored.Filled.VolumeUp, size = bs * 0.8f) { MediaHub.volume(ctx, true) }
            }
        }
    }
}

@Composable
private fun MapCard(editing: Boolean, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val actions = LocalActions.current
    val route = remember(s.route) { s.route.map { TripPoint(it.first, it.second, 0L, 0f, 0f) } }
    MotoCard(modifier, padding = 0.dp) {
        Box(Modifier.fillMaxSize()) {
            if (!s.lat.isNaN()) {
                val ms = com.motoplay.app.ui.map.rememberMapState()
                LaunchedEffect(Unit) { ms.headingUp = true }
                OsmMap(Modifier.fillMaxSize(), s.lat, s.lon, dark = !p.isLight, accent = p.accent, interactive = false, state = ms, zoom = 16.5,
                    bearing = s.bearing, moving = s.speedKmh > 4, pins = listOfNotNull(s.destination?.let { com.motoplay.app.ui.map.MapPin(it, com.motoplay.app.ui.map.PinKind.DEST) }),
                    route = route.ifEmpty { null }, showScale = false)
                Box(Modifier.fillMaxSize().clickable(enabled = !editing) { actions.open(if (s.destination != null) Screen.Drive else Screen.Navigation) })
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Map, null, tint = p.muted, modifier = Modifier.size(48.dp))
                    Text("Konum bekleniyor…", color = p.muted)
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(14.dp)).background(p.bg.copy(alpha = 0.85f)).padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Bottom) {
                Text("${s.speedKmh.roundToInt()}", color = if (s.overLimit) p.danger else p.text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                Text(" $SPEED_UNIT", color = p.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 6.dp))
            }
            s.speedLimit?.let { LimitSign(it, Modifier.align(Alignment.BottomEnd).padding(10.dp).size(52.dp)) }
            Column(Modifier.align(Alignment.TopStart).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                s.nav?.let { NavBanner(it) }
                s.cameraDistanceM?.let { Pill("Kamera ${it.roundToInt()} m", p.danger, icon = Icons.Filled.CameraAlt, filled = true) }
                val dest = s.destination
                if (dest != null && s.destRemainingM != null && s.nav == null)
                    Pill("${dest.name.take(18)} • ${Fmt.km(s.destRemainingM)}" + (s.destEtaMs?.let { " • " + Fmt.time(it) } ?: ""), p.accent, icon = Icons.Filled.Flag, filled = true)
            }
        }
    }
}

@Composable
private fun ClockCard(w: Int, modifier: Modifier) {
    val p = LocalPalette.current
    val now = ticker()
    MotoCard(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val fs = minOf(if (w >= 2) 64f else 44f, maxWidth.value / 2.6f).sp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
            Text(SimpleDateFormat("HH:mm", Locale("tr")).format(Date(now)), color = p.text, fontSize = fs, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
            Text(SimpleDateFormat(if (w >= 2) "EEEE, d MMMM" else "EEE d MMM", Locale("tr")).format(Date(now)), color = p.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        }
    }
}

fun weatherIcon(code: Int): ImageVector = when {
    OsmApi.isRainy(code) -> Icons.Filled.Umbrella
    code == 0 -> Icons.Filled.WbSunny
    code in 1..2 -> Icons.Filled.WbCloudy
    code in 45..48 -> Icons.Filled.Dehaze
    code in 71..86 -> Icons.Filled.AcUnit
    else -> Icons.Filled.Cloud
}

@Composable
private fun WeatherCard(w: Int, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val actions = LocalActions.current
    val wt = s.weather
    MotoCard(modifier, onClick = { actions.open(Screen.Weather) }) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel("Hava", Icons.Filled.Thermostat, Modifier.weight(1f))
                if (wt != null && w >= 2) Pill(wt.rideText, when { wt.rideScore >= 75 -> p.good; wt.rideScore >= 50 -> p.warn; else -> p.danger })
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (wt == null) Text("Yükleniyor…", color = p.muted, fontSize = 13.sp)
                else if (w >= 2) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(weatherIcon(wt.code), null, tint = p.text, modifier = Modifier.size(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("${wt.tempC.roundToInt()}°", color = p.text, fontSize = 48.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = 48.sp)
                        Text(OsmApi.weatherText(wt.code), color = p.muted, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        WxLine(Icons.Filled.Thermostat, "Hissedilen ${wt.feelsC.roundToInt()}°")
                        WxLine(Icons.Filled.Air, "${wt.windKmh.roundToInt()} km/sa" + if (wt.gustKmh > wt.windKmh + 8) " (ani ${wt.gustKmh.roundToInt()})" else "")
                        WxLine(Icons.Filled.Opacity, "Yağış %${wt.rainProb} • Nem %${wt.humidity}")
                    }
                } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${wt.tempC.roundToInt()}°", color = p.text, fontSize = 44.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                        Icon(weatherIcon(wt.code), null, tint = p.muted, modifier = Modifier.size(30.dp))
                    }
                    Text("${OsmApi.weatherText(wt.code)}, yağış %${wt.rainProb}", color = p.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun WxLine(icon: ImageVector, text: String) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = p.muted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = p.text, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun SunCard(modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val now = ticker(60_000)
    val wt = s.weather
    MotoCard(modifier) {
        if (wt?.sunsetMs == null || wt.sunsetMs == 0L) Metric("Gün ışığı", Icons.Filled.WbTwilight, "--:--", null, sub = "Hava verisi bekleniyor")
        else {
            val beforeSunset = now < wt.sunsetMs
            val left = if (beforeSunset) wt.sunsetMs - now else 0L
            Metric(
                if (now < wt.sunriseMs) "Gün doğumu" else "Gün batımı", Icons.Filled.WbTwilight,
                if (now < wt.sunriseMs) wt.sunrise ?: "--" else wt.sunset ?: "--", null,
                sub = if (now < wt.sunriseMs) "Hava karanlık" else if (beforeSunset) "${left / 3_600_000} sa ${(left / 60_000) % 60} dk ışık" else "Hava karardı • farlar!",
                color = if (!beforeSunset || left < 1_800_000) p.warn else null, size = 40.sp
            )
        }
    }
}

@Composable
private fun BatteryCard(modifier: Modifier) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val info by produceState(0 to false) {
        while (true) {
            val i: Intent? = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
            val sc = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, 0) ?: 0
            value = (lvl * 100 / sc.coerceAtLeast(1)) to (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL)
            delay(30_000)
        }
    }
    MotoCard(modifier) {
        Metric("Pil", if (info.second) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd, "%${info.first}", null,
            color = if (info.first < 20 && !info.second) p.danger else null, sub = if (info.second) "Şarj oluyor" else null)
    }
}

@Composable
private fun RideTimeCard(modifier: Modifier) {
    val s = ride()
    val now = ticker()
    MotoCard(modifier) {
        Metric("Sürüş süresi", Icons.Filled.Timer, if (s.recording) Fmt.duration(now - s.recordStart) else "--:--", null,
            sub = if (s.recording) "Hareket ${Fmt.duration(s.movingMs)}" else "Kayıt yok", size = 38.sp)
    }
}

@Composable
private fun ValueCard(label: String, icon: ImageVector, modifier: Modifier, value: (RideState) -> Pair<String, String>) {
    val s = ride()
    val (v, u) = value(s)
    MotoCard(modifier) { Metric(label, icon, v, u) }
}

@Composable
private fun SpeedLimitCard(modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    MotoCard(modifier, highlight = if (s.overLimit) p.danger else null) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            CardLabel("Hız sınırı", Icons.Filled.Block, Modifier.align(Alignment.Start))
            Box(Modifier.weight(1f).fillMaxWidth().padding(6.dp), contentAlignment = Alignment.Center) {
                LimitSign(s.speedLimit, Modifier.fillMaxHeight().aspectRatio(1f))
            }
            Text(
                when {
                    !st.speedLimitAlerts -> "Uyarı kapalı"
                    s.cameraDistanceM != null -> "Kamera ${s.cameraDistanceM.roundToInt()} m"
                    s.speedLimit == null -> "Bilinmiyor"
                    s.overLimit -> "Sınırı aşıyorsun"
                    else -> "Sınır içinde"
                }, color = if (s.cameraDistanceM != null || s.overLimit) p.danger else p.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CompassCard(small: Boolean, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    MotoCard(modifier) {
        if (small) Metric("Yön", Icons.Filled.Explore, Geo.compassName(s.headingDeg), null, sub = "${s.headingDeg.roundToInt()}°")
        else {
            CompassRose(s.headingDeg, Modifier.fillMaxSize().padding(10.dp))
            CardLabel("Pusula", Icons.Filled.Explore, Modifier.align(Alignment.TopStart))
            Text("${Geo.compassName(s.headingDeg)} ${s.headingDeg.roundToInt()}°", color = p.text, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun ZeroCard(small: Boolean, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val now by produceState(System.currentTimeMillis(), s.zeroState) {
        while (s.zeroState == ZeroState.RUNNING) { value = System.currentTimeMillis(); delay(50) }
    }
    MotoCard(modifier, onClick = {
        when (s.zeroState) {
            ZeroState.IDLE, ZeroState.DONE -> RideRepo.send(RideRepo.Command.ArmZeroTo100)
            else -> RideRepo.send(RideRepo.Command.CancelZeroTo100)
        }
    }, highlight = if (s.zeroState == ZeroState.RUNNING) p.accent else null) {
        val (big, sub) = when (s.zeroState) {
            ZeroState.IDLE -> "HAZIR" to "Başlatmak için dokun"
            ZeroState.ARMED -> "BEKLE" to "Dur, sonra gaza bas"
            ZeroState.RUNNING -> Fmt.seconds((now - s.zeroStart).coerceAtLeast(0)) to "${s.speedKmh.roundToInt()} $SPEED_UNIT"
            ZeroState.DONE -> Fmt.seconds(s.zeroResultMs) to "Tekrar için dokun"
        }
        Metric("0-100 $SPEED_UNIT", Icons.Filled.Timer, big, null, color = if (s.zeroState == ZeroState.DONE) p.accent else null,
            sub = sub + if (!small && s.zeroBestMs > 0) "\nEn iyi ${Fmt.seconds(s.zeroBestMs)}" else "", size = if (small) 30.sp else 50.sp)
    }
}

@Composable
private fun NavShortcutsCard(w: Int, h: Int, modifier: Modifier) {
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    val actions = LocalActions.current
    val p = LocalPalette.current
    data class Sc(val label: String, val icon: ImageVector, val act: () -> Unit)
    val items = listOf(
        Sc("Ev", Icons.Filled.Home) { st.home?.let { RideRepo.send(RideRepo.Command.SetDestination(it)); Nav.navigate(ctx, it.lat, it.lon) } ?: actions.open(Screen.Navigation) },
        Sc("İş", Icons.Filled.Work) { st.work?.let { RideRepo.send(RideRepo.Command.SetDestination(it)); Nav.navigate(ctx, it.lat, it.lon) } ?: actions.open(Screen.Navigation) },
        Sc("Benzin", Icons.Filled.LocalGasStation) { actions.open(Screen.Nearby(OsmApi.PoiKind.FUEL)) },
        Sc("Ara", Icons.Filled.Search) { actions.open(Screen.Navigation) },
    )
    MotoCard(modifier) {
        val cols = if (w >= 4) 4 else 2
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(if (h >= 2 || w >= 4) cols else 4).take(if (h >= 2) 2 else 1).forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { sc ->
                        Column(Modifier.weight(1f).fillMaxHeight().pressable { sc.act() }.clip(RoundedCornerShape(16.dp)).background(p.surface2)
                            .border(1.dp, p.stroke, RoundedCornerShape(16.dp)),
                            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(sc.icon, sc.label, tint = p.text, modifier = Modifier.size(26.dp))
                            Text(sc.label, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParkCard(modifier: Modifier) {
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    val s = ride()
    val parked = st.parked
    MotoCard(modifier, onClick = {
        if (parked != null) Nav.navigate(ctx, parked.lat, parked.lon, walking = true) else RideRepo.send(RideRepo.Command.SaveParking)
    }) {
        if (parked != null) {
            val d = if (!s.lat.isNaN()) Fmt.km(Geo.distanceM(s.lat, s.lon, parked.lat, parked.lon).toDouble()) else "--"
            Metric("Park yerim", Icons.Filled.LocalParking, d, null, sub = "${Fmt.time(st.parkedAt)} • yol tarifi", size = 34.sp)
        } else Metric("Park yerim", Icons.Filled.LocalParking, "+", null, sub = "Konumu kaydet", size = 40.sp)
    }
}

@Composable
private fun FuelCard(w: Int, modifier: Modifier) {
    val st by Store.settings.collectAsState()
    val fuel by Store.fuel.collectAsState()
    val s = ride()
    val p = LocalPalette.current
    val actions = LocalActions.current
    val stats = remember(fuel) { Calc.fuel(fuel) }
    val odo = Store.odometerKm()
    val range = Calc.rangeKm(st.tankLiters, stats, odo)
    MotoCard(modifier, onClick = { actions.open(Screen.Fuel) }, highlight = if (range != null && range < 40) p.warn else null) {
        Column(Modifier.fillMaxSize()) {
            Metric("Menzil", Icons.Filled.LocalGasStation, if (range != null && range <= 0f) "Bitti" else range?.let { "${it.roundToInt()}" } ?: "--", if (range != null && range <= 0f) null else "km",
                color = if (range != null && range < 40) p.warn else null,
                sub = if (range == null) "Yakıt kaydı ekle" else if (range <= 0f) "Yakıt aldıysan kaydet" else if (w >= 2 && stats.avgL100 != null) "Ort. %.1f L/100 km".format(stats.avgL100) else null)
        }
        if (range != null) {
            val full = st.tankLiters * 100f / (stats.avgL100 ?: 5f)
            Canvas(Modifier.align(Alignment.TopEnd).padding(top = 8.dp).width(54.dp).height(4.dp)) {
                drawRoundRect(p.track, cornerRadius = CornerRadius(3f))
                drawRoundRect(if (range < 40) p.warn else p.accent, size = Size(size.width * (range / full).coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(3f))
            }
        }
    }
}

@Composable
private fun MaintCard(w: Int, modifier: Modifier) {
    val maint by Store.maint.collectAsState()
    val p = LocalPalette.current
    val actions = LocalActions.current
    val odo = Store.odometerKm()
    val statuses = maint.map { Calc.maint(it, odo) }.filter { !it.never }.sortedByDescending { it.progress }
    val top = statuses.firstOrNull()
    val dueCount = statuses.count { it.due }
    MotoCard(modifier, onClick = { actions.open(Screen.Maintenance) }, highlight = if (top?.due == true) p.danger else null) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel("Bakım", Icons.Filled.Build, Modifier.weight(1f))
                if (dueCount > 0) Pill("$dueCount", p.danger, filled = true)
            }
            Spacer(Modifier.weight(1f))
            if (top == null) {
                Text("Bakımı başlat", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("Son yapılanları işaretle", color = p.muted, fontSize = 14.sp)
            } else {
                Text(top.item.name, color = p.text, fontSize = 20.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(buildList {
                    top.kmLeft?.let { add(if (it <= 0) "km doldu" else "${it.roundToInt()} km kaldı") }
                    top.daysLeft?.let { add(if (it <= 0) "süre doldu" else "$it gün kaldı") }
                }.joinToString(", "), color = if (top.due) p.danger else p.muted, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun ContactsCard(w: Int, h: Int, modifier: Modifier) {
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    val p = LocalPalette.current
    val actions = LocalActions.current
    MotoCard(modifier) {
        if (st.favoriteContacts.isEmpty()) {
            Column(Modifier.fillMaxSize().pressable { actions.open(Screen.Contacts) }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.PersonAdd, null, tint = p.muted, modifier = Modifier.size(34.dp))
                Text("Favori kişi ekle", color = p.text, fontWeight = FontWeight.SemiBold)
            }
        } else {
            val n = (if (w >= 4) 4 else 2) * (if (h >= 2) 2 else 1)
            val cols = if (w >= 4) 4 else 2
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                st.favoriteContacts.take(n).chunked(cols).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { c ->
                            Row(Modifier.weight(1f).fillMaxHeight().pressable { Nav.call(ctx, c.phone) }.clip(RoundedCornerShape(16.dp)).background(p.surface2)
                                .border(1.dp, p.stroke, RoundedCornerShape(16.dp)).padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(42.dp).clip(CircleShape).background(p.track),
                                    contentAlignment = Alignment.Center) {
                                    Text(c.name.take(1).uppercase(), color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Call, null, tint = p.good, modifier = Modifier.size(12.dp))
                                        Text(" Ara", color = p.muted, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordCard(w: Int, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val now = ticker()
    val inf = rememberInfiniteTransition(label = "rec")
    val pulse by inf.animateFloat(0.35f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "p")
    MotoCard(modifier, onClick = { RideRepo.send(if (s.recording) RideRepo.Command.StopRecording else RideRepo.Command.StartRecording) },
        highlight = if (s.recording) p.danger else null) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (w >= 2) 60.dp else 48.dp).clip(CircleShape).background(if (s.recording) p.danger.copy(alpha = 0.18f) else p.surface2)
                .border(2.dp, p.danger.copy(alpha = if (s.recording) pulse else 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (s.recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, null, tint = p.danger, modifier = Modifier.size(30.dp))
            }
            if (w >= 2) {
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    CardLabel(if (s.recording) "Kaydediliyor" else "Sürüş kaydı", color = p.danger)
                    if (s.recording) {
                        Text(Fmt.duration(now - s.recordStart), color = p.text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                        Text("%.1f km • ort. %d $SPEED_UNIT".format(s.distanceM / 1000, s.avgSpeed.roundToInt()), color = p.muted, fontSize = 13.sp)
                    } else {
                        Text("Başlat", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        Text("12 km/sa üstünde kendiliğinden başlar", color = p.muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SosCard(modifier: Modifier) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    MotoCard(modifier, onClick = { actions.open(Screen.Emergency) }, highlight = p.danger) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val fs = minOf(44f, maxWidth.value / 2.1f).sp
        Column(Modifier.fillMaxSize()) {
            CardLabel("Acil durum", Icons.Filled.Warning)
            Spacer(Modifier.weight(1f))
            Text("SOS", maxLines = 1, softWrap = false, color = p.danger, fontSize = fs, lineHeight = fs, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
            Text("Konumla SMS gönder", color = p.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        }
    }
}

@Composable
private fun TripMeterCard(w: Int, modifier: Modifier) {
    val st by Store.settings.collectAsState()
    val s = ride()
    val p = LocalPalette.current
    val live = if (s.recording) s.distanceM else 0.0
    val total = Store.trackedM(live)
    val a = (total - st.tripAResetM).coerceAtLeast(0.0) / 1000
    val b = (total - st.tripBResetM).coerceAtLeast(0.0) / 1000
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize()) {
            CardLabel("Trip", Icons.Filled.Straighten)
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                TripCol("A", a, onReset = { Store.resetTrip(true, live) })
                if (w >= 2) TripCol("B", b, onReset = { Store.resetTrip(false, live) })
            }
        }
    }
}

@Composable
private fun TripCol(name: String, km: Double, onReset: () -> Unit) {
    val p = LocalPalette.current
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(2500); armed = false } }
    Column(Modifier.pressable { if (armed) { onReset(); armed = false } else armed = true }) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(if (km < 1000) "%.1f".format(km) else "%.0f".format(km), color = p.text, fontSize = 40.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, maxLines = 1)
            Text("km", color = p.muted, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 5.dp, bottom = 5.dp))
        }
        Text(if (armed) "Sıfırlamak için dokun" else "Trip $name", color = if (armed) p.danger else p.muted, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun OdometerCard(w: Int, modifier: Modifier) {
    val s = ride()
    val st by Store.settings.collectAsState()
    val p = LocalPalette.current
    val actions = LocalActions.current
    val odo = Store.odometerKm()
    MotoCard(modifier, onClick = { actions.open(Screen.Bike) }) {
        Metric("Kilometre", Icons.Filled.Speed, "%,d".format(Locale("tr"), odo.toLong()), "km", sub = st.bikeName, size = if (w >= 2) 44.sp else 36.sp)
    }
}

@Composable
private fun GForceCard(w: Int, h: Int, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    MotoCard(modifier, onClick = { RideRepo.send(RideRepo.Command.ResetG) }) {
        if (w == 1 && h == 1) {
            Metric("G-kuvveti", Icons.Filled.Adjust, "%.2f".format(kotlin.math.sqrt(s.gLat * s.gLat + s.gLong * s.gLong)), "g",
                sub = "Fren maks %.2f".format(s.maxBrakeG))
        } else {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    GForceCircle(s.gLat, s.gLong, s.gTrail, modifier = Modifier.fillMaxSize().padding(top = 16.dp, bottom = 4.dp), labels = h >= 2)
                }
                if (h >= 2) Column(Modifier.width(96.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                    GRow("Gaz", s.maxAccelG, p.text); GRow("Fren", s.maxBrakeG, p.text); GRow("Yanal", s.maxLatG, p.text)
                    Text("Sıfırla: dokun", color = p.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            CardLabel("G-kuvveti", Icons.Filled.Adjust, Modifier.align(Alignment.TopStart))
        }
    }
}

@Composable
private fun GRow(label: String, v: Float, c: Color) {
    val p = LocalPalette.current
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, color = p.muted, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text("%.2f".format(v), color = c, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
            Text(" g", color = p.muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}

private fun lapFmt(ms: Long): String {
    val m = ms / 60000; val s = (ms % 60000) / 1000.0
    return "%d:%05.2f".format(m, s)
}

@Composable
private fun LapCard(h: Int, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val now = ticker(100)
    MotoCard(modifier, highlight = if (s.lapLine != null) p.accent else null) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel("Tur zamanlayıcı", Icons.Filled.Flag, Modifier.weight(1f))
                if (s.lapLine != null) Pill("Tur ${s.laps.size + 1}", p.accent, filled = true)
            }
            if (s.lapLine == null) {
                Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Başlangıç çizgisinde dur ve başlat", color = p.muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    BigButton("Çizgiyi kaydet", Icons.Filled.Flag, height = 50.dp) { RideRepo.send(RideRepo.Command.SetLapLine) }
                    s.bestLap?.let { Text("Son en iyi: ${lapFmt(it)}", color = p.accent2, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                }
            } else {
                Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(lapFmt((now - s.lapStart).coerceAtLeast(0)), color = p.text, fontSize = if (h >= 2) 58.sp else 40.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        s.laps.lastOrNull()?.let { Text("Son ${lapFmt(it)}", color = p.muted, fontSize = 14.sp, fontFamily = p.digitFont) }
                        s.bestLap?.let { Text("En iyi ${lapFmt(it)}", color = p.good, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont) }
                    }
                    if (h >= 2) {
                        Spacer(Modifier.height(8.dp))
                        s.laps.takeLast(3).reversed().forEachIndexed { i, l ->
                            Text("Tur ${s.laps.size - i}: ${lapFmt(l)}", color = if (l == s.bestLap) p.good else p.muted, fontSize = 13.sp, fontFamily = p.digitFont)
                        }
                        Spacer(Modifier.height(6.dp))
                        BigButton("Bitir", Icons.Filled.Stop, filled = false, height = 44.dp) { RideRepo.send(RideRepo.Command.StopLaps) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EtaCard(w: Int, h: Int, modifier: Modifier) {
    val s = ride()
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val actions = LocalActions.current
    val dest = s.destination
    val g = s.nav
    if (dest != null && g != null) {
        MotoCard(modifier, onClick = { actions.open(Screen.Drive) }) {
            Column(Modifier.fillMaxSize()) {
                NavBanner(g, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                    val rem = s.destRemainingM
                    BigNumber(rem?.let { com.motoplay.app.ride.NavText.distText(it).substringBefore(' ') } ?: "--", rem?.let { com.motoplay.app.ride.NavText.distText(it).substringAfter(' ') + " kaldı" } ?: "", p.text, 30.sp)
                    BigNumber(s.destEtaMs?.let { Fmt.time(it) } ?: "--:--", "varış", p.accent, 30.sp)
                    if (w >= 4 || h >= 2) BigNumber(s.destEtaMs?.let { "${((it - System.currentTimeMillis()) / 60000).coerceAtLeast(0)}" } ?: "--", "dakika", p.text, 30.sp)
                }
            }
        }
        return
    }
    MotoCard(modifier, onClick = { if (dest == null) actions.open(Screen.Navigation) else actions.open(Screen.Drive) }) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel("Rota", Icons.Filled.Navigation, Modifier.weight(1f))
                if (dest != null) Box(Modifier.size(32.dp).clip(CircleShape).background(p.surface2).pressable { RideRepo.send(RideRepo.Command.ClearDestination) },
                    contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, "İptal", tint = p.muted, modifier = Modifier.size(18.dp)) }
            }
            if (dest == null) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Filled.Search, size = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Nereye gidiyoruz?", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("Hedef seç, kalan km ve varış saati burada görünsün", color = p.muted, fontSize = 13.sp, maxLines = 2)
                    }
                }
            } else {
                Text(dest.name, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                    val rem = s.destRemainingM
                    BigNumber(if (rem == null) "--" else if (rem < 1000) "${rem.roundToInt()}" else "%.1f".format(rem / 1000), if (rem != null && rem < 1000) "m kaldı" else "km kaldı", p.text, 36.sp)
                    BigNumber(s.destEtaMs?.let { Fmt.time(it) } ?: "--:--", "varış", p.accent, 36.sp)
                    if (w >= 4 || h >= 2) BigNumber(s.destEtaMs?.let { "${((it - System.currentTimeMillis()) / 60000).coerceAtLeast(0)}" } ?: "--", "dakika", p.text, 36.sp)
                }
                if (s.routeLoading) Text("Rota hesaplanıyor…", color = p.muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun NotificationsCard(w: Int, h: Int, modifier: Modifier) {
    val ctx = LocalContext.current
    val list by com.motoplay.app.media.NotifHub.list.collectAsState()
    val access by MediaHub.access.collectAsState()
    val p = LocalPalette.current
    val actions = LocalActions.current
    MotoCard(modifier, onClick = { actions.open(Screen.Notifications) }) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel("Bildirimler", Icons.Filled.Notifications, Modifier.weight(1f))
                if (list.isNotEmpty()) Pill("${list.size}", p.accent, filled = true)
            }
            Spacer(Modifier.height(6.dp))
            if (list.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(if (!access) "Bildirim erişimi gerekli" else "Yeni bildirim yok", color = p.muted, fontSize = 14.sp)
                }
            } else {
                val n = if (h >= 2) 4 else 2
                list.take(n).forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).pressable { com.motoplay.app.media.NotifHub.open(ctx, item) }, verticalAlignment = Alignment.CenterVertically) {
                        val ic = remember(item.pkg) { com.motoplay.app.media.NotifHub.icon(ctx, item.pkg) }
                        if (ic != null) Image(ic.asImageBitmap(), null, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title.ifBlank { item.appName }, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.text, color = p.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(Fmt.time(item.time), color = p.muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
