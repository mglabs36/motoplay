package com.motoplay.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.motoplay.app.data.*
import com.motoplay.app.media.MediaHub
import com.motoplay.app.media.NowPlaying
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.Weather
import com.motoplay.app.ui.*
import com.motoplay.app.ui.screens.*
import com.motoplay.app.ui.theme.MotoTheme
import com.motoplay.app.ui.theme.Palettes
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Uygulamanın ekran görüntülerini örnek verilerle çıkarır (CI'da çalışır, 'screenshots' dalına yüklenir).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w892dp-h412dp-land-xhdpi")
class ScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun seed() {
        val now = System.currentTimeMillis()
        Store.updateSettings {
            it.copy(
                onboarded = true,
                emergencyContacts = listOf(Contact("Ayşe", "+905551112233"), Contact("Mehmet", "+905554445566")),
                favoriteContacts = listOf(Contact("Ayşe", "+905551112233"), Contact("Can", "+905557778899"), Contact("Ustam", "+905550001122")),
                home = Place("Ev", 41.06, 29.01),
                parked = Place("Park yerim", 41.0442, 29.0101), parkedAt = now - 3_600_000,
                bikeName = "Kara Şimşek", bikeModel = "Yamaha MT-07", bikeYear = "2022", odoBaseKm = 18250.0,
            )
        }
        if (Store.fuel.value.isEmpty()) Store.setFuel(listOf(
            FuelEntry(time = now - 20 * 86_400_000L, liters = 12.1f, price = 520f, odoKm = 17600.0),
            FuelEntry(time = now - 9 * 86_400_000L, liters = 11.4f, price = 498f, odoKm = 17880.0),
            FuelEntry(time = now - 2 * 86_400_000L, liters = 12.6f, price = 556f, odoKm = 18190.0),
        ))
        Store.setMaint(Store.maint.value.mapIndexed { i, m ->
            if (i < 5) m.copy(lastKm = 18250.0 - i * 1500, lastTime = now - i * 40 * 86_400_000L) else m
        })
        if (Store.trips.value.isEmpty()) {
            val pts = (0 until 120).map { i ->
                TripPoint(41.04 + i * 0.0006, 29.0 + kotlin.math.sin(i / 9.0) * 0.004 + i * 0.0003, now - 3_000_000 + i * 20_000L,
                    (40 + 60 * kotlin.math.abs(kotlin.math.sin(i / 14.0))).toFloat(), (35 * kotlin.math.sin(i / 6.0)).toFloat())
            }
            for (d in listOf(0, 1, 3, 4, 6)) {
                Store.saveTrip(Trip(TripSummary(newId(), now - d * 86_400_000L - 3_000_000, now - d * 86_400_000L, 30_000.0 + d * 9000, 2_400_000,
                    148f - d * 5, 62f, 41f, 38f, 57, if (d == 0) 4320 else 0), pts))
            }
        }
        RideRepo.update {
            it.copy(
                hasFix = true, lat = 41.0438, lon = 29.0094, accuracy = 4f, speedKmh = 87f, bearing = 48f, headingDeg = 48f,
                altitudeM = 112.0, leanDeg = -23f, sessionMaxLeft = 41f, sessionMaxRight = 38f,
                recording = true, recordStart = now - 47 * 60_000, movingMs = 41 * 60_000, distanceM = 38_400.0, maxSpeed = 142f, corners = 57,
                speedLimit = 90, weather = Weather(14.5f, 2, 12f, now, rainProb = 20, sunrise = "07:41", sunset = "16:39",
                    sunriseMs = now - 6 * 3_600_000L, sunsetMs = now + 2 * 3_600_000L + 1_200_000L,
                    feelsC = 12.8f, humidity = 68, windDir = 210, gustKmh = 31f, pressure = 1016f, uv = 2f, visibilityKm = 24f,
                    hourly = (0 until 24).map { i -> com.motoplay.app.ride.HourWx(now + i * 3_600_000L, 14.5f - i * 0.3f, if (i in 6..9) 61 else 2, if (i in 6..9) 70 else 10, 12f + i % 5) },
                    daily = (0 until 7).map { i -> com.motoplay.app.ride.DayWx(now + i * 86_400_000L, listOf(2, 3, 61, 0, 1, 80, 2)[i], 16f + i % 3, 9f - i % 2, listOf(10, 20, 80, 5, 10, 60, 15)[i], 18f + i, 3f, "07:4$i", "16:3$i") }),
                zeroBestMs = 4320,
                nav = com.motoplay.app.ride.NavGuide(3, 320.0, "turn", "right", null, "Sağa dönün", "Büyükdere Caddesi", "Dönel kavşaktan 2. çıkıştan çıkın", "roundabout", "right", false, 27400.0),
                gLat = 0.42f, gLong = -0.31f, gTrail = (0 until 25).map { i -> (0.5f * kotlin.math.sin(i / 4f)) to (0.4f * kotlin.math.cos(i / 5f)) },
                maxAccelG = 0.48f, maxBrakeG = 0.86f, maxLatG = 0.92f,
                lapLine = Place("Başlangıç", 41.04, 29.0), lapStart = now - 52_340, laps = listOf(98_420L, 95_310L, 96_870L),
                destination = Place("Kilyos Sahili", 41.25, 29.03), destRemainingM = 27_400.0, destEtaMs = now + 31 * 60_000,
                route = (0 until 40).map { i -> (41.0438 + i * 0.005) to (29.0094 + kotlin.math.sin(i / 6.0) * 0.01) },
            )
        }
        com.motoplay.app.media.NotifHub.preview(sampleNotifs(), showBanner = false)
        MediaHub.preview(NowPlaying(title = "Highway Star", artist = "Deep Purple", album = "Machine Head", playing = true,
            durationMs = 370_000, positionMs = 125_000, appName = "Spotify", pkg = "com.spotify.music"))
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File(System.getProperty("screenshot.dir") ?: "build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(name: String, themeId: String = "sport", content: @Composable () -> Unit) {
        Store.updateSettings { it.copy(themeId = themeId) }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MotoTheme(Palettes.find(themeId, Store.settings.value.customThemes), Store.settings.value.gaugeStyle) {
                CompositionLocalProvider(LocalActions provides AppActions({}, {}, {}, {}, {})) {
                    Box(Modifier.fillMaxSize()) { content() }
                }
            }
        }
        rule.mainClock.advanceTimeBy(2500)
        shot(name)
    }

    private fun root(name: String) {
        rule.mainClock.autoAdvance = false
        rule.setContent { MotoPlayRoot(mutableStateOf(null), {}, {}) }
        rule.mainClock.advanceTimeBy(3000)
        shot(name)
    }

    // ---------------- Panel ----------------
    @Test fun p01_panel_yatay() = root("01_panel_yatay")

    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun p02_panel_dikey() = root("02_panel_dikey")

    @Test fun p03_tema_neon() { Store.updateSettings { it.copy(themeId = "neon", gaugeStyle = GaugeStyle.BAR) }; root("03_tema_neon"); Store.updateSettings { it.copy(themeId = "sport", gaugeStyle = GaugeStyle.ANALOG) } }
    @Test fun p04_tema_aydinlik() { Store.updateSettings { it.copy(themeId = "light", gaugeStyle = GaugeStyle.DIGITAL) }; root("04_tema_aydinlik"); Store.updateSettings { it.copy(themeId = "sport", gaugeStyle = GaugeStyle.ANALOG) } }
    @Test fun p05_tema_retro() { Store.updateSettings { it.copy(themeId = "retro") }; root("05_tema_retro"); Store.updateSettings { it.copy(themeId = "sport") } }


    private fun gaugePage(name: String, vararg items: Triple<com.motoplay.app.data.WidgetType, Int, Int>) {
        val pr = Store.activeProfile
        val page = com.motoplay.app.data.DashPage(name = "Test", icon = com.motoplay.app.data.PageIcon.DASH,
            widgets = items.map { com.motoplay.app.data.WidgetItem(type = it.first, w = it.second, h = it.third) })
        Store.updateActiveProfile { it.copy(pages = listOf(page) + it.pages) }
        root(name)
        Store.updateActiveProfile { pr }
    }
    @Test fun g01_gostergeler1() = gaugePage("42_gostergeler_1",
        Triple(com.motoplay.app.data.WidgetType.SPEED_SPORT, 2, 2), Triple(com.motoplay.app.data.WidgetType.SPEED_CLASSIC, 1, 2) .let { Triple(it.first, 1, 1) },
        Triple(com.motoplay.app.data.WidgetType.SPEED_NEON, 1, 1), Triple(com.motoplay.app.data.WidgetType.SPEED_LCD, 1, 1), Triple(com.motoplay.app.data.WidgetType.SPEED_RING, 1, 1))
    @Test fun g02_gostergeler2() = gaugePage("43_gostergeler_2",
        Triple(com.motoplay.app.data.WidgetType.SPEED_CHRONO, 2, 2), Triple(com.motoplay.app.data.WidgetType.SPEED_HUD, 1, 2) .let { Triple(it.first, 1, 1) },
        Triple(com.motoplay.app.data.WidgetType.RANGE_GAUGE, 1, 1), Triple(com.motoplay.app.data.WidgetType.SPEED_RACE, 2, 1))
    @Test fun g03_gostergeler3() = gaugePage("44_gostergeler_3",
        Triple(com.motoplay.app.data.WidgetType.SPEED_GRAPH, 2, 1), Triple(com.motoplay.app.data.WidgetType.HEADING_TAPE, 2, 1),
        Triple(com.motoplay.app.data.WidgetType.TEMP, 1, 1), Triple(com.motoplay.app.data.WidgetType.WIND, 1, 1), Triple(com.motoplay.app.data.WidgetType.ACCEL, 1, 1), Triple(com.motoplay.app.data.WidgetType.GROUP, 1, 1).let { Triple(com.motoplay.app.data.WidgetType.TODAY, 1, 1) })
    @Test fun s40_istatistik() = show("45_istatistik") { com.motoplay.app.ui.screens.StatsScreen() }
    @Test fun s41_grup() = show("46_grup") { com.motoplay.app.ui.screens.GroupScreen() }
    @Test fun s42_masraf() {
        val d = 86_400_000L; val n = System.currentTimeMillis()
        Store.updateSettings { it.copy(expenses = listOf(
            com.motoplay.app.data.Expense(time = n - 3 * d, category = "Bakım", amount = 2450f, note = "Yağ + filtre"),
            com.motoplay.app.data.Expense(time = n - 40 * d, category = "Parça", amount = 3800f, note = "Zincir dişli seti"),
            com.motoplay.app.data.Expense(time = n - 95 * d, category = "Sigorta", amount = 5200f),
            com.motoplay.app.data.Expense(time = n - 150 * d, category = "Ekipman", amount = 7400f, note = "Kask"))) }
        show("47_masraflar") { com.motoplay.app.ui.screens.ExpensesScreen() }
    }
    @Test fun s43_belgeler() {
        val d = 86_400_000L; val n = System.currentTimeMillis()
        Store.updateSettings { it.copy(docs = listOf(
            com.motoplay.app.data.DocItem(name = "Trafik sigortası", expiry = n + 12 * d, note = "Poliçe 12345"),
            com.motoplay.app.data.DocItem(name = "Araç muayenesi", expiry = n + 210 * d),
            com.motoplay.app.data.DocItem(name = "Ehliyet", expiry = n - 4 * d))) }
        show("48_belgeler") { com.motoplay.app.ui.screens.DocsScreen() }
    }
    @Test fun s44_temalar_gosterge() = show("49_gosterge_secici") { com.motoplay.app.ui.screens.ThemesScreen() }
    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun s45_nav_arama() = show("50_nav_dikey") { com.motoplay.app.ui.screens.NavigationScreen() }

    @Test fun p06_surus_sayfasi() {
        val pr = Store.activeProfile
        Store.updateActiveProfile { it.copy(pages = it.pages.drop(2) + it.pages.take(2)) }
        root("06_surus_sayfasi")
        Store.updateActiveProfile { pr }
    }

    @Test fun p07_araclar_sayfasi() {
        val pr = Store.activeProfile
        Store.updateActiveProfile { it.copy(pages = it.pages.drop(3) + it.pages.take(3)) }
        root("07_araclar_sayfasi")
        Store.updateActiveProfile { pr }
    }

    // ---------------- Ekranlar ----------------
    @Test fun s01_uygulamalar() = show("10_uygulamalar") { AppsScreen() }
    @Test fun s02_muzik() = show("11_muzik") { MusicScreen() }
    @Test fun s03_suruslerim() = show("12_suruslerim") { TripsScreen() }
    @Test fun s04_surus_detay() = show("13_surus_detay") { TripDetailScreen(Store.trips.value.first().id) }
    @Test fun s05_yakit() = show("14_yakit") { FuelScreen() }
    @Test fun s06_bakim() = show("15_bakim") { MaintenanceScreen() }
    @Test fun s07_acil() = show("16_acil") { EmergencyScreen() }
    @Test fun s08_temalar() = show("17_temalar") { ThemesScreen() }
    @Test fun s09_duzen() = show("18_duzen") { LayoutScreen() }
    @Test fun s10_ayarlar() = show("19_ayarlar") { SettingsScreen() }
    @Test fun s11_motorum() = show("20_motorum") { BikeProfileScreen() }
    @Test fun s12_performans() = show("21_performans") { PerformanceScreen() }
    @Test fun s13_hud() = show("22_hud") { HudScreen() }
    @Test fun s14_navigasyon() = show("23_navigasyon") { NavigationScreen() }

    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun s15_izinler() = show("24_izinler_dikey") { PermissionsScreen(onboarding = true) {} }

    @Test fun s17_hizli_ayarlar() = show("26_hizli_ayarlar") { QuickSettingsScreen() }
    @Test fun s18_yedekleme() = show("27_yedekleme") { BackupScreen() }
    @Test fun s19_kurulum() = show("28_kurulum") { OnboardingFlow {} }

    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun s20_ayarlar_dikey() = show("29_ayarlar_dikey") { SettingsScreen() }

    @Test fun s21_duzenleme() = show("30_duzenleme_modu") {
        val n = Store.activeProfile.pages.size
        val ps = androidx.compose.foundation.pager.rememberPagerState { n }
        DashboardScreen(ps, true) {}
    }

    @Test fun p08_pist_profili() {
        val id = Store.settings.value.activeProfileId
        Store.profiles.value.firstOrNull { it.name == "Pist" }?.let { pr -> Store.updateSettings { it.copy(activeProfileId = pr.id) } }
        root("08_pist_profili")
        Store.updateSettings { it.copy(activeProfileId = id) }
    }

    @Test fun s22_navigasyon_surus() = show("31_navigasyon_surus") { DriveScreen() }
    @Test fun s23_hava() = show("32_hava") { WeatherScreen() }
    @Test fun s24_bildirimler() = show("33_bildirimler") { NotificationsScreen() }
    @Test fun s25_hakkinda() = show("34_hakkinda") { AboutScreen() }
    @Test fun s26_motor_duzenle() = show("35_motor_duzenle") { BikeEditScreen() }

    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun s27_muzik_dikey() = show("36_muzik_dikey") { MusicScreen() }

    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun s28_navigasyon_dikey() = show("37_navigasyon_surus_dikey") { DriveScreen() }

    @Test fun s29_bos_hucre() {
        val pr = Store.activeProfile
        Store.updateActiveProfile { it.copy(pages = listOf(it.pages.first().copy(widgets = it.pages.first().widgets.take(2))) + it.pages.drop(1)) }
        show("38_duzenleme_bos_hucre") {
            val ps = androidx.compose.foundation.pager.rememberPagerState { Store.activeProfile.pages.size }
            DashboardScreen(ps, true) {}
        }
        Store.updateActiveProfile { pr }
    }

    @Test fun p09_bildirim_banner() {
        com.motoplay.app.media.NotifHub.preview(sampleNotifs(), showBanner = true)
        root("09_bildirim_banner")
        com.motoplay.app.media.NotifHub.preview(sampleNotifs(), showBanner = false)
    }

    private fun sampleNotifs() = listOf(
        com.motoplay.app.media.InAppNotif("k1", "com.whatsapp", "WhatsApp", "Ayşe", "Akşam yemeğe geliyor musun? 🍝", System.currentTimeMillis() - 60_000, null, null),
        com.motoplay.app.media.InAppNotif("k2", "org.telegram.messenger", "Telegram", "Moto Grup", "Cumartesi 09:00 Kilyos sürüşü, katılan?", System.currentTimeMillis() - 600_000, null, null),
        com.motoplay.app.media.InAppNotif("k3", "com.google.android.gm", "Gmail", "Sigorta", "Poliçe yenileme hatırlatması", System.currentTimeMillis() - 3_600_000, null, null),
    )

    @Test fun s30_tema_editoru() = show("39_tema_editoru") { ThemeEditorScreen(null) }
    @Test fun s31_muzik_yatay() = show("40_muzik_yatay") { MusicScreen() }

    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun s32_navigasyon_dikey() = show("41_navigasyon_dikey") { NavigationScreen() }

    @Test fun p10_tema_okyanus() { Store.updateSettings { it.copy(themeId = "ocean") }; root("10_tema_okyanus"); Store.updateSettings { it.copy(themeId = "sport") } }
    @Test fun p11_tema_altin() { Store.updateSettings { it.copy(themeId = "gold") }; root("11_tema_altin"); Store.updateSettings { it.copy(themeId = "sport") } }

    @Test fun n01_garaj() = show("60_garaj") { GarageScreen() }
    @Test fun n02_obd() {
        com.motoplay.app.obd.ObdLink.preview(com.motoplay.app.obd.ObdState("Bağlı", true, true, 6240, 92, 86, 41, 33, 14.1f, listOf("P0301")))
        show("61_obd") { ObdScreen() }
    }
    @Test fun n03_kamera() = show("62_yol_kamerasi") { DashcamScreen() }
    @Test fun n04_cevrimdisi() = show("63_cevrimdisi") { OfflineScreen() }
    @Test fun n05_karsilastir() = show("64_karsilastir") { CompareScreen(Store.trips.value.first().id) }
    /** Arka planda yüklenen veriyi bekleyip yeniden çeker. */
    private fun showLoaded(name: String, content: @Composable () -> Unit) {
        show(name, content = content)
        repeat(8) { Thread.sleep(250); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeBy(500) }
        shot(name)
    }
    @Test fun n06_isi() = showLoaded("65_isi_haritasi") { HeatmapScreen() }
    @Test fun n07_kaza_kayitlari() {
        val t = 1_700_000_000_000L
        val s = org.json.JSONArray()
        for (i in 0..375) s.put(org.json.JSONArray(listOf(t - 60_000 + i * 200, 41.04, 29.0, if (i < 300) 70.0 + 15 * kotlin.math.sin(i / 20.0) else 0.0, if (i < 300) 20 * kotlin.math.sin(i / 25.0) else 78.0, if (i == 300) 6.8 else 1.1)))
        val f = File(rule.activity.filesDir, "incidents").apply { mkdirs() }
        File(f, "$t.json").writeText(org.json.JSONObject().put("time", t).put("kind", "Sert darbe ve durma").put("s", s).toString())
        showLoaded("66_kaza_kayitlari") { IncidentsScreen("$t") }
    }
    @Test fun n14_karsilastirma_sonucu() { val l = Store.trips.value; show("73_karsilastirma_sonucu") { CompareScreen(l[0].id, l[1].id) } }
    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun n15_kaza_dikey() {
        RideRepo.update { it.copy(crashCountdown = 23) }
        root("74_kaza_uyarisi_dikey")
        RideRepo.update { it.copy(crashCountdown = null) }
    }
    @Test fun n08_guncelleme() {
        val u = com.motoplay.app.work.Updates
        val i = com.motoplay.app.work.Updates.Info("v4.0.40", 40, "https://example.com", "https://example.com/a.apk", null, 15_911_556)
        u.state.value = com.motoplay.app.work.Updates.State(i, com.motoplay.app.work.Updates.Phase.DOWNLOADING, 0.62f)
        show("67_guncelleme") { UpdateScreen() }
        u.state.value = com.motoplay.app.work.Updates.State()
    }
    private fun updateCard(name: String) {
        val u = com.motoplay.app.work.Updates; val old = RideRepo.state.value
        RideRepo.update { it.copy(recording = false, speedKmh = 0f) }
        u.state.value = com.motoplay.app.work.Updates.State(com.motoplay.app.work.Updates.Info("v4.0.40", 40, "https://example.com", "https://example.com/a.apk"))
        root(name)
        u.state.value = com.motoplay.app.work.Updates.State(); RideRepo.update { old }
    }
    @Test fun n16_guncelleme_karti() = updateCard("75_guncelleme_karti")
    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun n17_guncelleme_karti_dikey() = updateCard("76_guncelleme_karti_dikey")
    @Config(qualifiers = "w320dp-h180dp-land-xhdpi")
    @Test fun n09_kucuk_pencere() = show("68_kucuk_pencere") { com.motoplay.app.ui.widgets.PipContent() }
    @Test fun n10_yeni_kartlar() {
        com.motoplay.app.obd.ObdLink.preview(com.motoplay.app.obd.ObdState("Bağlı", true, true, 6240, 92, 86, 41, 33, 14.1f))
        RideRepo.update { it.copy(risk = com.motoplay.app.ride.RoadRisk.CROSSWIND, crosswindKmh = 46f) }
        gaugePage("69_yeni_kartlar", Triple(WidgetType.ROAD, 1, 1), Triple(WidgetType.RPM, 1, 1), Triple(WidgetType.ENGINE_TEMP, 1, 1), Triple(WidgetType.DASHCAM, 1, 1),
            Triple(WidgetType.RPM, 2, 1), Triple(WidgetType.LEAN, 1, 1), Triple(WidgetType.SOS, 1, 1))
        RideRepo.update { it.copy(risk = com.motoplay.app.ride.RoadRisk.NONE) }
    }
    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun n18_ayar_arama() = show("77_ayar_arama") { SettingsScreen("kamera") }
    @Test fun n20_bolum_guvenlik() = show("78_ayar_guvenlik") { SettingsPartScreen(SettingsSection.SAFETY) }
    @Test fun n21_bolum_ekran() = show("79_ayar_ekran") { SettingsPartScreen(SettingsSection.SCREEN) }
    @Test fun n22_bolum_bildirim() = show("80_ayar_bildirim") { SettingsPartScreen(SettingsSection.COMMS) }
    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun n23_bolum_surus() = show("81_ayar_surus_dikey") { SettingsPartScreen(SettingsSection.RIDE) }
    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun n24_hizli_dikey() = show("82_hizli_dikey") { QuickSettingsScreen() }
    @Config(qualifiers = "w412dp-h892dp-port-xhdpi")
    @Test fun n11_uygulamalar_dikey() = show("70_uygulamalar_dikey") { AppsScreen() }
    @Test fun n12_sos() {
        com.motoplay.app.ride.Sos.preview(com.motoplay.app.ride.SosState(listOf(
            com.motoplay.app.ride.SosRow(Contact("Ayşe", "1"), com.motoplay.app.ride.SosStatus.SENT), com.motoplay.app.ride.SosRow(Contact("Mehmet", "2"), com.motoplay.app.ride.SosStatus.RETRY))))
        RideRepo.update { it.copy(crashSent = true) }
        root("71_acil_durum_sonucu")
        RideRepo.update { it.copy(crashSent = false) }; com.motoplay.app.ride.Sos.clear()
    }
    @Test fun n13_rota_havasi() {
        val n = System.currentTimeMillis()
        RideRepo.update { it.copy(routeWx = listOf(com.motoplay.app.ride.RouteWx(12000.0, n + 900_000, 41.1, 29.0, 13f, 2, 20, 0f, 20f), com.motoplay.app.ride.RouteWx(27000.0, n + 1_900_000, 41.2, 29.0, 9f, 61, 80, 1.2f, 35f))) }
        show("72_rota_havasi") { WeatherScreen() }
        RideRepo.update { it.copy(routeWx = emptyList()) }
    }

    @Test fun s16_kaza() {
        RideRepo.update { it.copy(crashCountdown = 23) }
        root("25_kaza_uyarisi")
        RideRepo.update { it.copy(crashCountdown = null) }
    }
}
