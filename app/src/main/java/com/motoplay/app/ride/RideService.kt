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
    private val leanEst = LeanEstimator()
    private var hasGyro = false
    private var leanSmooth = 0f
    /** Titreşim düzeyi (m/s²): GPS yokken motorun durup durmadığını anlamak için. */
    private var motion = 0f
    private var lastGpsAt = 0L
    private val zero = ZeroTimer()
    private var wake: android.os.PowerManager.WakeLock? = null
    private lateinit var live: LiveTrip
    private var crashAt = 0L
    private var crashKind = ""
    private val camWatch = CameraWatcher()
    private var riskSpokenAt = HashMap<RoadRisk, Long>()
    private var wxAt = 0L
    private var wxSpoken = HashSet<String>()
    private var tracker: RouteTracker? = null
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
    private var cameras: List<SpeedCam> = emptyList()
    private var camerasCenter: Location? = null
    private var camerasJob: Job? = null
    private var weatherAt = 0L

    // Mola
    private var rideBlockStart = 0L
    private var lastBreakWarn = 0L
    private var lastPeriodicSms = 0L

    // Düşme algılama
    private val fall = FallDetector()
    private var leanZero: Float? = null
    private var lastImpactCut = 0L
    private var movingSince = 0L
    // Bekleme (pil)
    private var idle = false
    private var idleSince = 0L
    private var trigger: android.hardware.TriggerEventListener? = null
    private var crashTest = false

    private var stopped = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Speaker.init(this)
        createChannels(this)
        live = LiveTrip(filesDir)
        // Android 12+ arka planda ön plan servisine izin vermeyebilir: çökme yerine sessizce kapan
        if (runCatching { startInForeground() }.isFailure) { stopped = true; stopSelf(); return }
        sm = getSystemService(SensorManager::class.java)
        lm = getSystemService(LocationManager::class.java)
        registerSensors()
        registerLocation()
        RideRepo.update { it.copy(serviceRunning = true) }
        // servis kapalıyken birikmiş eski istekler (kayıt, kalibrasyon…) sonradan çalışmasın
        RideRepo.dropStale()
        recoverTrip()
        scope.launch { tickLoop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        if (stopped) { scope.cancel(); super.onDestroy(); return }
        if (RideRepo.state.value.recording) stopRecording(save = true)
        idle = false; trigger?.let { t -> sm.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let { runCatching { sm.cancelTriggerSensor(t, it) } } }
        runCatching { sm.unregisterListener(this) }
        runCatching { lm.removeUpdates(this) }
        RideRepo.update { it.copy(serviceRunning = false) }
        releaseWake()
        com.motoplay.app.obd.ObdLink.stopIfAuto()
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

    @SuppressLint("WakelockTimeout")
    private fun holdWake() {
        // ekran kapalıyken de düşme algılama ve kayıt sürsün
        val w = wake ?: getSystemService(android.os.PowerManager::class.java)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MotoPlay:ride").apply { setReferenceCounted(false) }.also { wake = it }
        runCatching { w.acquire(12 * 3_600_000L) }
    }

    private fun releaseWake() { runCatching { wake?.let { if (it.isHeld) it.release() } } }

    /** Yarım kalan kaydı kurtarır: 10 dakikadan yeniyse devam eder, eskiyse tamamlanmış sürüş olarak kaydeder. */
    private fun recoverTrip() {
        if (RideRepo.state.value.recording) return
        val sv = live.load() ?: return
        if (sv.distanceM < 200) { Store.addTracked(sv.distanceM); live.clear(); return }
        if (System.currentTimeMillis() - sv.savedAt < 10 * 60_000) {
            points = ArrayList(sv.points); lastPointT = sv.points.lastOrNull()?.t ?: 0L
            tripMaxLeft = sv.maxLeft; tripMaxRight = sv.maxRight; tripBest0100 = sv.best0100; tripTitle = sv.title
            rideBlockStart = sv.start; lastPeriodicSms = System.currentTimeMillis()
            RideRepo.update { it.copy(recording = true, recordStart = sv.start, movingMs = sv.movingMs, distanceM = sv.distanceM, maxSpeed = sv.maxSpeed, corners = sv.corners) }
            holdWake()
            RideRepo.alert("Yarım kalan kayda devam ediliyor")
        } else {
            val avg = if (sv.movingMs > 0) (sv.distanceM / 1000 / (sv.movingMs / 3_600_000.0)).toFloat() else 0f
            Store.saveTrip(Trip(TripSummary(newId(), sv.start, sv.savedAt, sv.distanceM, sv.movingMs, sv.maxSpeed, avg, sv.maxLeft, sv.maxRight, sv.corners,
                sv.best0100, sv.title, Store.settings.value.bikeId), thin(sv.points)))
            live.clear()
            RideRepo.alert("Yarım kalan sürüş kurtarıldı: %.1f km".format(sv.distanceM / 1000))
        }
    }

    private fun saveLive() {
        val s = RideRepo.state.value
        if (!s.recording) return
        runCatching { live.save(LiveTrip.Saved(s.recordStart, System.currentTimeMillis(), s.distanceM, s.movingMs, s.maxSpeed, s.corners, tripMaxLeft, tripMaxRight, tripBest0100, tripTitle, points)) }
    }

    private fun thin(p: List<TripPoint>) = if (p.size > 3000) p.filterIndexed { i, _ -> i % (p.size / 3000 + 1) == 0 || i == p.size - 1 } else p.toList()

    private fun updateNotification() {
        val s = RideRepo.state.value
        val txt = if (s.recording) "Kayıt: %.1f km • %d km/sa".format(s.distanceM / 1000, s.speedKmh.toInt())
        else "Panel açık • %d km/sa".format(s.speedKmh.toInt())
        if (idle) return
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(txt)) }
    }

    // ------------------------------------------------------------------ sensörler
    private fun registerSensors() {
        val g = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
        hasGravitySensor = g != null
        g?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { hasGyro = sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    /**
     * Ekran arkadayken 5 dakika kıpırdamadan durulursa GPS ve hareket sensörleri kapanır. Telefon hareket edince
     * (Android'in düşük güçlü hareket algılayıcısı) ya da uygulama açılınca geri döner.
     */
    private fun checkIdle(now: Long) {
        val s = RideRepo.state.value; val g = com.motoplay.app.net.GroupRide.state.value
        val busy = RideRepo.uiVisible || s.recording || s.destination != null || s.crashCountdown != null || g.code != null || g.liveTopic != null || com.motoplay.app.cam.Dashcam.state.value.recording
        if (busy) { idleSince = 0L; if (idle) leaveIdle(); return }
        if (idle) return
        if (!isStill(now) || s.speedKmh > 3f) { idleSince = 0L; return }
        if (idleSince == 0L) idleSince = now
        if (now - idleSince > 5 * 60_000) enterIdle()
    }

    private fun enterIdle() {
        val motionSensor = sm.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) ?: return // yoksa kapatma: hareketi kaçırırdık
        val t = object : android.hardware.TriggerEventListener() {
            override fun onTrigger(event: android.hardware.TriggerEvent?) { if (idle) leaveIdle() }
        }
        if (!sm.requestTriggerSensor(t, motionSensor)) return
        trigger = t; idle = true
        sm.unregisterListener(this)
        runCatching { lm.removeUpdates(this) }
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification("Beklemede, hareket edince açılır")) }
    }

    private fun leaveIdle() {
        idle = false; idleSince = 0L
        trigger?.let { t -> sm.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let { runCatching { sm.cancelTriggerSensor(t, it) } } }
        trigger = null
        registerSensors(); registerLocation()
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_GRAVITY -> { gravity[0] = e.values[0]; gravity[1] = e.values[1]; gravity[2] = e.values[2] }
            Sensor.TYPE_ACCELEROMETER -> {
                if (!hasGravitySensor) {
                    for (i in 0..2) gravity[i] = 0.9f * gravity[i] + 0.1f * e.values[i]
                }
                leanEst.onAccel(e.values[0], e.values[1], e.values[2])
                if (!hasGyro) { leanEst.onTilt(leanZero ?: Store.settings.value.leanOffset); onLean() }
                val gForce = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / SensorManager.GRAVITY_EARTH
                onImpact(gForce)
            }
            Sensor.TYPE_GYROSCOPE -> {
                leanEst.onGyro(e.values[0], e.values[1], e.values[2], e.timestamp, smoothedSpeed / 3.6f, leanZero ?: Store.settings.value.leanOffset)
                onLean()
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

    private fun onLean() {
        val inv = Store.settings.value.leanInvert
        leanSmooth += 0.35f * ((if (inv) -leanEst.lean else leanEst.lean) - leanSmooth)
        val l = leanSmooth
        // Arayüzü saniyede ~15 kez güncelle (sensör ~50 Hz gelir)
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastLeanPublish < 66) return
        lastLeanPublish = nowMs
        RideRepo.state.value.let { BlackBox.sample(it.lat, it.lon, it.speedKmh, l) }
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
        motion += 0.02f * (sqrt(lx * lx + ly * ly + lz * lz) - motion)
        val gx = gravity[0]; val gy = gravity[1]
        val n = sqrt(gx * gx + gy * gy)
        if (n < 3f) return
        var lat = (lx * gy - ly * gx) / n / SensorManager.GRAVITY_EARTH
        val lon = -lz / SensorManager.GRAVITY_EARTH
        if (Store.settings.value.leanInvert) lat = -lat
        gLatS += 0.2f * (lat - gLatS)
        gLongS += 0.2f * (lon - gLongS)
    }

    /** Motor gerçekten duruyor mu? GPS taze değilse hız yerine titreşime bakılır. */
    private fun isStill(now: Long): Boolean = if (now - lastGpsAt < 4000) smoothedSpeed < 5f else motion < 0.45f

    private fun recentMaxSpeed(windowMs: Long = 10_000): Float {
        val now = System.currentTimeMillis()
        return recentSpeeds.filter { now - it.first <= windowMs }.maxOfOrNull { it.second } ?: 0f
    }

    private fun onImpact(g: Float) {
        BlackBox.impact(g)
        val st = Store.settings.value
        if (!st.crashDetection || RideRepo.state.value.crashCountdown != null) return
        if (g < st.crashG) return
        val now = System.currentTimeMillis()
        if (now - lastImpactCut < 20_000) return
        val fast = recentMaxSpeed() > 15f
        fall.onImpact(now, fast)
        // Kaza olabilir: süren videoyu hemen kapat ki telefon kapansa da görüntü sağlam kalsın
        if (fast) { lastImpactCut = now; scope.launch { delay(4000); com.motoplay.app.cam.Dashcam.cut() } }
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
        smoothedSpeed = if (spd < 2f) 0f else smoothedSpeed + 0.65f * (spd - smoothedSpeed)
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
        if (isGps) lastGpsAt = now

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
        if (isGps) handleZeroTo100(spd, loc.time)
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

    private fun handleZeroTo100(v: Float, t: Long) {
        val s = RideRepo.state.value
        if (s.zeroState != ZeroState.ARMED && s.zeroState != ZeroState.RUNNING) return
        val res = zero.add(v, t)
        if (res != null) {
            if (s.recording && (tripBest0100 == 0L || res < tripBest0100)) tripBest0100 = res
            RideRepo.update { it.copy(zeroState = ZeroState.DONE, zeroResultMs = res, zeroBestMs = if (it.zeroBestMs == 0L || res < it.zeroBestMs) res else it.zeroBestMs) }
            Speaker.say("Sıfırdan yüze %.1f saniye".format(res / 1000f))
        } else if (zero.running && s.zeroState == ZeroState.ARMED) RideRepo.update { it.copy(zeroState = ZeroState.RUNNING, zeroStart = zero.startT) }
        else if (!zero.running && s.zeroState == ZeroState.RUNNING) RideRepo.update { it.copy(zeroState = ZeroState.ARMED) }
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
        live.begin(); holdWake()
        if (Store.settings.value.obdAuto) com.motoplay.app.obd.ObdLink.autoStart(this)
        RideRepo.alert(if (auto) "Sürüş algılandı, kayıt başladı" else "Kayıt başladı")
        Speaker.say("Sürüş kaydı başladı")
    }

    private fun stopRecording(save: Boolean) {
        val s = RideRepo.state.value
        if (!s.recording) return
        if (save && s.distanceM > 200) {
            val pts = thin(points)
            val sum = TripSummary(
                id = newId(), start = s.recordStart, end = System.currentTimeMillis(),
                distanceM = s.distanceM, movingMs = s.movingMs, maxSpeed = s.maxSpeed, avgSpeed = s.avgSpeed,
                maxLeanLeft = tripMaxLeft, maxLeanRight = tripMaxRight, corners = s.corners, best0100Ms = tripBest0100,
                title = tripTitle.ifBlank { s.destination?.name ?: "" }, bikeId = Store.settings.value.bikeId,
            )
            tripTitle = ""
            RideRepo.update { it.copy(recording = false) }
            Store.saveTrip(Trip(sum, pts))
            RideRepo.alert("Sürüş kaydedildi: %.1f km".format(s.distanceM / 1000))
            Speaker.say("Sürüş kaydedildi. %.1f kilometre".format(s.distanceM / 1000))
        } else {
            RideRepo.update { it.copy(recording = false) }
            Store.addTracked(s.distanceM) // kısa mesafe de km sayacına işlensin
            if (save) RideRepo.alert("Sürüş çok kısa olduğu için kaydedilmedi")
        }
        live.clear(); releaseWake()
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
        // GPS kesildiyse son hızı donmuş halde gösterme
        if (lastGpsAt > 0 && now - lastGpsAt > 6000 && RideRepo.state.value.let { it.hasFix || it.speedKmh > 0f }) {
            smoothedSpeed = 0f
            RideRepo.update { it.copy(hasFix = false, speedKmh = 0f) }
        }
        if (n % 10 == 0) saveLive()
        val s = RideRepo.state.value
        val speed = s.speedKmh

        // Hareket süresi
        if (s.recording && speed > 3f) RideRepo.update { it.copy(movingMs = it.movingMs + 1000) }

        // Otomatik başlat / durdur
        if (speed > 12f) { if (fastSince == 0L) fastSince = now; stillSince = 0L } else fastSince = 0L
        if (speed < 3f && isStill(now)) { if (stillSince == 0L) stillSince = now } else stillSince = 0L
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
                camerasJob = scope.launch {
                    val off = com.motoplay.app.net.OfflineData.camerasNear(this@RideService, loc.latitude, loc.longitude, 7000)
                    if (off.isNotEmpty()) cameras = off
                    runCatching { OsmApi.speedCameras(loc.latitude, loc.longitude, 6000) }.onSuccess { on ->
                        cameras = on + off.filter { o -> on.none { GeoMath.distanceM(it.lat, it.lon, o.lat, o.lon) < 40 } }
                    }.onFailure { if (off.isEmpty()) camerasCenter = null }
                }
            }
            val hit = camWatch.check(cameras, loc.latitude, loc.longitude, s.bearing, speed, st.cameraDirection)
            RideRepo.update { it.copy(cameraDistanceM = hit?.distM?.toFloat()) }
            if (hit != null && hit.warn) {
                val r = ((hit.distM / 100).toInt() * 100).coerceAtLeast(100)
                val lim = hit.cam.limit?.let { ", sınır $it" } ?: ""
                RideRepo.alert("Hız kamerası: $r m$lim", AlertKind.WARN)
                Speaker.say("Hız kamerası, $r metre$lim")
                WatchAlerts.show(this, "Hız kamerası", "$r m$lim")
            }
        } else if (s.cameraDistanceM != null) RideRepo.update { it.copy(cameraDistanceM = null) }

        checkRoad(now, s, st)
        checkRouteWeather(now, s, st)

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

        checkIdle(now)

        // Periyodik konum SMS'i
        if (st.periodicLocationSms && s.recording && st.emergencyContacts.isNotEmpty() && !s.lat.isNaN() &&
            now - lastPeriodicSms > st.periodicLocationMin * 60_000L) {
            lastPeriodicSms = now
            val txt = "MotoPlay konum paylaşımı: " + Geo.mapsLink(s.lat, s.lon)
            st.emergencyContacts.forEach { Sms.send(this, it.phone, txt) }
        }

        if (n % 5 == 0) updateNotification()
    }

    /** Yan rüzgar, buzlanma ve kaygan zemin. */
    private fun checkRoad(now: Long, s: RideState, st: com.motoplay.app.data.AppSettings) {
        val w = s.weather
        if (w == null || now - w.time > 60 * 60_000) { if (s.risk != RoadRisk.NONE) RideRepo.update { it.copy(risk = RoadRisk.NONE, crosswindKmh = 0f) }; return }
        val head = if (s.speedKmh > 8f) s.bearing else s.headingDeg
        val gust = maxOf(w.windKmh, w.gustKmh)
        val risk = RoadConditions.evaluate(w.tempC, w.humidity, w.precipMm, w.code, w.windKmh, w.gustKmh, w.windDir, head)
        RideRepo.update { it.copy(risk = risk, crosswindKmh = RoadConditions.crosswind(gust, w.windDir, head)) }
        if (!st.roadAlerts || !s.recording || s.speedKmh < 20f || risk == RoadRisk.NONE || risk == RoadRisk.WET) return
        if (now - (riskSpokenAt[risk] ?: 0L) < 30 * 60_000) return
        riskSpokenAt[risk] = now
        val t = when (risk) {
            RoadRisk.ICE -> "Buzlanma riski, hava ${Math.round(w.tempC)} derece"
            RoadRisk.CROSSWIND -> "Yan rüzgar, saatte ${Math.round(gust)} kilometreye kadar"
            else -> "Kuvvetli rüzgar, saatte ${Math.round(gust)} kilometreye kadar"
        }
        RideRepo.alert(t, AlertKind.WARN); Speaker.say("Dikkat. $t"); WatchAlerts.show(this, risk.label, t)
    }

    private var wxJob: Job? = null

    /** Rota boyunca, varılacak saate göre hava. */
    private fun checkRouteWeather(now: Long, s: RideState, st: com.motoplay.app.data.AppSettings) {
        val tr = tracker
        if (s.destination == null || tr == null || tr.totalM < 8000) { if (s.routeWx.isNotEmpty()) RideRepo.update { it.copy(routeWx = emptyList()) }; return }
        if (wxJob?.isActive == true || now - wxAt < 20 * 60_000) return
        wxAt = now
        val rem = tr.remainingM; val eta = s.destEtaMs ?: return
        val n = (rem / 20_000).toInt().coerceIn(1, 9)
        val samples = (1..n).map { k ->
            val target = tr.doneM + rem * k / n
            val i = tr.cum.indexOfFirst { it >= target }.let { if (it < 0) routePts.size - 1 else it }
            Triple(rem * k / n, routePts[i], now + ((eta - now) * k / n))
        }
        wxJob = scope.launch {
            runCatching { OsmApi.routeWeather(samples) }.onSuccess { list ->
                RideRepo.update { it.copy(routeWx = list) }
                val b = list.firstOrNull { it.bad != null }
                if (b != null && st.routeWxAlerts && wxSpoken.add(b.bad!!)) {
                    val min = ((b.etaMs - System.currentTimeMillis()) / 60_000).coerceAtLeast(1)
                    RideRepo.alert("Rotada ${b.bad!!.lowercase(java.util.Locale("tr"))}: ${(b.distM / 1000).toInt()} km sonra, ~$min dk", AlertKind.WARN)
                    Speaker.say("Rotada, yaklaşık $min dakika sonra ${b.bad!!.lowercase(java.util.Locale("tr"))} bekleniyor")
                }
            }.onFailure { wxAt = now - 17 * 60_000 }
        }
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
        tracker = RouteTracker(r.points)
        wxAt = 0L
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
        // Rota varken kuş uçuşu yakınlık yetmez: başladığı yere dönen rotalar hemen bitmesin
        val tr = tracker
        val done = if (tr != null && routePts.isNotEmpty()) tr.arrived(straight, s.waypoints.size) else s.waypoints.isEmpty() && straight < 40.0 && routeJob?.isActive != true && now - routeAt > 10_000
        if (done && s.hasFix) {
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
        routePts = emptyList(); steps = emptyList(); tracker = null
        RideRepo.update { it.copy(destination = null, waypoints = emptyList(), curveAheadM = null, route = emptyList(), destRemainingM = null, destEtaMs = null, nav = null, routeLoading = false, routeWx = emptyList()) }
        RideRepo.alert("$name: hedefe ulaştın")
        Speaker.say("Hedefinize ulaştınız")
    }

    private fun updateGuide(now: Long, firstTime: Boolean) {
        val loc = last ?: return
        if (routePts.size < 2) return
        val s = RideRepo.state.value
        val tr = tracker ?: return
        tr.update(loc.latitude, loc.longitude)
        posIdx = tr.idx
        val bd = tr.offM.toFloat()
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
                    WatchAlerts.show(this, NavText.action(st), NavText.distText(distTo) + (NavText.street(st).let { if (it.isBlank()) "" else " • $it" }))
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
        // Duruşu her zaman öğren: yatış göstergesinin sıfırı da buradan gelir
        val fallNow = fall.tick(now, leanEst.ux, leanEst.uy, leanEst.uz, smoothedSpeed, isStill(now))
        leanZero = FallDetector.zeroPoint(st.leanOffset, fall.uprightTilt(), leanEst.tiltRaw)
        if (cd != null) {
            // Sürücü yola devam ediyorsa düşme değildir
            if (smoothedSpeed > 20f) { if (movingSince == 0L) movingSince = now } else movingSince = 0L
            if (!crashTest && movingSince > 0L && now - movingSince >= 5000) {
                movingSince = 0L
                handleCommand(RideRepo.Command.CancelCrash)
                return
            }
            if (cd <= 1) {
                RideRepo.update { it.copy(crashCountdown = null) }
                if (crashTest) {
                    crashTest = false
                    RideRepo.alert("Test tamamlandı. Gerçek durumda acil SMS gönderilirdi.")
                } else {
                    sendSos()
                    if (st.autoCall) scope.launch { delay(8000); if (!Sos.autoCall(this@RideService)) RideRepo.alert("Otomatik arama yapılamadı: Telefon izni gerekli", AlertKind.DANGER) }
                }
            } else {
                RideRepo.update { it.copy(crashCountdown = cd - 1) }
                if (cd % 5 == 0) vibrate()
                if (cd == 10) Speaker.say("On saniye içinde acil durum mesajı gönderilecek", force = true)
            }
            return
        }
        if (!st.crashDetection) { fall.cancel(); return }
        fallNow?.let { crashAt = it.at; crashKind = it.kind; triggerCrash(countdownSec) }
    }

    private fun triggerCrash(sec: Int) {
        holdWake(); saveLive()
        val at = crashAt; val kind = crashKind
        com.motoplay.app.cam.Dashcam.protectCurrent()
        scope.launch { delay((at + 16_000 - System.currentTimeMillis()).coerceAtLeast(0)); BlackBox.save(filesDir, at, kind) }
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
        RideRepo.update { it.copy(crashSent = true) }
        Sos.send(this)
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
        routePts = emptyList(); steps = emptyList(); tracker = null; wxSpoken.clear(); routeAt = 0L; routeFetchedRemaining = 0.0; distSinceRoute = 0.0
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
                val raw = leanEst.tiltRaw
                Store.updateSettings { it.copy(leanOffset = raw) }
                fall.forgetMount(); leanZero = raw
                leanSmooth = 0f; leanEst.reset()
                RideRepo.alert("Yatış açısı sıfırlandı")
            }
            RideRepo.Command.ResetMaxLean -> RideRepo.update { it.copy(sessionMaxLeft = 0f, sessionMaxRight = 0f) }
            RideRepo.Command.ArmZeroTo100 -> {
                zero.reset()
                RideRepo.update { it.copy(zeroState = ZeroState.ARMED, zeroResultMs = 0L) }
                if (smoothedSpeed >= 3f) RideRepo.alert("Ölçüm için önce tamamen dur", AlertKind.INFO)
            }
            RideRepo.Command.CancelZeroTo100 -> RideRepo.update { it.copy(zeroState = ZeroState.IDLE) }
            RideRepo.Command.CancelCrash -> {
                crashTest = false; fall.cancel()
                RideRepo.update { it.copy(crashCountdown = null) }
                RideRepo.alert("Acil durum iptal edildi")
                runCatching { getSystemService(NotificationManager::class.java).cancel(77) }
            }
            RideRepo.Command.TestCrash -> { crashTest = true; RideRepo.update { it.copy(crashCountdown = 10) }; vibrate() }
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
                routePts = emptyList(); steps = emptyList(); tracker = null
                RideRepo.update { it.copy(destination = null, waypoints = emptyList(), curveAheadM = null, route = emptyList(), destRemainingM = null, destEtaMs = null, routeLoading = false, nav = null) }
                Speaker.say("Navigasyon sonlandırıldı")
            }
            RideRepo.Command.ToggleNavVoice -> RideRepo.update { it.copy(navVoice = !it.navVoice) }
            RideRepo.Command.Reroute -> fetchRoute("Rota yeniden hesaplanıyor")
        }
    }
}
