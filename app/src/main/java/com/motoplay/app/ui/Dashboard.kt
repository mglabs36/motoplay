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
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import kotlinx.coroutines.delay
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
        AnimatedBackdrop(st.bgAnim)
        val dockContent: @Composable () -> Unit = { Dock(landscape, pages, pagerState, st.indicator != IndicatorStyle.DOTS) }
        val pagerBox: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                if (editing) EditToolbar(
                    pageName = pages.getOrNull(pagerState.currentPage)?.name ?: "",
                    onDone = { setEditing(false) },
                    onAdd = { showGallery = true },
                    onPage = { showPageSettings = true },
                    onNewPage = {
                        Store.updateActiveProfile { it.copy(pages = it.pages + DashPage(name = "Sayfa ${it.pages.size + 1}", icon = PageIcon.STAR, widgets = emptyList())) }
                        scope.launch { pagerState.animateScrollToPage(pages.size) }
                    },
                    onLayouts = { actions.open(Screen.Layout) },
                ) else StatusBar(onClick = { actions.open(Screen.Quick) })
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
                    Box(Modifier.fillMaxSize().pageTransition(st.transition, offset).padding(horizontal = 6.dp)) {
                        DashboardGrid(page, cols, rows, editing, setEditing = setEditing, onDragging = { dragging = it }, onAddSlot = { showGallery = true })
                    }
                }
                if (st.indicator != IndicatorStyle.DOCK && pages.size > 1) PageDots(pages, pagerState.currentPage)
                else Spacer(Modifier.height(8.dp))
            }
        }
        if (landscape) Row(Modifier.fillMaxSize()) { dockContent(); pagerBox(Modifier.weight(1f).fillMaxHeight()) }
        else Column(Modifier.fillMaxSize()) { pagerBox(Modifier.weight(1f).fillMaxWidth()); dockContent() }
    }

    if (showGallery) {
        val page = pages.getOrNull(pagerState.currentPage)
        if (page != null) WidgetGallery(page.name, cols, rows, onDismiss = { showGallery = false }) { t, size ->
            Store.updatePage(page.id) { it.copy(widgets = it.widgets + WidgetItem(type = t, w = size.first, h = size.second)) }
            showGallery = false
        }
    }
    if (showPageSettings) {
        val page = pages.getOrNull(pagerState.currentPage)
        if (page != null) PageSettingsDialog(page, canDelete = pages.size > 1, onDismiss = { showPageSettings = false }, onDuplicate = {
            Store.updateActiveProfile { pr ->
                val i = pr.pages.indexOfFirst { it.id == page.id }
                pr.copy(pages = pr.pages.toMutableList().apply { add(i + 1, page.copy(id = newId(), name = page.name + " (kopya)", widgets = page.widgets.map { it.copy(id = newId()) })) })
            }
            showPageSettings = false
        }, onMove = { dir ->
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
    else Box(Modifier.fillMaxSize().background(p.bg).background(
        Brush.radialGradient(listOf(p.accent.copy(alpha = if (p.isLight) 0.05f else 0.07f), Color.Transparent), center = Offset(0f, 0f), radius = 1400f)
    ))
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
private fun PageDots(pages: List<DashPage>, current: Int) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        pages.forEachIndexed { i, _ ->
            val w by animateDpAsState(if (i == current) 22.dp else 7.dp, label = "dot")
            Box(Modifier.padding(horizontal = 3.dp).height(7.dp).width(w).clip(CircleShape).background(if (i == current) p.accent else p.muted.copy(alpha = 0.35f)))
        }
        Spacer(Modifier.width(10.dp))
        Text(pages.getOrNull(current)?.name?.uppercase() ?: "", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
    }
}

/** Üst durum çubuğu: saat, kayıt, rota, hava, kulaklık, GPS, pil. Dokununca hızlı ayarlar. */
@Composable
private fun StatusBar(onClick: () -> Unit) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val ride by RideRepo.state.collectAsState()
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    val sys by produceState(SysInfo()) { while (true) { value = readSysInfo(ctx); kotlinx.coroutines.delay(15_000) } }
    val inf = rememberInfiniteTransition(label = "sb")
    val pulse by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")
    Row(
        Modifier.fillMaxWidth().height(52.dp).clickable { onClick() }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(SimpleDateFormat("HH:mm", Locale("tr")).format(Date(now)), color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = p.digitFont)
        Spacer(Modifier.width(8.dp))
        Text(SimpleDateFormat("EEE d MMM", Locale("tr")).format(Date(now)), color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(14.dp))
        if (ride.recording) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(p.danger.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(p.danger.copy(alpha = pulse)))
                Spacer(Modifier.width(6.dp))
                Text("REC  ${com.motoplay.app.util.Fmt.duration(now - ride.recordStart)}  •  %.1f km".format(ride.distanceM / 1000), color = p.danger, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold, fontFamily = p.digitFont)
            }
            Spacer(Modifier.width(8.dp))
        }
        val dest = ride.destination
        if (dest != null && ride.destRemainingM != null) Box(Modifier.clickable { actions.open(Screen.Drive) }) {
            Pill("${com.motoplay.app.util.Fmt.km(ride.destRemainingM!!)}" + (ride.destEtaMs?.let { " • " + com.motoplay.app.util.Fmt.time(it) } ?: ""), p.accent, icon = Icons.Filled.Flag)
        }
        Spacer(Modifier.weight(1f))
        ride.weather?.let { w ->
            Icon(com.motoplay.app.ui.widgets.weatherIcon(w.code), null, tint = p.muted, modifier = Modifier.size(20.dp))
            Text(" ${w.tempC.roundToInt()}°", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(14.dp))
        }
        val st by Store.settings.collectAsState()
        val notifs by com.motoplay.app.media.NotifHub.list.collectAsState()
        val unread = notifs.count { !it.seen }
        if (st.orientationLock != 0) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(p.accent.copy(alpha = 0.18f)).clickable { com.motoplay.app.OrientState.unlock() }
                .padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.ScreenLockRotation, "Yön kilidi", tint = p.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Kilitli", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
        }
        Box(Modifier.size(34.dp).clip(CircleShape).clickable { actions.open(Screen.Notifications) }, contentAlignment = Alignment.Center) {
            Icon(if (unread > 0) Icons.Filled.NotificationsActive else Icons.Filled.Notifications, "Bildirimler", tint = if (unread > 0) p.accent else p.muted, modifier = Modifier.size(20.dp))
            if (unread > 0) Box(Modifier.align(Alignment.TopEnd).size(16.dp).clip(CircleShape).background(p.danger), contentAlignment = Alignment.Center) {
                Text(if (unread > 9) "9+" else "$unread", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(10.dp))
        if (sys.headset) { Icon(Icons.Filled.Headset, "Kulaklık bağlı", tint = p.accent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)) }
        Icon(if (ride.hasFix) Icons.Filled.GpsFixed else Icons.Filled.GpsNotFixed, "GPS", tint = if (ride.hasFix) p.good else p.warn, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        if (sys.battery >= 0) {
            Icon(if (sys.charging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd, null,
                tint = if (sys.battery in 0..19 && !sys.charging) p.danger else p.muted, modifier = Modifier.size(20.dp).rotate(90f))
            Text("${sys.battery}%", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
        }
        Icon(Icons.Filled.ExpandMore, "Hızlı ayarlar", tint = p.muted, modifier = Modifier.size(22.dp))
    }
}

data class SysInfo(val battery: Int = -1, val charging: Boolean = false, val headset: Boolean = false)

fun readSysInfo(ctx: android.content.Context): SysInfo {
    val i = runCatching { ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    val lvl = i?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val sc = i?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
    val stt = i?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, 0) ?: 0
    val am = ctx.getSystemService(android.media.AudioManager::class.java)
    val headset = runCatching {
        am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }
    }.getOrDefault(false)
    return SysInfo(if (lvl >= 0) lvl * 100 / sc.coerceAtLeast(1) else -1,
        stt == android.os.BatteryManager.BATTERY_STATUS_CHARGING || stt == android.os.BatteryManager.BATTERY_STATUS_FULL, headset)
}

@Composable
private fun Dock(landscape: Boolean, pages: List<DashPage>, pagerState: PagerState, showPages: Boolean) {
    val p = LocalPalette.current
    val actions = LocalActions.current
    val np by com.motoplay.app.media.MediaHub.now.collectAsState()
    val scope = rememberCoroutineScope()
    val btn = 56.dp

    @Composable
    fun DockIcon(icon: ImageVector, desc: String, selected: Boolean = false, round: Boolean = false, onClick: () -> Unit) {
        val shape = if (round) CircleShape else RoundedCornerShape(18.dp)
        Key3D(
            Modifier.size(btn + 4.dp), shape = shape,
            face = if (selected) Brush.verticalGradient(listOf(lerpColor(p.accent, Color.White, 0.12f), p.accent)) else Brush.verticalGradient(listOf(lerpColor(p.surface2, Color.White, 0.05f), p.surface)),
            side = if (selected) lerpColor(p.accent, Color.Black, 0.5f) else lerpColor(p.surface, Color.Black, 0.55f),
            border = if (selected) Color.Transparent else p.stroke, depth = 4.dp, fill = true, onClick = onClick,
        ) { Icon(icon, desc, tint = if (selected) p.onAccent else p.text, modifier = Modifier.size(btn * 0.46f)) }
    }

    @Composable
    fun NowPlaying() {
        Box(Modifier.size(btn).pressable { actions.open(Screen.Music) }.clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.6f), p.surface2))), contentAlignment = Alignment.Center) {
            val art = np.art
            if (art != null) Image(art.asImageBitmap(), "Çalan", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Filled.MusicNote, "Müzik", tint = Color.White, modifier = Modifier.size(btn * 0.44f))
            if (np.playing) Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center) { Icon(Icons.Filled.GraphicEq, null, tint = p.accent, modifier = Modifier.size(13.dp)) }
        }
    }

    val pageButtons: @Composable () -> Unit = {
        if (showPages) pages.forEachIndexed { i, pg ->
            DockIcon(pageIcon(pg.icon), pg.name, selected = pagerState.currentPage == i) { scope.launch { pagerState.animateScrollToPage(i) } }
        }
    }
    val fixed: @Composable () -> Unit = {
        NowPlaying()
        DockIcon(Icons.Filled.Mic, "Sesli komut", round = true) { actions.voice() }
        DockIcon(Icons.Filled.Apps, "Uygulamalar") { actions.open(Screen.Apps) }
    }
    if (landscape) Column(Modifier.background(p.surface.copy(alpha = 0.97f)).fillMaxHeight().width(84.dp).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) { pageButtons() }
        Box(Modifier.width(48.dp).height(1.dp).background(p.stroke))
        fixed()
    }
    else Row(Modifier.background(p.surface.copy(alpha = 0.97f)).fillMaxWidth().height(84.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { pageButtons() }
        Box(Modifier.width(1.dp).height(48.dp).background(p.stroke))
        fixed()
    }
}

@Composable
private fun EditToolbar(pageName: String, onDone: () -> Unit, onAdd: () -> Unit, onPage: () -> Unit, onNewPage: () -> Unit, onLayouts: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(p.surface)
            .border(1.dp, p.stroke, RoundedCornerShape(20.dp)).horizontalScroll(rememberScrollState()).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.padding(horizontal = 8.dp)) {
            Text("DÜZENLEME", color = p.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text(pageName, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        BigButton("Kart ekle", Icons.Filled.Add, height = 48.dp, filled = false, onClick = onAdd)
        BigButton("Sayfa", Icons.Filled.Tune, height = 48.dp, filled = false, onClick = onPage)
        BigButton("Yeni sayfa", Icons.Filled.NoteAdd, height = 48.dp, filled = false, onClick = onNewPage)
        BigButton("Profiller", Icons.Filled.Dashboard, height = 48.dp, filled = false, onClick = onLayouts)
        BigButton("Bitti", Icons.Filled.Check, height = 48.dp, onClick = onDone)
    }
}

@Composable
fun DashboardGrid(page: DashPage, cols: Int, rows: Int, editing: Boolean, setEditing: (Boolean) -> Unit, onDragging: (Boolean) -> Unit, onAddSlot: () -> Unit = {}) {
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

        if (editing) {
            // Boş hücreler: dokununca kart ekle
            val occ = Array(rows) { BooleanArray(cols) }
            placed.forEach { q -> if (q != null) for (yy in q.y until q.y + q.h) for (xx in q.x until q.x + q.w) occ[yy][xx] = true }
            for (yy in 0 until rows) for (xx in 0 until cols) if (!occ[yy][xx]) {
                Box(
                    Modifier.offset { IntOffset((xx * cellWpx).roundToInt(), (yy * cellHpx).roundToInt()) }.size(cellW, cellH).padding(6.dp)
                        .clip(RoundedCornerShape(22.dp)).background(p.accent.copy(alpha = 0.05f))
                        .drawBehind {
                            drawRoundRect(p.accent.copy(alpha = 0.55f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx()),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(18f, 12f))))
                        }
                        .clickable { onAddSlot() },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.AddCircle, null, tint = p.accent, modifier = Modifier.size(36.dp))
                        Text("Kart ekle", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (page.widgets.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Dashboard, null, tint = p.muted, modifier = Modifier.size(56.dp))
                Text("Boş sayfa • düzenlemek için uzun bas", color = p.muted, fontSize = 16.sp)
            }
        }

        page.widgets.forEachIndexed { idx, item ->
            val pl = placed.getOrNull(idx) ?: return@forEachIndexed
            key(item.id) {
                val isDrag = dragId == item.id
                val appear = remember { Animatable(if (Store.settings.value.cardAnim) 0f else 1f) }
                LaunchedEffect(Unit) { if (appear.value < 1f) { delay(60L + idx * 55L); appear.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 260f)) } }
                Box(
                    Modifier
                        .offset { IntOffset((pl.x * cellWpx + if (isDrag) dragOffset.x else 0f).roundToInt(), (pl.y * cellHpx + if (isDrag) dragOffset.y else 0f).roundToInt()) }
                        .size(cellW * pl.w, cellH * pl.h)
                        .zIndex(if (isDrag) 10f else 0f)
                        .padding(6.dp)
                        .then(if (editing && !isDrag) Modifier.rotate(if (idx % 2 == 0) angle else -angle) else Modifier)
                        .graphicsLayer {
                            if (isDrag) { scaleX = 1.05f; scaleY = 1.05f; alpha = 0.92f }
                            else { val k = appear.value; scaleX = 0.82f + 0.18f * k; scaleY = 0.82f + 0.18f * k; alpha = k.coerceIn(0f, 1f); translationY = (1f - k) * 40f }
                        }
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
private fun WidgetGallery(pageName: String, cols: Int, rows: Int, onDismiss: () -> Unit, onPick: (WidgetType, Pair<Int, Int>) -> Unit) {
    val p = LocalPalette.current
    val cats = remember { listOf("Tümü") + WidgetType.entries.map { it.category }.distinct() }
    var cat by remember { mutableStateOf("Tümü") }
    var sel by remember { mutableStateOf(WidgetType.SPEED) }
    var size by remember { mutableStateOf(WidgetType.SPEED.sizes.first { it.first <= cols && it.second <= rows }) }
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(p.bg).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.Filled.Close, size = 50.dp) { onDismiss() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Kart ekle", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text("\"$pageName\" sayfasına", color = p.muted, fontSize = 14.sp)
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cats.forEach { c ->
                    val on = c == cat
                    Box(Modifier.clip(RoundedCornerShape(50)).background(if (on) p.accent else p.surface2).border(1.dp, if (on) p.accent else p.stroke, RoundedCornerShape(50))
                        .clickable { cat = c }.padding(horizontal = 16.dp, vertical = 9.dp)) {
                        Text(c, color = if (on) p.onAccent else p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            val list: @Composable (Modifier) -> Unit = { m ->
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Adaptive(200.dp), m,
                    verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(WidgetType.entries.filter { cat == "Tümü" || it.category == cat }.size) { idx ->
                        val t = WidgetType.entries.filter { cat == "Tümü" || it.category == cat }[idx]
                        val on = t == sel
                        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) p.accent.copy(alpha = 0.14f) else p.surface)
                            .border(if (on) 2.dp else 1.dp, if (on) p.accent else p.stroke, RoundedCornerShape(20.dp))
                            .clickable { sel = t; size = t.sizes.firstOrNull { it.first <= cols && it.second <= rows } ?: (1 to 1) }.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconTile(widgetIcon(t), size = 40.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(t.title, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(t.desc, color = p.muted, fontSize = 12.sp, maxLines = 2, minLines = 2)
                        }
                    }
                }
            }
            val preview: @Composable (Modifier) -> Unit = { m ->
                Column(m.clip(RoundedCornerShape(24.dp)).background(p.surface).border(1.dp, p.stroke, RoundedCornerShape(24.dp)).padding(14.dp)) {
                    Text("ÖNİZLEME", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Spacer(Modifier.height(8.dp))
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val cellAspect = if (landscape) 1.15f else 0.95f
                        val ar = size.first * cellAspect / size.second
                        val w = minOf(maxWidth.value, maxHeight.value * ar)
                        Box(Modifier.size(w.dp, (w / ar).dp)) {
                            key(sel, size) { WidgetContent(sel, size.first, size.second, true, Modifier.fillMaxSize()) }
                            Box(Modifier.matchParentSize().blockTouches())
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(sel.title, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Boyut", color = p.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sel.sizes.filter { it.first <= cols && it.second <= rows }.forEach { sz ->
                            val on = sz == size
                            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) p.accent else p.surface2).border(1.dp, if (on) p.accent else p.stroke, RoundedCornerShape(12.dp))
                                .clickable { size = sz }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Text("${sz.first}×${sz.second}", color = if (on) p.onAccent else p.text, fontWeight = FontWeight.Bold, fontFamily = p.digitFont, fontSize = 16.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    BigButton("Sayfaya ekle", Icons.Filled.Add, Modifier.fillMaxWidth()) { onPick(sel, size) }
                }
            }
            if (landscape) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                list(Modifier.weight(1f).fillMaxHeight())
                preview(Modifier.width(360.dp).fillMaxHeight())
            } else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                preview(Modifier.fillMaxWidth().height(420.dp))
                list(Modifier.weight(1f).fillMaxWidth())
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
    WidgetType.TRIP_METER -> Icons.Filled.Straighten
    WidgetType.ODOMETER -> Icons.Filled.Speed
    WidgetType.GFORCE -> Icons.Filled.Adjust
    WidgetType.LAP_TIMER -> Icons.Filled.Flag
    WidgetType.NAV_ETA -> Icons.Filled.Navigation
    WidgetType.SUN -> Icons.Filled.WbTwilight
    WidgetType.NOTIFICATIONS -> Icons.Filled.Notifications
    WidgetType.SPEED_SPORT, WidgetType.SPEED_CLASSIC, WidgetType.SPEED_RING, WidgetType.SPEED_LCD, WidgetType.SPEED_HUD,
    WidgetType.SPEED_NEON, WidgetType.SPEED_CHRONO, WidgetType.SPEED_RACE -> Icons.Filled.Speed
    WidgetType.SPEED_GRAPH -> Icons.Filled.ShowChart
    WidgetType.LEAN_GRAPH -> Icons.Filled.StackedLineChart
    WidgetType.ACCEL -> Icons.Filled.FastForward
    WidgetType.ELEVATION -> Icons.Filled.Landscape
    WidgetType.TEMP -> Icons.Filled.Thermostat
    WidgetType.WIND -> Icons.Filled.Air
    WidgetType.HEADING_TAPE -> Icons.Filled.Explore
    WidgetType.NEXT_TURN -> Icons.Filled.TurnRight
    WidgetType.CORNERS -> Icons.Filled.TurnSlightRight
    WidgetType.TODAY -> Icons.Filled.Today
    WidgetType.RANGE_GAUGE -> Icons.Filled.LocalGasStation
    WidgetType.GROUP -> Icons.Filled.Groups
}

@Composable
private fun PageSettingsDialog(page: DashPage, canDelete: Boolean, onDismiss: () -> Unit, onDuplicate: () -> Unit, onMove: (Int) -> Unit) {
    val p = LocalPalette.current
    var name by remember(page.id) { mutableStateOf(page.name) }
    var icon by remember(page.id) { mutableStateOf(page.icon) }
    var confirmDelete by remember { mutableStateOf(false) }
    Dialog(onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(p.bg).border(1.dp, p.stroke, RoundedCornerShape(28.dp))
            .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Key3D(Modifier.size(64.dp), face = Brush.verticalGradient(listOf(lerpColor(p.accent, Color.White, 0.12f), p.accent)),
                    side = lerpColor(p.accent, Color.Black, 0.5f), depth = 4.dp, fill = true, onClick = {}) {
                    Icon(pageIcon(icon), null, tint = p.onAccent, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Sayfa ayarları", color = p.text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${page.widgets.size} kart", color = p.muted, fontSize = 14.sp)
                }
            }
            MotoTextField(name, { name = it }, "Sayfa adı")
            Text("SİMGE", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PageIcon.entries.forEach { ic ->
                    val on = ic == icon
                    Key3D(Modifier.size(58.dp),
                        face = if (on) Brush.verticalGradient(listOf(lerpColor(p.accent, Color.White, 0.12f), p.accent)) else Brush.verticalGradient(listOf(p.surface2, p.surface)),
                        side = if (on) lerpColor(p.accent, Color.Black, 0.5f) else lerpColor(p.surface, Color.Black, 0.55f),
                        border = if (on) Color.Transparent else p.stroke, depth = 4.dp, fill = true, onClick = { icon = ic }) {
                        Icon(pageIcon(ic), ic.label, tint = if (on) p.onAccent else p.text, modifier = Modifier.size(26.dp))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Sola", Icons.Filled.ChevronLeft, Modifier.weight(1f), filled = false, height = 52.dp) { onMove(-1) }
                BigButton("Sağa", Icons.Filled.ChevronRight, Modifier.weight(1f), filled = false, height = 52.dp) { onMove(1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Kopyala", Icons.Filled.ContentCopy, Modifier.weight(1f), filled = false, height = 52.dp) { onDuplicate() }
                BigButton("Temizle", Icons.Filled.ClearAll, Modifier.weight(1f), filled = false, height = 52.dp) { Store.updatePage(page.id) { it.copy(widgets = emptyList()) } }
            }
            if (canDelete) BigButton(if (confirmDelete) "Emin misin? Tekrar dokun" else "Sayfayı sil", Icons.Filled.Delete, Modifier.fillMaxWidth(), color = p.danger, filled = confirmDelete, height = 52.dp) {
                if (confirmDelete) { Store.updateActiveProfile { pr -> pr.copy(pages = pr.pages.filter { it.id != page.id }) }; onDismiss() } else confirmDelete = true
            }
            BigButton("Kaydet", Icons.Filled.Check, Modifier.fillMaxWidth()) {
                Store.updatePage(page.id) { it.copy(name = name.ifBlank { page.name }, icon = icon) }
                onDismiss()
            }
        }
    }
}
