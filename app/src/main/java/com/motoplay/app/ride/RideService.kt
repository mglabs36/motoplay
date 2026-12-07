package com.motoplay.app.ride

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.motoplay.app.MainActivity
import com.motoplay.app.R
import com.motoplay.app.data.Place
import com.motoplay.app.data.Store
import com.motoplay.app.data.Trip
import com.motoplay.app.data.TripPoint
import com.motoplay.app.data.TripSummary
import com.motoplay.app.data.newId
import com.motoplay.app.net.OsmApi
import com.motoplay.app.util.Geo
import com.motoplay.app.util.Sms
import com.motoplay.app.util.Speaker
import com.motoplay.app.util.has
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Ön planda çalışan sürüş servisi:
 * GPS hızı, yatış açısı, pusula, sürüş kaydı, hız sınırı / kamera uyarıları,
 * hava durumu, mola hatırlatıcısı, düşme algılama ve acil SMS.
 */
class RideService : Service(), SensorEventListener, LocationListener {

    companion object {
        const val CH_RIDE = "ride"
        const val CH_ALERT = "alert"
        private const val NOTIF_ID = 42

        fun start(ctx: Context) {
            if (!ctx.has(Manifest.permission.ACCESS_FINE_LOCATION)) return
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, RideService::class.java)) } catch (_: Exception) { }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, RideService::class.java)) }

        fun createChannels(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_RIDE, "Sürüş", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Acil uyarılar", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var sm: SensorManager
    private lateinit var lm: LocationManager

    // Sensör durumları
    private val gravity = FloatArray(3)
    private var hasGravitySensor = false
    private var leanRaw = 0f
    private var leanSmooth = 0f
    private var cornerArmed = false
    private var lastLeanPublish = 0L
    // G-kuvveti
    private var gLatS = 0f
    private var gLongS = 0f
    private var lastTrailAt = 0L
    private val trail = ArrayDeque<Pair<Float, Float>>()
    // Tur
    private var prevLapDist = Float.MAX_VALUE
    // Rota
    private var routeJob: Job? = null
    private var routeAt = 0L
    private var routeFetchedRemaining = 0.0
    private var routeFetchedDur = 0.0
    private var distSinceRoute = 0.0
    private var lastSpeedAlarm = 0L
    // Navigasyon
    private var routePts: List<Pair<Double, Double>> = emptyList()
    private var cum = DoubleArray(0)
    private var stepPts = IntArray(0)
    private var steps: List<OsmApi.Step> = emptyList()
    private var posIdx = 0
    private var offCount = 0
    private val announced = HashMap<Int, MutableSet<Int>>()
    private var tripTitle = ""
    private var lastRainWarn = 0L
    private val rotMat = FloatArray(9)
    private val orient = FloatArray(3)
    private var azimuth = 0f

    // Konum durumları
    private var last: Location? = null
    private var smoothedSpeed = 0f
    private val recentSpeeds = ArrayDeque<Pair<Long, Float>>()

    // Kayıt
    private var points = ArrayList<TripPoint>()
    private var lastPointT = 0L
    private var autoStarted = false
    private var fastSince = 0L
    private var stillSince = 0L
    private var tripMaxLeft = 0f
    private var tripMaxRight = 0f
    private var tripBest0100 = 0L

    // Yol bilgisi
    private var limitJob: Job? = null
    private var lastLimitAt = 0L
    private var lastLimitLoc: Location? = null
    private var limitValidUntil = 0L
    private var overSince = 0L
    private var lastOverWarn = 0L
    private var cameras: List<Pair<Double, Double>> = emptyList()
    private var camerasCenter: Location? = null
    private var camerasJob: Job? = null
    private var lastCamDist = Float.MAX_VALUE
    private val warnedCameras = HashSet<Pair<Double, Double>>()
    private var weatherAt = 0L

    // Mola
    private var rideBlockStart = 0L
    private var lastBreakWarn = 0L
    private var lastPeriodicSms = 0L

    // Düşme algılama
    private var impactAt = 0L
    private var bigLeanSince = 0L
    private var crashTest = false
    private var zeroReady = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Speaker.init(this)
        createChannels(this)
        startInForeground()
        sm = getSystemService(SensorManager::class.java)
        lm = getSystemService(LocationManager::class.java)
        registerSensors()
        registerLocation()
        RideRepo.update { it.copy(serviceRunning = true) }
        scope.launch { tickLoop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        if (RideRepo.state.value.recording) stopRecording(save = true)
        runCatching { sm.unregisterListener(this) }
        runCatching { lm.removeUpdates(this) }
        RideRepo.update { it.copy(serviceRunning = false) }
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ bildirim
    private fun buildNotification(text: String): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CH_RIDE)
            .setSmallIcon(R.drawable.ic_stat_moto)
            .setContentTitle("MotoPlay")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .build()
    }

    private fun startInForeground() {
        val n = buildNotification("Panel hazır")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else startForeground(NOTIF_ID, n)
    }

    private fun updateNotification() {
        val s = RideRepo.state.value
        val txt = if (s.recording) "Kayıt: %.1f km • %d km/sa".format(s.distanceM / 1000, s.speedKmh.toInt())
        else "Panel açık • %d km/sa".format(s.speedKmh.toInt())
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(txt)) }
    }

    // ------------------------------------------------------------------ sensörler
    private fun registerSensors() {
        val g = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
        hasGravitySensor = g != null
        g?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_GRAVITY -> { gravity[0] = e.values[0]; gravity[1] = e.values[1]; gravity[2] = e.values[2]; onGravity() }
            Sensor.TYPE_ACCELEROMETER -> {
                if (!hasGravitySensor) {
                    for (i in 0..2) gravity[i] = 0.9f * gravity[i] + 0.1f * e.values[i]
                    onGravity()
                }
                val gForce = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / SensorManager.GRAVITY_EARTH
                onImpact(gForce)
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> onLinear(e.values[0], e.values[1], e.values[2])
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMat, e.values)
                SensorManager.getOrientation(rotMat, orient)
                azimuth = ((Math.toDegrees(orient[0].toDouble()).toFloat()) + 360f) % 360f
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun onGravity() {
        val st = Store.settings.value
        // Telefon ekranı sürücüye bakacak şekilde takılıdır; ekran düzlemindeki dönüş = yatış.
        leanRaw = Math.toDegrees(atan2(gravity[0].toDouble(), gravity[1].toDouble())).toFloat()
        var lean = normalize(leanRaw - st.leanOffset)
        if (st.leanInvert) lean = -lean
        leanSmooth += 0.15f * (lean - leanSmooth)
        val l = leanSmooth
        // Arayüzü saniyede ~15 kez güncelle (sensör ~50 Hz gelir)
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastLeanPublish < 66) return
        lastLeanPublish = nowMs
        if (nowMs - lastTrailAt > 200) {
            lastTrailAt = nowMs
            trail.addLast(gLatS to gLongS)
            while (trail.size > 30) trail.removeFirst()
        }
        val gl = gLatS; val gn = gLongS
        val tr = trail.toList()
        RideRepo.update { s ->
            val moving = s.speedKmh > 10f
            s.copy(
                gLat = gl, gLong = gn, gTrail = tr,
                maxAccelG = if (moving && gn > s.maxAccelG) gn else s.maxAccelG,
                maxBrakeG = if (moving && -gn > s.maxBrakeG) -gn else s.maxBrakeG,
                maxLatG = if (moving && abs(gl) > s.maxLatG) abs(gl) else s.maxLatG,
                leanDeg = l,
                sessionMaxLeft = if (moving && -l > s.sessionMaxLeft) -l else s.sessionMaxLeft,
                sessionMaxRight = if (moving && l > s.sessionMaxRight) l else s.sessionMaxRight,
            )
        }
        val s = RideRepo.state.value
        if (s.recording && s.speedKmh > 10f) {
            if (-l > tripMaxLeft) tripMaxLeft = -l
            if (l > tripMaxRight) tripMaxRight = l
            if (!cornerArmed && abs(l) > 20f) cornerArmed = true
            if (cornerArmed && abs(l) < 8f) { cornerArmed = false; RideRepo.update { it.copy(corners = it.corners + 1) } }
        }
    }

    /** Ekran düzleminde yerçekimine dik eksen = yanal, ekranın normali = boyuna ivme. */
    private fun onLinear(lx: Float, ly: Float, lz: Float) {
        val gx = gravity[0]; val gy = gravity[1]
        val n = sqrt(gx * gx + gy * gy)
        if (n < 3f) return
        var lat = (lx * gy - ly * gx) / n / SensorManager.GRAVITY_EARTH
        val lon = -lz / SensorManager.GRAVITY_EARTH
        if (Store.settings.value.leanInvert) lat = -lat
        gLatS += 0.2f * (lat - gLatS)
        gLongS += 0.2f * (lon - gLongS)
    }

    private fun normalize(a: Float): Float { var x = a; while (x > 180f) x -= 360f; while (x < -180f) x += 360f; return x }

    private fun recentMaxSpeed(windowMs: Long = 10_000): Float {
        val now = System.currentTimeMillis()
        return recentSpeeds.filter { now - it.first <= windowMs }.maxOfOrNull { it.second } ?: 0f
    }

    private fun onImpact(g: Float) {
        val st = Store.settings.value
        if (!st.crashDetection || RideRepo.state.value.crashCountdown != null) return
        if (g >= st.crashG && recentMaxSpeed() > 15f) impactAt = System.currentTimeMillis()
    }

    // ------------------------------------------------------------------ konum
    @SuppressLint("MissingPermission")
    private fun registerLocation() {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) return
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this, Looper.getMainLooper()) }
        runCatching { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, this, Looper.getMainLooper()) }
        runCatching {
            (lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))
                ?.let { l -> RideRepo.update { it.copy(lat = l.latitude, lon = l.longitude, altitudeM = l.altitude) } }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    override fun onLocationChanged(loc: Location) {
        val isGps = loc.provider == LocationManager.GPS_PROVIDER
        val prev = last
        if (!isGps && prev != null && prev.provider == LocationManager.GPS_PROVIDER && loc.time - prev.time < 10_000) return

        var spd = if (loc.hasSpeed()) loc.speed * 3.6f else {
            if (prev != null && loc.time > prev.time) prev.distanceTo(loc) / ((loc.time - prev.time) / 1000f) * 3.6f else 0f
        }
        if (!isGps) spd = 0f
        smoothedSpeed = if (spd < 2f) 0f else smoothedSpeed + 0.5f * (spd - smoothedSpeed)
        val now = System.currentTimeMillis()
        recentSpeeds.addLast(now to smoothedSpeed)
        while (recentSpeeds.isNotEmpty() && now - recentSpeeds.first().first > 30_000) recentSpeeds.removeFirst()

        val st = RideRepo.state.value
        var addDist = 0.0
        if (isGps && prev != null && st.recording && loc.accuracy < 35f && smoothedSpeed > 2f) {
            val d = prev.distanceTo(loc)
            val dt = (loc.time - prev.time) / 1000f
            if (dt > 0 && d / dt < 100f) addDist = d.toDouble()
        }
        if (isGps || prev == null) last = loc

        val bearing = if (loc.hasBearing() && smoothedSpeed > 8f) loc.bearing else st.bearing
        RideRepo.update { s ->
            s.copy(
                hasFix = isGps && loc.accuracy < 50f,
                lat = loc.latitude, lon = loc.longitude, accuracy = loc.accuracy,
                speedKmh = smoothedSpeed, bearing = bearing,
                altitudeM = if (loc.hasAltitude()) loc.altitude else s.altitudeM,
                distanceM = s.distanceM + addDist,
                maxSpeed = if (s.recording && smoothedSpeed > s.maxSpeed) smoothedSpeed else s.maxSpeed,
            )
        }
        if (st.recording && isGps) addPoint(loc)
        if (isGps && prev != null && smoothedSpeed > 2f) distSinceRoute += prev.distanceTo(loc)
        handleZeroTo100(loc.time)
        if (isGps) handleLap(loc)
    }

    private fun addPoint(loc: Location) {
        val lp = points.lastOrNull()
        val far = lp == null || Geo.distanceM(lp.lat, lp.lon, loc.latitude, loc.longitude) > 10f
        if (far || loc.time - lastPointT > 5000) {
            points.add(TripPoint(loc.latitude, loc.longitude, loc.time, smoothedSpeed, leanSmooth))
            lastPointT = loc.time
        }
    }

    private fun handleLap(loc: Location) {
        val s = RideRepo.state.value
        val line = s.lapLine ?: return
        val d = Geo.distanceM(loc.latitude, loc.longitude, line.lat, line.lon)
        val now = System.currentTimeMillis()
        if (d < 25f && prevLapDist >= 25f && now - s.lapStart > 20_000) {
            val lap = now - s.lapStart
            RideRepo.update { it.copy(laps = it.laps + lap, lapStart = now) }
            val best = (s.laps + lap).minOrNull() == lap
            val m = lap / 60000; val sec = (lap % 60000) / 1000.0
            RideRepo.alert("Tur ${s.laps.size + 1}: %d:%05.2f".format(m, sec) + if (best) "  • EN İYİ" else "")
            Speaker.say("Tur ${s.laps.size + 1}. " + (if (m > 0) "$m dakika " else "") + "%.1f saniye".format(sec) + if (best) ". En iyi tur!" else "")
        }
        prevLapDist = d
    }

    private fun handleZeroTo100(t: Long) {
        val s = RideRepo.state.value
        when (s.zeroState) {
            ZeroState.ARMED -> {
                if (smoothedSpeed < 3f) zeroReady = true
                else if (zeroReady) RideRepo.update { it.copy(zeroState = ZeroState.RUNNING, zeroStart = t) }
            }
            ZeroState.RUNNING -> {
                if (smoothedSpeed < 3f) { RideRepo.update { it.copy(zeroState = ZeroState.ARMED) }; zeroReady = true }
                else if (smoothedSpeed >= 100f) {
                    val res = t - s.zeroStart
                    if (s.recording && (tripBest0100 == 0L || res < tripBest0100)) tripBest0100 = res
                    RideRepo.update {
                        it.copy(zeroState = ZeroState.DONE, zeroResultMs = res,
                            zeroBestMs = if (it.zeroBestMs == 0L || res < it.zeroBestMs) res else it.zeroBestMs)
                    }
                    Speaker.say("Sıfırdan yüze %.1f saniye".format(res / 1000f))
                }
            }
            else -> {}
        }
    }

    // ------------------------------------------------------------------ kayıt
    private fun startRecording(auto: Boolean) {
        if (RideRepo.state.value.recording) return
        autoStarted = auto
        points = ArrayList(); lastPointT = 0L
        tripMaxLeft = 0f; tripMaxRight = 0f; tripBest0100 = 0L
        rideBlockStart = System.currentTimeMillis(); lastBreakWarn = 0L
        lastPeriodicSms = System.currentTimeMillis()
        RideRepo.update {
            it.copy(recording = true, recordStart = System.currentTimeMillis(), movingMs = 0L, distanceM = 0.0, maxSpeed = 0f, corners = 0)
        }
        RideRepo.alert(if (auto) "Sürüş algılandı, kayıt başladı" else "Kayıt başladı")
        Speaker.say("Sürüş kaydı başladı")
    }

    private fun stopRecording(save: Boolean) {
        val s = RideRepo.state.value
        if (!s.recording) return
        RideRepo.update { it.copy(recording = false) }
        if (save && s.distanceM > 200) {
            val pts = if (points.size > 3000) points.filterIndexed { i, _ -> i % (points.size / 3000 + 1) == 0 } else points.toList()
            val sum = TripSummary(
                id = newId(), start = s.recordStart, end = System.currentTimeMillis(),
                distanceM = s.distanceM, movingMs = s.movingMs, maxSpeed = s.maxSpeed, avgSpeed = s.avgSpeed,
                maxLeanLeft = tripMaxLeft, maxLeanRight = tripMaxRight, corners = s.corners, best0100Ms = tripBest0100,
                title = tripTitle.ifBlank { s.destination?.name ?: "" },
            )
            tripTitle = ""
            Store.saveTrip(Trip(sum, pts))
            RideRepo.alert("Sürüş kaydedildi: %.1f km".format(s.distanceM / 1000))
            Speaker.say("Sürüş kaydedildi. %.1f kilometre".format(s.distanceM / 1000))
        } else if (save) RideRepo.alert("Sürüş çok kısa olduğu için kaydedilmedi")
        saveParking(auto = true)
    }

    private fun saveParking(auto: Boolean) {
        val s = RideRepo.state.value
        if (s.lat.isNaN()) { if (!auto) RideRepo.alert("Konum yok, park yeri kaydedilemedi", AlertKind.WARN); return }
        Store.updateSettings { it.copy(parked = Place("Park yerim", s.lat, s.lon), parkedAt = System.currentTimeMillis()) }
        if (!auto) RideRepo.alert("Park yeri kaydedildi")
    }

    // ------------------------------------------------------------------ ana döngü
    private suspend fun tickLoop() {
        var n = 0
        while (scope.isActive) {
            delay(1000)
            n++
            runCatching { tick(n) }
        }
    }

    private fun tick(n: Int) {
        val now = System.currentTimeMillis()
        val st = Store.settings.value
        RideRepo.drain().forEach { handleCommand(it) }
        val s = RideRepo.state.value
        val speed = s.speedKmh

        // Hareket süresi
        if (s.recording && speed > 3f) RideRepo.update { it.copy(movingMs = it.movingMs + 1000) }

        // Otomatik başlat / durdur
        if (speed > 12f) { if (fastSince == 0L) fastSince = now; stillSince = 0L } else fastSince = 0L
        if (speed < 3f) { if (stillSince == 0L) stillSince = now } else stillSince = 0L
        if (st.autoRecord && !s.recording && fastSince > 0 && now - fastSince > 5000) startRecording(auto = true)
        if (st.autoRecord && s.recording && s.destination == null && stillSince > 0 && now - stillSince > 180_000) stopRecording(save = true)

        // Mola hatırlatıcısı
        if (s.recording) {
            if (stillSince > 0 && now - stillSince > 10 * 60_000) { rideBlockStart = now; lastBreakWarn = 0L }
            val ridingMin = (now - rideBlockStart) / 60_000
            if (st.breakReminderMin > 0 && ridingMin >= st.breakReminderMin && (lastBreakWarn == 0L || now - lastBreakWarn > 30 * 60_000)) {
                lastBreakWarn = now
                RideRepo.alert("$ridingMin dakikadır sürüyorsun. Kısa bir mola ver!", AlertKind.WARN)
                Speaker.say("$ridingMin dakikadır sürüyorsunuz. Kısa bir mola vermenizi öneririm.")
            }
        }

        // Hız sınırı
        val loc = last
        if (st.speedLimitAlerts && loc != null && s.hasFix && speed > 5f && limitJob?.isActive != true) {
            val moved = lastLimitLoc?.distanceTo(loc) ?: Float.MAX_VALUE
            if (now - lastLimitAt > 10_000 && (moved > 120f || now - lastLimitAt > 30_000)) {
                lastLimitAt = now; lastLimitLoc = Location(loc)
                limitJob = scope.launch {
                    runCatching { OsmApi.speedLimit(loc.latitude, loc.longitude) }.onSuccess { lim ->
                        if (lim != null) { limitValidUntil = System.currentTimeMillis() + 120_000; RideRepo.update { it.copy(speedLimit = lim) } }
                        else if (System.currentTimeMillis() > limitValidUntil) RideRepo.update { it.copy(speedLimit = null) }
                    }
                }
            }
        }
        if (!st.speedLimitAlerts && s.speedLimit != null) RideRepo.update { it.copy(speedLimit = null) }
        val lim = s.speedLimit
        if (lim != null && speed > lim + st.speedTolerance) {
            if (overSince == 0L) overSince = now
            if (now - overSince > 3000 && now - lastOverWarn > 60_000) {
                lastOverWarn = now
                RideRepo.alert("Hız sınırı $lim km/sa", AlertKind.WARN)
                Speaker.say("Dikkat, hız sınırı $lim")
            }
        } else overSince = 0L

        // Kişisel hız alarmı
        if (st.speedAlarm > 0 && speed > st.speedAlarm && now - lastSpeedAlarm > 30_000) {
            lastSpeedAlarm = now
            RideRepo.alert("Hız alarmı: ${st.speedAlarm} km/sa üstündesin", AlertKind.DANGER)
            Speaker.say("Hız alarmı. ${speed.toInt()} kilometre")
        }

        // Rota ve varış
        handleDestination(now)

        // Hız kameraları
        if (st.cameraAlerts && loc != null && s.hasFix) {
            val c = camerasCenter
            if ((c == null || c.distanceTo(loc) > 3000f) && camerasJob?.isActive != true) {
                camerasCenter = Location(loc)
                camerasJob = scope.launch { runCatching { OsmApi.speedCameras(loc.latitude, loc.longitude, 6000) }.onSuccess { cameras = it } }
            }
            val nearest = cameras.minByOrNull { Geo.distanceM(loc.latitude, loc.longitude, it.first, it.second) }
            if (nearest != null) {
                val d = Geo.distanceM(loc.latitude, loc.longitude, nearest.first, nearest.second)
                val approaching = d < lastCamDist
                lastCamDist = d
                RideRepo.update { it.copy(cameraDistanceM = if (d < 1000f) d else null) }
                if (d < 600f && approaching && speed > 20f && warnedCameras.add(nearest)) {
                    val r = ((d / 100).toInt() * 100).coerceAtLeast(100)
                    RideRepo.alert("Hız kamerası: $r m", AlertKind.WARN)
                    Speaker.say("Hız kamerası, $r metre")
                }
            } else if (s.cameraDistanceM != null) RideRepo.update { it.copy(cameraDistanceM = null) }
        }

        // Hava durumu (15 dk'da bir)
        if (!s.lat.isNaN() && now - weatherAt > 15 * 60_000) {
            weatherAt = now
            val la = s.lat; val lo = s.lon
            scope.launch {
                runCatching { OsmApi.weather(la, lo) }.onSuccess { w ->
                    val wasRain = RideRepo.state.value.weather?.let { OsmApi.isRainy(it.code) } ?: false
                    RideRepo.update { it.copy(weather = w) }
                    if (!wasRain && OsmApi.isRainy(w.code) && RideRepo.state.value.recording) {
                        RideRepo.alert("Yağış var, yol kaygan olabilir", AlertKind.WARN)
                        Speaker.say("Dikkat, bölgede yağış var. Yol kaygan olabilir.")
                    } else if (Store.settings.value.rainAlerts && !OsmApi.isRainy(w.code) && w.rainProb >= 60 &&
                        RideRepo.state.value.recording && System.currentTimeMillis() - lastRainWarn > 60 * 60_000) {
                        lastRainWarn = System.currentTimeMillis()
                        val whenTxt = w.rainInMin?.let { if (it == 0) "yakında" else "yaklaşık $it dakika içinde" } ?: "önümüzdeki 2 saatte"
                        RideRepo.alert("Yağmur bekleniyor (%${w.rainProb}), $whenTxt", AlertKind.WARN)
                        Speaker.say("Yağmur bekleniyor, $whenTxt. Yüzde ${w.rainProb} ihtimal.")
                    }
                }.onFailure { weatherAt = now - 13 * 60_000 }
            }
        }

        // Pusula
        val heading = if (speed > 8f) s.bearing else azimuth
        RideRepo.update { it.copy(headingDeg = heading) }

        // Düşme algılama
        handleCrash(now, st.crashCountdownSec)

        // Periyodik konum SMS'i
        if (st.periodicLocationSms && s.recording && st.emergencyContacts.isNotEmpty() && !s.lat.isNaN() &&
            now - lastPeriodicSms > st.periodicLocationMin * 60_000L) {
            lastPeriodicSms = now
            val txt = "MotoPlay konum paylaşımı: " + Geo.mapsLink(s.lat, s.lon)
            st.emergencyContacts.forEach { Sms.send(this, it.phone, txt) }
        }

        if (n % 5 == 0) updateNotification()
    }

    private fun fetchRoute(reason: String?) {
        val loc = last ?: return
        val dest = RideRepo.state.value.destination ?: return
        routeAt = System.currentTimeMillis()
        routeJob?.cancel()
        RideRepo.update { it.copy(routeLoading = true) }
        if (reason != null) Speaker.say(reason)
        val la = loc.latitude; val lo = loc.longitude
        val br = if (smoothedSpeed > 10f && loc.hasBearing()) loc.bearing else null
        routeJob = scope.launch {
            val via = RideRepo.state.value.waypoints.map { it.lat to it.lon }
            runCatching { OsmApi.route(la, lo, dest.lat, dest.lon, br, via, Store.settings.value.routePref) }.onSuccess { r -> setRoute(r) }.onFailure {
                RideRepo.update { it.copy(routeLoading = false) }
                if (routePts.isEmpty()) RideRepo.alert("Rota alınamadı, tekrar denenecek", AlertKind.WARN)
            }
        }
    }

    private fun setRoute(r: OsmApi.Route) {
        routePts = r.points
        cum = DoubleArray(routePts.size)
        for (i in 1 until routePts.size) cum[i] = cum[i - 1] + Geo.distanceM(routePts[i - 1].first, routePts[i - 1].second, routePts[i].first, routePts[i].second)
        steps = r.steps
        var from = 0
        stepPts = IntArray(steps.size) { k ->
            val st = steps[k]
            var best = from; var bd = Float.MAX_VALUE
            for (i in from until routePts.size) {
                val d = Geo.distanceM(st.lat, st.lon, routePts[i].first, routePts[i].second)
                if (d < bd) { bd = d; best = i }
                if (bd < 3f && i > best + 5) break
            }
            from = best
            best
        }
        posIdx = 0; offCount = 0; announced.clear()
        routeFetchedRemaining = r.distanceM; routeFetchedDur = r.durationS; distSinceRoute = 0.0
        RideRepo.update { it.copy(route = r.points, destRemainingM = r.distanceM, destEtaMs = System.currentTimeMillis() + (r.durationS * 1000).toLong(), routeLoading = false) }
        updateGuide(System.currentTimeMillis(), firstTime = true)
    }

    private fun handleDestination(now: Long) {
        val s = RideRepo.state.value
        val dest = s.destination ?: return
        val loc = last ?: return
        val straight = Geo.distanceM(loc.latitude, loc.longitude, dest.lat, dest.lon).toDouble()
        if (straight < 40.0 && s.hasFix) {
            arrive(dest.name)
            return
        }
        s.waypoints.firstOrNull()?.let { w ->
            val dW = Geo.distanceM(loc.latitude, loc.longitude, w.lat, w.lon)
            // geçildiyse: çok yakın ya da sonraki durağa, bu duraktan daha yakın
            val passed = s.waypoints.getOrNull(1)?.let { n ->
                dW < 400f && Geo.distanceM(loc.latitude, loc.longitude, n.lat, n.lon) < Geo.distanceM(w.lat, w.lon, n.lat, n.lon) - 50f
            } ?: false
            if (dW < 120f || passed) {
                RideRepo.update { it.copy(waypoints = it.waypoints.drop(1)) }
                if (!w.name.startsWith("Rota noktası")) { RideRepo.alert("Durak geçildi: ${w.name}"); Speaker.say("Ara durağa ulaştınız") }
            }
        }
        if (routePts.isEmpty()) {
            if (routeJob?.isActive != true && now - routeAt > 15_000) fetchRoute(null)
            return
        }
        updateGuide(now, firstTime = false)
        checkCurves()
    }

    private fun arrive(name: String) {
        routeJob?.cancel()
        routePts = emptyList(); steps = emptyList()
        RideRepo.update { it.copy(destination = null, waypoints = emptyList(), curveAheadM = null, route = emptyList(), destRemainingM = null, destEtaMs = null, nav = null, routeLoading = false) }
        RideRepo.alert("$name: hedefe ulaştın")
        Speaker.say("Hedefinize ulaştınız")
    }

    private fun updateGuide(now: Long, firstTime: Boolean) {
        val loc = last ?: return
        if (routePts.size < 2) return
        val s = RideRepo.state.value
        // En yakın rota noktası (ileriye doğru pencerede)
        var best = posIdx; var bd = Float.MAX_VALUE
        val lo = (posIdx - 5).coerceAtLeast(0); val hi = (posIdx + 400).coerceAtMost(routePts.size - 1)
        for (i in lo..hi) {
            val d = Geo.distanceM(loc.latitude, loc.longitude, routePts[i].first, routePts[i].second)
            if (d < bd) { bd = d; best = i }
        }
        if (bd > 200f) { // pencere dışında kalmış olabilir: tüm rotada ara
            for (i in routePts.indices) {
                val d = Geo.distanceM(loc.latitude, loc.longitude, routePts[i].first, routePts[i].second)
                if (d < bd) { bd = d; best = i }
            }
        }
        posIdx = best
        val off = bd > 60f && s.hasFix
        offCount = if (off) offCount + 1 else 0
        if (offCount >= 4 && smoothedSpeed > 5f && routeJob?.isActive != true && now - routeAt > 12_000) {
            offCount = 0
            fetchRoute("Rota yeniden hesaplanıyor")
        }
        val total = cum.last()
        val remaining = (total - cum[posIdx]).coerceAtLeast(0.0) + bd.coerceAtMost(80f)
        val eta = now + (routeFetchedDur * (remaining / total.coerceAtLeast(1.0)) * 1000).toLong()

        // Sıradaki manevra
        var k = stepPts.indices.firstOrNull { stepPts[it] > posIdx + 1 && steps[it].type != "depart" } ?: (steps.size - 1)
        if (k < 0) return
        val st = steps[k]
        val distTo = (cum[stepPts[k]] - cum[posIdx]).coerceAtLeast(0.0)
        val nxt = steps.getOrNull(k + 1)

        // Sesli yönlendirme eşikleri
        if (s.navVoice) {
            val th = if (smoothedSpeed > 70f) listOf(1500, 600, 200, 0) else listOf(600, 200, 0)
            val done = announced.getOrPut(k) { mutableSetOf() }
            if (firstTime && k == stepPts.indices.firstOrNull { steps[it].type != "depart" }) {
                Speaker.say("Rota hazır, ${NavText.distText(total)}. " + NavText.spoken(distTo, st))
                th.filter { it >= distTo }.forEach { done.add(it) }
            } else {
                val trigger = th.firstOrNull { t -> t !in done && (if (t == 0) distTo <= 35 else distTo <= t && distTo > t * 0.45) }
                if (trigger != null) {
                    th.filter { it >= trigger }.forEach { done.add(it) }
                    Speaker.say(NavText.spoken(distTo, st), force = true)
                } else th.filter { it > distTo + 50 }.forEach { done.add(it) }
            }
        }
        RideRepo.update {
            it.copy(
                destRemainingM = remaining, destEtaMs = eta,
                nav = NavGuide(
                    k, distTo, st.type, st.modifier, st.exit, NavText.action(st), NavText.street(st),
                    nxt?.let { n -> NavText.action(n) }, nxt?.type, nxt?.modifier, off, total,
                ),
            )
        }
    }

    private val warnedCurves = HashSet<Int>()

    /** Rotada önümüzdeki 120-450 m içinde keskin viraj varsa önceden uyarır. */
    private fun checkCurves() {
        if (!Store.settings.value.curveAlerts || routePts.size < 3 || smoothedSpeed < 35f) {
            if (RideRepo.state.value.curveAheadM != null) RideRepo.update { it.copy(curveAheadM = null) }
            return
        }
        val base = cum[posIdx]
        fun idxAt(d: Double): Int { var i = posIdx; while (i < routePts.size - 1 && cum[i] - base < d) i++; return i }
        fun brg(a: Int, b: Int): Double = Math.toDegrees(Math.atan2(
            (routePts[b].second - routePts[a].second) * Math.cos(Math.toRadians(routePts[a].first)), routePts[b].first - routePts[a].first))
        val look = if (smoothedSpeed > 80f) 450.0 else 300.0
        var d = 120.0
        var found: Pair<Int, Double>? = null
        while (d <= look) {
            val i0 = idxAt(d - 50); val i1 = idxAt(d); val i2 = idxAt(d + 50)
            if (i2 <= i1 || i1 <= i0) { d += 25; continue }
            var ang = Math.abs(brg(i1, i2) - brg(i0, i1)); if (ang > 180) ang = 360 - ang
            if (ang >= 70) { found = i1 to (cum[i1] - base); break }
            d += 25
        }
        // sıradaki manevra zaten bir dönüşse (kavşak) virajı ayrıca söyleme
        val nav = RideRepo.state.value.nav
        val f = found
        if (f != null && (nav == null || Math.abs(nav.distToStepM - f.second) > 80)) {
            RideRepo.update { it.copy(curveAheadM = f.second.toFloat()) }
            val key = f.first / 8
            if (warnedCurves.add(key)) {
                RideRepo.alert("Keskin viraj ${f.second.toInt()} m ileride", AlertKind.WARN)
                Speaker.say("Dikkat, keskin viraj", force = true)
            }
        } else if (RideRepo.state.value.curveAheadM != null) RideRepo.update { it.copy(curveAheadM = null) }
    }

    private fun handleCrash(now: Long, countdownSec: Int) {
        val s = RideRepo.state.value
        val st = Store.settings.value
        val cd = s.crashCountdown
        if (cd != null) {
            if (cd <= 1) {
                RideRepo.update { it.copy(crashCountdown = null) }
                if (crashTest) {
                    crashTest = false
                    RideRepo.alert("Test tamamlandı. Gerçek durumda acil SMS gönderilirdi.")
                } else sendSos()
            } else {
                RideRepo.update { it.copy(crashCountdown = cd - 1) }
                if (cd % 5 == 0) vibrate()
                if (cd == 10) Speaker.say("On saniye içinde acil durum mesajı gönderilecek", force = true)
            }
            return
        }
        if (!st.crashDetection) return
        // Darbe + ardından durma
        if (impactAt > 0) {
            val dt = now - impactAt
            if (dt in 3000..20000 && s.speedKmh < 5f) { impactAt = 0; triggerCrash(countdownSec) }
            else if (dt > 20000) impactAt = 0
        }
        // Motor yere yatık ve hareketsiz
        if (abs(s.leanDeg) > 65f && s.speedKmh < 5f && recentMaxSpeed(20_000) > 15f) {
            if (bigLeanSince == 0L) bigLeanSince = now
            if (now - bigLeanSince > 4000) { bigLeanSince = 0L; triggerCrash(countdownSec) }
        } else bigLeanSince = 0L
    }

    private fun triggerCrash(sec: Int) {
        RideRepo.update { it.copy(crashCountdown = sec, crashSent = false) }
        RideRepo.alert("Düşme algılandı!", AlertKind.DANGER)
        Speaker.say("Düşme algılandı. İyiyseniz ekrandaki iptal düğmesine basın.", force = true)
        vibrate()
        val pi = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_moto)
            .setContentTitle("Düşme algılandı")
            .setContentText("İyiysen MotoPlay'i açıp iptal et. Aksi halde acil kişilere SMS gidecek.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .build()
        runCatching { getSystemService(NotificationManager::class.java).notify(77, n) }
    }

    private fun sendSos() {
        val s = RideRepo.state.value
        val st = Store.settings.value
        val link = if (s.lat.isNaN()) "(konum alınamadı)" else Geo.mapsLink(s.lat, s.lon)
        val text = "${st.sosMessage} $link"
        var sent = 0
        st.emergencyContacts.forEach { if (Sms.send(this, it.phone, text)) sent++ }
        RideRepo.update { it.copy(crashSent = true) }
        if (sent > 0) {
            RideRepo.alert("Acil durum SMS'i $sent kişiye gönderildi", AlertKind.DANGER)
            Speaker.say("Acil durum mesajı gönderildi", force = true)
        } else {
            RideRepo.alert("SMS gönderilemedi! Acil kişi ve SMS iznini kontrol et.", AlertKind.DANGER)
        }
    }

    private fun vibrate() {
        runCatching {
            val v = getSystemService(Vibrator::class.java)
            val pattern = longArrayOf(0, 400, 200, 400)
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            else v.vibrate(pattern, -1)
        }
    }

    private fun startDestination(p: Place, record: Boolean, via: List<Place> = emptyList()) {
        routeJob?.cancel()
        routePts = emptyList(); steps = emptyList(); routeAt = 0L; routeFetchedRemaining = 0.0; distSinceRoute = 0.0
        warnedCurves.clear()
        RideRepo.update { it.copy(destination = p, waypoints = via, route = emptyList(), destRemainingM = null, destEtaMs = null, routeLoading = true, nav = null) }
        if (record) {
            tripTitle = p.name
            if (!RideRepo.state.value.recording) startRecording(auto = false)
        }
        fetchRoute(null)
    }

    private fun handleCommand(c: RideRepo.Command) {
        when (c) {
            RideRepo.Command.StartRecording -> startRecording(auto = false)
            RideRepo.Command.StopRecording -> stopRecording(save = true)
            RideRepo.Command.CalibrateLean -> {
                val raw = leanRaw
                Store.updateSettings { it.copy(leanOffset = raw) }
                leanSmooth = 0f
                RideRepo.alert("Yatış açısı sıfırlandı")
            }
            RideRepo.Command.ResetMaxLean -> RideRepo.update { it.copy(sessionMaxLeft = 0f, sessionMaxRight = 0f) }
            RideRepo.Command.ArmZeroTo100 -> {
                zeroReady = smoothedSpeed < 3f
                RideRepo.update { it.copy(zeroState = ZeroState.ARMED, zeroResultMs = 0L) }
                if (!zeroReady) RideRepo.alert("Ölçüm için önce tamamen dur", AlertKind.INFO)
            }
            RideRepo.Command.CancelZeroTo100 -> RideRepo.update { it.copy(zeroState = ZeroState.IDLE) }
            RideRepo.Command.CancelCrash -> {
                crashTest = false; impactAt = 0L; bigLeanSince = 0L
                RideRepo.update { it.copy(crashCountdown = null) }
                RideRepo.alert("Acil durum iptal edildi")
                runCatching { getSystemService(NotificationManager::class.java).cancel(77) }
            }
            RideRepo.Command.TestCrash -> { crashTest = true; RideRepo.update { it.copy(crashCountdown = 10) }; vibrate() }
            RideRepo.Command.SendSosNow -> sendSos()
            RideRepo.Command.SaveParking -> saveParking(auto = false)
            RideRepo.Command.SetLapLine -> {
                val s = RideRepo.state.value
                if (s.lat.isNaN() || !s.hasFix) RideRepo.alert("GPS sinyali gerekli", AlertKind.WARN)
                else {
                    prevLapDist = 0f
                    RideRepo.update { it.copy(lapLine = Place("Başlangıç çizgisi", s.lat, s.lon), lapStart = System.currentTimeMillis(), laps = emptyList()) }
                    RideRepo.alert("Başlangıç çizgisi kaydedildi, tur başladı")
                    Speaker.say("Tur zamanlayıcı başladı")
                }
            }
            RideRepo.Command.StopLaps -> RideRepo.update { it.copy(lapLine = null) }
            RideRepo.Command.ResetG -> RideRepo.update { it.copy(maxAccelG = 0f, maxBrakeG = 0f, maxLatG = 0f) }
            is RideRepo.Command.SetDestination -> startDestination(c.place, record = false)
            is RideRepo.Command.StartNav -> startDestination(c.place, record = true, via = c.via)
            is RideRepo.Command.AddWaypoint -> {
                RideRepo.update { it.copy(waypoints = it.waypoints + c.place) }
                RideRepo.alert("Durak eklendi: ${c.place.name}")
                if (RideRepo.state.value.destination != null) fetchRoute("Rota durakla yeniden hesaplanıyor")
            }
            RideRepo.Command.ClearWaypoints -> {
                RideRepo.update { it.copy(waypoints = emptyList()) }
                if (RideRepo.state.value.destination != null) fetchRoute(null)
            }
            RideRepo.Command.ClearDestination -> {
                routeJob?.cancel()
                routePts = emptyList(); steps = emptyList()
                RideRepo.update { it.copy(destination = null, waypoints = emptyList(), curveAheadM = null, route = emptyList(), destRemainingM = null, destEtaMs = null, routeLoading = false, nav = null) }
                Speaker.say("Navigasyon sonlandırıldı")
            }
            RideRepo.Command.ToggleNavVoice -> RideRepo.update { it.copy(navVoice = !it.navVoice) }
            RideRepo.Command.Reroute -> fetchRoute("Rota yeniden hesaplanıyor")
        }
    }
}
