package com.motoplay.app.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.ride.NavGuide
import com.motoplay.app.ride.NavText
import com.motoplay.app.ui.components.lerpColor
import com.motoplay.app.ui.theme.LocalPalette
import kotlin.math.cos
import kotlin.math.sin

/** Manevra oku: düz, hafif/normal/keskin dönüş, U dönüşü, dönel kavşak, varış. */
@Composable
fun ManeuverArrow(type: String, modifier: String?, exit: Int?, size: Dp, color: Color = Color.White) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.11f
        val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (type == "arrive") {
            // bayrak
            drawLine(color, Offset(w * 0.32f, w * 0.12f), Offset(w * 0.32f, w * 0.9f), strokeWidth = sw, cap = StrokeCap.Round)
            val flag = Path().apply {
                moveTo(w * 0.32f, w * 0.14f); lineTo(w * 0.78f, w * 0.28f); lineTo(w * 0.32f, w * 0.46f); close()
            }
            drawPath(flag, color)
            return@Canvas
        }
        val roundabout = type.contains("roundabout") || type.contains("rotary")
        val ang = NavText.angle(type, modifier)
        val base = Offset(w * 0.5f, w * 0.92f)
        val mid = Offset(w * 0.5f, w * 0.52f)
        if (roundabout) {
            val r = w * 0.17f
            drawCircle(color, r, mid, style = Stroke(sw * 0.8f))
            drawLine(color, base, Offset(mid.x, mid.y + r), strokeWidth = sw, cap = StrokeCap.Round)
            val a = Math.toRadians((ang - 90).toDouble()).let { if (ang == 0f) Math.toRadians(-90.0) else it }
            val start = Offset(mid.x + (cos(a) * r).toFloat(), mid.y + (sin(a) * r).toFloat())
            val end = Offset(mid.x + (cos(a) * w * 0.4f).toFloat(), mid.y + (sin(a) * w * 0.4f).toFloat())
            drawLine(color, start, end, strokeWidth = sw, cap = StrokeCap.Round)
            arrowHead(end, a, w, color)
            return@Canvas
        }
        if (modifier == "uturn") {
            val p = Path().apply {
                moveTo(w * 0.66f, w * 0.9f); lineTo(w * 0.66f, w * 0.38f)
                cubicTo(w * 0.66f, w * 0.12f, w * 0.3f, w * 0.12f, w * 0.3f, w * 0.38f)
                lineTo(w * 0.3f, w * 0.62f)
            }
            drawPath(p, color, style = stroke)
            arrowHead(Offset(w * 0.3f, w * 0.7f), Math.toRadians(90.0), w, color)
            return@Canvas
        }
        val a = Math.toRadians((ang - 90).toDouble())
        val len = w * (if (ang == 0f) 0.42f else 0.34f)
        val end = Offset(mid.x + (cos(a) * len).toFloat(), mid.y + (sin(a) * len).toFloat())
        val p = Path().apply { moveTo(base.x, base.y); lineTo(mid.x, mid.y); lineTo(end.x, end.y) }
        drawPath(p, color, style = stroke)
        arrowHead(end, a, w, color)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.arrowHead(tip: Offset, a: Double, w: Float, color: Color) {
    val l = w * 0.2f
    val left = Offset(tip.x - (cos(a - 0.6) * l).toFloat(), tip.y - (sin(a - 0.6) * l).toFloat())
    val right = Offset(tip.x - (cos(a + 0.6) * l).toFloat(), tip.y - (sin(a + 0.6) * l).toFloat())
    val tipFar = Offset(tip.x + (cos(a) * w * 0.06f).toFloat(), tip.y + (sin(a) * w * 0.06f).toFloat())
    drawPath(Path().apply { moveTo(tipFar.x, tipFar.y); lineTo(left.x, left.y); lineTo(right.x, right.y); close() }, color)
}

/** Sıradaki dönüş bilgisi (harita kartı ve sürüş ekranı için). */
@Composable
fun NavBanner(g: NavGuide, modifier: Modifier = Modifier, big: Boolean = false) {
    val p = LocalPalette.current
    val bg = if (g.offRoute) Brush.verticalGradient(listOf(Color(0xFFB26A00), Color(0xFF7A4800)))
    else Brush.verticalGradient(listOf(lerpColor(Color(0xFF1E8E3E), Color.White, 0.05f), Color(0xFF15692D)))
    Row(
        modifier.clip(RoundedCornerShape(if (big) 26.dp else 18.dp)).background(bg).border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(if (big) 26.dp else 18.dp))
            .padding(horizontal = if (big) 18.dp else 12.dp, vertical = if (big) 14.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ManeuverArrow(g.type, g.modifier, g.exit, if (big) 84.dp else 46.dp)
        Spacer(Modifier.width(if (big) 16.dp else 10.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(if (g.offRoute) "Rotadan çıktın" else NavText.distText(g.distToStepM), color = Color.White,
                fontSize = if (big) 44.sp else 26.sp, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, lineHeight = if (big) 46.sp else 28.sp)
            Text(g.instruction, color = Color.White, fontSize = if (big) 20.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (g.street.isNotBlank()) Text(g.street, color = Color.White.copy(alpha = 0.8f), fontSize = if (big) 16.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
