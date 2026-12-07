package com.motoplay.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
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
                    sunriseMs = now - 6 * 3_600_000L, sunsetMs = now + 2 * 3_600_000L + 1_200_000L), zeroBestMs = 4320,
                gLat = 0.42f, gLong = -0.31f, gTrail = (0 until 25).map { i -> (0.5f * kotlin.math.sin(i / 4f)) to (0.4f * kotlin.math.cos(i / 5f)) },
                maxAccelG = 0.48f, maxBrakeG = 0.86f, maxLatG = 0.92f,
                lapLine = Place("Başlangıç", 41.04, 29.0), lapStart = now - 52_340, laps = listOf(98_420L, 95_310L, 96_870L),
                destination = Place("Kilyos Sahili", 41.25, 29.03), destRemainingM = 27_400.0, destEtaMs = now + 31 * 60_000,
                route = (0 until 40).map { i -> (41.0438 + i * 0.005) to (29.0094 + kotlin.math.sin(i / 6.0) * 0.01) },
            )
        }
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
            MotoTheme(Palettes.byId(themeId), Store.settings.value.gaugeStyle) {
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
    @Test fun s11_motorum() = show("20_motorum") { BikeScreen() }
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

    @Test fun s16_kaza() {
        RideRepo.update { it.copy(crashCountdown = 23) }
        root("25_kaza_uyarisi")
        RideRepo.update { it.copy(crashCountdown = null) }
    }
}
