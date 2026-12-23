package com.motoplay.app.ui.widgets

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.GaugeStyle
import com.motoplay.app.ui.theme.LocalPalette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

const val SPEED_UNIT = "km/sa"

/** Seçilen stile göre hız göstergesi. */
@Composable
fun SpeedGauge(
    speed: Float,
    max: Int,
    style: GaugeStyle,
    limit: Int?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    maxSpeed: Float = 0f,
) {
    val anim by animateFloatAsState(speed, spring(stiffness = 140f), label = "spd")
    when (style) {
        GaugeStyle.ANALOG -> AnalogGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.DIGITAL -> DigitalGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.BAR -> BarGauge(anim, max, limit, modifier, compact)
        GaugeStyle.SPORT -> SportGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.CLASSIC -> ClassicGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.RING -> RingGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.LCD -> LcdGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.TAPE -> TapeGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.NEON -> NeonGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.CHRONO -> ChronoGauge(anim, max, limit, modifier, compact, maxSpeed)
        GaugeStyle.RACE -> RaceGauge(anim, max, limit, modifier, compact, maxSpeed)
    }
}

@Composable
private fun speedColor(speed: Float, limit: Int?): Color {
    val p = LocalPalette.current
    return if (limit != null && speed > limit) p.danger else p.text
}

@Composable
fun BigNumber(value: String, unit: String?, color: Color, size: TextUnit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontSize = size, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = size, maxLines = 1)
        if (unit != null) Text(unit, color = p.muted, fontSize = (size.value * 0.22f).coerceIn(12f, 18f).sp, fontWeight = FontWeight.Medium)
    }
}

private fun DrawScope.polar(c: Offset, r: Float, deg: Float) =
    Offset(c.x + cos(Math.toRadians(deg.toDouble())).toFloat() * r, c.y + sin(Math.toRadians(deg.toDouble())).toFloat() * r)

/** Parlama efekti: aynı yayı giderek incelen yarı saydam katmanlarla çizer. */
private fun DrawScope.glowArc(color: Color, start: Float, sweep: Float, tl: Offset, sz: Size, width: Float, glow: Boolean) {
    if (glow && sweep > 0.5f) {
        drawArc(color.copy(alpha = 0.08f), start, sweep, false, tl, sz, style = Stroke(width * 3.2f, cap = StrokeCap.Round))
        drawArc(color.copy(alpha = 0.16f), start, sweep, false, tl, sz, style = Stroke(width * 2f, cap = StrokeCap.Round))
    }
}

/**
 * Ana gösterge: ince taksimatlı kadran. Hız arttıkça çizgiler yanar, kısa bir ibre ucu konumu gösterir;
 * ortadaki rakamın üstünden hiçbir şey geçmez.
 */
@Composable
private fun AnalogGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side: Dp = min(maxWidth.value, maxHeight.value * 1.1f).dp
        val numSize = (side.value * (if (compact) 0.34f else 0.31f)).sp
        val labelStyle = TextStyle(color = p.muted, fontSize = (side.value * 0.046f).coerceIn(10f, 17f).sp, fontFamily = p.digitFont, fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.size(side)) {
            val start = 140f; val sweep = 260f
            val c = center
            val R = size.minDimension / 2 * 0.98f
            val frac = (speed / max).coerceIn(0f, 1f)
            val over = limit != null && speed > limit
            val col = if (over) p.danger else p.accent
            val redFrom = 0.86f
            // dış ince halka
            val tl = Offset(c.x - R, c.y - R); val sz = Size(R * 2, R * 2)
            drawArc(p.track, start, sweep, false, tl, sz, style = Stroke(R * 0.012f))
            drawArc(p.danger.copy(alpha = 0.8f), start + sweep * redFrom, sweep * (1 - redFrom), false, tl, sz, style = Stroke(R * 0.018f))
            // taksimat
            val step = if (max <= 160) 20 else 40
            val minor = if (compact) 10 else 5
            val n = max / minor
            for (i in 0..n) {
                val v = i * minor
                val f = i.toFloat() / n
                val a = start + sweep * f
                val major = v % step == 0; val mid = v % (step / 2) == 0
                val r1 = R * 0.955f
                val len = R * (if (major) 0.15f else if (mid) 0.115f else 0.08f)
                val lit = f <= frac && frac > 0.002f
                drawLine(if (lit) col else if (f >= redFrom) p.danger.copy(alpha = 0.45f) else p.track, polar(c, r1, a), polar(c, r1 - len, a),
                    strokeWidth = R * (if (major) 0.026f else 0.016f), cap = StrokeCap.Butt)
                if (major && !compact) {
                    val lay = tm.measure(v.toString(), if (lit) labelStyle.copy(color = p.text) else labelStyle)
                    val pos = polar(c, R * 0.70f, a)
                    drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
                }
            }
            // ibre ucu
            val a = start + sweep * frac
            rotate(a, c) {
                drawPath(Path().apply {
                    moveTo(c.x + R * 0.995f, c.y); lineTo(c.x + R * 0.77f, c.y - R * 0.022f); lineTo(c.x + R * 0.77f, c.y + R * 0.022f); close()
                }, p.text)
            }
            // hız sınırı ve bu sürüşün en yüksek hızı
            if (limit != null && limit < max) drawLine(p.text, polar(c, R * 1.0f, start + sweep * limit / max), polar(c, R * 0.94f, start + sweep * limit / max), strokeWidth = R * 0.03f)
            if (maxSpeed > 0 && !compact) drawCircle(p.muted, R * 0.016f, polar(c, R * 0.775f, start + sweep * (maxSpeed / max).coerceIn(0f, 1f)))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(speed.roundToInt().toString(), color = speedColor(speed, limit), fontSize = numSize, lineHeight = numSize, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
            Text(SPEED_UNIT, color = p.muted, fontSize = (side.value * 0.052f).coerceIn(12f, 20f).sp, fontWeight = FontWeight.Medium)
        }
        if (!compact && maxSpeed > 0) Text("Maks. ${maxSpeed.roundToInt()}", color = p.muted, fontSize = (side.value * 0.044f).coerceIn(12f, 17f).sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.offset(y = side * 0.36f))
    }
}

@Composable
private fun DigitalGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val numSize = min(maxWidth.value * 0.32f, maxHeight.value * (if (compact) 0.5f else 0.42f)).sp
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(speed.roundToInt().toString(), color = speedColor(speed, limit), fontSize = numSize, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = numSize)
            Text(SPEED_UNIT, color = p.muted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (!compact) {
                Spacer(Modifier.height(10.dp))
                SegmentBar(speed / max, limit?.let { it.toFloat() / max }, Modifier.fillMaxWidth(0.86f).height(14.dp), 30)
                if (maxSpeed > 0) Text("Maks. ${maxSpeed.roundToInt()}", color = p.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
fun SegmentBar(frac: Float, marker: Float?, modifier: Modifier, n: Int) {
    val p = LocalPalette.current
    Canvas(modifier) {
        val gap = size.width * 0.008f
        val w = (size.width - gap * (n - 1)) / n
        val lit = (frac.coerceIn(0f, 1f) * n).roundToInt()
        for (i in 0 until n) {
            val f = i.toFloat() / n
            val col = when {
                i >= lit -> p.track
                f > 0.85f -> p.danger
                f > 0.6f -> p.warn
                else -> p.accent
            }
            drawRoundRect(col, Offset(i * (w + gap), 0f), Size(w, size.height), CornerRadius(3f))
        }
        if (marker != null && marker < 1f) {
            val x = marker * size.width
            drawLine(Color.White, Offset(x, -4f), Offset(x, size.height + 4f), strokeWidth = 3f)
        }
    }
}

@Composable
private fun BarGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier) {
        val numSize = min(maxWidth.value * 0.3f, maxHeight.value * 0.42f).sp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(speed.roundToInt().toString(), color = speedColor(speed, limit), fontSize = numSize, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = numSize)
                Text(" " + SPEED_UNIT.uppercase(), color = p.muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 10.dp))
            }
            Canvas(Modifier.fillMaxWidth().height(if (compact) 20.dp else 40.dp)) {
                val n = 26
                val gap = size.width * 0.012f
                val w = (size.width - gap * (n - 1)) / n
                val lit = ((speed / max) * n).roundToInt()
                for (i in 0 until n) {
                    val f = i.toFloat() / n
                    val col = when {
                        i >= lit -> p.track
                        f > 0.85f -> p.danger
                        f > 0.6f -> p.accent2
                        else -> p.accent
                    }
                    val h = size.height * (0.35f + 0.65f * f)
                    if (p.glow && i < lit) drawRoundRect(col.copy(alpha = 0.2f), Offset(i * (w + gap) - 2f, size.height - h - 2f), Size(w + 4f, h + 4f), CornerRadius(4f))
                    drawRoundRect(col, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(3f))
                }
            }
        }
    }
}

/** Yatış açısı: simetrik taksimat, ortadan açılan yay ve altta büyük değer. */
@Composable
fun LeanGauge(lean: Float, maxLeft: Float, maxRight: Float, modifier: Modifier = Modifier, showBike: Boolean = true) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val anim by animateFloatAsState(lean, spring(stiffness = 220f), label = "lean")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val r0 = min(maxWidth.value * 0.5f, maxHeight.value * 0.92f)
        val numSize = (r0 * 0.42f).sp
        val ls = TextStyle(color = p.muted, fontSize = (r0 * 0.075f).coerceIn(10f, 15f).sp, fontFamily = p.digitFont, fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.fillMaxSize()) {
            val R = r0.dp.toPx() * 0.97f
            val c = Offset(size.width / 2, size.height * 0.5f + R * 0.5f)
            fun ang(d: Float) = 270f + d.coerceIn(-60f, 60f) * 1.35f
            val tl = Offset(c.x - R, c.y - R); val sz = Size(R * 2, R * 2)
            val mag = abs(anim)
            val col = when { mag > 45 -> p.danger; mag > 35 -> p.warn; else -> p.accent }
            drawArc(p.track, ang(-60f), ang(60f) - ang(-60f), false, tl, sz, style = Stroke(R * 0.012f))
            for (d in -60..60 step 3) {
                val a = ang(d.toFloat())
                val major = d % 15 == 0
                val lit = if (anim >= 0) d in 0..anim.roundToInt() else d in anim.roundToInt()..0
                val zone = when { abs(d) > 45 -> p.danger.copy(alpha = 0.45f); abs(d) > 35 -> p.warn.copy(alpha = 0.4f); else -> p.track }
                drawLine(if (lit && mag > 1f) col else zone, polar(c, R * 0.955f, a), polar(c, R * (if (major) 0.82f else 0.87f), a), strokeWidth = R * (if (major) 0.022f else 0.014f))
                if (major && d % 30 == 0) {
                    val lay = tm.measure("${abs(d)}", ls)
                    val pos = polar(c, R * 0.73f, a)
                    drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
                }
            }
            listOf(-maxLeft, maxRight).forEach { m -> if (abs(m) > 1f) drawCircle(p.text, R * 0.016f, polar(c, R * 0.795f, ang(m))) }
            rotate(ang(anim), c) {
                drawPath(Path().apply { moveTo(c.x + R * 0.995f, c.y); lineTo(c.x + R * 0.80f, c.y - R * 0.022f); lineTo(c.x + R * 0.80f, c.y + R * 0.022f); close() }, p.text)
            }
        }
        Column(Modifier.offset(y = (r0 * 0.14f).dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${abs(anim).roundToInt()}°", color = p.text, fontSize = numSize, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont, lineHeight = numSize)
            Text(if (anim < -1) "Sol" else if (anim > 1) "Sağ" else "Dik", color = p.muted, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** G-kuvveti çemberi (sürtünme çemberi). */
@Composable
fun GForceCircle(gLat: Float, gLong: Float, trail: List<Pair<Float, Float>>, maxG: Float = 1.2f, modifier: Modifier = Modifier, labels: Boolean = true) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val ls = remember(p) { TextStyle(color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
    Canvas(modifier) {
        val r = size.minDimension / 2 * 0.86f
        val c = center
        drawCircle(p.bg.copy(alpha = 0.35f), r, c)
        for (k in 1..3) drawCircle(p.track, r * k / 3f, c, style = Stroke(if (k == 3) 3f else 1.5f))
        drawLine(p.track, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.5f)
        drawLine(p.track, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.5f)
        fun pt(lat: Float, lon: Float) = Offset(c.x + (lat / maxG).coerceIn(-1f, 1f) * r, c.y - (lon / maxG).coerceIn(-1f, 1f) * r)
        trail.forEachIndexed { i, (la, lo) ->
            drawCircle(p.accent.copy(alpha = 0.06f + 0.35f * i / trail.size.coerceAtLeast(1)), r * 0.035f, pt(la, lo))
        }
        val cur = pt(gLat, gLong)
        if (p.glow) drawCircle(p.accent.copy(alpha = 0.25f), r * 0.11f, cur)
        drawCircle(p.accent, r * 0.065f, cur)
        drawCircle(Color.White, r * 0.025f, cur)
        if (labels) {
            listOf("GAZ" to Offset(c.x, c.y - r - 2f), "FREN" to Offset(c.x, c.y + r + 2f)).forEach { (t, o) ->
                val l = tm.measure(t, ls); drawText(l, topLeft = Offset(o.x - l.size.width / 2f, if (t == "GAZ") o.y - l.size.height else o.y))
            }
            val l1 = tm.measure("${(maxG / 3 * 2 * 10).roundToInt() / 10f}g", ls)
            drawText(l1, topLeft = Offset(c.x + r * 2 / 3f + 4f, c.y + 2f))
        }
    }
}

/** Pusula gülü. */
@Composable
fun CompassRose(heading: Float, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val anim by animateFloatAsState(heading, label = "hdg")
    Canvas(modifier) {
        val r = size.minDimension / 2 * 0.88f
        drawCircle(p.track, r, center, style = Stroke(r * 0.05f))
        rotate(-anim, center) {
            for (i in 0 until 72) {
                val a = (i * 5 - 90).toFloat()
                val major = i % 18 == 0
                val r2 = r * (if (major) 0.8f else if (i % 2 == 0) 0.88f else 0.92f)
                drawLine(if (i == 0) p.danger else p.muted, polar(center, r * 0.97f, a), polar(center, r2, a), strokeWidth = r * (if (major) 0.04f else 0.012f))
            }
            listOf("K" to -90f, "D" to 0f, "G" to 90f, "B" to 180f).forEach { (t, a) ->
                val lay = tm.measure(t, TextStyle(color = if (t == "K") p.danger else p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                val pos = polar(center, r * 0.62f, a)
                drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
            }
        }
        val n = Path().apply { moveTo(center.x, center.y - r * 0.4f); lineTo(center.x - r * 0.09f, center.y + r * 0.05f); lineTo(center.x + r * 0.09f, center.y + r * 0.05f); close() }
        drawPath(n, p.accent)
        drawCircle(p.text, r * 0.05f, center)
    }
}
