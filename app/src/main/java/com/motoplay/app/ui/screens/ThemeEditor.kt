package com.motoplay.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.CustomTheme
import com.motoplay.app.data.GaugeStyle
import com.motoplay.app.data.Store
import com.motoplay.app.data.WidgetType
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.ui.theme.MotoTheme
import com.motoplay.app.ui.theme.Palettes
import com.motoplay.app.ui.theme.toArgbLong
import com.motoplay.app.ui.widgets.WidgetContent
import com.motoplay.app.util.toast
import kotlin.math.roundToInt

private fun hex(c: Long) = "#%06X".format(c and 0xFFFFFF)

private val darkBase = CustomTheme()
private val lightBase = Palettes.toCustom(Palettes.light, "Temam").copy(name = "")

/** Sıfırdan tema oluşturma / düzenleme. */
@Composable
fun ThemeEditorScreen(id: String?) {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    val existing = remember(id) { st.customThemes.firstOrNull { it.id == id } }
    var t by remember(id) { mutableStateOf(existing ?: Palettes.toCustom(Palettes.byId(st.themeId), "Temam ${st.customThemes.size + 1}")) }
    var picking by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp

    val slots: List<Triple<String, String, Long>> = listOf(
        Triple("bg", "Arka plan", t.bg), Triple("surface", "Kart (alt)", t.surface), Triple("surface2", "Kart (üst)", t.surface2),
        Triple("accent", "Vurgu rengi", t.accent), Triple("accent2", "İkinci vurgu", t.accent2), Triple("text", "Yazı", t.text),
        Triple("muted", "Soluk yazı", t.muted), Triple("track", "Gösterge zemini", t.track), Triple("danger", "Tehlike", t.danger),
        Triple("good", "Olumlu", t.good), Triple("warn", "Uyarı", t.warn),
    )
    fun setSlot(k: String, v: Long) {
        t = when (k) {
            "bg" -> t.copy(bg = v); "surface" -> t.copy(surface = v); "surface2" -> t.copy(surface2 = v); "accent" -> t.copy(accent = v)
            "accent2" -> t.copy(accent2 = v); "text" -> t.copy(text = v); "muted" -> t.copy(muted = v); "track" -> t.copy(track = v)
            "danger" -> t.copy(danger = v); "good" -> t.copy(good = v); else -> t.copy(warn = v)
        }
    }

    val preview: @Composable (Modifier) -> Unit = { m ->
        val pal = Palettes.fromCustom(t)
        MotoTheme(pal, runCatching { GaugeStyle.valueOf(t.gauge) }.getOrDefault(GaugeStyle.ANALOG)) {
            Box(m.clip(RoundedCornerShape(24.dp)).background(pal.bg).border(1.dp, p.stroke, RoundedCornerShape(24.dp)).padding(10.dp)) {
                if (pal.carbon) CarbonBackground(Modifier.matchParentSize())
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WidgetContent(WidgetType.SPEED, 2, 2, true, Modifier.weight(1.1f).fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WidgetContent(WidgetType.MUSIC, 2, 1, true, Modifier.weight(1f).fillMaxWidth())
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WidgetContent(WidgetType.CLOCK, 1, 1, true, Modifier.weight(1f).fillMaxHeight())
                            WidgetContent(WidgetType.SOS, 1, 1, true, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
                Box(Modifier.matchParentSize().clickable(enabled = false) {})
            }
        }
    }

    val controls: @Composable ColumnScope.() -> Unit = {
        MotoTextField(t.name, { t = t.copy(name = it) }, "Tema adı")
        SettingsGroup("Başlangıç") {
            ChoiceRow("Taban", listOf(false, true), t.isLight, { if (it) "Açık" else "Koyu" }) { light ->
                t = (if (light) lightBase else darkBase).copy(id = t.id, name = t.name, accent = t.accent, radius = t.radius, digitFont = t.digitFont, gauge = t.gauge)
            }
            Column(Modifier.fillMaxWidth().background(p.surface).padding(14.dp)) {
                Text("Hazır temadan kopyala", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Palettes.all.forEach { pr ->
                        Box(Modifier.size(width = 64.dp, height = 44.dp).clip(RoundedCornerShape(12.dp)).background(pr.bg).border(1.dp, p.stroke, RoundedCornerShape(12.dp))
                            .clickable { t = Palettes.toCustom(pr, t.name).copy(id = t.id) }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(width = 36.dp, height = 12.dp).clip(RoundedCornerShape(6.dp)).background(pr.accent))
                        }
                    }
                }
            }
        }
        SettingsGroup("Renkler", footer = "Bir renge dokunarak değiştir.") {
            slots.forEach { (k, label, v) ->
                SettingRow(label, hex(v), onClick = { picking = k }) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(v)).border(2.dp, p.stroke, RoundedCornerShape(12.dp)))
                }
            }
        }
        SettingsGroup("Stil") {
            SwitchRow("Parlama efekti", "Gösterge ve çubuklarda neon ışıma", t.glow, Icons.Filled.AutoAwesome) { t = t.copy(glow = it) }
            SwitchRow("Karbon fiber zemin", null, t.carbon, Icons.Filled.Texture) { t = t.copy(carbon = it) }
            ChoiceRow("Rakam yazı tipi", listOf(0, 1, 2, 3), t.digitFont, { when (it) { 1 -> "Klasik"; 2 -> "Mono"; 3 -> "Modern"; else -> "Yarış" } }) { t = t.copy(digitFont = it) }
            ChoiceRow("Gösterge stili", GaugeStyle.entries.map { it.name }, t.gauge, { GaugeStyle.valueOf(it).label }) { t = t.copy(gauge = it) }
            SliderRow("Kart köşe yuvarlaklığı", t.radius.toFloat(), 6f..40f, 0, { "${it.roundToInt()} dp" }) { t = t.copy(radius = it.roundToInt()) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (existing != null) BigButton("Sil", Icons.Filled.Delete, Modifier.weight(1f), color = p.danger, filled = false) { confirmDelete = true }
            BigButton("Kaydet ve uygula", Icons.Filled.Check, Modifier.weight(2f)) {
                val name = t.name.ifBlank { "Temam" }
                val saved = t.copy(name = name)
                Store.updateSettings { s ->
                    val list = if (s.customThemes.any { it.id == saved.id }) s.customThemes.map { if (it.id == saved.id) saved else it } else s.customThemes + saved
                    s.copy(customThemes = list, themeId = saved.id, accentArgb = 0L, gaugeStyle = runCatching { GaugeStyle.valueOf(saved.gauge) }.getOrDefault(s.gaugeStyle))
                }
                ctx.toast("\"$name\" uygulandı")
                a.back()
            }
        }
    }

    ScreenScaffold(if (existing != null) "Temayı düzenle" else "Yeni tema", onBack = a.back, scroll = false, maxWidth = 1300.dp) {
        if (landscape) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            preview(Modifier.weight(1.1f).fillMaxHeight().padding(bottom = 12.dp))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScrollCompat(), verticalArrangement = Arrangement.spacedBy(12.dp)) { controls(); Spacer(Modifier.height(30.dp)) }
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            preview(Modifier.fillMaxWidth().height(260.dp))
            Column(Modifier.weight(1f).verticalScrollCompat(), verticalArrangement = Arrangement.spacedBy(12.dp)) { controls(); Spacer(Modifier.height(30.dp)) }
        }
    }

    picking?.let { k ->
        val cur = slots.first { it.first == k }
        ColorPickerDialog(cur.second, Color(cur.third), onDismiss = { picking = null }) { c -> setSlot(k, c.toArgbLong()); picking = null }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("\"${t.name}\" silinsin mi?") },
        confirmButton = {
            TextButton(onClick = {
                Store.updateSettings { s -> s.copy(customThemes = s.customThemes.filter { it.id != t.id }, themeId = if (s.themeId == t.id) "sport" else s.themeId) }
                confirmDelete = false; a.back()
            }) { Text("Sil", color = p.danger) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") } })
}

@Composable
private fun Modifier.verticalScrollCompat(): Modifier = this.then(Modifier.verticalScroll(rememberScrollState()))

/** HSV renk seçici: doygunluk/parlaklık kutusu + ton çubuğu + HEX girişi + hazır renkler. */
@Composable
fun ColorPickerDialog(title: String, initial: Color, onDismiss: () -> Unit, onPick: (Color) -> Unit) {
    val p = LocalPalette.current
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    val color = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
    var hexText by remember { mutableStateOf(hex(color.toArgbLong())) }
    LaunchedEffect(h, s, v) { hexText = hex(color.toArgbLong()) }
    com.motoplay.app.ui.Dialog(onDismiss) {
        Column(Modifier.fillMaxWidth().widthIn(max = 520.dp).clip(RoundedCornerShape(26.dp)).background(p.bg).border(1.dp, p.stroke, RoundedCornerShape(26.dp))
            .verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Box(Modifier.size(width = 70.dp, height = 40.dp).clip(RoundedCornerShape(12.dp)).background(color).border(2.dp, p.stroke, RoundedCornerShape(12.dp)))
            }
            // Doygunluk / parlaklık
            val hueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, 1f, 1f)))
            Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp))) {
                Canvas(Modifier.fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { o -> s = (o.x / size.width).coerceIn(0f, 1f); v = 1f - (o.y / size.height).coerceIn(0f, 1f) } }
                    .pointerInput(Unit) { detectDragGestures { ch, _ -> ch.consume(); s = (ch.position.x / size.width).coerceIn(0f, 1f); v = 1f - (ch.position.y / size.height).coerceIn(0f, 1f) } }
                ) {
                    drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    val c = Offset(s * size.width, (1f - v) * size.height)
                    drawCircle(Color.White, 12.dp.toPx(), c, style = Stroke(3.dp.toPx()))
                    drawCircle(Color.Black.copy(alpha = 0.5f), 14.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                }
            }
            // Ton
            Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(17.dp))) {
                Canvas(Modifier.fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { o -> h = (o.x / size.width * 360f).coerceIn(0f, 359.9f) } }
                    .pointerInput(Unit) { detectDragGestures { ch, _ -> ch.consume(); h = (ch.position.x / size.width * 360f).coerceIn(0f, 359.9f) } }
                ) {
                    drawRect(Brush.horizontalGradient((0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f % 360f, 1f, 1f))) }))
                    val x = h / 360f * size.width
                    drawCircle(Color.White, size.height / 2 - 2.dp.toPx(), Offset(x, size.height / 2), style = Stroke(3.dp.toPx()))
                }
            }
            MotoTextField(hexText, { txt ->
                hexText = txt
                runCatching { android.graphics.Color.parseColor(if (txt.startsWith("#")) txt else "#$txt") }.getOrNull()?.let { argb ->
                    val f = FloatArray(3); android.graphics.Color.colorToHSV(argb, f); h = f[0]; s = f[1]; v = f[2]
                }
            }, "HEX (#RRGGBB)")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (Palettes.accents + listOf(0xFF000000, 0xFF0E1012, 0xFF1A1D21, 0xFF2A2E33, 0xFF8E949C, 0xFFF4F5F7)).forEach { c ->
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color(c)).border(1.dp, p.stroke, CircleShape).clickable {
                        val f = FloatArray(3); android.graphics.Color.colorToHSV(c.toInt(), f); h = f[0]; s = f[1]; v = f[2]
                    })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Vazgeç", null, Modifier.weight(1f), filled = false, height = 52.dp) { onDismiss() }
                BigButton("Seç", Icons.Filled.Check, Modifier.weight(1f), height = 52.dp) { onPick(color) }
            }
        }
    }
}
