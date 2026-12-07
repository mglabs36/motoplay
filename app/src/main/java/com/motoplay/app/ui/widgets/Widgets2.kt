package com.motoplay.app.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.Calc
import com.motoplay.app.data.Store
import com.motoplay.app.net.GroupRide
import com.motoplay.app.ride.NavText
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.Telemetry
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.CardLabel
import com.motoplay.app.ui.components.MotoCard
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.util.Geo
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
private fun BigVal(value: String, unit: String?, color: Color? = null, size: TextUnit = 40.sp, sub: String? = null) {
    val p = LocalPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = color ?: p.text, fontSize = size, lineHeight = size, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, maxLines = 1)
            if (unit != null) Text(" " + unit.uppercase(), color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 5.dp))
        }
        if (sub != null) Text(sub, color = p.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Basit çizgi grafik: alanı dolu, son değer vurgulu. */
@Composable
private fun LineChart(values: List<Float>, modifier: Modifier, color: Color, minV: Float? = null, maxV: Float? = null, zeroLine: Boolean = false) {
    val p = LocalPalette.current
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val lo = minV ?: values.min(); val hi = max(maxV ?: values.max(), lo + 1f)
        fun y(v: Float) = size.height - (v - lo) / (hi - lo) * size.height
        val dx = size.width / (Telemetry.N - 1)
        val x0 = size.width - dx * (values.size - 1)
        for (k in 1..3) drawLine(p.stroke.copy(alpha = 0.5f), Offset(0f, size.height * k / 4), Offset(size.width, size.height * k / 4), strokeWidth = 1f)
        if (zeroLine) drawLine(p.muted, Offset(0f, y(0f)), Offset(size.width, y(0f)), strokeWidth = 1.5f)
        val line = Path(); val fill = Path()
        values.forEachIndexed { i, v ->
            val px = x0 + i * dx; val py = y(v)
            if (i == 0) { line.moveTo(px, py); fill.moveTo(px, size.height); fill.lineTo(px, py) } else { line.lineTo(px, py); fill.lineTo(px, py) }
        }
        fill.lineTo(size.width, size.height); fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0f))))
        drawPath(line, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, 5.dp.toPx(), Offset(size.width, y(values.last())))
    }
}

@Composable
internal fun SpeedGraphCard(w: Int, h: Int, modifier: Modifier) {
    val t by Telemetry.state.collectAsState()
    val p = LocalPalette.current
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel("Hız • 2 dk", Icons.Filled.ShowChart, Modifier.weight(1f))
                Text("${(t.speed.lastOrNull() ?: 0f).roundToInt()} km/sa", color = p.text, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, fontSize = 18.sp)
            }
            Spacer(Modifier.height(6.dp))
            LineChart(t.speed, Modifier.fillMaxWidth().weight(1f), p.accent, minV = 0f, maxV = max(60f, (t.speed.maxOrNull() ?: 0f) * 1.1f))
            if (h >= 2 || w >= 4) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Maks ${(t.speed.maxOrNull() ?: 0f).roundToInt()}", color = p.muted, fontSize = 12.sp)
                Text("Ort ${if (t.speed.isEmpty()) 0 else t.speed.average().roundToInt()}", color = p.muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun LeanGraphCard(w: Int, h: Int, modifier: Modifier) {
    val t by Telemetry.state.collectAsState()
    val p = LocalPalette.current
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel("Yatış • 2 dk", Icons.Filled.StackedLineChart, Modifier.weight(1f))
                val l = t.lean.lastOrNull() ?: 0f
                Text("${if (l < -1) "SOL " else if (l > 1) "SAĞ " else ""}${abs(l).roundToInt()}°", color = p.text, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, fontSize = 18.sp)
            }
            Spacer(Modifier.height(6.dp))
            LineChart(t.lean, Modifier.fillMaxWidth().weight(1f), p.warn, minV = -55f, maxV = 55f, zeroLine = true)
            if (h >= 2) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sol maks ${abs(t.lean.minOrNull() ?: 0f).roundToInt()}°", color = p.muted, fontSize = 12.sp)
                Text("Sağ maks ${(t.lean.maxOrNull() ?: 0f).roundToInt()}°", color = p.muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun AccelCard(small: Boolean, modifier: Modifier) {
    val t by Telemetry.state.collectAsState()
    val p = LocalPalette.current
    val a = t.accel  // km/sa/sn
    val g = a / 35.3f
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            CardLabel(if (a < -1) "Frenleme" else "Hızlanma", Icons.Filled.FastForward, Modifier.align(Alignment.Start), color = if (a < -1) p.danger else p.good)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (!small) Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                    val cx = size.width / 2; val bh = size.height * 0.16f; val y = size.height * 0.78f
                    drawRoundRect(p.track, Offset(0f, y), Size(size.width, bh), CornerRadius(bh / 2))
                    val f = (g / 0.8f).coerceIn(-1f, 1f)
                    val col = if (f < 0) p.danger else p.good
                    if (f < 0) drawRoundRect(col, Offset(cx + f * cx, y), Size(-f * cx, bh), CornerRadius(bh / 2))
                    else drawRoundRect(col, Offset(cx, y), Size(f * cx, bh), CornerRadius(bh / 2))
                    drawLine(p.text, Offset(cx, y - 6f), Offset(cx, y + bh + 6f), strokeWidth = 3f)
                }
                BigVal("%.2f".format(abs(g)), "g", if (g < -0.35f) p.danger else null, if (small) 32.sp else 40.sp,
                    sub = if (small) null else "${a.roundToInt()} km/sa/sn")
            }
        }
    }
}

@Composable
internal fun ElevationCard(w: Int, h: Int, modifier: Modifier) {
    val t by Telemetry.state.collectAsState()
    val s = RideRepo.state.collectAsState().value
    val p = LocalPalette.current
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel("Rakım", Icons.Filled.Landscape, Modifier.weight(1f))
                Text("${s.altitudeM.roundToInt()} m", color = p.text, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, fontSize = 18.sp)
            }
            Spacer(Modifier.height(6.dp))
            val alts = t.alt.filter { it != 0f }
            LineChart(alts, Modifier.fillMaxWidth().weight(1f), Color(0xFF8BC34A))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("▲ ${t.climbM.roundToInt()} m", color = p.good, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("▼ ${t.descentM.roundToInt()} m", color = p.warn, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun TempCard(w: Int, modifier: Modifier) {
    val s = RideRepo.state.collectAsState().value
    val p = LocalPalette.current
    val a = LocalActions.current
    val wx = s.weather
    MotoCard(modifier, onClick = { a.open(Screen.Weather) }) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val temp = wx?.tempC ?: 0f
            val col = when { temp < 5 -> Color(0xFF4FC3F7); temp < 15 -> Color(0xFF81D4FA); temp < 28 -> p.good; temp < 34 -> p.warn; else -> p.danger }
            Canvas(Modifier.fillMaxHeight().width(26.dp).padding(vertical = 4.dp)) {
                val bw = size.width * 0.42f; val bx = (size.width - bw) / 2
                val bulbR = size.width / 2
                drawRoundRect(p.track, Offset(bx, 0f), Size(bw, size.height - bulbR), CornerRadius(bw / 2))
                val f = ((temp + 10f) / 50f).coerceIn(0.05f, 1f)
                val hgt = (size.height - bulbR * 2) * f
                drawRoundRect(col, Offset(bx, size.height - bulbR - hgt), Size(bw, hgt + 2f), CornerRadius(bw / 2))
                drawCircle(col, bulbR, Offset(size.width / 2, size.height - bulbR))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                CardLabel("Sıcaklık", null)
                BigVal(wx?.let { "${it.tempC.roundToInt()}°" } ?: "--", null, size = if (w >= 2) 42.sp else 34.sp)
                if (w >= 2 && wx != null) Text("Hissedilen ${wx.feelsC.roundToInt()}° • nem %${wx.humidity}", color = p.muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun WindCard(small: Boolean, modifier: Modifier) {
    val s = RideRepo.state.collectAsState().value
    val p = LocalPalette.current
    val wx = s.weather
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            CardLabel("Rüzgar", Icons.Filled.Air, Modifier.align(Alignment.Start))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // ok, gidiş yönüne göre rüzgarın nereden estiğini gösterir (yukarı = önden)
                val rel = ((wx?.windDir ?: 0) - s.bearing + 360f) % 360f
                Canvas(Modifier.fillMaxSize(if (small) 0.85f else 0.75f).aspectRatio(1f)) {
                    val r = size.minDimension / 2
                    drawCircle(p.track, r, style = Stroke(r * 0.06f))
                    rotate(rel) {
                        val path = Path().apply {
                            moveTo(center.x, center.y - r * 0.8f); lineTo(center.x - r * 0.22f, center.y - r * 0.4f)
                            lineTo(center.x + r * 0.22f, center.y - r * 0.4f); close()
                        }
                        drawLine(p.accent.copy(alpha = 0.5f), Offset(center.x, center.y - r * 0.4f), Offset(center.x, center.y + r * 0.7f), strokeWidth = r * 0.08f, cap = StrokeCap.Round)
                        rotate(180f, center) { drawPath(path, p.accent) }
                    }
                    drawCircle(p.muted, r * 0.06f, Offset(center.x, center.y - r))
                }
                BigVal(wx?.windKmh?.roundToInt()?.toString() ?: "--", "km/sa", size = if (small) 22.sp else 30.sp)
            }
            if (!small && wx != null) {
                val rel = ((wx.windDir - s.bearing + 360f) % 360f)
                val txt = when { rel < 45 || rel > 315 -> "Önden"; rel < 135 -> "Sağdan"; rel < 225 -> "Arkadan"; else -> "Soldan" }
                Text("$txt • esinti ${wx.gustKmh.roundToInt()}", color = if (wx.gustKmh > 45) p.warn else p.muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun HeadingTapeCard(modifier: Modifier) {
    val s = RideRepo.state.collectAsState().value
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize()) {
            CardLabel("Yön ${s.bearing.roundToInt()}° ${Geo.compassName(s.bearing)}", Icons.Filled.Explore)
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                val cx = size.width / 2
                val pxPerDeg = size.width / 120f
                clipRect {
                    var d = ((s.bearing - 70) / 5).toInt() * 5
                    while (d <= s.bearing + 70) {
                        val x = cx + (d - s.bearing) * pxPerDeg
                        val n = ((d % 360) + 360) % 360
                        val major = n % 30 == 0
                        drawLine(if (major) p.text else p.muted, Offset(x, size.height * 0.55f), Offset(x, size.height * (if (major) 0.95f else 0.8f)), strokeWidth = if (major) 3f else 1.5f)
                        if (major) {
                            val label = when (n) { 0 -> "K"; 90 -> "D"; 180 -> "G"; 270 -> "B"; else -> n.toString() }
                            val lay = tm.measure(label, TextStyle(color = if (n % 90 == 0) p.accent else p.text, fontSize = if (n % 90 == 0) 20.sp else 14.sp, fontWeight = FontWeight.Bold, fontFamily = p.digitFont))
                            drawText(lay, topLeft = Offset(x - lay.size.width / 2f, size.height * 0.5f - lay.size.height - 2f))
                        }
                        d += 5
                    }
                }
                val path = Path().apply { moveTo(cx, size.height * 0.62f); lineTo(cx - 12f, size.height); lineTo(cx + 12f, size.height); close() }
                drawPath(path, p.accent)
            }
        }
    }
}

@Composable
internal fun NextTurnCard(small: Boolean, modifier: Modifier) {
    val s = RideRepo.state.collectAsState().value
    val p = LocalPalette.current
    val a = LocalActions.current
    val g = s.nav
    MotoCard(modifier, onClick = { a.open(if (g != null) Screen.Drive else Screen.Navigation) }) {
        if (g == null) Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            androidx.compose.material3.Icon(Icons.Filled.Navigation, null, tint = p.muted, modifier = Modifier.size(34.dp))
            Text(if (small) "Rota yok" else "Rota yok • dokun ve hedef seç", color = p.muted, fontSize = 13.sp)
        } else if (small) Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            ManeuverArrow(g.type, g.modifier, g.exit, 56.dp, p.accent)
            Text(NavText.distText(g.distToStepM), color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = p.digitFont)
        } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ManeuverArrow(g.type, g.modifier, g.exit, 84.dp, p.accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(NavText.distText(g.distToStepM), color = p.text, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = p.digitFont)
                Text(g.instruction, color = p.text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (g.street.isNotBlank()) Text(g.street, color = p.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun CornersCard(w: Int, modifier: Modifier) {
    val s = RideRepo.state.collectAsState().value
    val p = LocalPalette.current
    MotoCard(modifier) {
        Column(Modifier.fillMaxSize()) {
            CardLabel("Viraj", Icons.Filled.TurnSlightRight)
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val km = s.distanceM / 1000.0
                BigVal(s.corners.toString(), null, sub = if (w >= 2 && km > 1) "%.1f viraj/km".format(s.corners / km) else if (!s.recording) "kayıt kapalı" else "bu sürüş")
            }
        }
    }
}

@Composable
internal fun TodayCard(w: Int, modifier: Modifier) {
    val (km, min) = Telemetry.todayLive.collectAsState().value
    val p = LocalPalette.current
    val a = LocalActions.current
    MotoCard(modifier, onClick = { a.open(Screen.Stats) }) {
        Column(Modifier.fillMaxSize()) {
            CardLabel("Bugün", Icons.Filled.Today)
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                BigVal(if (km < 10) "%.1f".format(km) else km.roundToInt().toString(), "km",
                    sub = if (w >= 2) "${min / 60} sa ${min % 60} dk sürüş" else "${min} dk")
            }
        }
    }
}

@Composable
internal fun RangeGaugeCard(small: Boolean, modifier: Modifier) {
    val st by Store.settings.collectAsState()
    val fuel by Store.fuel.collectAsState()
    val s = RideRepo.state.collectAsState().value
    val p = LocalPalette.current
    val a = LocalActions.current
    val stats = remember(fuel) { Calc.fuel(fuel) }
    val odo = Store.odometerKm(if (s.recording) s.distanceM else 0.0)
    val range = Calc.rangeKm(st.tankLiters, stats, odo)
    val full = st.tankLiters * 100f / (stats.avgL100 ?: 5f)
    val f = range?.let { (it / full).coerceIn(0f, 1f) } ?: 0f
    MotoCard(modifier, onClick = { a.open(Screen.Fuel) }, highlight = if (range != null && range < 40) p.warn else null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val tm = rememberTextMeasurer()
            Canvas(Modifier.fillMaxSize(0.92f).aspectRatio(1f)) {
                val st0 = 200f; val sw = 140f
                val stroke = size.minDimension * 0.08f
                val r = size.minDimension / 2 - stroke
                val tl = Offset(center.x - r, center.y - r); val sz = Size(r * 2, r * 2)
                drawArc(p.track, st0, sw, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(Brush.sweepGradient(listOf(p.danger, p.warn, p.good, p.good), center), st0, sw * f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
                if (!small) listOf("E" to st0, "F" to st0 + sw).forEach { (t, ang) ->
                    val lay = tm.measure(t, TextStyle(color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                    val pt = Offset(center.x + kotlin.math.cos(Math.toRadians(ang.toDouble())).toFloat() * (r - stroke * 1.6f),
                        center.y + kotlin.math.sin(Math.toRadians(ang.toDouble())).toFloat() * (r - stroke * 1.6f))
                    drawText(lay, topLeft = Offset(pt.x - lay.size.width / 2, pt.y - lay.size.height / 2))
                }
                rotate(st0 + sw * f, center) { drawLine(p.text, center, Offset(center.x + r * 0.75f, center.y), strokeWidth = stroke * 0.25f, cap = StrokeCap.Round) }
                drawCircle(p.text, stroke * 0.4f, center)
            }
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                BigVal(range?.roundToInt()?.toString() ?: "--", "km", if (range != null && range < 40) p.warn else null, if (small) 22.sp else 32.sp)
                if (!small) Text(if (range == null) "Yakıt kaydı ekle" else "menzil", color = p.muted, fontSize = 12.sp)
            }
            androidx.compose.material3.Icon(Icons.Filled.LocalGasStation, null, tint = p.accent, modifier = Modifier.align(Alignment.TopStart).size(18.dp))
        }
    }
}

@Composable
internal fun GroupCard(w: Int, h: Int, modifier: Modifier) {
    val g by GroupRide.state.collectAsState()
    val s = RideRepo.state.collectAsState().value
    val p = LocalPalette.current
    val a = LocalActions.current
    MotoCard(modifier, onClick = { a.open(Screen.Group) }) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardLabel(if (g.code != null) "Grup ${g.code}" else "Grup sürüşü", Icons.Filled.Groups, Modifier.weight(1f))
                if (g.code != null) Box(Modifier.size(9.dp).padding(0.dp)) {
                    Canvas(Modifier.fillMaxSize()) { drawCircle(if (g.connected) p.good else p.warn) }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (g.code == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Dokun: grup kur veya katıl", color = p.muted, fontSize = 13.sp) }
            } else if (g.members.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Arkadaşların bekleniyor…", color = p.muted, fontSize = 13.sp) }
            } else {
                val rows = if (h >= 2) 5 else if (w >= 4) 2 else 2
                g.members.take(rows).forEach { m ->
                    val d = if (!s.lat.isNaN()) Geo.distanceM(s.lat, s.lon, m.lat, m.lon).toDouble() else null
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(m.name, color = if (m.stale) p.muted else p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((d?.let { com.motoplay.app.util.Fmt.km(it) } ?: "") + " • ${m.speed.roundToInt()} km/sa",
                            color = if (d != null && d > 3000 || m.stale) p.warn else p.muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
