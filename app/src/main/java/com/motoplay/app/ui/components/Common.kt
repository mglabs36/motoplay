package com.motoplay.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.Store
import com.motoplay.app.ui.theme.LocalPalette

/** Dokunsal geri bildirim (ayarlardan kapatılabilir). */
@Composable
fun rememberHaptic(): () -> Unit {
    val view = LocalView.current
    return remember(view) { { if (Store.settings.value.haptics) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) } }
}

/** Basılınca hafifçe küçülen tıklanabilir alan. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, haptic: Boolean = true, onClick: () -> Unit): Modifier {
    if (!enabled) return this
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = 900f), label = "press")
    val h = rememberHaptic()
    return this.scale(sc).clickable(interactionSource = src, indication = null) { if (haptic) h(); onClick() }
}

val CardShape = RoundedCornerShape(26.dp)

/** Panel kartlarının ortak zemini. */
@Composable
fun MotoCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, highlight: Color? = null, padding: Dp = 14.dp, content: @Composable BoxScope.() -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier
            .then(if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier)
            .then(if (highlight != null && !p.isLight) Modifier.drawBehind {
                drawRoundRect(highlight.copy(alpha = 0.18f), topLeft = Offset(-6f, -6f), size = Size(size.width + 12f, size.height + 12f), cornerRadius = CornerRadius(34.dp.toPx()))
            } else Modifier)
            .clip(RoundedCornerShape(p.radius.dp))
            .background(Brush.verticalGradient(listOf(p.surface2, p.surface)))
            .border(BorderStroke(if (highlight != null) 2.dp else 1.dp, highlight ?: p.stroke), RoundedCornerShape(p.radius.dp))
            .drawBehind {
                // üst kenarda ince parlama
                drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = if (p.isLight) 0.6f else 0.08f), Color.Transparent)),
                    Offset(size.width * 0.1f, 1.5f), Offset(size.width * 0.9f, 1.5f), strokeWidth = 2f)
            }
            .padding(padding),
        content = content
    )
}

@Composable
fun CardLabel(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, color: Color? = null) {
    val p = LocalPalette.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = color ?: p.accent, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text.uppercase(), color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * 3 boyutlu tuş: altta koyu "yan yüz", üstte parlak yüz. Basınca yüz aşağı iner,
 * hafif küçülür ve parlar; bırakınca yaylanarak geri çıkar.
 */
@Composable
fun Key3D(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(18.dp),
    face: Brush,
    side: Color,
    border: Color = Color.Transparent,
    depth: Dp = 5.dp,
    fill: Boolean = false,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 900f), label = "k3d")
    val h = rememberHaptic()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val depthPx = with(density) { depth.toPx() }
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    Box(
        modifier
            .clickable(interactionSource = src, indication = null) { h(); onClick() }
            .drawBehind {
                val faceSize = Size(size.width, size.height - depthPx)
                val outline = shape.createOutline(faceSize, dir, this)
                // gölge + yan yüz
                translate(0f, depthPx + 2f) { drawOutline(outline, Color.Black.copy(alpha = 0.30f)) }
                translate(0f, depthPx) { drawOutline(outline, side) }
                // üst yüz
                translate(0f, depthPx * 0.8f * press) {
                    drawOutline(outline, face)
                    drawOutline(outline, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent), endY = faceSize.height * 0.5f))
                    if (press > 0.01f) drawOutline(outline, Color.White.copy(alpha = 0.10f * press))
                    if (border != Color.Transparent) drawOutline(outline, border, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
            }
            .padding(bottom = depth),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.then(if (fill) Modifier.fillMaxSize() else Modifier).graphicsLayer { translationY = depthPx * 0.8f * press },
            contentAlignment = Alignment.Center, content = content,
        )
    }
}

private fun onColor(c: Color) = if (c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f > 0.6f) Color.Black else Color.White

/** Eldivenle basılabilecek büyük 3D buton. */
@Composable
fun BigButton(
    text: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    color: Color? = null,
    filled: Boolean = true,
    height: Dp = 60.dp,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    val c = color ?: p.accent
    val content = if (filled) onColor(c) else c
    Key3D(
        modifier.heightIn(min = height),
        face = if (filled) Brush.verticalGradient(listOf(lerpColor(c, Color.White, 0.12f), c)) else Brush.verticalGradient(listOf(p.surface2, p.surface)),
        side = if (filled) lerpColor(c, Color.Black, 0.5f) else lerpColor(p.surface, Color.Black, 0.5f),
        border = if (filled) Color.Transparent else c.copy(alpha = 0.55f),
        depth = 5.dp, onClick = onClick,
    ) {
        Row(Modifier.heightIn(min = height - 5.dp).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) { Icon(icon, null, tint = content, modifier = Modifier.size(24.dp)); if (text.isNotEmpty()) Spacer(Modifier.width(10.dp)) }
            if (text.isNotEmpty()) Text(text, color = content, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

fun lerpColor(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha
)

@Composable
fun RoundIconButton(icon: ImageVector, size: Dp = 64.dp, filled: Boolean = false, tint: Color? = null, desc: String? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    val c = tint ?: p.accent
    val depth = (size.value * 0.07f).coerceIn(3f, 6f).dp
    Key3D(
        Modifier.size(size), shape = CircleShape,
        face = if (filled) Brush.verticalGradient(listOf(lerpColor(c, Color.White, 0.15f), c)) else Brush.verticalGradient(listOf(lerpColor(p.surface2, Color.White, 0.04f), p.surface)),
        side = if (filled) lerpColor(c, Color.Black, 0.5f) else lerpColor(p.surface, Color.Black, 0.55f),
        border = if (filled) Color.Transparent else p.stroke,
        depth = depth, fill = true, onClick = onClick,
    ) {
        Icon(icon, desc, tint = if (filled) onColor(c) else (tint ?: p.text), modifier = Modifier.size(size * 0.44f))
    }
}

/** Uygulama içi tam ekran sayfaların ortak iskeleti. */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    scroll: Boolean = true,
    maxWidth: Dp = 880.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, size = 52.dp, desc = "Geri", onClick = onBack)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = p.text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, color = p.muted, fontSize = 14.sp, maxLines = 1)
            }
            actions()
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val m = Modifier.widthIn(max = maxWidth).fillMaxSize().padding(horizontal = 16.dp)
            Column(if (scroll) m.verticalScroll(rememberScrollState()) else m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Spacer(Modifier.height(2.dp))
                content()
                if (scroll) Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    val p = LocalPalette.current
    Text(text.uppercase(), color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, modifier = Modifier.padding(start = 6.dp, top = 12.dp))
}

private val LocalInGroup = staticCompositionLocalOf { false }

/** iOS tarzı gruplanmış liste: satırlar arasında ince ayraç. */
@Composable
fun SettingsGroup(title: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column {
        if (title != null) { SectionTitle(title); Spacer(Modifier.height(6.dp)) }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.stroke).border(1.dp, p.stroke, RoundedCornerShape(20.dp)),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            CompositionLocalProvider(LocalInGroup provides true) { content() }
        }
        if (footer != null) Text(footer, color = p.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp))
    }
}

@Composable
private fun rowModifier(onClick: (() -> Unit)?): Modifier {
    val p = LocalPalette.current
    val inGroup = LocalInGroup.current
    return Modifier.fillMaxWidth()
        .then(if (inGroup) Modifier else Modifier.clip(RoundedCornerShape(18.dp)))
        .background(p.surface)
        .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
}

@Composable
fun IconTile(icon: ImageVector, color: Color? = null, size: Dp = 36.dp) {
    val p = LocalPalette.current
    val c = color ?: p.accent
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = c, modifier = Modifier.size(size * 0.58f))
    }
}

@Composable
fun SettingRow(title: String, subtitle: String? = null, icon: ImageVector? = null, iconColor: Color? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    val p = LocalPalette.current
    Row(rowModifier(onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { IconTile(icon, iconColor); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, color = p.muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    SettingRow(title, subtitle, icon, onClick = { onChange(!checked) }) {
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = p.accent, checkedThumbColor = p.onAccentSafe(), uncheckedTrackColor = p.track,
                uncheckedThumbColor = p.muted, uncheckedBorderColor = p.track,
            )
        )
    }
}

private fun com.motoplay.app.ui.theme.MotoPalette.onAccentSafe() = onAccent

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, label: (Float) -> String, onChange: (Float) -> Unit) {
    val p = LocalPalette.current
    Column(rowModifier(null).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row { Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text(label(value), color = p.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps,
            colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent, inactiveTrackColor = p.track))
    }
}

@Composable
fun <T> ChoiceRow(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val p = LocalPalette.current
    Column(rowModifier(null).padding(14.dp)) {
        Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        FlowRowCompat(spacing = 8.dp) {
            options.forEach { o ->
                val sel = o == selected
                Box(
                    Modifier.pressable { onSelect(o) }.clip(RoundedCornerShape(14.dp))
                        .background(if (sel) p.accent else p.surface2)
                        .border(1.dp, if (sel) p.accent else p.stroke, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 11.dp)
                ) {
                    Text(label(o), color = if (sel) p.onAccent else p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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
    val p = LocalPalette.current
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
        modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.accent, unfocusedBorderColor = p.track, focusedLabelColor = p.accent, unfocusedLabelColor = p.muted,
            focusedContainerColor = p.surface, unfocusedContainerColor = p.surface, cursorColor = p.accent,
            focusedTextColor = p.text, unfocusedTextColor = p.text,
        ),
    )
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, unit: String = "", icon: ImageVector? = null) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(p.surface2, p.surface))).border(1.dp, p.stroke, RoundedCornerShape(18.dp)).padding(14.dp)) {
        CardLabel(label, icon)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = p.text, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, maxLines = 1)
            if (unit.isNotEmpty()) Text(" $unit", color = p.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 5.dp), maxLines = 1)
        }
    }
}

/** Karbon fiber tema arka planı. */
@Composable
fun CarbonBackground(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Canvas(modifier) {
        drawRect(p.bg)
        val cell = 10f
        var y = 0f; var row = 0
        while (y < size.height) {
            var x = if (row % 2 == 0) 0f else cell
            while (x < size.width) {
                drawRect(Color.White.copy(alpha = 0.025f), Offset(x, y), Size(cell, cell / 2))
                drawRect(Color.Black.copy(alpha = 0.25f), Offset(x, y + cell / 2), Size(cell, cell / 2))
                x += cell * 2
            }
            y += cell; row++
        }
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)), center = center, radius = size.maxDimension * 0.75f))
    }
}

@Composable
fun EmptyHint(text: String, icon: ImageVector? = null) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null) { Icon(icon, null, tint = p.muted.copy(alpha = 0.6f), modifier = Modifier.size(44.dp)); Spacer(Modifier.height(8.dp)) }
        Text(text, color = p.muted, fontSize = 15.sp)
    }
}

/** Küçük etiket / rozet. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, icon: ImageVector? = null, filled: Boolean = false) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(if (filled) color else color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, tint = if (filled) Color.White else color, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, color = if (filled) Color.White else color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
