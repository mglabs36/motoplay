package com.motoplay.app.ride

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AlertKind { INFO, WARN, DANGER }

data class RideAlert(val text: String, val kind: AlertKind, val time: Long = System.currentTimeMillis())

enum class ZeroState { IDLE, ARMED, RUNNING, DONE }

data class Weather(
    val tempC: Float, val code: Int, val windKmh: Float, val time: Long,
    val rainProb: Int = 0, val rainInMin: Int? = null, val sunrise: String? = null, val sunset: String? = null,
    val sunriseMs: Long = 0L, val sunsetMs: Long = 0L,
)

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
) {
    val bestLap: Long? get() = laps.minOrNull()
    val avgSpeed: Float get() = if (movingMs > 0) (distanceM / 1000.0 / (movingMs / 3_600_000.0)).toFloat() else 0f
    val overLimit: Boolean get() = speedLimit != null && speedKmh > speedLimit
}

/** Canlı sürüş verisinin tek kaynağı; servis yazar, arayüz okur. */
object RideRepo {
    private val _state = MutableStateFlow(RideState())
    val state: StateFlow<RideState> = _state.asStateFlow()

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
        data object SendSosNow : Command
        data object SaveParking : Command
        data object SetLapLine : Command
        data object StopLaps : Command
        data object ResetG : Command
        data class SetDestination(val place: com.motoplay.app.data.Place) : Command
        data object ClearDestination : Command
    }

    private val _commands = MutableStateFlow<List<Command>>(emptyList())
    val commands: StateFlow<List<Command>> = _commands.asStateFlow()

    fun send(c: Command) = _commands.update { it + c }

    fun drain(): List<Command> {
        var out: List<Command> = emptyList()
        _commands.update { out = it; emptyList() }
        return out
    }
}
