package com.motoplay.app.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.motoplay.app.data.*
import com.motoplay.app.data.Transition
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.ui.widgets.WidgetContent
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

fun pageIcon(i: PageIcon): ImageVector = when (i) {
    PageIcon.DASH -> Icons.Filled.Speed
    PageIcon.MAP -> Icons.Filled.Map
    PageIcon.MUSIC -> Icons.Filled.MusicNote
    PageIcon.STATS -> Icons.Filled.Apps
    PageIcon.RACE -> Icons.Filled.SportsMotorsports
    PageIcon.STAR -> Icons.Filled.Star
}

data class Placed(val x: Int, val y: Int, val w: Int, val h: Int)

/** Kartları ızgaraya yerleştirir (ilk boş yere sığdır). Sığmayanlar null döner. */
fun pack(items: List<WidgetItem>, cols: Int, rows: Int): List<Placed?> {
    val grid = Array(rows) { BooleanArray(cols) }
    return items.map { it ->
        val w = it.w.coerceIn(1, cols); val h = it.h.coerceIn(1, rows)
        var res: Placed? = null
        loop@ for (y in 0..rows - h) for (x in 0..cols - w) {
            var ok = true
            for (yy in y until y + h) for (xx in x until x + w) if (grid[yy][xx]) ok = false
            if (ok) {
                for (yy in y until y + h) for (xx in x until x + w) grid[yy][xx] = true
                res = Placed(x, y, w, h); break@loop
            }
        }
        res
    }
}

/** Alt öğeler tıklanabilir olsa bile uzun basmayı yakalar (düzenleme moduna geçmek için). */
fun Modifier.longPressAnywhere(enabled: Boolean, onLong: () -> Unit): Modifier = if (!enabled) this else pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val res = withTimeoutOrNull(650L) {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) break
                if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            }
            true
        }
        if (res == null) {
            onLong()
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                ev.changes.forEach { it.consume() }
                if (ev.changes.none { it.pressed }) break
            }
        }
    }
}

@Composable
fun DashboardScreen(pagerState: PagerState, editing: Boolean, setEditing: (Boolean) -> Unit) {
    val st by Store.settings.collectAsState()
    val profiles by Store.profiles.collectAsState()
    val profile = profiles.firstOrNull { it.id == st.activeProfileId } ?: profiles.first()
    val pages = profile.pages
    val p = LocalPalette.current
    val actions = LocalActions.current
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    val cols = if (landscape) 4 else 2
    val rows = if (landscape) 2 else 4
    val scope = rememberCoroutineScope()
    var showGallery by remember { mutableStateOf(false) }
    var showPageSettings by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Background(st)
        val dockContent: @Composable () -> Unit = { Dock(landscape, pages, pagerState, st.indicator != IndicatorStyle.DOTS) }
        val pagerBox: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                if (editing) EditToolbar(
                    onDone = { setEditing(false) },
                    onAdd = { showGallery = true },
                    onPage = { showPageSettings = true },
                    onNewPage = {
                        Store.updateActiveProfile { it.copy(pages = it.pages + DashPage(name = "Sayfa ${it.pages.size + 1}", icon = PageIcon.STAR, widgets = emptyList())) }
                        scope.launch { pagerState.animateScrollToPage(pages.size) }
                    },
                    onLayouts = { actions.open(Screen.Layout) },
                )
                val sensitivity = st.swipeSensitivity
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    userScrollEnabled = !dragging,
                    beyondViewportPageCount = 1,
                    flingBehavior = PagerDefaults.flingBehavior(state = pagerState, snapPositionalThreshold = (0.5f - sensitivity * 0.4f).coerceIn(0.08f, 0.5f)),
                    key = { idx -> pages.getOrNull(idx)?.id ?: idx },
                ) { idx ->
                    val page = pages.getOrNull(idx) ?: return@HorizontalPager
                    val offset = (pagerState.currentPage - idx) + pagerState.currentPageOffsetFraction
                    Box(Modifier.fillMaxSize().pageTransition(st.transition, offset).padding(6.dp)) {
                        DashboardGrid(page, cols, rows, editing, setEditing = setEditing, onDragging = { dragging = it })
                    }
                }
                if (st.indicator != IndicatorStyle.DOCK && pages.size > 1) PageDots(pages.size, pagerState.currentPage)
            }
        }
        if (landscape) Row(Modifier.fillMaxSize()) { dockContent(); pagerBox(Modifier.weight(1f).fillMaxHeight()) }
        else Column(Modifier.fillMaxSize()) { pagerBox(Modifier.weight(1f).fillMaxWidth()); dockContent() }
    }

    if (showGallery) {
        val page = pages.getOrNull(pagerState.currentPage)
        if (page != null) WidgetGallery(onDismiss = { showGallery = false }) { t ->
            val size = t.sizes.firstOrNull { it.first <= cols && it.second <= rows } ?: (1 to 1)
            Store.updatePage(page.id) { it.copy(widgets = it.widgets + WidgetItem(type = t, w = size.first, h = size.second)) }
            showGallery = false
        }
    }
    if (showPageSettings) {
        val page = pages.getOrNull(pagerState.currentPage)
        if (page != null) PageSettingsDialog(page, canDelete = pages.size > 1, onDismiss = { showPageSettings = false }, onMove = { dir ->
            val i = pages.indexOfFirst { it.id == page.id }
            val j = (i + dir).coerceIn(0, pages.size - 1)
            if (i != j) {
                Store.updateActiveProfile { pr -> pr.copy(pages = pr.pages.toMutableList().apply { add(j, removeAt(i)) }) }
                scope.launch { pagerState.scrollToPage(j) }
            }
        })
    }
}

@Composable
private fun Background(st: AppSettings) {
    val p = LocalPalette.current
    val path = st.wallpaperPath
    val bmp = remember(path) { path?.let { f -> runCatching { BitmapFactory.decodeFile(f)?.asImageBitmap() }.getOrNull() } }
    if (bmp != null) {
        Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = st.wallpaperDim)))
    } else if (p.carbon) CarbonBackground(Modifier.fillMaxSize())
    else Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(p.surface, p.bg), radius = 1600f)))
}

fun Modifier.pageTransition(t: Transition, offset: Float): Modifier = graphicsLayer {
    val a = abs(offset).coerceIn(0f, 1f)
    when (t) {
        Transition.SLIDE -> {}
        Transition.FADE -> { translationX = offset * size.width; alpha = 1f - a }
        Transition.CUBE -> {
            cameraDistance = 14f * density
            transformOrigin = TransformOrigin(if (offset > 0f) 1f else 0f, 0.5f)
            rotationY = -90f * offset.coerceIn(-1f, 1f)
            alpha = if (a >= 1f) 0f else 1f
        }
        Transition.ZOOM -> {
            val s = lerp(0.75f, 1f, 1f - a)
            scaleX = s; scaleY = s; alpha = lerp(0.3f, 1f, 1f - a)
        }
    }
}

@Composable
private fun PageDots(n: Int, current: Int) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
        repeat(n) { i ->
            val w by animateDpAsState(if (i == current) 26.dp else 10.dp, label = "dot")
            Box(Modifier.padding(horizontal = 4.dp).height(10.dp).width(w).clip(CircleShape).background(if (i == current) p.accent else p.track))
        }
    }
}

@Composable
private fun Dock(landscape: Boolean, pages: List<DashPage>, pagerState: PagerState, showPages: Boolean) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val ride by RideRepo.state.collectAsState()
    val scope = rememberCoroutineScope()
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(5000) } }

    @Composable
    fun DockBtn(icon: ImageVector, desc: String, selected: Boolean = false, tint: Color? = null, onClick: () -> Unit) {
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(18.dp))
                .background(if (selected) p.accent.copy(alpha = 0.22f) else Color.Transparent)
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) { Icon(icon, desc, tint = tint ?: if (selected) p.accent else p.text, modifier = Modifier.size(32.dp)) }
    }

    val content: @Composable (Modifier) -> Unit = { spacer ->
        if (landscape) Text(SimpleDateFormat("HH:mm", Locale("tr")).format(Date(now)), color = p.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        if (showPages && (landscape || pages.size <= 3)) pages.forEachIndexed { i, pg ->
            DockBtn(pageIcon(pg.icon), pg.name, selected = pagerState.currentPage == i) { scope.launch { pagerState.animateScrollToPage(i) } }
        }
        Spacer(spacer)
        DockBtn(Icons.Filled.Mic, "Sesli komut") { actions.voice() }
        DockBtn(if (ride.recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, "Kayıt", tint = p.danger) {
            RideRepo.send(if (ride.recording) RideRepo.Command.StopRecording else RideRepo.Command.StartRecording)
        }
        DockBtn(Icons.Filled.Apps, "Uygulamalar") { actions.open(Screen.Apps) }
    }
    val bg = Modifier.background(p.surface.copy(alpha = 0.92f))
    if (landscape) Column(bg.fillMaxHeight().width(88.dp).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { content(Modifier.weight(1f)) }
    else Row(bg.fillMaxWidth().height(80.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { content(Modifier.weight(1f)) }
}

@Composable
private fun EditToolbar(onDone: () -> Unit, onAdd: () -> Unit, onPage: () -> Unit, onNewPage: () -> Unit, onLayouts: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(18.dp)).background(p.surface)
            .horizontalScroll(rememberScrollState()).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        BigButton("Bitti", Icons.Filled.Check, height = 52.dp, onClick = onDone)
        BigButton("Kart", Icons.Filled.Add, height = 52.dp, filled = false, onClick = onAdd)
        BigButton("Sayfa", Icons.Filled.Tune, height = 52.dp, filled = false, onClick = onPage)
        BigButton("", Icons.Filled.NoteAdd, height = 52.dp, filled = false, onClick = onNewPage)
        BigButton("", Icons.Filled.Dashboard, height = 52.dp, filled = false, onClick = onLayouts)
    }
}

@Composable
fun DashboardGrid(page: DashPage, cols: Int, rows: Int, editing: Boolean, setEditing: (Boolean) -> Unit, onDragging: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val placed = remember(page.widgets, cols, rows) { pack(page.widgets, cols, rows) }
    val hidden = placed.count { it == null }
    val wiggle = rememberInfiniteTransition(label = "wiggle")
    val angle by wiggle.animateFloat(-1.2f, 1.2f, infiniteRepeatable(tween(140), RepeatMode.Reverse), label = "a")
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxSize().longPressAnywhere(!editing) { setEditing(true) }) {
        val cellW: Dp = maxWidth / cols
        val cellH: Dp = maxHeight / rows
        val cellWpx = with(density) { cellW.toPx() }
        val cellHpx = with(density) { cellH.toPx() }

        if (page.widgets.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Dashboard, null, tint = p.muted, modifier = Modifier.size(56.dp))
                Text(if (editing) "Üstteki \"Kart\" ile kart ekle" else "Boş sayfa • düzenlemek için uzun bas", color = p.muted, fontSize = 16.sp)
            }
        }

        page.widgets.forEachIndexed { idx, item ->
            val pl = placed.getOrNull(idx) ?: return@forEachIndexed
            key(item.id) {
                val isDrag = dragId == item.id
                Box(
                    Modifier
                        .offset { IntOffset((pl.x * cellWpx + if (isDrag) dragOffset.x else 0f).roundToInt(), (pl.y * cellHpx + if (isDrag) dragOffset.y else 0f).roundToInt()) }
                        .size(cellW * pl.w, cellH * pl.h)
                        .zIndex(if (isDrag) 10f else 0f)
                        .padding(6.dp)
                        .then(if (editing && !isDrag) Modifier.rotate(if (idx % 2 == 0) angle else -angle) else Modifier)
                        .graphicsLayer { if (isDrag) { scaleX = 1.05f; scaleY = 1.05f; alpha = 0.92f } }
                        .then(
                            if (editing) Modifier.pointerInput(item.id, page.widgets, placed) {
                                detectDragGestures(
                                    onDragStart = { dragId = item.id; dragOffset = Offset.Zero; onDragging(true) },
                                    onDragEnd = {
                                        val cx = (pl.x + pl.w / 2f) * cellWpx + dragOffset.x
                                        val cy = (pl.y + pl.h / 2f) * cellHpx + dragOffset.y
                                        val col = (cx / cellWpx).toInt().coerceIn(0, cols - 1)
                                        val row = (cy / cellHpx).toInt().coerceIn(0, rows - 1)
                                        val target = placed.indexOfFirst { q -> q != null && col >= q.x && col < q.x + q.w && row >= q.y && row < q.y + q.h }
                                        val to = if (target >= 0) target else page.widgets.size - 1
                                        if (to != idx) Store.updatePage(page.id) { pg ->
                                            pg.copy(widgets = pg.widgets.toMutableList().apply { add(to.coerceIn(0, size - 1), removeAt(idx)) })
                                        }
                                        dragId = null; dragOffset = Offset.Zero; onDragging(false)
                                    },
                                    onDragCancel = { dragId = null; dragOffset = Offset.Zero; onDragging(false) },
                                    onDrag = { ch, amount -> ch.consume(); dragOffset += amount },
                                )
                            } else Modifier
                        )
                ) {
                    WidgetContent(item.type, pl.w, pl.h, editing, Modifier.fillMaxSize())
                    if (editing) {
                        // Düzenleme katmanı: içerikle etkileşimi engeller
                        Box(Modifier.fillMaxSize().blockTouches().clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.25f)).border(2.dp, p.accent.copy(alpha = 0.6f), RoundedCornerShape(22.dp)))
                        Text(item.type.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 3.dp))
                        EditBadge(Icons.Filled.Close, p.danger, Modifier.align(Alignment.TopStart)) {
                            Store.updatePage(page.id) { pg -> pg.copy(widgets = pg.widgets.filter { it.id != item.id }) }
                        }
                        val sizes = item.type.sizes.filter { it.first <= cols && it.second <= rows }
                        if (sizes.size > 1) EditBadge(Icons.Filled.AspectRatio, p.accent, Modifier.align(Alignment.TopEnd)) {
                            val cur = sizes.indexOfFirst { it.first == pl.w && it.second == pl.h }
                            val nx = sizes[(cur + 1) % sizes.size]
                            Store.updatePage(page.id) { pg -> pg.copy(widgets = pg.widgets.map { if (it.id == item.id) it.copy(w = nx.first, h = nx.second) else it }) }
                        }
                    }
                }
            }
        }
        if (editing && hidden > 0) {
            Text("$hidden kart sığmadı: küçült ya da başka sayfaya taşı", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(RoundedCornerShape(10.dp)).background(p.danger).padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun EditBadge(icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.padding(4.dp).size(40.dp).clip(CircleShape).background(color).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun WidgetGallery(onDismiss: () -> Unit, onPick: (WidgetType) -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f).clip(RoundedCornerShape(24.dp)).background(p.bg).padding(16.dp)) {
            Text("Kart ekle", color = p.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(WidgetType.entries.toList()) { t ->
                    SettingRow(t.title, "Boyutlar: " + t.sizes.joinToString(", ") { "${it.first}x${it.second}" }, widgetIcon(t), onClick = { onPick(t) }) {
                        Icon(Icons.Filled.AddCircle, null, tint = p.accent, modifier = Modifier.size(32.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun Dialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth(0.92f)) { content() }
    }
}

fun widgetIcon(t: WidgetType): ImageVector = when (t) {
    WidgetType.SPEED -> Icons.Filled.Speed
    WidgetType.LEAN -> Icons.Filled.SportsMotorsports
    WidgetType.MAX_LEAN -> Icons.Filled.Moving
    WidgetType.MUSIC -> Icons.Filled.MusicNote
    WidgetType.MAP -> Icons.Filled.Map
    WidgetType.CLOCK -> Icons.Filled.Schedule
    WidgetType.WEATHER -> Icons.Filled.Cloud
    WidgetType.BATTERY -> Icons.Filled.BatteryStd
    WidgetType.RIDE_TIME -> Icons.Filled.Timer
    WidgetType.DISTANCE -> Icons.Filled.Route
    WidgetType.AVG_SPEED -> Icons.Filled.Speed
    WidgetType.MAX_SPEED -> Icons.Filled.Bolt
    WidgetType.SPEED_LIMIT -> Icons.Filled.Block
    WidgetType.COMPASS -> Icons.Filled.Explore
    WidgetType.ALTITUDE -> Icons.Filled.Terrain
    WidgetType.ZERO_TO_100 -> Icons.Filled.Timer
    WidgetType.NAV_SHORTCUTS -> Icons.Filled.Navigation
    WidgetType.PARK -> Icons.Filled.LocalParking
    WidgetType.FUEL -> Icons.Filled.LocalGasStation
    WidgetType.MAINTENANCE -> Icons.Filled.Build
    WidgetType.CONTACTS -> Icons.Filled.Contacts
    WidgetType.RECORD -> Icons.Filled.FiberManualRecord
    WidgetType.SOS -> Icons.Filled.Warning
}

@Composable
private fun PageSettingsDialog(page: DashPage, canDelete: Boolean, onDismiss: () -> Unit, onMove: (Int) -> Unit) {
    val p = LocalPalette.current
    var name by remember(page.id) { mutableStateOf(page.name) }
    Dialog(onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.bg).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sayfa ayarları", color = p.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            MotoTextField(name, { name = it }, "Sayfa adı")
            ChoiceRow("Simge", PageIcon.entries.toList(), page.icon, { it.label }) { ic -> Store.updatePage(page.id) { it.copy(icon = ic) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Sola", Icons.Filled.ChevronLeft, Modifier.weight(1f), filled = false) { onMove(-1) }
                BigButton("Sağa", Icons.Filled.ChevronRight, Modifier.weight(1f), filled = false) { onMove(1) }
            }
            BigButton("Sayfayı temizle", Icons.Filled.ClearAll, Modifier.fillMaxWidth(), filled = false) {
                Store.updatePage(page.id) { it.copy(widgets = emptyList()) }
            }
            if (canDelete) BigButton("Sayfayı sil", Icons.Filled.Delete, Modifier.fillMaxWidth(), color = p.danger) {
                Store.updateActiveProfile { pr -> pr.copy(pages = pr.pages.filter { it.id != page.id }) }
                onDismiss()
            }
            BigButton("Kaydet", Icons.Filled.Check, Modifier.fillMaxWidth()) {
                Store.updatePage(page.id) { it.copy(name = name.ifBlank { page.name }) }
                onDismiss()
            }
        }
    }
}
