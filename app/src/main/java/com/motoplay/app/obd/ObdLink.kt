package com.motoplay.app.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import com.motoplay.app.data.Store
import com.motoplay.app.ride.AlertKind
import com.motoplay.app.ride.Elm
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.WatchAlerts
import com.motoplay.app.util.Speaker
import com.motoplay.app.util.has
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.UUID

data class ObdState(
    val status: String = "Kapalı", val connected: Boolean = false, val active: Boolean = false,
    val rpm: Int? = null, val coolant: Int? = null, val speed: Int? = null, val load: Int? = null, val throttle: Int? = null, val volt: Float? = null,
    val dtcs: List<String>? = null, val readingDtc: Boolean = false,
)

/** ELM327 (klasik Bluetooth) OBD adaptörü. Yalnız okur; motora hiçbir şey yazmaz ve hata kodu silmez. */
object ObdLink {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val _s = MutableStateFlow(ObdState())
    val state: StateFlow<ObdState> = _s.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var sock: BluetoothSocket? = null
    @Volatile private var wantDtc = false
    private var auto = false
    private var hotWarnAt = 0L

    fun preview(s: ObdState) { _s.value = s }

    fun autoStart(ctx: Context) { if (Store.settings.value.obdAddress != null && job?.isActive != true) { start(ctx); auto = true } }
    fun stopIfAuto() { if (auto) stop() }
    fun readDtcs() { wantDtc = true; _s.update { it.copy(readingDtc = true) } }

    fun stop() {
        auto = false
        job?.cancel(); job = null
        runCatching { sock?.close() }; sock = null
        _s.value = ObdState()
    }

    @SuppressLint("MissingPermission")
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        stop()
        val addr = Store.settings.value.obdAddress ?: return
        if (Build.VERSION.SDK_INT >= 31 && !app.has(Manifest.permission.BLUETOOTH_CONNECT)) { _s.value = ObdState(status = "Bluetooth izni gerekli"); return }
        _s.value = ObdState(status = "Bağlanıyor…", active = true)
        job = scope.launch {
            var wait = 5_000L
            while (isActive) {
                try {
                    val ad = app.getSystemService(BluetoothManager::class.java)?.adapter ?: throw IOException("Bluetooth yok")
                    if (!ad.isEnabled) throw IOException("Bluetooth kapalı")
                    val dev = ad.getRemoteDevice(addr)
                    val so = try { dev.createRfcommSocketToServiceRecord(SPP).also { sock = it; it.connect() } }
                    catch (e: IOException) { runCatching { sock?.close() }; dev.createInsecureRfcommSocketToServiceRecord(SPP).also { sock = it; it.connect() } }
                    wait = 5_000L
                    session(app, so)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    _s.update { ObdState(status = (if (e.message == "Bluetooth kapalı" || e.message == "Bluetooth yok") e.message!! else "Adaptöre ulaşılamadı") + ", tekrar denenecek", active = true, dtcs = it.dtcs) }
                }
                runCatching { sock?.close() }; sock = null
                delay(wait); wait = (wait * 2).coerceAtMost(60_000L)
            }
        }
    }

    private suspend fun ask(s: BluetoothSocket, cmd: String, timeoutMs: Long = 3000): String {
        val inp = s.inputStream
        while (inp.available() > 0) inp.read()
        s.outputStream.write((cmd + "\r").toByteArray()); s.outputStream.flush()
        val sb = StringBuilder(); val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (inp.available() > 0) { val c = inp.read(); if (c < 0) throw IOException("kapandı"); if (c.toChar() == '>') return sb.toString(); sb.append(c.toChar()) }
            else delay(8)
        }
        return sb.toString()
    }

    private suspend fun session(ctx: Context, s: BluetoothSocket) {
        _s.update { it.copy(status = "Motorla konuşuluyor…") }
        ask(s, "ATZ", 4000); ask(s, "ATE0"); ask(s, "ATL0"); ask(s, "ATS1"); ask(s, "ATSP0")
        ask(s, "0100", 12_000) // protokol taraması
        var n = 0; var silent = 0
        while (currentCoroutineContext().isActive) {
            val rpm = Elm.rpm(ask(s, "010C"))
            if (rpm == null) silent++ else silent = 0
            _s.update { it.copy(connected = rpm != null || (it.connected && silent < 8), rpm = if (rpm != null || silent > 3) rpm else it.rpm,
                status = if (silent > 8) "Motor yanıt vermiyor (kontak açık mı?)" else if (rpm != null) "Bağlı" else it.status) }
            when (n % 6) {
                0 -> Elm.coolant(ask(s, "0105")).let { t -> _s.update { it.copy(coolant = t) }; if (t != null) checkHot(ctx, t) }
                1 -> Elm.speed(ask(s, "010D")).let { v -> _s.update { it.copy(speed = v) } }
                2 -> Elm.throttle(ask(s, "0111")).let { v -> _s.update { it.copy(throttle = v) } }
                3 -> Elm.load(ask(s, "0104")).let { v -> _s.update { it.copy(load = v) } }
                4 -> if (n % 30 == 4) Elm.voltage(ask(s, "ATRV")).let { v -> _s.update { it.copy(volt = v) } }
            }
            if (wantDtc) { wantDtc = false; val d = Elm.dtcs(ask(s, "03", 8000)); _s.update { it.copy(dtcs = d, readingDtc = false) } }
            if (silent > 40) throw IOException("yanıt yok")
            n++
            delay(if (silent > 5) 1500 else 60)
        }
    }

    private fun checkHot(ctx: Context, t: Int) {
        val now = System.currentTimeMillis()
        if (t < Store.settings.value.obdMaxTemp || now - hotWarnAt < 120_000) return
        hotWarnAt = now
        RideRepo.alert("Motor harareti yüksek: $t°", AlertKind.DANGER)
        Speaker.say("Dikkat, motor harareti $t derece. Güvenli bir yerde dur.", force = true)
        WatchAlerts.show(ctx, "Motor harareti", "$t°")
    }
}
