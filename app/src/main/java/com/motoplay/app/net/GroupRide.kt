package com.motoplay.app.net

import android.content.Context
import com.motoplay.app.data.Store
import com.motoplay.app.ride.AlertKind
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Speaker
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class Member(val id: String, val name: String, val lat: Double, val lon: Double, val speed: Float, val time: Long, val bearing: Float = 0f) {
    val stale: Boolean get() = System.currentTimeMillis() - time > 120_000
}

data class GroupState(
    val code: String? = null,
    val connected: Boolean = false,
    val members: List<Member> = emptyList(),
    val liveTopic: String? = null,
    val liveSentAt: Long = 0L,
    val error: String? = null,
)

/**
 * Grup sürüşü ve canlı konum paylaşımı.
 * Sunucu gerektirmez: ücretsiz ntfy.sh yayın/abone servisi ve rastgele, tahmin edilemez kanal adları kullanılır.
 */
object GroupRide {
    private const val HOST = "https://ntfy.sh/"
    private val _s = MutableStateFlow(GroupState())
    val state: StateFlow<GroupState> = _s.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var groupJob: Job? = null
    private var liveJob: Job? = null
    private val warned = HashSet<String>()

    val myId: String by lazy {
        Store.settings.value.groupMyId.ifBlank {
            val id = com.motoplay.app.data.newId()
            Store.updateSettings { it.copy(groupMyId = id) }; id
        }
    }

    fun newCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars.random() }.joinToString("")
    }

    private fun groupTopic(code: String) = "motoplay-g-" + code.uppercase(Locale.US)

    fun join(code: String) {
        val c = code.trim().uppercase(Locale.US)
        if (c.length < 4) return
        leave(clearSetting = false)
        Store.updateSettings { it.copy(groupCode = c) }
        _s.update { it.copy(code = c, members = emptyList(), error = null) }
        warned.clear()
        groupJob = scope.launch {
            launch { subscribeLoop(groupTopic(c)) }
            while (isActive) {
                publishSelf(groupTopic(c))
                checkLost()
                delay(10_000)
            }
        }
    }

    fun leave(clearSetting: Boolean = true) {
        groupJob?.cancel(); groupJob = null
        _s.update { it.copy(code = null, connected = false, members = emptyList()) }
        if (clearSetting) Store.updateSettings { it.copy(groupCode = null) }
    }

    /** Uygulama açılınca önceki gruba otomatik dön. */
    fun resume() {
        Store.settings.value.groupCode?.let { if (_s.value.code == null) join(it) }
        Store.settings.value.liveTopic?.let { if (_s.value.liveTopic == null && Store.settings.value.liveSharing) startLive(it) }
    }

    private fun post(topic: String, body: String, headers: Map<String, String> = emptyMap()): Boolean = runCatching {
        val con = URL(HOST + topic).openConnection() as HttpURLConnection
        con.requestMethod = "POST"; con.doOutput = true; con.connectTimeout = 10_000; con.readTimeout = 10_000
        con.setRequestProperty("User-Agent", "MotoPlay/4.1")
        headers.forEach { (k, v) -> con.setRequestProperty(k, v) }
        con.outputStream.use { it.write(body.toByteArray()) }
        val ok = con.responseCode in 200..299
        con.disconnect(); ok
    }.getOrDefault(false)

    private fun publishSelf(topic: String) {
        val r = RideRepo.state.value
        if (r.lat.isNaN()) return
        val o = JSONObject().put("id", myId).put("n", Store.settings.value.riderName.ifBlank { "Sürücü" })
            .put("la", r.lat).put("lo", r.lon).put("s", r.speedKmh.toDouble()).put("b", r.bearing.toDouble())
        // mesajlar 1 saat saklanır, böylece yeni katılan hemen herkesi görür
        val ok = post(topic, o.toString())
        _s.update { it.copy(connected = ok || it.connected, error = if (ok) null else "Bağlantı yok, tekrar deneniyor…") }
    }

    private suspend fun subscribeLoop(topic: String) {
        while (currentCoroutineContext().isActive) {
            runCatching {
                val con = URL("$HOST$topic/json?since=10m").openConnection() as HttpURLConnection
                con.connectTimeout = 15_000; con.readTimeout = 90_000
                con.setRequestProperty("User-Agent", "MotoPlay/4.1")
                _s.update { it.copy(connected = true, error = null) }
                BufferedReader(InputStreamReader(con.inputStream)).use { br ->
                    while (currentCoroutineContext().isActive) {
                        val line = br.readLine() ?: break
                        handleLine(line)
                    }
                }
                con.disconnect()
            }.onFailure { if (it is CancellationException) throw it; _s.update { s -> s.copy(connected = false) } }
            delay(3000)
        }
    }

    private fun handleLine(line: String) {
        val ev = runCatching { JSONObject(line) }.getOrNull() ?: return
        if (ev.optString("event") != "message") return
        val m = runCatching { JSONObject(ev.optString("message")) }.getOrNull() ?: return
        val id = m.optString("id")
        if (id.isBlank() || id == myId) return
        val mem = Member(id, m.optString("n", "Sürücü"), m.optDouble("la"), m.optDouble("lo"), m.optDouble("s").toFloat(),
            ev.optLong("time") * 1000L, m.optDouble("b", 0.0).toFloat())
        if (mem.lat.isNaN()) return
        _s.update { s -> s.copy(members = (s.members.filter { it.id != id } + mem).sortedBy { it.name }) }
        if (warned.remove(id)) RideRepo.alert("${mem.name} gruba geri döndü")
    }

    private fun checkLost() {
        val r = RideRepo.state.value
        if (r.lat.isNaN()) return
        _s.value.members.forEach { m ->
            val far = Geo.distanceM(r.lat, r.lon, m.lat, m.lon) > 3000
            if ((m.stale || far) && warned.add(m.id)) {
                val why = if (m.stale) "sinyali kesildi" else "3 km'den fazla geride kaldı"
                RideRepo.alert("${m.name} $why", AlertKind.WARN)
                Speaker.say("${m.name} gruptan koptu")
            }
        }
    }

    // ---------------------------------------------------------- Canlı konum paylaşımı (aile için)
    fun newLiveTopic(): String = "motoplay-l-" + (1..14).map { "abcdefghijkmnpqrstuvwxyz23456789".random() }.joinToString("")
    fun liveLink(topic: String) = HOST + topic

    fun startLive(topic: String) {
        liveJob?.cancel()
        Store.updateSettings { it.copy(liveTopic = topic, liveSharing = true) }
        _s.update { it.copy(liveTopic = topic) }
        liveJob = scope.launch {
            while (isActive) {
                val r = RideRepo.state.value
                if (!r.lat.isNaN()) {
                    val name = Store.settings.value.riderName.ifBlank { "Sürücü" }
                    val link = Geo.mapsLink(r.lat, r.lon)
                    val dest = r.destination?.let { d -> " • hedef: ${d.name}" + (r.destEtaMs?.let { " (varış ${com.motoplay.app.util.Fmt.time(it)})" } ?: "") } ?: ""
                    val text = "$name: ${r.speedKmh.toInt()} km/sa$dest\n$link"
                    val ok = post(topic, text, mapOf("Title" to "MotoPlay canlı konum", "Click" to link, "Tags" to "motorcycle", "Priority" to "1"))
                    if (ok) _s.update { it.copy(liveSentAt = System.currentTimeMillis()) }
                }
                delay(Store.settings.value.liveIntervalSec.coerceAtLeast(15) * 1000L)
            }
        }
    }

    fun stopLive() {
        liveJob?.cancel(); liveJob = null
        _s.value.liveTopic?.let { t -> scope.launch { post(t, "Canlı konum paylaşımı sona erdi.", mapOf("Title" to "MotoPlay")) } }
        Store.updateSettings { it.copy(liveSharing = false) }
        _s.update { it.copy(liveTopic = null) }
    }

    @Suppress("unused") fun init(ctx: Context) = resume()
}
