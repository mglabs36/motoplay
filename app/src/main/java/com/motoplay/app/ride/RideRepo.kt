package com.motoplay.app.ride

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AlertKind { INFO, WARN, DANGER }

data class RideAlert(val text: String, val kind: AlertKind, val time: Long = System.currentTimeMillis())

enum class ZeroState { IDLE, ARMED, RUNNING, DONE }

data class NavGuide(
    val stepIdx: Int,
    val distToStepM: Double,
    val type: String,
    val modifier: String?,
    val exit: Int?,
    val instruction: String,
    val street: String,
    val nextInstruction: String?,
    val nextType: String?,
    val nextModifier: String?,
    val offRoute: Boolean,
    val totalM: Double,
)

data class HourWx(val time: Long, val tempC: Float, val code: Int, val rainProb: Int, val windKmh: Float)
data class DayWx(val time: Long, val code: Int, val maxC: Float, val minC: Float, val rainProb: Int, val windMax: Float, val uvMax: Float, val sunrise: String?, val sunset: String?)

data class Weather(
    val tempC: Float, val code: Int, val windKmh: Float, val time: Long,
    val rainProb: Int = 0, val rainInMin: Int? = null, val sunrise: String? = null, val sunset: String? = null,
    val sunriseMs: Long = 0L, val sunsetMs: Long = 0L,
    val feelsC: Float = tempC, val humidity: Int = 0, val windDir: Int = 0, val gustKmh: Float = 0f,
    val pressure: Float = 0f, val uv: Float = 0f, val precipMm: Float = 0f, val isDay: Boolean = true,
    val visibilityKm: Float? = null, val place: String? = null,
    val hourly: List<HourWx> = emptyList(), val daily: List<DayWx> = emptyList(),
) {
    /** Sürüş konforu: 0-100 */
    val rideScore: Int get() {
        var sc = 100f
        if (feelsC < 15) sc -= (15 - feelsC) * 3.5f
        if (feelsC > 30) sc -= (feelsC - 30) * 4f
        sc -= rainProb * 0.45f
        if (precipMm > 0.1f) sc -= 35
        if (gustKmh > 35) sc -= (gustKmh - 35) * 1.2f
        if (code in 45..48) sc -= 20
        if (code in 71..86 || code >= 95) sc -= 50
        return sc.toInt().coerceIn(0, 100)
    }
    val rideText: String get() = when {
        rideScore >= 75 -> "Sürüş için ideal"
        rideScore >= 50 -> "Sürülebilir, dikkatli ol"
        rideScore >= 25 -> "Zorlu koşullar"
        else -> "Sürüş önerilmez"
    }
}

/** Rotada, geçilecek saate göre beklenen hava. */
data class RouteWx(val distM: Double, val etaMs: Long, val lat: Double, val lon: Double, val tempC: Float, val code: Int, val rainProb: Int, val precipMm: Float, val gustKmh: Float) {
    val bad: String? get() = when {
        code in 71..77 || code in 85..86 || tempC <= 1f -> "Kar / buz riski"
        code >= 95 -> "Fırtına"
        precipMm >= 0.3f || (code in 51..82 && rainProb >= 50) -> "Yağmur"
        gustKmh >= 55f -> "Kuvvetli rüzgar"
        else -> null
    }
}

data class Poi(val name: String, val lat: Double, val lon: Double, val distanceM: Float, val kind: String)

data class RideState(
    // Konum
    val hasFix: Boolean = false,
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
    val accuracy: Float = 0f,
    val speedKmh: Float = 0f,
    val bearing: Float = 0f,
    val altitudeM: Double = 0.0,
    val headingDeg: Float = 0f,
    // Yatış
    val leanDeg: Float = 0f,
    val sessionMaxLeft: Float = 0f,
    val sessionMaxRight: Float = 0f,
    // Kayıt
    val recording: Boolean = false,
    val recordStart: Long = 0L,
    val movingMs: Long = 0L,
    val distanceM: Double = 0.0,
    val maxSpeed: Float = 0f,
    val corners: Int = 0,
    // Yol bilgisi
    val speedLimit: Int? = null,
    val cameraDistanceM: Float? = null,
    val weather: Weather? = null,
    // 0-100
    val zeroState: ZeroState = ZeroState.IDLE,
    val zeroStart: Long = 0L,
    val zeroResultMs: Long = 0L,
    val zeroBestMs: Long = 0L,
    // Güvenlik
    val crashCountdown: Int? = null,
    val crashSent: Boolean = false,
    // Yol koşulu
    val risk: RoadRisk = RoadRisk.NONE,
    val crosswindKmh: Float = 0f,
    val routeWx: List<RouteWx> = emptyList(),
    // Uyarılar
    val alert: RideAlert? = null,
    val serviceRunning: Boolean = false,
    // G-kuvveti (g)
    val gLat: Float = 0f,
    val gLong: Float = 0f,
    val gTrail: List<Pair<Float, Float>> = emptyList(),
    val maxAccelG: Float = 0f,
    val maxBrakeG: Float = 0f,
    val maxLatG: Float = 0f,
    // Tur zamanlayıcı
    val lapLine: com.motoplay.app.data.Place? = null,
    val lapStart: Long = 0L,
    val laps: List<Long> = emptyList(),
    // Rota
    val destination: com.motoplay.app.data.Place? = null,
    val route: List<Pair<Double, Double>> = emptyList(),
    val destRemainingM: Double? = null,
    val destEtaMs: Long? = null,
    val routeLoading: Boolean = false,
    val nav: NavGuide? = null,
    val navVoice: Boolean = true,
    val navRecording: Boolean = false,
    val waypoints: List<com.motoplay.app.data.Place> = emptyList(),
    val curveAheadM: Float? = null,
) {
    val bestLap: Long? get() = laps.minOrNull()
    val avgSpeed: Float get() = if (movingMs > 0) (distanceM / 1000.0 / (movingMs / 3_600_000.0)).toFloat() else 0f
    val overLimit: Boolean get() = speedLimit != null && speedKmh > speedLimit
}

/** Canlı sürüş verisinin tek kaynağı; servis yazar, arayüz okur. */
object RideRepo {
    private val _state = MutableStateFlow(RideState())
    val state: StateFlow<RideState> = _state.asStateFlow()

    /** Uygulama ekranda mı? Arkadayken uzun süre durulursa servis GPS ve sensörleri kapatır. */
    @Volatile var uiVisible = false

    fun update(f: (RideState) -> RideState) = _state.update(f)

    fun alert(text: String, kind: AlertKind = AlertKind.INFO) = _state.update { it.copy(alert = RideAlert(text, kind)) }

    fun clearAlert() = _state.update { it.copy(alert = null) }

    /** Arayüzden gelen istekler: servis bunları dinler. */
    sealed interface Command {
        data object StartRecording : Command
        data object StopRecording : Command
        data object CalibrateLean : Command
        data object ResetMaxLean : Command
        data object ArmZeroTo100 : Command
        data object CancelZeroTo100 : Command
        data object CancelCrash : Command
        data object TestCrash : Command
        data object SaveParking : Command
        data object SetLapLine : Command
        data object StopLaps : Command
        data object ResetG : Command
        data class SetDestination(val place: com.motoplay.app.data.Place) : Command
        data class StartNav(val place: com.motoplay.app.data.Place, val via: List<com.motoplay.app.data.Place> = emptyList()) : Command
        data class AddWaypoint(val place: com.motoplay.app.data.Place) : Command
        data object ClearWaypoints : Command
        data object ToggleNavVoice : Command
        data object Reroute : Command
        data object ClearDestination : Command
    }

    private val _commands = MutableStateFlow<List<Command>>(emptyList())
    val commands: StateFlow<List<Command>> = _commands.asStateFlow()

    fun send(c: Command) { lastSendAt = System.currentTimeMillis(); _commands.update { it + c } }

    /** Servis kapalıyken gelen, 20 sn'den eski istekleri atar. */
    fun dropStale() { if (System.currentTimeMillis() - lastSendAt > 20_000) _commands.value = emptyList() }
    @Volatile private var lastSendAt = 0L

    fun drain(): List<Command> {
        var out: List<Command> = emptyList()
        _commands.update { out = it; emptyList() }
        return out
    }
}
