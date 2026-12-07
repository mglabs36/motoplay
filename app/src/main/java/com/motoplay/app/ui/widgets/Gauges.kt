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
        Text(value, color = color, fontSize = size, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, lineHeight = size, maxLines = 1)
        if (unit != null) Text(unit.uppercase(), color = p.muted, fontSize = (size.value * 0.2f).coerceIn(10f, 16f).sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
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

@Composable
private fun AnalogGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side: Dp = min(maxWidth.value, maxHeight.value * 1.12f).dp
        val numSize = (side.value * (if (compact) 0.30f else 0.25f)).sp
        val labelStyle = TextStyle(color = p.muted, fontSize = (side.value * 0.052f).coerceIn(9f, 16f).sp, fontFamily = p.digitFont, fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.size(side)) {
            val start = 150f; val sweep = 240f
            val stroke = size.minDimension * (if (compact) 0.07f else 0.045f)
            val r = size.minDimension / 2 - stroke * 1.6f
            val c = center
            val tl = Offset(c.x - r, c.y - r); val sz = Size(r * 2, r * 2)
            val frac = (speed / max).coerceIn(0f, 1f)
            // zemin halkası
            drawCircle(Brush.radialGradient(listOf(p.surface2.copy(alpha = 0.0f), p.bg.copy(alpha = 0.55f)), c, r * 1.1f), r * 1.08f, c)
            drawArc(p.track, start, sweep, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            // kırmızı bölge
            val redFrom = 0.85f
            val rr = r - stroke * 1.25f
            drawArc(p.danger.copy(alpha = 0.85f), start + sweep * redFrom, sweep * (1 - redFrom), false,
                Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2), style = Stroke(stroke * 0.35f))
            // ilerleme
            val col = if (limit != null && speed > limit) p.danger else p.accent
            glowArc(col, start, sweep * frac, tl, sz, stroke, p.glow)
            drawArc(Brush.sweepGradient(listOf(col.copy(alpha = 0.55f), col, col), c), start, sweep * frac, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            // hız sınırı işareti
            if (limit != null && limit < max) {
                val a = start + sweep * limit / max
                drawLine(Color.White, polar(c, r - stroke, a), polar(c, r + stroke, a), strokeWidth = stroke * 0.3f, cap = StrokeCap.Round)
            }
            if (!compact) {
                // çentikler ve rakamlar
                val step = if (max <= 160) 10 else 20
                val n = max / step
                for (i in 0..n) {
                    val a = start + sweep * i / n
                    val major = i % 2 == 0
                    val r1 = r - stroke * 1.9f
                    val r2 = r1 - stroke * (if (major) 0.9f else 0.45f)
                    drawLine(if (i * step >= max * redFrom) p.danger else p.muted.copy(alpha = if (major) 0.9f else 0.5f),
                        polar(c, r1, a), polar(c, r2, a), strokeWidth = stroke * (if (major) 0.16f else 0.1f), cap = StrokeCap.Round)
                    if (major) {
                        val t = (i * step).toString()
                        val lay = tm.measure(t, labelStyle)
                        val pos = polar(c, r2 - stroke * 1.25f, a)
                        drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
                    }
                }
                // ibre
                val na = start + sweep * frac
                rotate(na, c) {
                    val tip = r - stroke * 0.5f
                    val needle = Path().apply {
                        moveTo(c.x + tip, c.y)
                        lineTo(c.x - stroke * 0.9f, c.y - stroke * 0.32f)
                        lineTo(c.x - stroke * 0.9f, c.y + stroke * 0.32f)
                        close()
                    }
                    if (p.glow) drawLine(col.copy(alpha = 0.25f), c, Offset(c.x + tip, c.y), strokeWidth = stroke * 0.9f, cap = StrokeCap.Round)
                    drawPath(needle, col)
                }
                drawCircle(p.surface2, stroke * 0.95f, c)
                drawCircle(col, stroke * 0.95f, c, style = Stroke(stroke * 0.25f))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = side * (if (compact) 0.04f else 0.2f))) {
            BigNumber(speed.roundToInt().toString(), SPEED_UNIT, speedColor(speed, limit), if (compact) numSize else numSize * 0.78f)
            if (!compact && maxSpeed > 0) Text("MAKS ${maxSpeed.roundToInt()}", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun DigitalGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val numSize = min(maxWidth.value * 0.32f, maxHeight.value * (if (compact) 0.5f else 0.42f)).sp
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(speed.roundToInt().toString(), color = speedColor(speed, limit), fontSize = numSize, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, lineHeight = numSize)
            Text(SPEED_UNIT.uppercase(), color = p.muted, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            if (!compact) {
                Spacer(Modifier.height(10.dp))
                SegmentBar(speed / max, limit?.let { it.toFloat() / max }, Modifier.fillMaxWidth(0.86f).height(14.dp), 30)
                if (maxSpeed > 0) Text("MAKS ${maxSpeed.roundToInt()}", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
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
                Text(speed.roundToInt().toString(), color = speedColor(speed, limit), fontSize = numSize, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, lineHeight = numSize)
                Text(" " + SPEED_UNIT.uppercase(), color = p.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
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

/** Yatış açısı göstergesi: renkli bölgeli yarım ölçek + yatan motor silüeti. */
@Composable
fun LeanGauge(lean: Float, maxLeft: Float, maxRight: Float, modifier: Modifier = Modifier, showBike: Boolean = true) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val anim by animateFloatAsState(lean, spring(stiffness = 220f), label = "lean")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val numSize = (min(maxWidth.value, maxHeight.value * 1.6f) * 0.15f).sp
        val ls = TextStyle(color = p.muted, fontSize = 11.sp, fontFamily = p.digitFont, fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.fillMaxSize()) {
            val r = min(size.width / 2f, size.height * 0.86f) * 0.9f
            val c = Offset(size.width / 2, size.height * 0.9f)
            val stroke = r * 0.075f
            val tl = Offset(c.x - r, c.y - r)
            val sz = Size(r * 2, r * 2)
            fun angleFor(d: Float) = 270f + d.coerceIn(-70f, 70f) * (90f / 70f)
            // bölgeler
            val zones = listOf(0f to 30f to p.good, 30f to 45f to p.warn, 45f to 70f to p.danger)
            for ((range, col) in zones) {
                val (a, b) = range
                drawArc(col.copy(alpha = 0.22f), angleFor(a), angleFor(b) - angleFor(a), false, tl, sz, style = Stroke(stroke))
                drawArc(col.copy(alpha = 0.22f), angleFor(-b), angleFor(-a) - angleFor(-b), false, tl, sz, style = Stroke(stroke))
            }
            val col = when { abs(anim) > 45 -> p.danger; abs(anim) > 30 -> p.warn; else -> p.accent }
            glowArc(col, minOf(270f, angleFor(anim)), abs(angleFor(anim) - 270f), tl, sz, stroke, p.glow)
            drawArc(col, 270f, angleFor(anim) - 270f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Butt))
            for (d in listOf(-60, -45, -30, -15, 0, 15, 30, 45, 60)) {
                val a = angleFor(d.toFloat())
                val r1 = r - stroke * 1.1f; val r2 = r1 - stroke * (if (d % 30 == 0) 0.9f else 0.5f)
                drawLine(p.muted, polar(c, r1, a), polar(c, r2, a), strokeWidth = stroke * 0.16f)
                if (d % 30 == 0 && d != 0) {
                    val lay = tm.measure("${abs(d)}", ls)
                    val pos = polar(c, r2 - stroke * 1.2f, a)
                    drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
                }
            }
            // maks işaretleri (üçgen)
            listOf(-maxLeft, maxRight).forEach { m ->
                if (abs(m) > 1f) rotate(angleFor(m), c) {
                    val tip = Offset(c.x + r + stroke * 0.7f, c.y)
                    val tri = Path().apply {
                        moveTo(tip.x, tip.y); lineTo(tip.x + stroke * 0.9f, tip.y - stroke * 0.5f); lineTo(tip.x + stroke * 0.9f, tip.y + stroke * 0.5f); close()
                    }
                    drawPath(tri, p.accent2)
                }
            }
            if (showBike) rotate(anim, c) { drawBikeRear(c, r * 0.58f, p.text, p.accent) }
        }
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${abs(anim).roundToInt()}°", color = p.text, fontSize = numSize, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, lineHeight = numSize)
            Text(if (anim < -1) "◀ SOL" else if (anim > 1) "SAĞ ▶" else "DİK", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        }
    }
}

/** Arkadan görünen motosiklet + sürücü silüeti. */
private fun DrawScope.drawBikeRear(base: Offset, h: Float, body: Color, light: Color) {
    val w = h * 0.36f
    drawRoundRect(body.copy(alpha = 0.85f), Offset(base.x - w * 0.2f, base.y - h * 0.3f), Size(w * 0.4f, h * 0.3f), CornerRadius(w * 0.2f))
    val tail = Path().apply {
        moveTo(base.x - w * 0.55f, base.y - h * 0.36f)
        quadraticTo(base.x, base.y - h * 0.3f, base.x + w * 0.55f, base.y - h * 0.36f)
        lineTo(base.x + w * 0.36f, base.y - h * 0.62f)
        lineTo(base.x - w * 0.36f, base.y - h * 0.62f)
        close()
    }
    drawPath(tail, body)
    drawRoundRect(light, Offset(base.x - w * 0.3f, base.y - h * 0.47f), Size(w * 0.6f, h * 0.055f), CornerRadius(h * 0.03f))
    drawRoundRect(light.copy(alpha = 0.3f), Offset(base.x - w * 0.36f, base.y - h * 0.49f), Size(w * 0.72f, h * 0.095f), CornerRadius(h * 0.05f))
    val torso = Path().apply {
        moveTo(base.x - w * 0.46f, base.y - h * 0.62f)
        lineTo(base.x + w * 0.46f, base.y - h * 0.62f)
        lineTo(base.x + w * 0.38f, base.y - h * 0.9f)
        lineTo(base.x - w * 0.38f, base.y - h * 0.9f)
        close()
    }
    drawPath(torso, body)
    drawCircle(body, w * 0.3f, Offset(base.x, base.y - h * 1.0f))
    drawRoundRect(light.copy(alpha = 0.5f), Offset(base.x - w * 0.22f, base.y - h * 1.03f), Size(w * 0.44f, w * 0.12f), CornerRadius(w * 0.06f))
    drawLine(body, Offset(base.x - w * 1.0f, base.y - h * 0.7f), Offset(base.x + w * 1.0f, base.y - h * 0.7f), strokeWidth = h * 0.04f, cap = StrokeCap.Round)
}

/** G-kuvveti çemberi (sürtünme çemberi). */
@Composable
fun GForceCircle(gLat: Float, gLong: Float, trail: List<Pair<Float, Float>>, maxG: Float = 1.2f, modifier: Modifier = Modifier, labels: Boolean = true) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val ls = remember(p) { TextStyle(color = p.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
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
                val lay = tm.measure(t, TextStyle(color = if (t == "K") p.danger else p.text, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                val pos = polar(center, r * 0.62f, a)
                drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
            }
        }
        val n = Path().apply { moveTo(center.x, center.y - r * 0.4f); lineTo(center.x - r * 0.09f, center.y + r * 0.05f); lineTo(center.x + r * 0.09f, center.y + r * 0.05f); close() }
        drawPath(n, p.accent)
        drawCircle(p.text, r * 0.05f, center)
    }
}
