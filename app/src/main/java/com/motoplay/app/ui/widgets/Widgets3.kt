package com.motoplay.app.ui.widgets

import android.Manifest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.cam.Dashcam
import com.motoplay.app.data.Store
import com.motoplay.app.obd.ObdLink
import com.motoplay.app.ride.NavText
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.RoadRisk
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.CardLabel
import com.motoplay.app.ui.components.MotoCard
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.util.Fmt
import com.motoplay.app.util.has
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun RoadCard(modifier: Modifier) {
    val s by RideRepo.state.collectAsState()
    val p = LocalPalette.current
    val a = LocalActions.current
    val w = s.weather
    val col = when (s.risk) { RoadRisk.ICE -> p.danger; RoadRisk.CROSSWIND, RoadRisk.GUST, RoadRisk.WET -> p.warn; else -> null }
    MotoCard(modifier, onClick = { a.open(Screen.Weather) }, highlight = col) {
        Column(Modifier.fillMaxSize()) {
            CardLabel("Yol koşulu", Icons.Filled.AcUnit)
            Spacer(Modifier.weight(1f))
            Text(if (w == null) "Bekleniyor" else if (s.risk == RoadRisk.NONE) "İyi" else s.risk.label, color = col ?: p.text, fontSize = 24.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            if (w != null) Text("Yan rüzgar ${s.crosswindKmh.roundToInt()} km/sa, ${w.tempC.roundToInt()}°", color = p.muted, fontSize = 14.sp, maxLines = 2)
        }
    }
}

@Composable
internal fun RpmCard(small: Boolean, modifier: Modifier) {
    val o by ObdLink.state.collectAsState()
    val p = LocalPalette.current
    val a = LocalActions.current
    MotoCard(modifier, onClick = { a.open(Screen.Obd) }) {
        Metric("Devir", Icons.Filled.Speed, o.rpm?.let { "%,d".format(java.util.Locale("tr"), it) } ?: "--", if (o.rpm != null && !small) "dev/dk" else null,
            sub = if (o.rpm == null) (if (o.active) o.status else "OBD bağlı değil") else null, size = if (small) 40.sp else 50.sp)
        o.rpm?.let { r ->
            Canvas(Modifier.align(Alignment.TopEnd).padding(top = 8.dp).width(if (small) 44.dp else 120.dp).height(5.dp)) {
                val f = (r / 12000f).coerceIn(0f, 1f)
                drawRect(p.track); drawRect(if (f > 0.8f) p.danger else p.accent, Offset.Zero, Size(size.width * f, size.height))
            }
        }
    }
}

@Composable
internal fun EngineTempCard(modifier: Modifier) {
    val o by ObdLink.state.collectAsState()
    val p = LocalPalette.current
    val a = LocalActions.current
    val hot = (o.coolant ?: 0) >= Store.settings.collectAsState().value.obdMaxTemp
    MotoCard(modifier, onClick = { a.open(Screen.Obd) }, highlight = if (hot) p.danger else null) {
        Metric("Motor harareti", Icons.Filled.DeviceThermostat, o.coolant?.let { "$it°" } ?: "--", null, color = if (hot) p.danger else null,
            sub = if (o.coolant == null) (if (o.active) o.status else "OBD bağlı değil") else o.volt?.let { "Akü %.1f V".format(it) })
    }
}

@Composable
internal fun DashcamCard(modifier: Modifier) {
    val c by Dashcam.state.collectAsState()
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val a = LocalActions.current
    val now by produceState(System.currentTimeMillis(), c.recording) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    MotoCard(modifier, onClick = {
        if (c.recording) Dashcam.stop(ctx) else if (!ctx.has(Manifest.permission.CAMERA) || !Dashcam.start(ctx)) a.open(Screen.Cam)
    }, highlight = if (c.recording) p.danger else null) {
        Metric("Yol kamerası", Icons.Filled.Videocam, if (c.recording) Fmt.duration(now - c.startedAt) else "Kapalı", null,
            sub = if (c.recording) "Durdurmak için dokun" else c.error ?: "Başlatmak için dokun", size = if (c.recording) 38.sp else 30.sp)
    }
}

/** Başka uygulama açıkken köşede duran küçük pencere. */
@Composable
fun PipContent() {
    val s by RideRepo.state.collectAsState()
    val p = LocalPalette.current
    val g = s.nav
    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg), contentAlignment = Alignment.Center) {
        val u = minOf(maxWidth.value / 100f, maxHeight.value / 56f)
        Row(Modifier.fillMaxSize().padding(horizontal = (6 * u).dp, vertical = (4 * u).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text("${s.speedKmh.roundToInt()}", color = if (s.overLimit) p.danger else p.text, fontSize = (30 * u).sp, lineHeight = (30 * u).sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
                Text(if (g == null && abs(s.leanDeg) > 5) "Yatış ${abs(s.leanDeg).roundToInt()}°" else SPEED_UNIT, color = p.muted, fontSize = (7 * u).sp, lineHeight = (8 * u).sp)
            }
            if (g != null) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                ManeuverArrow(g.type, g.modifier, g.exit, (28 * u).dp, p.text)
                Text(NavText.distText(g.distToStepM), color = p.text, fontSize = (11 * u).sp, lineHeight = (12 * u).sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, maxLines = 1)
            } else s.speedLimit?.let { LimitSign(it, Modifier.size((30 * u).dp)) }
        }
        if (s.recording) Box(Modifier.align(Alignment.TopEnd).padding((4 * u).dp).size((4 * u).dp).clip(CircleShape).background(p.danger))
        s.cameraDistanceM?.let { Text("Kamera ${it.roundToInt()} m", color = Color.White, fontSize = (7 * u).sp, modifier = Modifier.align(Alignment.BottomCenter).background(p.danger).padding(horizontal = (4 * u).dp)) }
    }
}
