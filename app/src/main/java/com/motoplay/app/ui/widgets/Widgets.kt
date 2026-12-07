package com.motoplay.app.ui.widgets

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.Calc
import com.motoplay.app.data.Store
import com.motoplay.app.data.WidgetType
import com.motoplay.app.media.MediaHub
import com.motoplay.app.net.OsmApi
import com.motoplay.app.ride.RideRepo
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
        WidgetType.AVG_SPEED -> ValueCard("Ort. hız", Icons.Filled.Speed, modifier) { s -> s.avgSpeed.roundToInt().toString() to "km/s" }
        WidgetType.MAX_SPEED -> ValueCard("Maks. hız", Icons.Filled.Bolt, modifier) { s -> s.maxSpeed.roundToInt().toString() to "km/s" }
        WidgetType.ALTITUDE -> ValueCard("Rakım", Icons.Filled.Terrain, modifier) { s -> s.altitudeM.roundToInt().toString() to "m" }
        WidgetType.SPEED_LIMIT -> SpeedLimitCard(modifier)
        WidgetType.COMPASS -> CompassCard(small, modifier)
        WidgetType.ZERO_TO_100 -> ZeroCard(small, modifier)
        WidgetType.NAV_SHORTCUTS -> NavShortcutsCard(w, h, modifier)
        WidgetType.PARK -> ParkCard(w, modifier)
        WidgetType.FUEL -> FuelCard(w, modifier)
        WidgetType.MAINTENANCE -> MaintCard(w, modifier)
        WidgetType.CONTACTS -> ContactsCard(w, h, modifier)
        WidgetType.RECORD -> RecordCard(w, modifier)
        WidgetType.SOS -> SosCard(modifier)
    }
}

@Composable
private fun ride() = RideRepo.state.collectAsState().value

@Composable
private fun SpeedCard(small: Boolean, modifier: Modifier) {
    val s = ride()
    val st by Store.settings.collectAsState()
    val p = LocalPalette.current
    MotoCard(modifier, highlight = if (s.overLimit) p.danger else null) {
        SpeedGauge(s.speedKmh, st.gaugeMax, LocalGauge.current, s.speedLimit, Modifier.fillMaxSize(), compact = small)
        if (!small) {
            Row(Modifier.align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (s.hasFix) p.good else p.danger))
                Spacer(Modifier.width(6.dp))
                Text(if (s.hasFix) "GPS" else "GPS aranıyor", color = p.muted, fontSize = 12.sp)
            }
            s.speedLimit?.let { LimitSign(it, Modifier.align(Alignment.TopEnd).size(46.dp)) }
        }
    }
}

@Composable
fun LimitSign(limit: Int?, modifier: Modifier) {
    val p = LocalPalette.current
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.White)
            drawCircle(Color(0xFFD50000), style = Stroke(size.minDimension * 0.12f), radius = size.minDimension / 2 * 0.92f)
        }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(limit?.toString() ?: "--", color = Color.Black, fontWeight = FontWeight.Black, fontSize = (maxWidth.value * 0.36f).sp, fontFamily = p.digitFont)
        }
    }
}

@Composable
private fun LeanCard(small: Boolean, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    MotoCard(modifier) {
        if (small) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CardLabel("Yatış")
                BigNumber("${kotlin.math.abs(s.leanDeg).roundToInt()}°", if (s.leanDeg < -1) "SOL" else if (s.leanDeg > 1) "SAĞ" else "DİK", p.text, 44.sp)
            }
        } else {
            LeanGauge(s.leanDeg, s.sessionMaxLeft, s.sessionMaxRight, Modifier.fillMaxSize())
            Text("Maks  S ${s.sessionMaxLeft.roundToInt()}°  •  Ğ ${s.sessionMaxRight.roundToInt()}°",
                color = p.muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter))
            Icon(Icons.Filled.CenterFocusStrong, "Kalibre et", tint = p.muted,
                modifier = Modifier.align(Alignment.TopEnd).size(36.dp).clip(CircleShape).clickable { RideRepo.send(RideRepo.Command.CalibrateLean) }.padding(6.dp))
        }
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
                BigNumber("${s.sessionMaxLeft.roundToInt()}°", "SOL", p.text, 34.sp)
                BigNumber("${s.sessionMaxRight.roundToInt()}°", "SAĞ", p.text, 34.sp)
            }
            Text("Sıfırlamak için dokun", color = p.muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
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
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().weight(1f).clickable { actions.open(Screen.Music) }, verticalAlignment = Alignment.CenterVertically) {
                val artSize = if (big) 110.dp else 64.dp
                Box(Modifier.size(artSize).clip(RoundedCornerShape(14.dp)).background(p.track), contentAlignment = Alignment.Center) {
                    val art = np.art
                    if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Filled.MusicNote, null, tint = p.muted, modifier = Modifier.size(artSize * 0.5f))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (np.hasMedia) np.title else "Müzik çalmıyor", color = p.text, fontSize = if (big) 22.sp else 17.sp, fontWeight = FontWeight.Bold, maxLines = if (big) 2 else 1, overflow = TextOverflow.Ellipsis)
                    Text(if (np.hasMedia) np.artist else if (!access) "Tam kontrol için bildirim erişimi ver" else "Bir müzik uygulaması aç",
                        color = p.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (np.appName.isNotBlank() && big) Text(np.appName, color = p.accent, fontSize = 12.sp)
                }
            }
            if (big && np.durationMs > 0) {
                val pos by produceState(np.livePosition(), np) { while (true) { value = np.livePosition(); delay(1000) } }
                Spacer(Modifier.height(6.dp))
                Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                    drawRoundRect(p.track, cornerRadius = CornerRadius(3f))
                    drawRoundRect(p.accent, size = Size(size.width * (pos.toFloat() / np.durationMs).coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(3f))
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(Fmt.duration(pos), color = p.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text(Fmt.duration(np.durationMs), color = p.muted, fontSize = 11.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val bs = if (big) 64.dp else 52.dp
                if (big || w >= 4) RoundIconButton(Icons.AutoMirrored.Filled.VolumeDown, size = bs * 0.8f) { MediaHub.volume(ctx, false) }
                RoundIconButton(Icons.Filled.SkipPrevious, size = bs) { MediaHub.prev(ctx) }
                RoundIconButton(if (np.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, size = bs * 1.15f, filled = true) { MediaHub.playPause(ctx) }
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
    MotoCard(modifier.then(Modifier), onClick = if (editing) null else ({ actions.open(Screen.Navigation) })) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))) {
            if (!s.lat.isNaN()) {
                OsmMap(Modifier.fillMaxSize(), s.lat, s.lon, dark = !p.isLight, accent = p.accent, interactive = false, follow = true, zoom = 16.5,
                    heading = if (s.speedKmh > 10) s.bearing else null)
                // Haritaya dokunmayı karta iletmek için şeffaf katman
                Box(Modifier.fillMaxSize().clickable(enabled = !editing) { actions.open(Screen.Navigation) })
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Map, null, tint = p.muted, modifier = Modifier.size(48.dp))
                    Text("Konum bekleniyor…", color = p.muted)
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(12.dp)).background(p.bg.copy(alpha = 0.8f)).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Bottom) {
                Text("${s.speedKmh.roundToInt()}", color = if (s.overLimit) p.danger else p.text, fontSize = 30.sp, fontWeight = FontWeight.Black, fontFamily = p.digitFont)
                Text(" km/s", color = p.muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 5.dp))
            }
            s.speedLimit?.let { LimitSign(it, Modifier.align(Alignment.TopEnd).padding(8.dp).size(48.dp)) }
            s.cameraDistanceM?.let {
                Row(Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(12.dp)).background(p.danger).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CameraAlt, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(" ${it.roundToInt()} m", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ClockCard(w: Int, modifier: Modifier) {
    val p = LocalPalette.current
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(SimpleDateFormat("HH:mm", Locale("tr")).format(Date(now)), color = p.text, fontSize = if (w >= 2) 56.sp else 40.sp, fontWeight = FontWeight.Black, fontFamily = p.digitFont)
            Text(SimpleDateFormat(if (w >= 2) "EEEE, d MMMM" else "EEE d MMM", Locale("tr")).format(Date(now)), color = p.muted, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun WeatherCard(w: Int, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val wt = s.weather
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (wt == null) {
                Icon(Icons.Filled.Cloud, null, tint = p.muted, modifier = Modifier.size(40.dp))
                Text("Hava yükleniyor", color = p.muted, fontSize = 13.sp)
            } else {
                val icon = when {
                    OsmApi.isRainy(wt.code) -> Icons.Filled.Umbrella
                    wt.code == 0 -> Icons.Filled.WbSunny
                    wt.code in 71..86 -> Icons.Filled.AcUnit
                    else -> Icons.Filled.Cloud
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = p.accent, modifier = Modifier.size(if (w >= 2) 48.dp else 32.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${wt.tempC.roundToInt()}°", color = p.text, fontSize = if (w >= 2) 48.sp else 36.sp, fontWeight = FontWeight.Black)
                }
                Text(OsmApi.weatherText(wt.code), color = p.muted, fontSize = 14.sp)
                if (w >= 2) Text("Rüzgar ${wt.windKmh.roundToInt()} km/s", color = p.muted, fontSize = 12.sp)
            }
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
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (info.second) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd, null,
                tint = if (info.first < 20 && !info.second) p.danger else p.accent, modifier = Modifier.size(36.dp))
            Text("%${info.first}", color = p.text, fontSize = 34.sp, fontWeight = FontWeight.Black)
            Text(if (info.second) "Şarj oluyor" else "Pil", color = p.muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun RideTimeCard(modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CardLabel("Sürüş süresi", Icons.Filled.Timer)
            Text(if (s.recording) Fmt.duration(now - s.recordStart) else "--:--", color = p.text, fontSize = 34.sp, fontWeight = FontWeight.Black, fontFamily = p.digitFont)
            Text(if (s.recording) "Hareket: ${Fmt.duration(s.movingMs)}" else "Kayıt yok", color = p.muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ValueCard(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, value: (com.motoplay.app.ride.RideState) -> Pair<String, String>) {
    val s = ride()
    val p = LocalPalette.current
    val (v, u) = value(s)
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CardLabel(label, icon)
            Spacer(Modifier.height(4.dp))
            BigNumber(v, u, p.text, 40.sp)
        }
    }
}

@Composable
private fun SpeedLimitCard(modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            LimitSign(s.speedLimit, Modifier.weight(1f).aspectRatio(1f))
            Text(
                when {
                    !st.speedLimitAlerts -> "Uyarı kapalı"
                    s.cameraDistanceM != null -> "Kamera ${s.cameraDistanceM.roundToInt()} m"
                    s.speedLimit == null -> "Sınır bilinmiyor"
                    else -> "Hız sınırı"
                }, color = if (s.cameraDistanceM != null) p.danger else p.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CompassCard(small: Boolean, modifier: Modifier) {
    val s = ride()
    val p = LocalPalette.current
    MotoCard(modifier) {
        if (small) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CardLabel("Yön", Icons.Filled.Explore)
                Text(Geo.compassName(s.headingDeg), color = p.text, fontSize = 40.sp, fontWeight = FontWeight.Black)
                Text("${s.headingDeg.roundToInt()}°", color = p.muted, fontSize = 13.sp)
            }
        } else {
            CompassRose(s.headingDeg, Modifier.fillMaxSize())
            Text("${Geo.compassName(s.headingDeg)} ${s.headingDeg.roundToInt()}°", color = p.text, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomCenter))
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
    }) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CardLabel("0-100 km/s", Icons.Filled.Timer)
            val (big, sub) = when (s.zeroState) {
                ZeroState.IDLE -> "HAZIR?" to "Başlatmak için dokun"
                ZeroState.ARMED -> "BEKLE" to "Dur ve gaza bas"
                ZeroState.RUNNING -> Fmt.seconds((now - s.zeroStart).coerceAtLeast(0)) to "${s.speedKmh.roundToInt()} km/s"
                ZeroState.DONE -> Fmt.seconds(s.zeroResultMs) to "Tekrar için dokun"
            }
            Text(big, color = if (s.zeroState == ZeroState.DONE) p.accent else p.text, fontSize = if (small) 26.sp else 44.sp, fontWeight = FontWeight.Black, fontFamily = p.digitFont)
            Text(sub, color = p.muted, fontSize = 12.sp, textAlign = TextAlign.Center)
            if (!small && s.zeroBestMs > 0) Text("En iyi: ${Fmt.seconds(s.zeroBestMs)}", color = p.accent2, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun NavShortcutsCard(w: Int, h: Int, modifier: Modifier) {
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    val actions = LocalActions.current
    val p = LocalPalette.current
    data class Sc(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val act: () -> Unit)
    val items = listOf(
        Sc("Ev", Icons.Filled.Home) { st.home?.let { Nav.navigate(ctx, it.lat, it.lon) } ?: actions.open(Screen.Navigation) },
        Sc("İş", Icons.Filled.Work) { st.work?.let { Nav.navigate(ctx, it.lat, it.lon) } ?: actions.open(Screen.Navigation) },
        Sc("Benzin", Icons.Filled.LocalGasStation) { actions.open(Screen.Nearby(OsmApi.PoiKind.FUEL)) },
        Sc("Ara", Icons.Filled.Search) { actions.open(Screen.Navigation) },
    )
    MotoCard(modifier) {
        val cols = if (w >= 4) 4 else 2
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(if (h >= 2 || w >= 4) cols else 4).take(if (h >= 2) 2 else 1).forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { sc ->
                        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(p.surface2).clickable { sc.act() },
                            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(sc.icon, sc.label, tint = p.accent, modifier = Modifier.size(28.dp))
                            Text(sc.label, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParkCard(w: Int, modifier: Modifier) {
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    val s = ride()
    val p = LocalPalette.current
    val parked = st.parked
    MotoCard(modifier, onClick = {
        if (parked != null) Nav.navigate(ctx, parked.lat, parked.lon, walking = true) else RideRepo.send(RideRepo.Command.SaveParking)
    }) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.LocalParking, null, tint = p.accent, modifier = Modifier.size(34.dp))
            if (parked != null) {
                val d = if (!s.lat.isNaN()) Fmt.km(Geo.distanceM(s.lat, s.lon, parked.lat, parked.lon).toDouble()) else ""
                Text(if (d.isNotEmpty()) d else "Park yerim", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("${Fmt.time(st.parkedAt)} • yol tarifi", color = p.muted, fontSize = 12.sp)
            } else Text("Park yerini kaydet", color = p.text, fontSize = 14.sp, textAlign = TextAlign.Center)
            if (w >= 2 && parked != null) Text("Uzun süreli: yeniden kaydetmek için Uygulamalar > Park", color = p.muted, fontSize = 10.sp, textAlign = TextAlign.Center)
        }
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
    val odo = Store.odometerKm(if (s.recording) s.distanceM else 0.0)
    val range = Calc.rangeKm(st.tankLiters, stats, odo)
    MotoCard(modifier, onClick = { actions.open(Screen.Fuel) }) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CardLabel("Menzil", Icons.Filled.LocalGasStation)
            Text(range?.let { "${it.roundToInt()}" } ?: "--", color = if (range != null && range < 40) p.danger else p.text, fontSize = 38.sp, fontWeight = FontWeight.Black, fontFamily = p.digitFont)
            Text(if (range != null) "km kaldı" else "Yakıt kaydı ekle", color = p.muted, fontSize = 12.sp)
            if (w >= 2 && stats.avgL100 != null) Text("Ort. %.1f L/100km".format(stats.avgL100), color = p.accent, fontSize = 13.sp)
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
    MotoCard(modifier, onClick = { actions.open(Screen.Maintenance) }, highlight = if (top?.due == true) p.danger else null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CardLabel("Bakım", Icons.Filled.Build)
            if (top == null) {
                Text("Kurulum yap", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Son bakımları işaretle", color = p.muted, fontSize = 12.sp, textAlign = TextAlign.Center)
            } else {
                Text(top.item.name, color = if (top.due) p.danger else p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
                val left = buildList {
                    top.kmLeft?.let { add(if (it <= 0) "km doldu" else "${it.roundToInt()} km") }
                    top.daysLeft?.let { add(if (it <= 0) "süre doldu" else "$it gün") }
                }.joinToString(" • ")
                Text(left, color = p.muted, fontSize = 12.sp)
                if (w >= 2) Text("${statuses.count { it.due }} kalem bekliyor", color = p.accent, fontSize = 12.sp)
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
            Column(Modifier.fillMaxSize().clickable { actions.open(Screen.Contacts) }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.PersonAdd, null, tint = p.accent, modifier = Modifier.size(34.dp))
                Text("Favori kişi ekle", color = p.text, fontWeight = FontWeight.Bold)
            }
        } else {
            val n = (if (w >= 4) 4 else 2) * (if (h >= 2) 2 else 1)
            val cols = if (w >= 4) 4 else 2
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                st.favoriteContacts.take(n).chunked(cols).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { c ->
                            Row(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(p.surface2).clickable { Nav.call(ctx, c.phone) }.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(40.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) {
                                    Text(c.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(c.name, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    MotoCard(modifier, onClick = { RideRepo.send(if (s.recording) RideRepo.Command.StopRecording else RideRepo.Command.StartRecording) },
        highlight = if (s.recording) p.danger else null) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Box(Modifier.size(if (w >= 2) 56.dp else 44.dp).clip(CircleShape).background(if (s.recording) p.danger else p.surface2), contentAlignment = Alignment.Center) {
                Icon(if (s.recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, null, tint = if (s.recording) Color.White else p.danger, modifier = Modifier.size(30.dp))
            }
            if (w >= 2) {
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(if (s.recording) "Kaydediliyor" else "Sürüş kaydı", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(if (s.recording) "${Fmt.duration(now - s.recordStart)} • %.1f km".format(s.distanceM / 1000) else "Başlatmak için dokun",
                        color = p.muted, fontSize = 13.sp)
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
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(p.danger), contentAlignment = Alignment.Center) {
                Text("SOS", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text("Acil durum", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
