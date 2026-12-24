package com.motoplay.app.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.R
import com.motoplay.app.data.Store
import com.motoplay.app.data.WidgetType
import com.motoplay.app.media.MediaHub
import com.motoplay.app.net.OsmApi
import com.motoplay.app.phone.PhoneHub
import com.motoplay.app.ride.AlertKind
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ui.components.BigButton
import com.motoplay.app.ui.screens.*
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.ui.theme.MotoTheme
import com.motoplay.app.ui.theme.resolvePalette
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Nav
import com.motoplay.app.util.Speaker
import com.motoplay.app.util.Sun
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MotoPlayRoot(voiceText: MutableState<String?>, onVoice: () -> Unit, onOnboarded: () -> Unit) {
    val st by Store.settings.collectAsState()
    val night by produceState(Sun.isNight(Double.NaN, Double.NaN)) {
        while (true) { val s = RideRepo.state.value; value = Sun.isNight(s.lat, s.lon); delay(60_000) }
    }
    val palette = resolvePalette(st, night)
    MotoTheme(palette, st.gaugeStyle) {
        val ctx = LocalContext.current
        val inPip by com.motoplay.app.PipState.active.collectAsState()
        // Kayıt başlayınca yol kamerası (yalnız uygulama ekrandayken; arka planda kamera açılamaz)
        val rec = RideRepo.state.collectAsState().value.recording
        LaunchedEffect(rec) {
            if (rec && Store.settings.value.camAuto && !com.motoplay.app.cam.Dashcam.state.value.recording) com.motoplay.app.cam.Dashcam.start(ctx)
        }
        val scope = rememberCoroutineScope()
        var splash by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) { delay(1400); splash = false }
        val stack = remember { mutableStateListOf<Screen>() }
        var editing by remember { mutableStateOf(false) }
        val profiles by Store.profiles.collectAsState()
        val pages = (profiles.firstOrNull { it.id == st.activeProfileId } ?: profiles.first()).pages
        val pageCount by rememberUpdatedState(pages.size)
        val pagerState = rememberPagerState { pageCount }

        val actions = remember {
            AppActions(
                open = { s -> if (stack.lastOrNull() != s) stack.add(s) },
                back = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) },
                voice = onVoice,
                enterEdit = { stack.clear(); editing = true },
                goPage = { i -> stack.clear(); scope.launch { pagerState.animateScrollToPage(i) } },
            )
        }
        LaunchedEffect(stack.size) { RemoteKeys.onDashboard = stack.isEmpty() && !editing }
        LaunchedEffect(Unit) {
            RemoteKeys.events.collect { ev ->
                when (ev) {
                    RemoteKeys.Act.NEXT_PAGE -> if (stack.isEmpty()) pagerState.animateScrollToPage((pagerState.currentPage + 1) % pageCount.coerceAtLeast(1))
                    RemoteKeys.Act.PREV_PAGE -> if (stack.isEmpty()) pagerState.animateScrollToPage((pagerState.currentPage - 1 + pageCount) % pageCount.coerceAtLeast(1))
                    RemoteKeys.Act.VOICE -> onVoice()
                    RemoteKeys.Act.BACK -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                    else -> {}
                }
            }
        }
        val pending by PendingOpen.target.collectAsState()
        LaunchedEffect(pending, st.onboarded) {
            val t = pending ?: return@LaunchedEffect
            if (!st.onboarded) return@LaunchedEffect
            PendingOpen.target.value = null
            when (t) {
                "nav" -> { stack.clear(); stack.add(Screen.Navigation) }
                "record" -> { stack.clear(); if (!RideRepo.state.value.recording) RideRepo.send(RideRepo.Command.StartRecording) }
                "docs" -> { stack.clear(); stack.add(Screen.Docs) }
                "maint" -> { stack.clear(); stack.add(Screen.Maintenance) }
                "cam" -> { stack.clear(); stack.add(Screen.Cam) }
                "update" -> { stack.clear(); stack.add(Screen.Update); com.motoplay.app.work.Updates.checkNow() }
                "group" -> { stack.clear(); stack.add(Screen.Group) }
            }
        }
        BackHandler(enabled = stack.isNotEmpty() || editing) {
            if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else editing = false
        }

        // Sesli komut sonucu
        LaunchedEffect(voiceText.value) {
            val t = voiceText.value ?: return@LaunchedEffect
            voiceText.value = null
            val reply = handleVoice(ctx, t, actions, pages.map { pg -> pg.widgets.map { it.type } })
            RideRepo.alert("$t: $reply")
            Speaker.say(reply, force = true)
        }

        CompositionLocalProvider(LocalActions provides actions) {
            Box(Modifier.fillMaxSize().background(palette.bg)) {
                if (!st.onboarded) {
                    OnboardingFlow { Store.updateSettings { it.copy(onboarded = true) }; onOnboarded() }
                } else {
                    DashboardScreen(pagerState, editing) { editing = it }
                    AnimatedContent(
                        targetState = stack.lastOrNull(),
                        transitionSpec = {
                            (slideInHorizontally(tween(260)) { it / 3 } + fadeIn(tween(260))) togetherWith fadeOut(tween(180))
                        },
                        label = "screens",
                    ) { scr ->
                        if (scr != null) Box(Modifier.fillMaxSize().blockTouches().background(palette.bg)) {
                            ScreenFor(scr)
                        }
                    }
                }
                AlertBanner(Modifier.align(Alignment.TopCenter))
                NotifBanner(Modifier.align(Alignment.TopEnd))
                RotationHint(Modifier.align(Alignment.BottomCenter))
                UpdateBanner(st.onboarded && !editing && stack.isEmpty(), Modifier.align(Alignment.BottomCenter))
                CallOverlay()
                TouchLockOverlay()
                CrashOverlay()
                SosOverlay()
                AnimatedVisibility(splash, enter = fadeIn(), exit = fadeOut(tween(500))) { Splash() }
                if (inPip) com.motoplay.app.ui.widgets.PipContent()
            }
        }
    }
}

@Composable
private fun ScreenFor(s: Screen) {
    val a = LocalActions.current
    when (s) {
        Screen.Apps -> AppsScreen()
        Screen.Navigation -> NavigationScreen()
        is Screen.Nearby -> NearbyScreen(s.kind)
        Screen.Music -> MusicScreen()
        Screen.Trips -> TripsScreen()
        is Screen.TripDetail -> TripDetailScreen(s.id)
        Screen.Fuel -> FuelScreen()
        Screen.Maintenance -> MaintenanceScreen()
        Screen.Emergency -> EmergencyScreen()
        Screen.Contacts -> ContactsScreen()
        Screen.Themes -> ThemesScreen()
        Screen.Layout -> LayoutScreen()
        Screen.Settings -> SettingsScreen()
        is Screen.SettingsPart -> SettingsPartScreen(s.s)
        Screen.Bike -> BikeProfileScreen()
        Screen.BikeEdit -> BikeEditScreen()
        is Screen.ThemeEditor -> ThemeEditorScreen(s.id)
        Screen.Drive -> DriveScreen()
        Screen.Weather -> WeatherScreen()
        Screen.Notifications -> NotificationsScreen()
        Screen.NotifApps -> NotifAppsScreen()
        Screen.Hud -> HudScreen()
        Screen.Permissions -> PermissionsScreen(onboarding = false) { a.back() }
        Screen.Performance -> PerformanceScreen()
        Screen.About -> AboutScreen()
        Screen.Quick -> QuickSettingsScreen()
        Screen.Backup -> BackupScreen()
        Screen.Group -> GroupScreen()
        Screen.Stats -> StatsScreen()
        Screen.Expenses -> ExpensesScreen()
        Screen.Docs -> DocsScreen()
        Screen.Incidents -> IncidentsScreen()
        Screen.Heatmap -> HeatmapScreen()
        is Screen.Compare -> CompareScreen(s.id)
        Screen.Garage -> GarageScreen()
        Screen.Obd -> ObdScreen()
        Screen.Cam -> DashcamScreen()
        Screen.Offline -> OfflineScreen()
        Screen.Update -> UpdateScreen()
    }
}

@Composable
private fun Splash() {
    val sc = remember { androidx.compose.animation.core.Animatable(0.86f) }
    val prog = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { sc.animateTo(1f, androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
        prog.animateTo(1f, androidx.compose.animation.core.tween(1300))
    }
    BoxWithConstraints(Modifier.fillMaxSize().blockTouches().background(Color.Black), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * 0.82f
        Image(painterResource(R.drawable.motoplay_logo), "MotoPlay", modifier = Modifier.size(side).graphicsLayer { scaleX = sc.value; scaleY = sc.value })
        Text("MGLabs by Mahsun", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 44.dp))
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).width(160.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(prog.value).background(Color(0xFFFF2B2B)))
        }
    }
}

@Composable
private fun AlertBanner(modifier: Modifier) {
    val p = LocalPalette.current
    val ride by RideRepo.state.collectAsState()
    val alert = ride.alert
    LaunchedEffect(alert?.time) {
        if (alert != null) { delay(if (alert.kind == AlertKind.INFO) 4000 else 7000); if (RideRepo.state.value.alert?.time == alert.time) RideRepo.clearAlert() }
    }
    AnimatedVisibility(alert != null, modifier = modifier.padding(top = 12.dp), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        val a = alert ?: return@AnimatedVisibility
        val col = when (a.kind) { AlertKind.INFO -> p.accent; AlertKind.WARN -> p.warn; AlertKind.DANGER -> p.danger }
        Row(
            Modifier.padding(horizontal = 16.dp).widthIn(max = 640.dp).clip(RoundedCornerShape(16.dp))
                .background(if (a.kind == AlertKind.DANGER) p.danger else p.surface2)
                .border(1.dp, if (a.kind == AlertKind.INFO) p.stroke else col.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                .clickable { RideRepo.clearAlert() }
                .padding(start = 10.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (a.kind == AlertKind.DANGER) Color.White.copy(alpha = 0.2f) else col.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(when (a.kind) { AlertKind.INFO -> Icons.Filled.Info; AlertKind.WARN -> Icons.Filled.Warning; AlertKind.DANGER -> Icons.Filled.Error }, null,
                    tint = if (a.kind == AlertKind.DANGER) Color.White else col, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(a.text, color = if (a.kind == AlertKind.DANGER) Color.White else p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Ekran döndüğünde kısa süre görünen kilitleme önerisi (Android'in döndürme düğmesi gibi). */
@Composable
private fun RotationHint(modifier: Modifier) {
    val p = LocalPalette.current
    val h by com.motoplay.app.OrientState.hint.collectAsState()
    val st by Store.settings.collectAsState()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(h.first) { if (h.first > 0 && st.orientationLock == 0) { visible = true; delay(4500); visible = false } }
    LaunchedEffect(st.orientationLock) { if (st.orientationLock != 0) visible = false }
    AnimatedVisibility(visible, modifier = modifier.padding(bottom = 96.dp), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(p.surface2.copy(alpha = 0.97f)).border(1.dp, p.accent.copy(alpha = 0.6f), RoundedCornerShape(50))
                .clickable { com.motoplay.app.OrientState.lockCurrent(h.second); visible = false }
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.ScreenLockRotation, null, tint = p.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(if (h.second) "Yatayda kilitle" else "Dikeyde kilitle", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Yeni sürüm kartı. Sürüşte dikkat dağıtmasın diye yalnız dururken ve kayıt yokken görünür. */
@Composable
private fun UpdateBanner(allowed: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val actions = LocalActions.current
    val u by com.motoplay.app.work.Updates.state.collectAsState()
    val s by RideRepo.state.collectAsState()
    val i = u.info
    // dikeyde alt menünün üstünde dursun
    val portrait = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenHeightDp > it.screenWidthDp }
    AnimatedVisibility(allowed && i != null && !u.snoozed && !s.recording && s.speedKmh < 5f, modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = if (portrait) 92.dp else 16.dp), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        Row(
            Modifier.widthIn(max = 620.dp).clip(RoundedCornerShape(20.dp)).background(p.surface2).border(1.dp, p.stroke, RoundedCornerShape(20.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("Yeni sürüm hazır", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("MotoPlay ${i?.tag ?: ""}", color = p.muted, fontSize = 14.sp, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
            BigButton("Sonra", null, height = 48.dp, filled = false) { com.motoplay.app.work.Updates.snooze() }
            Spacer(Modifier.width(8.dp))
            BigButton("Güncelle", null, height = 48.dp) { actions.open(Screen.Update); com.motoplay.app.work.Updates.start(ctx) }
        }
    }
}

@Composable
private fun NotifBanner(modifier: Modifier) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val n by com.motoplay.app.media.NotifHub.banner.collectAsState()
    var reply by remember { mutableStateOf<com.motoplay.app.media.InAppNotif?>(null) }
    LaunchedEffect(n?.key, n?.time) { if (n != null) { delay(8000); com.motoplay.app.media.NotifHub.dismissBanner() } }
    AnimatedVisibility(n != null, modifier = modifier.padding(top = 60.dp, end = 12.dp), enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut()) {
        val item = n ?: return@AnimatedVisibility
        val ic = remember(item.pkg) { com.motoplay.app.media.NotifHub.icon(ctx, item.pkg) }
        Column(
            Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(24.dp)).background(p.surface2.copy(alpha = 0.98f))
                .border(1.dp, p.stroke, RoundedCornerShape(24.dp)).clickable { com.motoplay.app.media.NotifHub.open(ctx, item) }.padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ic != null) Image(ic.asImageBitmap(), null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.appName, color = p.muted, fontSize = 14.sp)
                    Text(item.title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(item.text, color = p.text.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { com.motoplay.app.media.NotifHub.dismissBanner() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Close, null, tint = p.muted)
                }
            }
            if (item.replyAction != null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Motordayım", Icons.AutoMirrored.Filled.Send, height = 44.dp, filled = false) {
                    com.motoplay.app.media.NotifHub.reply(ctx, item, "Şu an motordayım, sonra dönerim 🏍️")
                }
                BigButton("Yanıtla", Icons.Filled.Reply, height = 44.dp) { reply = item }
            }
        }
    }
    reply?.let { QuickReplyDialog(it) { reply = null } }
}

@Composable
private fun CallOverlay() {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val call by PhoneHub.call.collectAsState()
    AnimatedVisibility(call != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        val c = call ?: return@AnimatedVisibility
        Box(Modifier.fillMaxSize().blockTouches().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(24.dp).clip(RoundedCornerShape(32.dp)).background(p.surface).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(96.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) {
                    Text((c.name ?: c.number ?: "?").take(1).uppercase(), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
                Text(c.name ?: c.number ?: "Bilinmeyen numara", color = p.text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                if (c.name != null && c.number != null) Text(c.number, color = p.muted, fontSize = 18.sp)
                Text("Gelen arama", color = p.muted, fontSize = 16.sp)
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    BigButton("Reddet", Icons.Filled.CallEnd, Modifier.width(170.dp), color = Color(0xFFE53935), height = 84.dp) { PhoneHub.decline(ctx) }
                    BigButton("Aç", Icons.Filled.Call, Modifier.width(170.dp), color = Color(0xFF2E7D32), height = 84.dp) { PhoneHub.answer(ctx) }
                }
                Spacer(Modifier.height(10.dp))
                Text("Gizle", color = p.muted, modifier = Modifier.clickable { PhoneHub.dismiss() }.padding(10.dp))
            }
        }
    }
}

/** Kaza sonrası mesajların gerçekten gidip gitmediğini gösterir. */
@Composable
private fun SosOverlay() {
    val ride by RideRepo.state.collectAsState()
    val ctx = LocalContext.current
    val p = LocalPalette.current
    if (!ride.crashSent || ride.crashCountdown != null) return
    Column(Modifier.fillMaxSize().blockTouches().background(p.bg.copy(alpha = 0.97f)).verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Acil mesaj", color = p.text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            SosStatusList()
            BigButton("112'yi ara", Icons.Filled.Call, Modifier.fillMaxWidth(), color = p.danger, height = 72.dp) {
                runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:112"))) }
            }
            BigButton("Tekrar gönder", Icons.Filled.Refresh, Modifier.fillMaxWidth(), filled = false) { com.motoplay.app.ride.Sos.send(ctx) }
            BigButton("Kapat", Icons.Filled.Close, Modifier.fillMaxWidth(), filled = false) { RideRepo.update { it.copy(crashSent = false) } }
        }
    }
}

@Composable
private fun CrashOverlay() {
    val ride by RideRepo.state.collectAsState()
    val st by Store.settings.collectAsState()
    val cd = ride.crashCountdown
    AnimatedVisibility(cd != null, enter = fadeIn(), exit = fadeOut()) {
        val n = cd ?: 0
        val info: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Düşme algılandı", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                Text("$n", color = Color.White, fontSize = 112.sp, lineHeight = 116.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (st.emergencyContacts.isEmpty()) "Acil kişi eklenmemiş, mesaj gönderilemeyecek."
                    else "Süre dolunca konumun SMS ile gidecek: ${st.emergencyContacts.joinToString { it.name }}",
                    color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center
                )
            }
        }
        val keys: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BigButton("İyiyim, iptal et", Icons.Filled.Check, Modifier.fillMaxWidth(), color = Color.White, height = 120.dp) {
                    RideRepo.send(RideRepo.Command.CancelCrash)
                    RideRepo.update { it.copy(crashCountdown = null) }
                }
                BigButton("Hemen gönder", Icons.Filled.Send, Modifier.fillMaxWidth(), color = Color(0xFF6E0E0E), height = 72.dp) { RideRepo.update { it.copy(crashCountdown = 1) } }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().blockTouches().background(Color(0xFFA81818)).padding(24.dp)) {
            if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { info() }
                keys(Modifier.weight(1f))
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) { info(); keys(Modifier.fillMaxWidth()) }
        }
    }
}

/** Alttaki katmanlara dokunmanın geçmesini engeller (üstteki öğeler çalışmaya devam eder). */
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

/** Türkçe sesli komutlar. Geri dönüş: kullanıcıya söylenecek cevap. */
fun handleVoice(ctx: Context, raw: String, a: AppActions, pageTypes: List<List<WidgetType>>): String {
    val t = raw.lowercase(Locale("tr"))
    val st = Store.settings.value
    val s = RideRepo.state.value
    fun has(vararg w: String) = w.any { t.contains(it) }
    return when {
        has("sonraki şarkı", "şarkıyı geç", "sonraki", "geç", "ileri") && !has("sayfa") -> { MediaHub.next(ctx); "Sonraki şarkı" }
        has("önceki şarkı", "önceki", "başa") && !has("sayfa") -> { MediaHub.prev(ctx); "Önceki şarkı" }
        has("durdur", "duraklat", "sustur") && !has("kayıt", "kaydı") -> { MediaHub.pause(ctx); "Müzik durduruldu" }
        has("oynat", "devam", "müziği aç", "çal") -> { MediaHub.play(ctx); "Müzik çalıyor" }
        has("sesi aç", "sesi artır", "sesi yükselt") -> { repeat(2) { MediaHub.volume(ctx, true) }; "Ses açıldı" }
        has("sesi kıs", "sesi azalt") -> { repeat(2) { MediaHub.volume(ctx, false) }; "Ses kısıldı" }
        has("eve git", "eve götür", "eve dön") && st.home != null -> { RideRepo.send(RideRepo.Command.StartNav(st.home)); a.open(Screen.Drive); "Eve rota oluşturuluyor" }
        has("işe git", "işe götür") && st.work != null -> { RideRepo.send(RideRepo.Command.StartNav(st.work)); a.open(Screen.Drive); "İşe rota oluşturuluyor" }
        has("navigasyonu bitir", "rotayı iptal", "navigasyonu kapat") -> { RideRepo.send(RideRepo.Command.ClearDestination); "Navigasyon bitirildi" }
        has("bildirim") -> { a.open(Screen.Notifications); "Bildirimler" }
        has("benzin", "yakıt istasyon", "akaryakıt") -> { a.open(Screen.Nearby(OsmApi.PoiKind.FUEL)); "Yakındaki benzinlikler" }
        has("park") && has("kaydet") -> { RideRepo.send(RideRepo.Command.SaveParking); "Park yeri kaydediliyor" }
        has("park") -> { st.parked?.let { Nav.navigate(ctx, it.lat, it.lon, walking = true); "Park yerine yol tarifi" } ?: "Kayıtlı park yeri yok" }
        has("kaydı başlat", "kayıt başlat", "sürüşü başlat") -> { RideRepo.send(RideRepo.Command.StartRecording); "Kayıt başlıyor" }
        has("kaydı durdur", "kaydı bitir", "sürüşü bitir", "kayıt durdur") -> { RideRepo.send(RideRepo.Command.StopRecording); "Kayıt bitiriliyor" }
        has("harita") -> {
            val i = pageTypes.indexOfFirst { WidgetType.MAP in it }
            if (i >= 0) { a.goPage(i); "Harita" } else { a.open(Screen.Navigation); "Navigasyon açıldı" }
        }
        has("müzik") -> { a.open(Screen.Music); "Müzik" }
        has("panel", "ana sayfa", "ana ekran") -> { a.goPage(0); "Ana panel" }
        has("hızım", "hız kaç", "kaç gidiyorum") -> "Hızınız saatte ${s.speedKmh.roundToInt()} kilometre" + (s.speedLimit?.let { ", sınır $it" } ?: "")
        has("saat") -> "Saat " + SimpleDateFormat("HH:mm", Locale("tr")).format(Date())
        has("hava") -> s.weather?.let { "Hava ${OsmApi.weatherText(it.code)}, ${it.tempC.roundToInt()} derece, hissedilen ${it.feelsC.roundToInt()}. Yağış ihtimali yüzde ${it.rainProb}. ${it.rideText}" } ?: "Hava bilgisi henüz yok"
        has("menzil", "ne kadar yakıt") -> "Yakıt ekranını açıyorum".also { a.open(Screen.Fuel) }
        has("konum paylaş", "konumumu") -> {
            if (s.lat.isNaN()) "Konum henüz yok" else { Nav.share(ctx, "Konumum: " + Geo.mapsLink(s.lat, s.lon)); "Konum paylaşılıyor" }
        }
        has("acil", "yardım") -> { a.open(Screen.Emergency); "Acil durum ekranı" }
        has("hud", "cam modu") -> { a.open(Screen.Hud); "HUD modu" }
        t.startsWith("ara ") || has(" ara", "'i ara", "'yı ara") -> {
            val name = t.removePrefix("ara ").replace(Regex("('?[ıiuü]? ?ara)$"), "").trim()
            val c = st.favoriteContacts.firstOrNull { it.name.lowercase(Locale("tr")).contains(name) || name.contains(it.name.lowercase(Locale("tr"))) }
            if (c != null) { Nav.call(ctx, c.phone); "${c.name} aranıyor" } else "Favorilerde $name bulunamadı"
        }
        else -> "Anlayamadım. Örnek: sonraki şarkı, eve git, benzinlik, park kaydet, hızım kaç"
    }
}
