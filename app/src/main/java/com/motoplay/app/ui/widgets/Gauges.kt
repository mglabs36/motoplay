package com.motoplay.app.ui.widgets

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.GaugeStyle
import com.motoplay.app.ui.theme.LocalPalette
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Seçilen stile göre hız göstergesi. */
@Composable
fun SpeedGauge(
    speed: Float,
    max: Int,
    style: GaugeStyle,
    limit: Int?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val anim by animateFloatAsState(speed, spring(stiffness = 120f), label = "spd")
    when (style) {
        GaugeStyle.ANALOG -> AnalogGauge(anim, max, limit, modifier, compact)
        GaugeStyle.DIGITAL -> DigitalGauge(anim, max, limit, modifier, compact)
        GaugeStyle.BAR -> BarGauge(anim, max, limit, modifier, compact)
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
        Text(value, color = color, fontSize = size, fontWeight = FontWeight.Black, fontFamily = p.digitFont, lineHeight = size)
        if (unit != null) Text(unit, color = p.muted, fontSize = (size.value * 0.18f).coerceAtLeast(12f).sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AnalogGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side: Dp = min(maxWidth.value, maxHeight.value * 1.15f).dp
        val numSize = (side.value * 0.26f).sp
        Canvas(Modifier.size(side)) {
            val stroke = size.minDimension * 0.06f
            val inset = stroke / 2 + size.minDimension * 0.02f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val tl = Offset(inset, inset)
            val start = 135f; val sweep = 270f
            drawArc(p.track, start, sweep, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            val frac = (speed / max).coerceIn(0f, 1f)
            val grad = Brush.sweepGradient(listOf(p.accent2.copy(alpha = 0.9f), p.accent, p.accent), center)
            if (p.glow) drawArc(p.accent.copy(alpha = 0.18f), start, sweep * frac, false, tl, arcSize, style = Stroke(stroke * 2.2f, cap = StrokeCap.Round))
            drawArc(grad, start, sweep * frac, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            // Hız sınırı işareti
            if (limit != null && limit < max) {
                val a = Math.toRadians((start + sweep * limit / max).toDouble())
                val r1 = arcSize.width / 2 - stroke; val r2 = arcSize.width / 2 + stroke
                drawLine(p.danger, center + Offset((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat()),
                    center + Offset((cos(a) * r2).toFloat(), (sin(a) * r2).toFloat()), strokeWidth = stroke * 0.5f)
            }
            // Çentikler
            if (!compact) {
                val steps = (max / 20)
                for (i in 0..steps) {
                    val a = Math.toRadians((start + sweep * i / steps).toDouble())
                    val r1 = arcSize.width / 2 - stroke * 1.4f
                    val r2 = r1 - stroke * (if (i % 2 == 0) 0.9f else 0.5f)
                    drawLine(p.muted.copy(alpha = 0.8f), center + Offset((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat()),
                        center + Offset((cos(a) * r2).toFloat(), (sin(a) * r2).toFloat()), strokeWidth = stroke * 0.18f)
                }
            }
            // İbre
            val na = start + sweep * frac
            rotate(na, center) {
                val len = arcSize.width / 2 - stroke * 0.6f
                drawLine(p.accent, center + Offset(len * 0.25f, 0f), center + Offset(len, 0f), strokeWidth = stroke * 0.35f, cap = StrokeCap.Round)
            }
            drawCircle(p.accent, radius = stroke * 0.45f, center = center)
        }
        BigNumber(speed.roundToInt().toString(), "km/s", speedColor(speed, limit), numSize, Modifier.offset(y = side * 0.06f))
    }
}

@Composable
private fun DigitalGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val numSize = min(maxWidth.value * 0.42f, maxHeight.value * 0.55f).sp
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BigNumber(speed.roundToInt().toString(), "km/s", speedColor(speed, limit), numSize)
            if (!compact) {
                Spacer(Modifier.height(8.dp))
                Canvas(Modifier.fillMaxWidth(0.8f).height(10.dp)) {
                    drawRoundRect(p.track, cornerRadius = CornerRadius(size.height / 2))
                    drawRoundRect(p.accent, size = Size(size.width * (speed / max).coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2))
                }
            }
        }
    }
}

@Composable
private fun BarGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier) {
        val numSize = min(maxWidth.value * 0.32f, maxHeight.value * 0.45f).sp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(speed.roundToInt().toString(), color = speedColor(speed, limit), fontSize = numSize, fontWeight = FontWeight.Black, fontFamily = p.digitFont, lineHeight = numSize)
                Text(" km/s", color = p.muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
            Canvas(Modifier.fillMaxWidth().height(if (compact) 18.dp else 34.dp)) {
                val n = 24
                val gap = size.width * 0.012f
                val w = (size.width - gap * (n - 1)) / n
                val lit = ((speed / max) * n).roundToInt()
                for (i in 0 until n) {
                    val f = i.toFloat() / n
                    val col = when {
                        i >= lit -> p.track
                        f > 0.8f -> p.danger
                        f > 0.55f -> p.accent2
                        else -> p.accent
                    }
                    val h = size.height * (0.45f + 0.55f * f)
                    drawRoundRect(col, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(3f))
                }
            }
        }
    }
}

/** Yatış açısı göstergesi: yarım daire ölçek + yatan motor simgesi. */
@Composable
fun LeanGauge(lean: Float, maxLeft: Float, maxRight: Float, modifier: Modifier = Modifier, showBike: Boolean = true) {
    val p = LocalPalette.current
    val anim by animateFloatAsState(lean, spring(stiffness = 200f), label = "lean")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val numSize = (min(maxWidth.value, maxHeight.value * 1.6f) * 0.16f).sp
        Canvas(Modifier.fillMaxSize()) {
            val r = min(size.width / 2f, size.height * 0.85f) * 0.92f
            val c = Offset(size.width / 2, size.height * 0.88f)
            val stroke = r * 0.08f
            val tl = Offset(c.x - r, c.y - r)
            val sz = Size(r * 2, r * 2)
            // ölçek: -60..+60 derece -> 210..330 (üst yarım)
            drawArc(p.track, 180f, 180f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            fun angleFor(d: Float) = 270f + d.coerceIn(-70f, 70f) * (90f / 70f)
            // Maks işaretleri
            listOf(-maxLeft, maxRight).forEach { m ->
                if (m != 0f) {
                    val a = Math.toRadians(angleFor(m).toDouble())
                    drawCircle(p.accent2, stroke * 0.45f, c + Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat()))
                }
            }
            val col = when { kotlin.math.abs(anim) > 45 -> p.danger; kotlin.math.abs(anim) > 30 -> p.accent2; else -> p.accent }
            drawArc(col, 270f, angleFor(anim) - 270f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            for (d in listOf(-60, -45, -30, -15, 0, 15, 30, 45, 60)) {
                val a = Math.toRadians(angleFor(d.toFloat()).toDouble())
                val r1 = r - stroke * 1.2f; val r2 = r1 - stroke * (if (d % 30 == 0) 1f else 0.5f)
                drawLine(p.muted, c + Offset((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat()), c + Offset((cos(a) * r2).toFloat(), (sin(a) * r2).toFloat()), strokeWidth = stroke * 0.2f)
            }
            if (showBike) rotate(anim, c) { drawBikeRear(c, r * 0.55f, p.text, p.accent) }
        }
        Column(Modifier.align(Alignment.TopCenter).padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${kotlin.math.abs(anim).roundToInt()}°", color = p.text, fontSize = numSize, fontWeight = FontWeight.Black, fontFamily = p.digitFont)
            Text(if (anim < -1) "SOL" else if (anim > 1) "SAĞ" else "DİK", color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Arkadan görünen basit motosiklet + sürücü silüeti. */
private fun DrawScope.drawBikeRear(base: Offset, h: Float, body: Color, light: Color) {
    val w = h * 0.36f
    // lastik
    drawRoundRect(body.copy(alpha = 0.9f), Offset(base.x - w * 0.22f, base.y - h * 0.32f), Size(w * 0.44f, h * 0.32f), CornerRadius(w * 0.2f))
    // gövde
    val path = Path().apply {
        moveTo(base.x - w * 0.5f, base.y - h * 0.38f)
        lineTo(base.x + w * 0.5f, base.y - h * 0.38f)
        lineTo(base.x + w * 0.38f, base.y - h * 0.62f)
        lineTo(base.x - w * 0.38f, base.y - h * 0.62f)
        close()
    }
    drawPath(path, body)
    // stop lambası
    drawRoundRect(light, Offset(base.x - w * 0.28f, base.y - h * 0.47f), Size(w * 0.56f, h * 0.06f), CornerRadius(h * 0.03f))
    // sürücü sırtı ve kask
    drawRoundRect(body, Offset(base.x - w * 0.42f, base.y - h * 0.9f), Size(w * 0.84f, h * 0.3f), CornerRadius(w * 0.3f))
    drawCircle(body, w * 0.3f, Offset(base.x, base.y - h * 1.0f))
    // gidon
    drawLine(body, Offset(base.x - w * 0.95f, base.y - h * 0.68f), Offset(base.x + w * 0.95f, base.y - h * 0.68f), strokeWidth = h * 0.045f, cap = StrokeCap.Round)
}

/** Pusula gülü. */
@Composable
fun CompassRose(heading: Float, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val anim by animateFloatAsState(heading, label = "hdg")
    Canvas(modifier) {
        val r = size.minDimension / 2 * 0.9f
        drawCircle(p.track, r, center, style = Stroke(r * 0.06f))
        rotate(-anim, center) {
            for (i in 0 until 36) {
                val a = Math.toRadians((i * 10 - 90).toDouble())
                val r2 = r * (if (i % 9 == 0) 0.78f else 0.88f)
                drawLine(if (i == 0) p.danger else p.muted, center + Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat()),
                    center + Offset((cos(a) * r2).toFloat(), (sin(a) * r2).toFloat()), strokeWidth = r * (if (i % 9 == 0) 0.05f else 0.02f))
            }
            val n = Path().apply { moveTo(center.x, center.y - r * 0.7f); lineTo(center.x - r * 0.12f, center.y); lineTo(center.x + r * 0.12f, center.y); close() }
            drawPath(n, p.danger)
            val s = Path().apply { moveTo(center.x, center.y + r * 0.7f); lineTo(center.x - r * 0.12f, center.y); lineTo(center.x + r * 0.12f, center.y); close() }
            drawPath(s, p.muted)
        }
        drawCircle(p.text, r * 0.06f, center)
    }
}
