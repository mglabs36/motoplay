package com.motoplay.app.ride

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import com.motoplay.app.data.Contact
import com.motoplay.app.data.Store
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Sms
import com.motoplay.app.util.Speaker
import com.motoplay.app.util.has
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class SosStatus(val label: String) { SENDING("Gönderiliyor…"), SENT("Gönderildi"), RETRY("Tekrar deneniyor…"), FAILED("Gönderilemedi") }

data class SosRow(val contact: Contact, val status: SosStatus)
data class SosState(val rows: List<SosRow> = emptyList(), val error: String? = null, val time: Long = 0L)

/**
 * Acil SMS. Sürüş servisinden bağımsız çalışır: servis kapalıyken de hemen gönderir
 * ve telefondan gelen gerçek gönderim sonucunu gösterir.
 */
object Sos {
    private val _s = MutableStateFlow(SosState())
    val state: StateFlow<SosState> = _s.asStateFlow()
    private val main = Handler(Looper.getMainLooper())
    private const val MAX_TRY = 3

    fun preview(s: SosState) { _s.value = s }
    fun clear() { _s.value = SosState() }

    @SuppressLint("MissingPermission")
    private fun location(ctx: Context): Pair<Double, Double>? {
        val r = RideRepo.state.value
        if (!r.lat.isNaN()) return r.lat to r.lon
        if (!ctx.has(Manifest.permission.ACCESS_FINE_LOCATION) && !ctx.has(Manifest.permission.ACCESS_COARSE_LOCATION)) return null
        return runCatching {
            val lm = ctx.getSystemService(LocationManager::class.java)
            lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let { it.latitude to it.longitude }
        }.getOrNull()
    }

    /** @return boş değilse gönderimin neden başlayamadığı. */
    fun send(ctx: Context): String? {
        val app = ctx.applicationContext
        val st = Store.settings.value
        val err = when {
            st.emergencyContacts.isEmpty() -> "Acil kişi eklenmemiş"
            !app.has(Manifest.permission.SEND_SMS) -> "SMS izni verilmemiş"
            else -> null
        }
        if (err != null) {
            _s.value = SosState(error = err, time = System.currentTimeMillis())
            RideRepo.alert("Acil SMS gönderilemedi: $err", AlertKind.DANGER)
            Speaker.say("Acil mesaj gönderilemedi. $err", force = true)
            return err
        }
        val loc = location(app)
        val text = st.sosMessage + " " + (loc?.let { Geo.mapsLink(it.first, it.second) } ?: "(konum alınamadı)")
        _s.value = SosState(st.emergencyContacts.map { SosRow(it, SosStatus.SENDING) }, null, System.currentTimeMillis())
        RideRepo.alert("Acil SMS gönderiliyor…", AlertKind.DANGER)
        st.emergencyContacts.forEach { attempt(app, it, text, 1) }
        return null
    }

    private fun attempt(ctx: Context, c: Contact, text: String, n: Int) {
        Sms.sendTracked(ctx, c.phone, text) { r ->
            when {
                r == Sms.Result.SENT -> { set(c, SosStatus.SENT); report() }
                n < MAX_TRY -> { set(c, SosStatus.RETRY); main.postDelayed({ attempt(ctx, c, text, n + 1) }, 15_000L * n) }
                else -> { set(c, SosStatus.FAILED); report() }
            }
        }
    }

    private fun set(c: Contact, s: SosStatus) = _s.update { st -> st.copy(rows = st.rows.map { if (it.contact == c) it.copy(status = s) else it }) }

    private fun report() {
        val rows = _s.value.rows
        if (rows.isEmpty() || rows.any { it.status == SosStatus.SENDING || it.status == SosStatus.RETRY }) return
        val ok = rows.count { it.status == SosStatus.SENT }
        val msg = when (ok) { rows.size -> "Acil SMS $ok kişiye gönderildi"; 0 -> "Acil SMS gönderilemedi! 112'yi ara."; else -> "Acil SMS $ok/${rows.size} kişiye gönderildi" }
        RideRepo.alert(msg, AlertKind.DANGER)
        Speaker.say(msg, force = true)
    }

    /** İlk acil kişiyi hoparlörden arar. Ekran kapalıyken de çalışması için telefon servisi üzerinden başlatılır. */
    @SuppressLint("MissingPermission")
    fun autoCall(ctx: Context): Boolean {
        val c = Store.settings.value.emergencyContacts.firstOrNull() ?: return false
        if (!ctx.has(Manifest.permission.CALL_PHONE)) return false
        return runCatching {
            ctx.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", c.phone, null),
                Bundle().apply { putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true) })
            true
        }.getOrDefault(false)
    }
}
