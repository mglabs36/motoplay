package com.motoplay.app.ride

import com.motoplay.app.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.abs

/** Göstergeler için son 2 dakikanın saniyelik geçmişi ve günlük toplamlar. */
data class TeleState(
    val speed: List<Float> = emptyList(),
    val lean: List<Float> = emptyList(),
    val alt: List<Float> = emptyList(),
    val accel: Float = 0f,           // km/sa/sn
    val climbM: Float = 0f,          // bu oturumda toplam tırmanış
    val descentM: Float = 0f,
    val todayKm: Double = 0.0,
    val todayRideMin: Int = 0,
)

object Telemetry {
    const val N = 120
    private val _s = MutableStateFlow(TeleState())
    val state: StateFlow<TeleState> = _s.asStateFlow()
    private var started = false
    private var lastAlt = Double.NaN

    fun start() {
        if (started) return
        started = true
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            var n = 0
            while (true) {
                delay(1000)
                n++
                val r = RideRepo.state.value
                val cur = _s.value
                fun <T> push(l: List<T>, v: T) = (if (l.size >= N) l.drop(l.size - N + 1) else l) + v
                val sp = if (r.hasFix) r.speedKmh else 0f
                val prev = cur.speed.lastOrNull() ?: sp
                var climb = cur.climbM; var desc = cur.descentM
                if (r.hasFix && r.altitudeM != 0.0) {
                    if (lastAlt.isNaN()) lastAlt = r.altitudeM
                    val d = r.altitudeM - lastAlt
                    if (abs(d) >= 3.0) { if (d > 0) climb += d.toFloat() else desc += (-d).toFloat(); lastAlt = r.altitudeM }
                }
                var todayKm = cur.todayKm; var todayMin = cur.todayRideMin
                if (n % 10 == 1) {
                    val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
                    val today = Store.trips.value.filter { it.start >= c.timeInMillis && !it.id.startsWith("gpx") }
                    todayKm = today.sumOf { it.distanceM } / 1000.0
                    todayMin = (today.sumOf { it.movingMs } / 60_000).toInt()
                }
                val liveKm = if (r.recording) r.distanceM / 1000.0 else 0.0
                val liveMin = if (r.recording) (r.movingMs / 60_000).toInt() else 0
                _s.value = cur.copy(
                    speed = push(cur.speed, sp), lean = push(cur.lean, r.leanDeg),
                    alt = push(cur.alt, r.altitudeM.toFloat()),
                    accel = (sp - prev) * 0.6f + cur.accel * 0.4f,
                    climbM = climb, descentM = desc,
                    todayKm = todayKm, todayRideMin = todayMin,
                )
                // canlı sürüşü günlük toplama ekleyerek göster
                _todayLive.value = (todayKm + liveKm) to (todayMin + liveMin)
            }
        }
    }

    private val _todayLive = MutableStateFlow(0.0 to 0)
    val todayLive: StateFlow<Pair<Double, Int>> = _todayLive.asStateFlow()
}
