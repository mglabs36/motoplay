package com.motoplay.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.ui.theme.LocalPalette

/** Panel kartlarının ortak zemini. */
@Composable
fun MotoCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, highlight: Color? = null, content: @Composable BoxScope.() -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(p.surface2, p.surface)))
            .border(BorderStroke(if (highlight != null) 2.dp else 1.dp, highlight ?: p.track.copy(alpha = 0.7f)), shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(12.dp),
        content = content
    )
}

@Composable
fun CardLabel(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = p.accent, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text.uppercase(), color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, maxLines = 1)
    }
}

/** Eldivenle basılabilecek büyük buton. */
@Composable
fun BigButton(
    text: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    color: Color? = null,
    filled: Boolean = true,
    height: Dp = 64.dp,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    val c = color ?: p.accent
    val content = if (filled) (if (c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f > 0.6f) Color.Black else Color.White) else c
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = height),
        shape = RoundedCornerShape(18.dp),
        color = if (filled) c else Color.Transparent,
        border = if (filled) null else BorderStroke(2.dp, c),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) { Icon(icon, null, tint = content, modifier = Modifier.size(26.dp)); if (text.isNotEmpty()) Spacer(Modifier.width(10.dp)) }
            if (text.isNotEmpty()) Text(text, color = content, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun RoundIconButton(icon: ImageVector, size: Dp = 64.dp, filled: Boolean = false, tint: Color? = null, desc: String? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Surface(onClick = onClick, shape = CircleShape, color = if (filled) (tint ?: p.accent) else p.surface2, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, desc, tint = if (filled) Color.White else (tint ?: p.text), modifier = Modifier.size(size * 0.48f))
        }
    }
}

/** Uygulama içi tam ekran sayfaların ortak iskeleti. */
@Composable
fun ScreenScaffold(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, size = 56.dp, desc = "Geri", onClick = onBack)
            Spacer(Modifier.width(14.dp))
            Text(title, color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            actions()
        }
        val m = Modifier.fillMaxSize().padding(horizontal = 16.dp)
        Column(if (scroll) m.verticalScroll(rememberScrollState()) else m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
            if (scroll) Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    val p = LocalPalette.current
    Text(text, color = p.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 10.dp))
}

@Composable
fun SettingRow(title: String, subtitle: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, tint = p.accent, modifier = Modifier.size(26.dp)); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, color = p.muted, fontSize = 13.sp)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    SettingRow(title, subtitle, icon, onClick = { onChange(!checked) }) {
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, label: (Float) -> String, onChange: (Float) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row { Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text(label(value), color = p.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

@Composable
fun <T> ChoiceRow(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).padding(12.dp)) {
        Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        FlowRowCompat(spacing = 8.dp) {
            options.forEach { o ->
                val sel = o == selected
                Surface(
                    onClick = { onSelect(o) }, shape = RoundedCornerShape(14.dp),
                    color = if (sel) p.accent else p.surface2,
                ) {
                    Text(label(o), color = if (sel) (if (p.accent.red * 0.299f + p.accent.green * 0.587f + p.accent.blue * 0.114f > 0.6f) Color.Black else Color.White) else p.text,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Basit akış düzeni (satır dolunca alta geçer). */
@Composable
fun FlowRowCompat(modifier: Modifier = Modifier, spacing: Dp = 8.dp, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, modifier) { measurables, constraints ->
        val sp = spacing.roundToPx()
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val positions = ArrayList<Pair<Int, Int>>()
        var x = 0; var y = 0; var rowH = 0
        placeables.forEach { pl ->
            if (x > 0 && x + pl.width > constraints.maxWidth) { x = 0; y += rowH + sp; rowH = 0 }
            positions.add(x to y); x += pl.width + sp; rowH = maxOf(rowH, pl.height)
        }
        val h = if (placeables.isEmpty()) 0 else y + rowH
        layout(constraints.maxWidth, h) { placeables.forEachIndexed { i, pl -> pl.place(positions[i].first, positions[i].second) } }
    }
}

@Composable
fun MotoTextField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, number: Boolean = false, singleLine: Boolean = true) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
    )
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, unit: String = "") {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(p.surface).padding(14.dp)) {
        Text(label, color = p.muted, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = p.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (unit.isNotEmpty()) Text(" $unit", color = p.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}

/** Karbon fiber tema arka planı. */
@Composable
fun CarbonBackground(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Canvas(modifier) {
        drawRect(p.bg)
        val step = 14f
        var i = -size.height
        val c1 = Color.White.copy(alpha = 0.035f)
        while (i < size.width) {
            drawLine(c1, Offset(i, 0f), Offset(i + size.height, size.height), strokeWidth = 5f)
            i += step
        }
        var j = 0f
        val c2 = Color.Black.copy(alpha = 0.25f)
        while (j < size.width + size.height) {
            drawLine(c2, Offset(j, 0f), Offset(j - size.height, size.height), strokeWidth = 3f)
            j += step * 2
        }
    }
}

@Composable
fun EmptyHint(text: String) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
        Text(text, color = p.muted, fontSize = 16.sp)
    }
}
