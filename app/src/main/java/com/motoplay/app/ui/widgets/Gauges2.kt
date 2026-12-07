package com.motoplay.app.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ui.theme.LocalPalette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private fun DrawScope.pol(c: Offset, r: Float, deg: Float) =
    Offset(c.x + cos(Math.toRadians(deg.toDouble())).toFloat() * r, c.y + sin(Math.toRadians(deg.toDouble())).toFloat() * r)

@Composable
private fun overColor(speed: Float, limit: Int?, normal: Color): Color {
    val p = LocalPalette.current
    return if (limit != null && speed > limit) p.danger else normal
}

/** Spor: 270° LED segmentli takometre görünümü. */
@Composable
internal fun SportGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        val lbl = TextStyle(color = p.muted, fontSize = (side.value * 0.05f).coerceIn(9f, 15f).sp, fontFamily = p.digitFont, fontWeight = FontWeight.Bold)
        Canvas(Modifier.size(side)) {
            val c = center
            val start = 135f; val sweep = 270f
            val n = 48
            val rOut = size.minDimension / 2 * 0.96f
            val rIn = rOut * (if (compact) 0.78f else 0.82f)
            val lit = (speed / max).coerceIn(0f, 1f) * n
            for (i in 0 until n) {
                val f = i.toFloat() / n
                val a = start + sweep * (i + 0.5f) / n
                val on = i < lit
                val col = when { f > 0.85f -> p.danger; f > 0.65f -> p.warn; else -> p.accent }
                if (on && p.glow) drawLine(col.copy(alpha = 0.25f), pol(c, rIn - 3f, a), pol(c, rOut + 3f, a), strokeWidth = size.minDimension * 0.034f, cap = StrokeCap.Round)
                drawLine(if (on) col else p.track, pol(c, rIn, a), pol(c, rOut, a), strokeWidth = size.minDimension * 0.022f, cap = StrokeCap.Round)
            }
            limit?.let { l ->
                if (l < max) { val a = start + sweep * l / max; drawLine(Color.White, pol(c, rIn - 8f, a), pol(c, rOut + 6f, a), strokeWidth = 5f, cap = StrokeCap.Round) }
            }
            if (!compact) {
                val step = if (max <= 160) 20 else 40
                var v = 0
                while (v <= max) {
                    val a = start + sweep * v / max
                    val lay = tm.measure(v.toString(), lbl)
                    val pos = pol(c, rIn - size.minDimension * 0.08f, a)
                    drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
                    v += step
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val ns = (side.value * (if (compact) 0.3f else 0.24f)).sp
            Text(speed.roundToInt().toString(), color = overColor(speed, limit, p.text), fontSize = ns, fontWeight = FontWeight.Black,
                fontFamily = p.digitFont, lineHeight = ns, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            Text(SPEED_UNIT.uppercase(), color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            if (!compact && maxSpeed > 0) Text("MAKS ${maxSpeed.roundToInt()}", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Klasik: krom çerçeve, beyaz kadran, turuncu ibre. */
@Composable
internal fun ClassicGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val face = Color(0xFFF4F1E8); val ink = Color(0xFF1A1A1A); val needle = Color(0xFFFF5A1F)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        val lbl = TextStyle(color = ink, fontSize = (side.value * 0.065f).coerceIn(9f, 18f).sp, fontWeight = FontWeight.Bold,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)
        val big = TextStyle(color = ink, fontSize = (side.value * 0.085f).coerceIn(10f, 24f).sp, fontWeight = FontWeight.Bold, fontFamily = p.digitFont)
        Canvas(Modifier.size(side)) {
            val c = center
            val R = size.minDimension / 2
            drawCircle(Brush.sweepGradient(listOf(Color(0xFFEDEDED), Color(0xFF7A7A7A), Color(0xFFFFFFFF), Color(0xFF5E5E5E), Color(0xFFEDEDED)), c), R, c)
            drawCircle(Color(0xFF2A2A2A), R * 0.9f, c)
            drawCircle(Brush.radialGradient(listOf(face, Color(0xFFDCD6C6)), c, R * 0.88f), R * 0.88f, c)
            val start = 135f; val sweep = 270f
            val r = R * 0.8f
            // kırmızı bölge
            drawArc(Color(0xFFD32F2F), start + sweep * 0.85f, sweep * 0.15f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(R * 0.05f))
            val step = if (max <= 160) 10 else 20
            val n = max / step
            for (i in 0..n) {
                val a = start + sweep * i / n
                val major = i % 2 == 0
                drawLine(ink, pol(c, r, a), pol(c, r - R * (if (major) 0.11f else 0.06f), a), strokeWidth = R * (if (major) 0.022f else 0.012f))
                if (major && !compact) {
                    val lay = tm.measure((i * step).toString(), lbl)
                    val pos = pol(c, r - R * 0.22f, a)
                    drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
                }
            }
            // dijital pencere
            val wW = R * 0.5f; val wH = R * 0.2f
            val wTop = Offset(c.x - wW / 2, c.y + R * 0.38f)
            drawRoundRect(Color(0xFF1C1C1C), wTop, Size(wW, wH), CornerRadius(6f))
            val lay = tm.measure(speed.roundToInt().toString(), big.copy(color = if (limit != null && speed > limit) Color(0xFFFF5252) else Color(0xFFFFE9C2)))
            drawText(lay, topLeft = Offset(c.x - lay.size.width / 2f, wTop.y + (wH - lay.size.height) / 2f))
            if (!compact) {
                val u = tm.measure("km/h", lbl.copy(fontSize = lbl.fontSize * 0.7f, color = Color(0xFF555555)))
                drawText(u, topLeft = Offset(c.x - u.size.width / 2f, c.y - R * 0.35f))
            }
            // ibre
            val na = start + sweep * (speed / max).coerceIn(0f, 1f)
            rotate(na, c) {
                val path = Path().apply {
                    moveTo(c.x + r * 0.98f, c.y); lineTo(c.x - R * 0.16f, c.y - R * 0.035f); lineTo(c.x - R * 0.16f, c.y + R * 0.035f); close()
                }
                drawPath(path, Color.Black.copy(alpha = 0.25f)); drawPath(path, needle)
            }
            drawCircle(Brush.radialGradient(listOf(Color(0xFF888888), Color(0xFF222222)), c, R * 0.09f), R * 0.08f, c)
            if (maxSpeed > 0 && !compact) {
                val ma = start + sweep * (maxSpeed / max).coerceIn(0f, 1f)
                drawCircle(Color(0xFFD32F2F), R * 0.025f, pol(c, r + R * 0.04f, ma))
            }
        }
    }
}

/** Halka: ince tam halka, sade büyük rakam. */
@Composable
internal fun RingGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        val col = overColor(speed, limit, p.accent)
        Canvas(Modifier.size(side)) {
            val st = size.minDimension * 0.045f
            val r = size.minDimension / 2 - st
            val tl = Offset(center.x - r, center.y - r); val sz = Size(r * 2, r * 2)
            drawCircle(p.track, r, style = Stroke(st))
            val sw = 360f * (speed / max).coerceIn(0f, 1f)
            if (p.glow) drawArc(col.copy(alpha = 0.18f), -90f, sw, false, tl, sz, style = Stroke(st * 2.6f, cap = StrokeCap.Round))
            drawArc(col, -90f, sw, false, tl, sz, style = Stroke(st, cap = StrokeCap.Round))
            if (maxSpeed > 0) drawCircle(p.muted, st * 0.45f, pol(center, r, -90f + 360f * (maxSpeed / max).coerceIn(0f, 1f)))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val ns = (side.value * 0.32f).sp
            Text(speed.roundToInt().toString(), color = overColor(speed, limit, p.text), fontSize = ns, fontWeight = FontWeight.Light, fontFamily = p.digitFont, lineHeight = ns)
            Text(SPEED_UNIT, color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
        }
    }
}

/** 7 segmentli rakam çizer. seg sırası: a b c d e f g */
private val SEG = mapOf(
    '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc", '5' to "afgcd",
    '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg", '-' to "g", ' ' to "",
)

private fun DrawScope.sevenSeg(ch: Char, x: Float, y: Float, w: Float, h: Float, on: Color, off: Color) {
    val t = w * 0.2f
    val segs = SEG[ch] ?: ""
    val skew = w * 0.12f
    fun seg(id: Char, x1: Float, y1: Float, x2: Float, y2: Float) {
        val sk1 = skew * (1 - (y1 - y) / h); val sk2 = skew * (1 - (y2 - y) / h)
        drawLine(if (id in segs) on else off, Offset(x1 + sk1, y1), Offset(x2 + sk2, y2), strokeWidth = t, cap = StrokeCap.Round)
    }
    val m = y + h / 2
    seg('a', x + t, y, x + w - t, y)
    seg('b', x + w, y + t, x + w, m - t * 0.5f)
    seg('c', x + w, m + t * 0.5f, x + w, y + h - t)
    seg('d', x + t, y + h, x + w - t, y + h)
    seg('e', x, m + t * 0.5f, x, y + h - t)
    seg('f', x, y + t, x, m - t * 0.5f)
    seg('g', x + t, m, x + w - t, m)
}

/** LCD: eski tip yeşil sıvı kristal ekran, 7 segment rakamlar. */
@Composable
internal fun LcdGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    val bg = Color(0xFF9FB28C); val on = Color(0xFF16210F); val off = Color(0x1A16210F)
    val tm = rememberTextMeasurer()
    Canvas(modifier.fillMaxSize()) {
        val pad = size.minDimension * 0.04f
        drawRoundRect(Color(0xFF2A2F25), Offset.Zero, size, CornerRadius(size.minDimension * 0.08f))
        val inner = Size(size.width - pad * 2, size.height - pad * 2)
        drawRoundRect(Brush.verticalGradient(listOf(bg, Color(0xFF8DA27A))), Offset(pad, pad), inner, CornerRadius(size.minDimension * 0.05f))
        val txt = speed.roundToInt().coerceIn(0, 999).toString().padStart(3, ' ')
        val dh = inner.height * (if (compact) 0.62f else 0.5f)
        val dw = min(dh * 0.5f, inner.width * 0.2f)
        val gap = dw * 0.45f
        val total = dw * 3 + gap * 2
        val x0 = pad + (inner.width - total) / 2 - dw * 0.1f
        val y0 = pad + inner.height * (if (compact) 0.12f else 0.1f)
        for (i in 0 until 3) {
            sevenSeg('8', x0 + i * (dw + gap), y0, dw, dh, off, off)
            sevenSeg(txt[i], x0 + i * (dw + gap), y0, dw, dh, if (limit != null && speed > limit) Color(0xFF5A0D0D) else on, Color.Transparent)
        }
        val unit = tm.measure("KM/H", TextStyle(color = on, fontSize = (inner.height * 0.07f / density).coerceIn(9f, 16f).sp, fontWeight = FontWeight.Bold))
        drawText(unit, topLeft = Offset(pad + inner.width - unit.size.width - pad, y0 + dh - unit.size.height))
        if (!compact) {
            val n = 20
            val by = y0 + dh + inner.height * 0.12f
            val bw = (inner.width * 0.8f) / n
            val lit = ((speed / max).coerceIn(0f, 1f) * n).roundToInt()
            for (i in 0 until n) {
                val bh = inner.height * 0.04f + inner.height * 0.12f * i / n
                drawRect(if (i < lit) on else off, Offset(pad + inner.width * 0.1f + i * bw, by + inner.height * 0.16f - bh), Size(bw * 0.7f, bh))
            }
            if (maxSpeed > 0) {
                val mx = tm.measure("MAX ${maxSpeed.roundToInt()}", TextStyle(color = on, fontSize = (inner.height * 0.06f / density).coerceIn(9f, 14f).sp, fontWeight = FontWeight.Bold))
                drawText(mx, topLeft = Offset(pad * 2, pad * 1.5f))
            }
        }
    }
}

/** HUD şerit: savaş uçağı göstergesi gibi kayan ölçek. */
@Composable
internal fun TapeGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val hud = p.accent
    Canvas(modifier.fillMaxSize()) {
        val cy = size.height / 2
        val pxPerKmh = size.height / (if (compact) 40f else 60f)
        val x = size.width * 0.18f
        clipRect {
            var v = ((speed - 40) / 5).toInt() * 5
            while (v <= speed + 40) {
                if (v >= 0) {
                    val y = cy - (v - speed) * pxPerKmh
                    val major = v % 10 == 0
                    drawLine(hud.copy(alpha = 0.8f), Offset(x, y), Offset(x + size.width * (if (major) 0.1f else 0.05f), y), strokeWidth = 3f)
                    if (major && !compact) {
                        val lay = tm.measure(v.toString(), TextStyle(color = hud.copy(alpha = 0.75f), fontSize = 13.sp, fontFamily = p.digitFont, fontWeight = FontWeight.Bold))
                        drawText(lay, topLeft = Offset(x - lay.size.width - 8f, y - lay.size.height / 2f))
                    }
                }
                v += 5
            }
            limit?.let { l ->
                val y = cy - (l - speed) * pxPerKmh
                drawLine(p.danger, Offset(x - 6f, y), Offset(size.width * 0.95f, y), strokeWidth = 3f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
            }
        }
        drawLine(hud.copy(alpha = 0.5f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
        // merkez okuma kutusu
        val bw = size.width * 0.55f; val bh = size.height * (if (compact) 0.42f else 0.3f)
        val bx = x + size.width * 0.14f
        val path = Path().apply {
            moveTo(bx - size.width * 0.06f, cy); lineTo(bx, cy - bh / 2); lineTo(bx + bw, cy - bh / 2); lineTo(bx + bw, cy + bh / 2); lineTo(bx, cy + bh / 2); close()
        }
        drawPath(path, Color.Black.copy(alpha = 0.55f))
        drawPath(path, if (limit != null && speed > limit) p.danger else hud, style = Stroke(4f))
        val lay = tm.measure(speed.roundToInt().toString(), TextStyle(color = if (limit != null && speed > limit) p.danger else hud,
            fontSize = (bh * 0.72f / density).sp, fontFamily = p.digitFont, fontWeight = FontWeight.Bold))
        drawText(lay, topLeft = Offset(bx + (bw - lay.size.width) / 2, cy - lay.size.height / 2f))
        if (!compact) {
            val u = tm.measure("KM/SA", TextStyle(color = hud, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
            drawText(u, topLeft = Offset(bx + (bw - u.size.width) / 2, cy + bh / 2 + 6f))
            val heading = RideRepo.state.value.bearing
            val h = tm.measure("YÖN ${heading.roundToInt()}°", TextStyle(color = hud.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Bold))
            drawText(h, topLeft = Offset(bx + (bw - h.size.width) / 2, cy - bh / 2 - h.size.height - 6f))
        }
    }
}

/** Neon: çift halka, güçlü parlama. */
@Composable
internal fun NeonGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        val c1 = overColor(speed, limit, p.accent); val c2 = p.accent2
        Canvas(Modifier.size(side)) {
            val st = size.minDimension * 0.035f
            val r1 = size.minDimension / 2 - st * 3
            val r2 = r1 - st * 3.2f
            val start = 140f; val sweep = 260f
            val f = (speed / max).coerceIn(0f, 1f)
            fun arc(col: Color, r: Float, sw: Float, w: Float) {
                val tl = Offset(center.x - r, center.y - r); val sz = Size(r * 2, r * 2)
                drawArc(col.copy(alpha = 0.12f), start, sweep, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                for (k in 3 downTo 1) drawArc(col.copy(alpha = 0.07f * (4 - k)), start, sw, false, tl, sz, style = Stroke(w * (1 + k * 1.3f), cap = StrokeCap.Round))
                drawArc(col, start, sw, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                drawArc(Color.White.copy(alpha = 0.7f), start, sw, false, tl, sz, style = Stroke(w * 0.3f, cap = StrokeCap.Round))
            }
            arc(c1, r1, sweep * f, st)
            arc(c2, r2, sweep * (maxSpeed / max).coerceIn(0f, 1f), st * 0.6f)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val ns = (side.value * (if (compact) 0.3f else 0.26f)).sp
            Text(speed.roundToInt().toString(), fontSize = ns, lineHeight = ns, fontFamily = p.digitFont, fontWeight = FontWeight.Bold,
                style = TextStyle(color = Color.White, shadow = Shadow(c1, blurRadius = 28f)))
            Text(SPEED_UNIT.uppercase(), style = TextStyle(color = c1, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, shadow = Shadow(c1, blurRadius = 12f)))
        }
    }
}

/** Kronograf: saat kadranı + alt kadranlarda maks. hız ve yatış. */
@Composable
internal fun ChronoGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    val tm = rememberTextMeasurer()
    val s = RideRepo.state.collectAsState().value
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        val lbl = TextStyle(color = p.text, fontSize = (side.value * 0.055f).coerceIn(9f, 15f).sp, fontWeight = FontWeight.SemiBold, fontFamily = p.digitFont)
        Canvas(Modifier.size(side)) {
            val c = center; val R = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(p.surface2, p.bg), c, R), R, c)
            drawCircle(p.muted.copy(alpha = 0.6f), R * 0.97f, c, style = Stroke(R * 0.02f))
            val start = 120f; val sweep = 300f
            val step = if (max <= 160) 10 else 20
            val n = max / step
            for (i in 0..n * 5) {
                val a = start + sweep * i / (n * 5)
                val major = i % 10 == 0; val mid = i % 5 == 0
                drawLine(if (major) p.text else p.muted, pol(c, R * 0.92f, a), pol(c, R * (if (major) 0.8f else if (mid) 0.85f else 0.88f), a),
                    strokeWidth = R * (if (major) 0.018f else 0.008f))
                if (major && !compact) {
                    val lay = tm.measure((i / 5 * step).toString(), lbl)
                    val pos = pol(c, R * 0.7f, a)
                    drawText(lay, topLeft = Offset(pos.x - lay.size.width / 2f, pos.y - lay.size.height / 2f))
                }
            }
            fun sub(cx: Float, value: Float, vmax: Float, label: String, col: Color) {
                val sc = Offset(cx, c.y + R * 0.08f); val sr = R * 0.2f
                drawCircle(p.bg.copy(alpha = 0.7f), sr, sc)
                drawCircle(p.muted.copy(alpha = 0.5f), sr, sc, style = Stroke(R * 0.01f))
                for (k in 0..6) drawLine(p.muted, pol(sc, sr * 0.92f, 135f + 270f * k / 6), pol(sc, sr * 0.75f, 135f + 270f * k / 6), strokeWidth = R * 0.008f)
                drawLine(col, sc, pol(sc, sr * 0.85f, 135f + 270f * (value / vmax).coerceIn(0f, 1f)), strokeWidth = R * 0.018f, cap = StrokeCap.Round)
                drawCircle(col, R * 0.02f, sc)
                if (!compact) {
                    val lay = tm.measure(label, lbl.copy(fontSize = lbl.fontSize * 0.7f, color = p.muted))
                    drawText(lay, topLeft = Offset(sc.x - lay.size.width / 2f, sc.y + sr * 0.35f))
                }
            }
            sub(c.x - R * 0.32f, maxSpeed, max.toFloat(), "MAKS", p.accent2)
            sub(c.x + R * 0.32f, abs(s.leanDeg), 60f, "YATIŞ", p.warn)
            val na = start + sweep * (speed / max).coerceIn(0f, 1f)
            val col = if (limit != null && speed > limit) p.danger else p.accent
            rotate(na, c) {
                drawLine(col, Offset(c.x - R * 0.15f, c.y), Offset(c.x + R * 0.9f, c.y), strokeWidth = R * 0.022f, cap = StrokeCap.Round)
            }
            drawCircle(col, R * 0.045f, c)
            drawCircle(p.bg, R * 0.02f, c)
        }
        Text(speed.roundToInt().toString(), color = overColor(speed, limit, p.text), fontSize = (side.value * 0.13f).sp, fontWeight = FontWeight.Bold,
            fontFamily = p.digitFont, modifier = Modifier.offset(y = side * 0.3f))
    }
}

/** Yarış: üstte vites ışıkları, ortada dev rakam. */
@Composable
internal fun RaceGauge(speed: Float, max: Int, limit: Int?, modifier: Modifier, compact: Boolean, maxSpeed: Float) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier) {
        val ns = min(maxWidth.value * 0.34f, maxHeight.value * (if (compact) 0.45f else 0.48f)).sp
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
            Canvas(Modifier.fillMaxWidth(0.92f).height(if (compact) 14.dp else 24.dp)) {
                val n = 12
                val r = min(size.height / 2, size.width / n / 2 * 0.8f)
                val f = (speed / max).coerceIn(0f, 1f) * n
                val flash = f >= n - 0.5f && (System.currentTimeMillis() / 150) % 2 == 0L
                for (i in 0 until n) {
                    val cx = size.width * (i + 0.5f) / n
                    val col = when { i < 5 -> Color(0xFF00E676); i < 9 -> Color(0xFFFFD600); else -> Color(0xFFFF1744) }
                    val on = i < f && !flash
                    if (on) drawCircle(col.copy(alpha = 0.3f), r * 1.5f, Offset(cx, size.height / 2))
                    drawCircle(if (on) col else p.track, r, Offset(cx, size.height / 2))
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(speed.roundToInt().toString(), color = overColor(speed, limit, p.text), fontSize = ns, lineHeight = ns, fontWeight = FontWeight.Black, fontFamily = p.digitFont)
                Text(" " + SPEED_UNIT.uppercase(), color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
            }
            if (!compact) Row(Modifier.fillMaxWidth(0.92f), horizontalArrangement = Arrangement.SpaceBetween) {
                val s = RideRepo.state.collectAsState().value
                Text("MAKS ${maxSpeed.roundToInt()}", color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("YATIŞ ${abs(s.leanDeg).roundToInt()}°", color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("G ${"%.1f".format(kotlin.math.hypot(s.gLat, s.gLong))}", color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Tüm gösterge stillerini canlı önizlemeyle gösteren seçici. */
@Composable
fun GaugePicker(selected: com.motoplay.app.data.GaugeStyle, demoSpeed: Float = 87f, onSelect: (com.motoplay.app.data.GaugeStyle) -> Unit) {
    val p = LocalPalette.current
    com.motoplay.app.ui.components.FlowRowCompat(spacing = 10.dp) {
        com.motoplay.app.data.GaugeStyle.entries.forEach { g ->
            val on = g == selected
            Column(
                Modifier.width(168.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .background(p.surface)
                    .border(if (on) 2.5.dp else 1.dp, if (on) p.accent else p.stroke, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .clickable { onSelect(g) }.padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) {
                    SpeedGauge(demoSpeed, 220, g, 90, Modifier.fillMaxSize(), compact = false, maxSpeed = 142f)
                }
                Spacer(Modifier.height(6.dp))
                Text(g.label, color = if (on) p.accent else p.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
