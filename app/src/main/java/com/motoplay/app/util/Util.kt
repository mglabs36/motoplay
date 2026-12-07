package com.motoplay.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.speech.tts.TextToSpeech
import android.telephony.SmsManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.motoplay.app.data.NavApp
import com.motoplay.app.data.Store
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.*

fun Context.has(perm: String) = ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

object Geo {
    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return (2 * r * atan2(sqrt(a), sqrt(1 - a))).toFloat()
    }

    fun mapsLink(lat: Double, lon: Double) = "https://maps.google.com/?q=%.6f,%.6f".format(Locale.US, lat, lon)

    fun compassName(deg: Float): String {
        val names = listOf("K", "KD", "D", "GD", "G", "GB", "B", "KB")
        return names[(((deg % 360) + 360) % 360 / 45f).roundToInt() % 8]
    }
}

object Fmt {
    private val tr = Locale("tr", "TR")
    fun duration(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }
    fun km(m: Double) = if (m < 1000) "%.0f m".format(m) else "%.1f km".format(tr, m / 1000)
    fun date(t: Long) = SimpleDateFormat("d MMM yyyy HH:mm", tr).format(Date(t))
    fun day(t: Long) = SimpleDateFormat("d MMM yyyy", tr).format(Date(t))
    fun time(t: Long) = SimpleDateFormat("HH:mm", tr).format(Date(t))
    fun money(v: Float) = "%.2f ₺".format(tr, v)
    fun seconds(ms: Long) = "%.2f sn".format(tr, ms / 1000f)
}

/** Sesli uyarılar (kask interkomundan duyulur). */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false

    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("tr", "TR")
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                )
                ready = true
            }
        }
    }

    fun say(text: String, force: Boolean = false) {
        if (!force && !Store.settings.value.voiceAlerts) return
        if (ready) tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "mp" + System.nanoTime())
    }
}

object Sms {
    @SuppressLint("MissingPermission")
    fun send(ctx: Context, phone: String, text: String): Boolean {
        if (!ctx.has(Manifest.permission.SEND_SMS)) return false
        return try {
            val sm: SmsManager = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java)
            else SmsManager.getDefault()
            val parts = sm.divideMessage(text)
            sm.sendMultipartTextMessage(phone, null, parts, null, null)
            true
        } catch (e: Exception) { false }
    }
}

/** Harici navigasyon uygulamalarını açan kısayollar. */
object Nav {
    fun navigate(ctx: Context, lat: Double, lon: Double, walking: Boolean = false) {
        val app = Store.settings.value.navApp
        val intent = when {
            walking -> Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lon&mode=w")).setPackage("com.google.android.apps.maps")
            app == NavApp.WAZE -> Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?ll=$lat,$lon&navigate=yes"))
            app == NavApp.GOOGLE -> Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lon&mode=l")).setPackage("com.google.android.apps.maps")
            else -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon"))
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(intent) } catch (e: ActivityNotFoundException) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) { ctx.toast("Navigasyon uygulaması bulunamadı") }
        }
    }

    fun share(ctx: Context, text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        ctx.startActivity(Intent.createChooser(i, "Paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @SuppressLint("MissingPermission")
    fun call(ctx: Context, phone: String) {
        val action = if (ctx.has(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        try { ctx.startActivity(Intent(action, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { ctx.toast("Arama başlatılamadı") }
    }

    fun openApp(ctx: Context, pkg: String?) {
        val i = pkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) } ?: return
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Gün doğumu / batımı hesabı (NOAA yaklaşık formülü) – otomatik gece modu için. */
object Sun {
    fun isNight(lat: Double, lon: Double, now: Long = System.currentTimeMillis()): Boolean {
        if (lat.isNaN() || lon.isNaN()) {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return h < 7 || h >= 19
        }
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val n = cal.get(Calendar.DAY_OF_YEAR)
        val tzOffsetH = cal.timeZone.getOffset(now) / 3_600_000.0
        val rise = event(n, lat, lon, true, tzOffsetH)
        val set = event(n, lat, lon, false, tzOffsetH)
        val hourNow = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
        if (rise == null || set == null) return false
        return hourNow < rise || hourNow > set
    }

    private fun event(n: Int, lat: Double, lon: Double, rising: Boolean, tz: Double): Double? {
        val zenith = 90.833
        val lngHour = lon / 15
        val t = n + ((if (rising) 6.0 else 18.0) - lngHour) / 24
        val m = 0.9856 * t - 3.289
        var l = m + 1.916 * sin(Math.toRadians(m)) + 0.020 * sin(Math.toRadians(2 * m)) + 282.634
        l = (l + 360) % 360
        var ra = Math.toDegrees(atan(0.91764 * tan(Math.toRadians(l))))
        ra = (ra + 360) % 360
        ra += (floor(l / 90) * 90 - floor(ra / 90) * 90)
        ra /= 15
        val sinDec = 0.39782 * sin(Math.toRadians(l))
        val cosDec = cos(asin(sinDec))
        val cosH = (cos(Math.toRadians(zenith)) - sinDec * sin(Math.toRadians(lat))) / (cosDec * cos(Math.toRadians(lat)))
        if (cosH > 1 || cosH < -1) return null
        var h = if (rising) 360 - Math.toDegrees(acos(cosH)) else Math.toDegrees(acos(cosH))
        h /= 15
        val localT = h + ra - 0.06571 * t - 6.622
        val ut = ((localT - lngHour) % 24 + 24) % 24
        return ((ut + tz) % 24 + 24) % 24
    }
}
