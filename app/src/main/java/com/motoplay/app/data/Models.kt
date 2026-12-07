package com.motoplay.app.data

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().take(8)

/** Kartların (widget) türleri ve izin verilen boyutları (sütun x satır). */
enum class WidgetType(val title: String, val sizes: List<Pair<Int, Int>>) {
    SPEED("Hız", listOf(1 to 1, 2 to 1, 2 to 2, 4 to 2, 2 to 4)),
    LEAN("Yatış açısı", listOf(1 to 1, 2 to 1, 2 to 2)),
    MAX_LEAN("Maks. yatış", listOf(1 to 1, 2 to 1)),
    MUSIC("Müzik", listOf(2 to 1, 2 to 2, 4 to 1, 4 to 2)),
    MAP("Harita", listOf(2 to 1, 2 to 2, 4 to 2, 2 to 4)),
    CLOCK("Saat", listOf(1 to 1, 2 to 1)),
    WEATHER("Hava durumu", listOf(1 to 1, 2 to 1)),
    BATTERY("Pil", listOf(1 to 1)),
    RIDE_TIME("Sürüş süresi", listOf(1 to 1, 2 to 1)),
    DISTANCE("Mesafe", listOf(1 to 1, 2 to 1)),
    AVG_SPEED("Ortalama hız", listOf(1 to 1, 2 to 1)),
    MAX_SPEED("Maks. hız", listOf(1 to 1, 2 to 1)),
    SPEED_LIMIT("Hız sınırı", listOf(1 to 1)),
    COMPASS("Pusula", listOf(1 to 1, 2 to 2)),
    ALTITUDE("Rakım", listOf(1 to 1)),
    ZERO_TO_100("0-100 ölçüm", listOf(1 to 1, 2 to 1, 2 to 2)),
    NAV_SHORTCUTS("Navigasyon kısayolları", listOf(2 to 1, 4 to 1, 2 to 2)),
    PARK("Park yerim", listOf(1 to 1, 2 to 1)),
    FUEL("Yakıt / menzil", listOf(1 to 1, 2 to 1)),
    MAINTENANCE("Bakım", listOf(1 to 1, 2 to 1)),
    CONTACTS("Favori kişiler", listOf(2 to 1, 2 to 2, 4 to 1)),
    RECORD("Sürüş kaydı", listOf(1 to 1, 2 to 1)),
    SOS("Acil durum", listOf(1 to 1)),
    TRIP_METER("Trip A / B", listOf(1 to 1, 2 to 1)),
    ODOMETER("Kilometre sayacı", listOf(1 to 1, 2 to 1)),
    GFORCE("G-kuvveti", listOf(1 to 1, 2 to 2, 2 to 1)),
    LAP_TIMER("Tur zamanlayıcı", listOf(2 to 1, 2 to 2)),
    NAV_ETA("Rota / varış", listOf(2 to 1, 4 to 1, 2 to 2)),
    SUN("Gün ışığı", listOf(1 to 1)),
    NOTIFICATIONS("Bildirimler", listOf(2 to 1, 2 to 2, 4 to 1));

    val category: String get() = when (this) {
        SPEED, LEAN, MAX_LEAN, GFORCE, ZERO_TO_100, LAP_TIMER, MAX_SPEED, AVG_SPEED -> "Sürüş"
        MAP, NAV_ETA, NAV_SHORTCUTS, SPEED_LIMIT, COMPASS, ALTITUDE, PARK -> "Navigasyon"
        MUSIC, CONTACTS, NOTIFICATIONS -> "Medya ve iletişim"
        FUEL, MAINTENANCE, ODOMETER, TRIP_METER, RECORD, RIDE_TIME, DISTANCE -> "Motor ve kayıt"
        WEATHER, SUN, CLOCK, BATTERY -> "Bilgi"
        SOS -> "Güvenlik"
    }

    val desc: String get() = when (this) {
        SPEED -> "GPS hızı: analog, dijital ya da bar gösterge"
        LEAN -> "Anlık yatış açısı ve oturum rekoru"
        MAX_LEAN -> "Sol ve sağ maksimum yatış"
        MUSIC -> "Çalan şarkı, kapak ve kontroller"
        MAP -> "Canlı harita, rota ve sıradaki dönüş"
        CLOCK -> "Büyük saat ve tarih"
        WEATHER -> "Sıcaklık, rüzgar, yağış ihtimali"
        BATTERY -> "Telefon pili"
        RIDE_TIME -> "Kayıt süresi ve hareket süresi"
        DISTANCE -> "Bu sürüşte gidilen mesafe"
        AVG_SPEED -> "Bu sürüşteki ortalama hız"
        MAX_SPEED -> "Bu sürüşteki en yüksek hız"
        SPEED_LIMIT -> "Yolun hız sınırı ve kamera uyarısı"
        COMPASS -> "Gidiş yönü"
        ALTITUDE -> "Deniz seviyesinden yükseklik"
        ZERO_TO_100 -> "0-100 km/sa hızlanma ölçümü"
        NAV_SHORTCUTS -> "Ev, iş, benzinlik, arama"
        PARK -> "Park yerine yürüyüş tarifi"
        FUEL -> "Kalan menzil ve tüketim"
        MAINTENANCE -> "Yaklaşan bakım kalemi"
        CONTACTS -> "Tek dokunuşla arama"
        RECORD -> "Sürüş kaydını başlat / bitir"
        SOS -> "Acil durum ekranı"
        TRIP_METER -> "Sıfırlanabilir Trip A ve B"
        ODOMETER -> "Motorun kilometre sayacı"
        GFORCE -> "Fren, gaz ve viraj G-kuvveti"
        LAP_TIMER -> "Pist turu zamanlayıcı"
        NAV_ETA -> "Hedef, kalan km, varış saati"
        SUN -> "Gün batımına kalan süre"
        NOTIFICATIONS -> "WhatsApp, Telegram vb. son bildirimler"
    }
}

data class WidgetItem(val id: String = newId(), val type: WidgetType, val w: Int, val h: Int)

enum class PageIcon(val label: String) { DASH("Panel"), MAP("Harita"), MUSIC("Müzik"), STATS("İstatistik"), RACE("Pist"), STAR("Favori") }

data class DashPage(val id: String = newId(), val name: String, val icon: PageIcon, val widgets: List<WidgetItem>)

data class LayoutProfile(val id: String = newId(), val name: String, val pages: List<DashPage>)

enum class GaugeStyle(val label: String) { DIGITAL("Dijital"), ANALOG("Analog ibre"), BAR("Bar") }
enum class Transition(val label: String) { SLIDE("Kayma"), FADE("Solma"), CUBE("3D küp"), ZOOM("Yakınlaşma") }
enum class IndicatorStyle(val label: String) { DOTS("Sayfa noktaları"), DOCK("Yan dock simgeleri"), BOTH("İkisi de") }
enum class NavApp(val label: String) { GOOGLE("Google Haritalar"), WAZE("Waze"), OSMAND("Yandex / diğer") }

data class Contact(val name: String, val phone: String)

data class Place(val name: String, val lat: Double, val lon: Double)

data class AppSettings(
    // Görünüm
    val themeId: String = "sport",
    val accentArgb: Long = 0L,
    val autoDayNight: Boolean = false,
    val dayThemeId: String = "light",
    val gaugeStyle: GaugeStyle = GaugeStyle.ANALOG,
    val gaugeMax: Int = 220,
    val wallpaperPath: String? = null,
    val wallpaperDim: Float = 0.55f,
    val transition: Transition = Transition.SLIDE,
    val indicator: IndicatorStyle = IndicatorStyle.BOTH,
    val swipeSensitivity: Float = 0.5f,
    val keepScreenOn: Boolean = true,
    val hudMirror: Boolean = true,
    // Sürüş
    val autoRecord: Boolean = true,
    val leanOffset: Float = 0f,
    val leanInvert: Boolean = false,
    val speedLimitAlerts: Boolean = true,
    val speedTolerance: Int = 5,
    val cameraAlerts: Boolean = true,
    val voiceAlerts: Boolean = true,
    val breakReminderMin: Int = 120,
    // Güvenlik
    val crashDetection: Boolean = true,
    val crashG: Float = 4.5f,
    val crashCountdownSec: Int = 30,
    val sosMessage: String = "MotoPlay: Kaza yapmış olabilirim, yanıt veremiyorum. Konumum:",
    val emergencyContacts: List<Contact> = emptyList(),
    val periodicLocationSms: Boolean = false,
    val periodicLocationMin: Int = 30,
    // İletişim
    val favoriteContacts: List<Contact> = emptyList(),
    val autoReply: Boolean = false,
    val autoReplyText: String = "Şu an motordayım, müsait olunca dönerim. (MotoPlay)",
    val readMessages: Boolean = false,
    val callCard: Boolean = true,
    // Navigasyon
    val navApp: NavApp = NavApp.GOOGLE,
    val home: Place? = null,
    val work: Place? = null,
    val savedPlaces: List<Place> = emptyList(),
    val parked: Place? = null,
    val parkedAt: Long = 0L,
    // Bluetooth
    val btDeviceAddress: String? = null,
    val btDeviceName: String? = null,
    val btAutoOpen: Boolean = false,
    // Motor
    val bikeName: String = "Motorum",
    val bikeModel: String = "",
    val bikeYear: String = "",
    val bikePhotoPath: String? = null,
    val tankLiters: Float = 14f,
    val odoBaseKm: Double = 0.0,
    val odoBaseTrackedM: Double = 0.0,
    val totalTrackedM: Double = 0.0,
    // Düzen
    val activeProfileId: String = "",
    val onboarded: Boolean = false,
    val layoutVersion: Int = 0,
    // v2
    val tripAResetM: Double = 0.0,
    val tripAResetAt: Long = 0L,
    val tripBResetM: Double = 0.0,
    val tripBResetAt: Long = 0L,
    val speedAlarm: Int = 0,
    val sunMode: Boolean = false,
    val rainAlerts: Boolean = true,
    val haptics: Boolean = true,
    // v3
    val notifEnabled: Boolean = true,
    val notifApps: List<String> = com.motoplay.app.media.NotifHub.suggested,
    val notifRead: Boolean = false,
    val notifReadAlways: Boolean = false,
    val autoLandscapeLock: Boolean = false,
    val orientationLock: Int = 0,
    val navVoiceDefault: Boolean = true,
    // v4
    val settingsVersion: Int = 0,
    val musicApp: String? = null,
    val mapStyle: String = "auto",
    val customThemes: List<CustomTheme> = emptyList(),
    val recentPlaces: List<Place> = emptyList(),
    val rotationHint: Boolean = true,
)

/** Kullanıcının sıfırdan oluşturduğu tema. Renkler ARGB. */
data class CustomTheme(
    val id: String = "c_" + newId(),
    val name: String = "Temam",
    val isLight: Boolean = false,
    val bg: Long = 0xFF07080A,
    val surface: Long = 0xFF121418,
    val surface2: Long = 0xFF1B1E23,
    val accent: Long = 0xFFFF2B2B,
    val accent2: Long = 0xFFFFFFFF,
    val text: Long = 0xFFF4F5F7,
    val muted: Long = 0xFF8E949C,
    val track: Long = 0xFF24282D,
    val danger: Long = 0xFFFF3B30,
    val good: Long = 0xFF30D158,
    val warn: Long = 0xFFFFB020,
    val glow: Boolean = true,
    val carbon: Boolean = false,
    val digitFont: Int = 0,
    val radius: Int = 26,
    val gauge: String = "ANALOG",
)

data class FuelEntry(
    val id: String = newId(),
    val time: Long,
    val liters: Float,
    val price: Float,
    val odoKm: Double,
    val full: Boolean = true,
)

data class MaintItem(
    val id: String = newId(),
    val name: String,
    val intervalKm: Int = 0,
    val intervalDays: Int = 0,
    val lastKm: Double = 0.0,
    val lastTime: Long = 0L,
)

data class TripPoint(val lat: Double, val lon: Double, val t: Long, val speed: Float, val lean: Float)

data class TripSummary(
    val id: String,
    val start: Long,
    val end: Long,
    val distanceM: Double,
    val movingMs: Long,
    val maxSpeed: Float,
    val avgSpeed: Float,
    val maxLeanLeft: Float,
    val maxLeanRight: Float,
    val corners: Int,
    val best0100Ms: Long,
    val title: String = "",
)

data class Trip(val summary: TripSummary, val points: List<TripPoint>)
