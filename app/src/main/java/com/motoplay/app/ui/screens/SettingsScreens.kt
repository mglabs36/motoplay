package com.motoplay.app.ui.screens

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.NavApp
import com.motoplay.app.data.AppSettings
import com.motoplay.app.data.Store
import com.motoplay.app.media.MediaHub
import com.motoplay.app.net.OsmApi
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.RideService
import com.motoplay.app.ride.SearchText
import com.motoplay.app.ui.LocalActions
import com.motoplay.app.ui.Screen
import com.motoplay.app.ui.components.*
import com.motoplay.app.ui.theme.LocalPalette
import com.motoplay.app.util.has
import com.motoplay.app.util.toast
import kotlin.math.roundToInt

/** Ayarların bölümleri: ana sayfada yalnız bunlar görünür. */
enum class SettingsSection(val title: String, val desc: String, val icon: ImageVector) {
    SAFETY("Güvenlik", "Acil kişiler, düşme algılama, izinler", Icons.Filled.Shield),
    RIDE("Sürüş ve uyarılar", "Kayıt, hız, kamera, hava, viraj, mola", Icons.Filled.Speed),
    NAV("Navigasyon ve harita", "Rota tercihi, çevrimdışı harita", Icons.Filled.Navigation),
    SCREEN("Ekran ve görünüm", "Tema, düzen, yön, dokunma kilidi", Icons.Filled.Palette),
    LINKS("Bağlantılar", "Kask, gidon kumandası, saat, OBD", Icons.Filled.Bluetooth),
    COMMS("Bildirim ve arama", "Uygulamalar, otomatik yanıt, sesli okuma", Icons.Filled.Notifications),
    BIKE("Motor ve kamera", "Garaj, hatırlatmalar, yol kamerası, yatış", Icons.Filled.TwoWheeler),
    APP("Uygulama", "Güncelleme, yedekleme, hakkında", Icons.Filled.Info),
}

/** Tek bir ayar satırı. [keys] yalnız aramada kullanılır. */
private class Item(val section: SettingsSection, val group: String?, val title: String, val keys: String, val row: @Composable () -> Unit)

private class Items {
    val list = ArrayList<Item>()
    val footers = HashMap<String, String>()
    private lateinit var sec: SettingsSection
    private var group: String? = null
    fun section(s: SettingsSection, block: Items.() -> Unit) { sec = s; group = null; block() }
    fun group(title: String?, footer: String? = null) { group = title; if (title != null && footer != null) footers[title] = footer }
    fun add(title: String, keys: String = "", row: @Composable () -> Unit) { list.add(Item(sec, group, title, keys, row)) }
}

private fun set(f: (AppSettings) -> AppSettings) = Store.updateSettings(f)

@Composable
private fun settingsItems(): Items {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    var btList by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    val b = Items()

    fun Items.switch(title: String, sub: String?, on: Boolean, icon: ImageVector, keys: String = "", change: (Boolean) -> Unit) =
        add(title, "$keys ${sub ?: ""}") { SwitchRow(title, sub, on, icon, change) }
    fun Items.link(title: String, sub: String?, icon: ImageVector, to: Screen, keys: String = "", danger: Boolean = false) =
        add(title, "$keys ${sub ?: ""}") { SettingRow(title, sub, icon, iconColor = if (danger) p.danger else null, onClick = { a.open(to) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) } }

    b.section(SettingsSection.SAFETY) {
        link("Acil durum", if (st.emergencyContacts.isEmpty()) "Acil kişi eklenmemiş" else st.emergencyContacts.joinToString { it.name }, Icons.Filled.Warning, Screen.Emergency, "sos sms acil kişi 112 darbe eşiği geri sayım otomatik ara canlı konum mesaj metni", danger = true)
        switch("Düşme algılama", "Darbe ya da devrilmeden sonra kıpırdamazsan acil kişilere haber verir", st.crashDetection, Icons.Filled.PersonalInjury, "kaza") { v -> set { it.copy(crashDetection = v) } }
        add("Alarmı test et", "düşme kaza deneme") { SettingRow("Alarmı test et", "Geri sayımı gösterir, SMS gönderilmez", Icons.Filled.PlayArrow, onClick = { RideRepo.send(RideRepo.Command.TestCrash) }) }
        link("Kaza anı kayıtları", "Düşmeden önceki 60 saniyenin verisi", Icons.Filled.VerifiedUser, Screen.Incidents)
        link("İzinler", "Konum, bildirim, SMS, telefon, rehber, Bluetooth", Icons.Filled.Security, Screen.Permissions, "pil optimizasyonu tam ekran müzik erişimi kamera")
    }
    b.section(SettingsSection.RIDE) {
        group("Genel")
        switch("Otomatik sürüş kaydı", "12 km/sa üstünde başlar, 3 dk durunca biter", st.autoRecord, Icons.Filled.FiberManualRecord, "park yeri") { v -> set { it.copy(autoRecord = v) } }
        switch("Sesli uyarılar", "Kask interkomu ya da kulaklıktan", st.voiceAlerts, Icons.Filled.RecordVoiceOver, "ses konuşma") { v -> set { it.copy(voiceAlerts = v) } }
        add("Mola hatırlatıcısı", "dinlenme süre") {
            SliderRow("Mola hatırlatıcısı", st.breakReminderMin.toFloat(), 0f..240f, 0, { if (it < 1f) "Kapalı" else "${((it / 15).roundToInt() * 15)} dk" }) { v -> set { it.copy(breakReminderMin = (v / 15).roundToInt() * 15) } }
        }
        group("Hız ve kamera", "Hız sınırı ve kamera verileri OpenStreetMap'ten gelir, her yerde eksiksiz olmayabilir.")
        add("Kişisel hız alarmı", "limit") { ChoiceRow("Kişisel hız alarmı", listOf(0, 90, 110, 120, 130, 150), st.speedAlarm, { if (it == 0) "Kapalı" else "$it" }) { v -> set { it.copy(speedAlarm = v) } } }
        switch("Hız sınırı uyarısı", "İnternet gerekir", st.speedLimitAlerts, Icons.Filled.Block, "limit") { v -> set { it.copy(speedLimitAlerts = v) } }
        if (st.speedLimitAlerts) add("Uyarı toleransı", "hız sınırı") { SliderRow("Uyarı toleransı", st.speedTolerance.toFloat(), 0f..20f, 0, { "+${it.roundToInt()} km/sa" }) { v -> set { it.copy(speedTolerance = v.roundToInt()) } } }
        switch("Hız kamerası uyarısı", "Yaklaşınca sesli ve görsel uyarı", st.cameraAlerts, Icons.Filled.CameraAlt, "radar eds") { v -> set { it.copy(cameraAlerts = v) } }
        switch("Yalnız gidiş yönündeki kameralar", "Yan yoldaki ve arkada kalan kameralar için uyarmaz", st.cameraDirection, Icons.Filled.Explore, "radar") { v -> set { it.copy(cameraDirection = v) } }
        group("Yol ve hava")
        switch("Yağmur uyarısı", "Sürüşteyken 2 saat içinde yağmur bekleniyorsa", st.rainAlerts, Icons.Filled.Umbrella, "hava") { v -> set { it.copy(rainAlerts = v) } }
        switch("Yan rüzgar ve buzlanma uyarısı", "Gidiş yönüne göre hesaplanır", st.roadAlerts, Icons.Filled.AcUnit, "hava don") { v -> set { it.copy(roadAlerts = v) } }
        switch("Rota üstü hava uyarısı", "Varacağın saatte yağmur, kar ya da fırtına varsa söyler", st.routeWxAlerts, Icons.Filled.Route) { v -> set { it.copy(routeWxAlerts = v) } }
        switch("Keskin viraj uyarısı", "Navigasyon açıkken, 35 km/sa üstünde", st.curveAlerts, Icons.Filled.TurnSlightRight) { v -> set { it.copy(curveAlerts = v) } }
    }
    b.section(SettingsSection.NAV) {
        add("Rota tercihi", "otoyol ücretli") { ChoiceRow("Rota tercihi", OsmApi.routePrefs.map { it.first }, st.routePref, { id -> OsmApi.routePrefs.first { it.first == id }.second }) { v -> set { it.copy(routePref = v) } } }
        add("Yol tarifi uygulaması", "google haritalar waze yandex") { ChoiceRow("Yol tarifi uygulaması", NavApp.entries.toList(), st.navApp, { it.label }) { n -> set { it.copy(navApp = n) } } }
        link("Çevrimdışı harita ve kameralar", "Türkiye haritasını ve kamera listesini indir", Icons.Filled.DownloadForOffline, Screen.Offline, "internetsiz")
    }
    b.section(SettingsSection.SCREEN) {
        group("Görünüm")
        link("Temalar ve geçişler", "Renk, gösterge, gece-gündüz, arka plan", Icons.Filled.Palette, Screen.Themes, "yazı tipi animasyon fotoğraf")
        link("Düzen ve profiller", "Hazır düzenler ve sayfalar", Icons.Filled.Dashboard, Screen.Layout, "kart sayfa")
        add("Paneli düzenle", "kart ekle taşı boyutlandır sil sayfa") { SettingRow("Paneli düzenle", "Kart ekle, taşı, boyutlandır", Icons.Filled.Edit, onClick = { a.enterEdit() }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) } }
        group("Ekran", "Kilitliyken telefonu çevirsen de ekran seçtiğin yönde kalır.")
        add("Ekran yönü", "yatay dikey kilit döndürme") { ChoiceRow("Ekran yönü", listOf(0, 1, 2), st.orientationLock, { when (it) { 1 -> "Yatayda kilitli"; 2 -> "Dikeyde kilitli"; else -> "Serbest" } }) { v -> if (v == 0) com.motoplay.app.OrientState.unlock() else set { it.copy(orientationLock = v) } } }
        switch("Döndürünce kilit önerisi", "Kısa süre \"Bu yönde kilitle\" düğmesi göster", st.rotationHint, Icons.Filled.ScreenRotation, "yön") { v -> set { it.copy(rotationHint = v) } }
        switch("Ekranı açık tut", null, st.keepScreenOn, Icons.Filled.LightMode, "kapanma uyku") { v -> set { it.copy(keepScreenOn = v) } }
        switch("Güneş modu", "Parlaklığı en yükseğe çıkarır", st.sunMode, Icons.Filled.WbSunny) { v -> set { it.copy(sunMode = v) } }
        switch("Küçük pencere", "Başka uygulamaya geçince hız ve dönüş köşede kalır", st.pip, Icons.Filled.PictureInPicture, "pip") { v -> set { it.copy(pip = v) } }
        group("Dokunma")
        switch("Sürüşte otomatik dokunma kilidi", "25 km/sa üstünde kilitlenir, durunca açılır", st.touchLockAuto, Icons.Filled.LockClock) { v -> set { it.copy(touchLockAuto = v) } }
        switch("Dokunsal titreşim", "Düğmelere basınca hafif titreşim", st.haptics, Icons.Filled.Vibration) { v -> set { it.copy(haptics = v) } }
    }
    b.section(SettingsSection.LINKS) {
        group("Kask interkomu")
        switch("Bağlanınca MotoPlay'i aç", st.btDeviceName?.let { "Cihaz: $it" } ?: "Önce cihaz seç", st.btAutoOpen, Icons.Filled.Bluetooth, "bluetooth kask interkom kulaklık") { v -> set { it.copy(btAutoOpen = v) } }
        add("Cihaz seç", "bluetooth kask interkom kulaklık") {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                SettingRow("Cihaz seç", st.btDeviceName ?: "Seçilmedi", Icons.Filled.BluetoothSearching, onClick = {
                    if (Build.VERSION.SDK_INT >= 31 && !ctx.has(Manifest.permission.BLUETOOTH_CONNECT)) { ctx.toast("Önce İzinler'den Bluetooth izni ver"); a.open(Screen.Permissions) }
                    else btList = runCatching { ctx.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices?.map { (it.name ?: it.address) to it.address } }.getOrNull() ?: emptyList()
                })
                btList?.let { l ->
                    if (l.isEmpty()) SettingRow("Eşleşmiş cihaz yok", null)
                    l.forEach { (name, addr) -> SettingRow(name, addr, Icons.Filled.Headset, onClick = { set { it.copy(btDeviceAddress = addr, btDeviceName = name, btAutoOpen = true) }; btList = null }) }
                }
            }
        }
        group("Gidon kumandası", "Sağ/sol sayfa değiştirir, orta sesli komut, yukarı oynat/duraklat, aşağı sonraki şarkı, X/F1 dokunma kilidi.")
        switch("Bluetooth gidon kumandası", "Yön tuşlu kumandalar ve klavyeler", st.remoteKeys, Icons.Filled.SettingsRemote) { v -> set { it.copy(remoteKeys = v) } }
        switch("Ses tuşlarıyla sayfa değiştir", "Panel açıkken ses + / − sayfa çevirir", st.volumeKeysPages, Icons.Filled.VolumeUp) { v -> set { it.copy(volumeKeysPages = v) } }
        group("Saat ve motor", "Saat uyarıları bildirim olarak gider: Zepp ya da saatinin uygulamasında MotoPlay bildirimlerine izin ver.")
        switch("Uyarıları saate gönder", "Dönüş, hız kamerası, yol koşulu ve hararet", st.watchAlerts, Icons.Filled.Watch, "akıllı saat zepp amazfit") { v ->
            set { it.copy(watchAlerts = v) }
            if (v) com.motoplay.app.ride.WatchAlerts.show(ctx, "MotoPlay", "Saat uyarıları açık")
        }
        link("Motor verisi (OBD)", st.obdName ?: "Adaptör seçilmedi", Icons.Filled.Cable, Screen.Obd, "elm327 devir hararet arıza kodu bluetooth")
    }
    b.section(SettingsSection.COMMS) {
        group("Bildirimler")
        link("Bildirim uygulamaları", "${st.notifApps.size} uygulama seçili", Icons.Filled.Notifications, Screen.NotifApps, "whatsapp telegram")
        switch("Sürüşte sesli oku", "Kayıt sırasında gelen bildirimi kulaklıktan oku", st.notifRead, Icons.Filled.RecordVoiceOver, "bildirim") { v -> set { it.copy(notifRead = v) } }
        group("Arama ve mesaj")
        link("Favori kişiler", if (st.favoriteContacts.isEmpty()) "Tek dokunuşla aramak için ekle" else st.favoriteContacts.joinToString { it.name }, Icons.Filled.Contacts, Screen.Contacts, "rehber ara")
        switch("Gelen arama kartı", "Büyük Aç / Reddet düğmeleri", st.callCard, Icons.Filled.Call, "telefon") { v -> set { it.copy(callCard = v) } }
        switch("Gelen SMS'i sesli oku", "Kaskındaki kulaklıktan duyarsın", st.readMessages, Icons.Filled.Sms, "mesaj") { v -> set { it.copy(readMessages = v) } }
        switch("Otomatik yanıt", "Sürüşte gelen SMS ve cevapsız aramalara (kişi başı 15 dk'da bir)", st.autoReply, Icons.Filled.Reply, "mesaj") { v -> set { it.copy(autoReply = v) } }
        if (st.autoReply) add("Otomatik yanıt metni", "mesaj") {
            var t by remember { mutableStateOf(st.autoReplyText) }
            Box(Modifier.padding(bottom = 2.dp)) { MotoTextField(t, { t = it; set { s -> s.copy(autoReplyText = it) } }, "Otomatik yanıt metni", singleLine = false) }
        }
    }
    b.section(SettingsSection.BIKE) {
        group("Motor")
        link("Motorum", listOf(st.bikeName, st.bikeModel).filter { it.isNotBlank() }.joinToString(", "), Icons.Filled.TwoWheeler, Screen.Bike, "yakıt bakım masraf belge kilometre depo")
        link("Garaj", "Birden fazla motor", Icons.Filled.Garage, Screen.Garage)
        switch("Bakım ve belge hatırlatmaları", "Uygulama kapalıyken de bildirim gelir", st.bgReminders, Icons.Filled.NotificationsActive, "sigorta muayene") { v -> set { it.copy(bgReminders = v) } }
        group("Yol kamerası")
        link("Yol kamerası", "Kalite, parça süresi, kayıtlar", Icons.Filled.Videocam, Screen.Cam, "video dashcam ses")
        group("Yatış açısı", "Telefonun tutucudaki yönü sürüşte kendiliğinden öğrenilir. Gösterge dururken kayık duruyorsa motoru dik tutup sıfırla.")
        add("Yatış açısını sıfırla", "kalibrasyon g-kuvveti") { SettingRow("Yatış açısını sıfırla", "Şu anki duruşu 0° kabul et", Icons.Filled.CenterFocusStrong, onClick = { RideRepo.send(RideRepo.Command.CalibrateLean); ctx.toast("Sıfırlandı") }) }
        switch("Yönü ters çevir", "Sola yatınca SAĞ gösteriyorsa aç", st.leanInvert, Icons.Filled.SwapHoriz, "yatış") { v -> set { it.copy(leanInvert = v) } }
    }
    b.section(SettingsSection.APP) {
        link("Güncellemeler", "Yüklü sürüm: ${com.motoplay.app.BuildConfig.VERSION_NAME}", Icons.Filled.SystemUpdate, Screen.Update, "yeni sürüm")
        link("Yedekleme ve geri yükleme", null, Icons.Filled.Backup, Screen.Backup, "yedek aktar")
        link("Hakkında", null, Icons.Filled.Info, Screen.About, "lisans gizlilik")
        add("MotoPlay'i kapat", "çıkış durdur") { SettingRow("MotoPlay'i kapat", "Arka plandaki sürüş servisini durdurur", Icons.Filled.PowerSettingsNew, iconColor = p.danger, onClick = { RideService.stop(ctx); (ctx as? Activity)?.finishAffinity() }) }
    }
    return b
}

/** Sürüşten önce tamamlanması gereken eksikler. */
@Composable
private fun MissingSetup() {
    val a = LocalActions.current
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); tick++ } }
    val miss = remember(tick, st) {
        buildList<Triple<String, String, Screen>> {
            if (!ctx.has(Manifest.permission.ACCESS_FINE_LOCATION)) add(Triple("Konum izni yok", "Hız, harita ve kayıt çalışmaz", Screen.Permissions))
            if (st.crashDetection && st.emergencyContacts.isEmpty()) add(Triple("Acil kişi eklenmemiş", "Düşersen kimseye haber verilemez", Screen.Emergency))
            else if (st.emergencyContacts.isNotEmpty() && !ctx.has(Manifest.permission.SEND_SMS)) add(Triple("SMS izni yok", "Acil mesaj gönderilemez", Screen.Permissions))
            if (ctx.getSystemService(Context.POWER_SERVICE).let { it is PowerManager && !it.isIgnoringBatteryOptimizations(ctx.packageName) }) add(Triple("Pil kısıtlaması açık", "Android sürüşte uygulamayı kapatabilir", Screen.Permissions))
        }
    }
    if (miss.isNotEmpty()) SettingsGroup("Tamamlanması gerekenler") {
        miss.forEach { (t, d, s) -> SettingRow(t, d, Icons.Filled.Warning, iconColor = p.warn, onClick = { a.open(s) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) } }
    }
}

@Composable
private fun ItemGroups(items: List<Item>, footers: Map<String, String>) {
    var i = 0
    while (i < items.size) {
        val g = items[i].group
        val part = items.drop(i).takeWhile { it.group == g }
        SettingsGroup(g, footer = g?.let { footers[it] }) { part.forEach { key(it.title) { it.row() } } }
        i += part.size
    }
}

@Composable
fun SettingsScreen(startQuery: String = "") {
    val a = LocalActions.current
    val p = LocalPalette.current
    var q by remember { mutableStateOf(startQuery) }
    val landscape = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    ScreenScaffold("Ayarlar", onBack = a.back) {
        MotoTextField(q, { q = it }, "Ayarlarda ara")
        if (q.isNotBlank()) {
            val all = settingsItems()
            val hits = all.list.filter { SearchText.matches(q, it.title + " " + it.keys) }.sortedByDescending { SearchText.matches(q, it.title) }
            if (hits.isEmpty()) EmptyHint("\"${q.trim()}\" için ayar bulunamadı", Icons.Filled.Search)
            hits.groupBy { it.section }.forEach { (s, l) -> SettingsGroup(s.title) { l.forEach { key(it.title) { it.row() } } } }
            return@ScreenScaffold
        }
        MissingSetup()
        val row: @Composable (SettingsSection) -> Unit = { s -> SettingRow(s.title, s.desc, s.icon, onClick = { a.open(Screen.SettingsPart(s)) }) { Icon(Icons.Filled.ChevronRight, null, tint = p.muted) } }
        val all = SettingsSection.entries
        if (landscape) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            all.chunked(4).forEach { half -> Column(Modifier.weight(1f)) { SettingsGroup { half.forEach { row(it) } } } }
        } else SettingsGroup { all.forEach { row(it) } }
        Text("MotoPlay, MGLabs by Mahsun", color = p.muted, fontSize = 13.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

@Composable
fun SettingsPartScreen(s: SettingsSection) {
    val a = LocalActions.current
    val b = settingsItems()
    ScreenScaffold(s.title, onBack = a.back) { ItemGroups(b.list.filter { it.section == s }, b.footers) }
}
