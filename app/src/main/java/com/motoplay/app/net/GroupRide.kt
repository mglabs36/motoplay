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
    val stale: Boolean get() = System.currentTimeMillis() - time > 420_000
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

    private val rnd = java.security.SecureRandom()

    /** 10 karakter (~50 bit): tahmin edilemez. */
    fun newCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..10).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    }

    private var key: javax.crypto.SecretKey? = null

    /** Kanal adı koddan türetilir ama kodu ele vermez; konumlar koddan türetilen anahtarla şifrelenir. */
    private fun derive(code: String): String {
        val spec = javax.crypto.spec.PBEKeySpec(code.toCharArray(), "motoplay-grup-v2".toByteArray(), 60_000, 384)
        val b = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        key = javax.crypto.spec.SecretKeySpec(b.copyOfRange(0, 32), "AES")
        return "motoplay-g2-" + b.copyOfRange(32, 48).joinToString("") { "%02x".format(it) }
    }

    private fun seal(s: String): String {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply { init(javax.crypto.Cipher.ENCRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, iv)) }
        return android.util.Base64.encodeToString(iv + c.doFinal(s.toByteArray()), android.util.Base64.NO_WRAP)
    }

    private fun open(s: String): String? = runCatching {
        val b = android.util.Base64.decode(s, android.util.Base64.NO_WRAP)
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply { init(javax.crypto.Cipher.DECRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, b, 0, 12)) }
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()

    // ntfy ücretsiz hakkı günde 250 mesaj: grup ve canlı paylaşım aynı haktan harcar
    private fun today() = (System.currentTimeMillis() / 86_400_000L).toString()
    private fun sentToday(): Int = Store.local("ntfy_count")?.split(":")?.takeIf { it[0] == today() }?.getOrNull(1)?.toIntOrNull() ?: 0
    @Synchronized private fun countSent() = Store.setLocal("ntfy_count", today() + ":" + (sentToday() + 1))
    /** İki paylaşım birden açıksa hak ikiye bölünür. */
    private fun gapMs(min: Int): Long? = com.motoplay.app.ride.NtfyBudget.intervalSec(sentToday())?.let {
        maxOf(it * (if (groupJob?.isActive == true && liveJob?.isActive == true) 2 else 1), min) * 1000L }
    private const val LIMIT = "Bugünkü ücretsiz paylaşım hakkı doldu, gece yarısı (UTC) yenilenir"

    fun join(code: String) {
        val c = code.trim().uppercase(Locale.US)
        if (c.length < 4) return
        leave(clearSetting = false)
        Store.updateSettings { it.copy(groupCode = c) }
        _s.update { it.copy(code = c, members = emptyList(), error = null) }
        warned.clear()
        groupJob = scope.launch {
            val topic = derive(c)
            launch { subscribeLoop(topic) }
            launch { while (isActive) { delay(15_000); checkLost() } }
            while (isActive) {
                val gap = gapMs(30)
                if (gap == null) { _s.update { it.copy(error = LIMIT) }; delay(10 * 60_000L); continue }
                publishSelf(topic)
                delay(gap)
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
        con.setRequestProperty("User-Agent", "MotoPlay/5.0")
        headers.forEach { (k, v) -> con.setRequestProperty(k, v) }
        con.outputStream.use { it.write(body.toByteArray()) }
        val code = con.responseCode
        con.disconnect()
        if (code in 200..299) countSent()
        else if (code == 429) _s.update { it.copy(error = "Paylaşım servisi yoğun, birazdan tekrar denenecek") }
        code in 200..299
    }.getOrDefault(false)

    private fun publishSelf(topic: String) {
        val r = RideRepo.state.value
        if (r.lat.isNaN()) return
        val o = JSONObject().put("id", myId).put("n", Store.settings.value.riderName.ifBlank { "Sürücü" })
            .put("la", r.lat).put("lo", r.lon).put("s", r.speedKmh.toDouble()).put("b", r.bearing.toDouble())
        // mesajlar 1 saat saklanır, böylece yeni katılan hemen herkesi görür
        val ok = post(topic, seal(o.toString()))
        _s.update { it.copy(connected = ok || it.connected, error = if (ok) null else "Bağlantı yok, tekrar deneniyor…") }
    }

    private suspend fun subscribeLoop(topic: String) {
        while (currentCoroutineContext().isActive) {
            runCatching {
                val con = URL("$HOST$topic/json?since=20m").openConnection() as HttpURLConnection
                con.connectTimeout = 15_000; con.readTimeout = 90_000
                con.setRequestProperty("User-Agent", "MotoPlay/5.0")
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
        val m = runCatching { JSONObject(open(ev.optString("message"))!!) }.getOrNull() ?: return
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
                val gap = gapMs(Store.settings.value.liveIntervalSec.coerceAtLeast(30))
                if (gap == null) { _s.update { it.copy(error = LIMIT) }; delay(10 * 60_000L); continue }
                val r = RideRepo.state.value
                if (!r.lat.isNaN()) {
                    val name = Store.settings.value.riderName.ifBlank { "Sürücü" }
                    val link = Geo.mapsLink(r.lat, r.lon)
                    val dest = r.destination?.let { d -> " • hedef: ${d.name}" + (r.destEtaMs?.let { " (varış ${com.motoplay.app.util.Fmt.time(it)})" } ?: "") } ?: ""
                    val text = "$name: ${r.speedKmh.toInt()} km/sa$dest\n$link"
                    val ok = post(topic, text, mapOf("Title" to "MotoPlay canlı konum", "Click" to link, "Tags" to "motorcycle", "Priority" to "1"))
                    if (ok) _s.update { it.copy(liveSentAt = System.currentTimeMillis()) }
                }
                delay(gap)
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
