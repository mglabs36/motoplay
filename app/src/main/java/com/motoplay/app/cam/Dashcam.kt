package com.motoplay.app.cam

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.view.Display
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.effects.OverlayEffect
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.motoplay.app.MainActivity
import com.motoplay.app.R
import com.motoplay.app.data.Store
import com.motoplay.app.ride.AlertKind
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.util.has
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class CamState(val recording: Boolean = false, val startedAt: Long = 0L, val error: String? = null, val version: Int = 0)

/** Yol kamerası: parça parça kaydeder, yer dolunca en eski korumasız parçayı siler. */
object Dashcam {
    private val _s = MutableStateFlow(CamState())
    val state: StateFlow<CamState> = _s.asStateFlow()
    /** Ekrandaki önizleme alanı (ekran açıkken). */
    val surface = MutableStateFlow<Preview.SurfaceProvider?>(null)
    @Volatile internal var current: File? = null

    internal fun set(f: (CamState) -> CamState) = _s.update(f)
    fun preview(s: CamState) { _s.value = s }

    fun dir(ctx: Context): File = (ctx.getExternalFilesDir("dashcam") ?: File(ctx.filesDir, "dashcam")).apply { mkdirs() }

    fun files(ctx: Context): List<File> = (dir(ctx).listFiles() ?: emptyArray()).filter { it.name.endsWith(".mp4") && it != current && it.length() > 0 }.sortedByDescending { it.name }
    fun isProtected(f: File) = f.name.contains("_KORU")

    fun toggleProtect(f: File): File {
        val n = if (isProtected(f)) f.name.replace("_KORU", "") else f.name.replace(".mp4", "_KORU.mp4")
        val t = File(f.parentFile, n)
        return if (f.renameTo(t)) t.also { changed() } else f
    }

    fun changed() = _s.update { it.copy(version = it.version + 1) }

    private var protectNext = 0

    /** Kaza anında: süren ve önceki iki parça silinmesin. */
    fun protectCurrent() {
        val cur = current ?: return
        protectNext = 1
        cur.parentFile?.listFiles()?.filter { it.name.endsWith(".mp4") && it != cur }?.sortedByDescending { it.name }?.take(2)?.forEach { if (!isProtected(it)) toggleProtect(it) }
    }

    internal var cutter: (() -> Unit)? = null
    /** Süren parçayı kapatıp yenisine geçer (sert darbede). */
    fun cut() { cutter?.invoke() }

    internal fun finished(f: File) {
        if (protectNext > 0) { protectNext--; if (!isProtected(f)) toggleProtect(f) }
        changed()
    }

    internal fun prune(ctx: Context) {
        val max = Store.settings.value.camMaxGb * 1024L * 1024 * 1024
        val all = files(ctx)
        var total = all.sumOf { it.length() }
        var free = dir(ctx).usableSpace
        for (f in all.reversed()) {
            if (total <= max && free > 700L * 1024 * 1024) break
            if (isProtected(f)) continue
            val l = f.length()
            if (f.delete()) { total -= l; free += l }
        }
    }

    fun start(ctx: Context): Boolean {
        if (!ctx.has(Manifest.permission.CAMERA)) return false
        return runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, DashcamService::class.java)); true }.getOrDefault(false)
    }

    fun stop(ctx: Context) { ctx.stopService(Intent(ctx, DashcamService::class.java)) }
}

class DashcamService : LifecycleService() {
    private var rec: Recording? = null
    private var provider: ProcessCameraProvider? = null
    private var effect: OverlayEffect? = null
    private var thread: HandlerThread? = null
    private var closing = false
    private var failures = 0
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val shade = Paint().apply { color = 0x99000000.toInt() }

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel("cam", "Yol kamerası", NotificationManager.IMPORTANCE_LOW))
            val mic = Store.settings.value.camAudio && has(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 30) startForeground(43, notif(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or (if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0))
            else startForeground(43, notif())
        }.isSuccess
        if (!ok) { fail("Kamera arka planda başlatılamadı"); return }
        val fut = ProcessCameraProvider.getInstance(this)
        fut.addListener({ runCatching { provider = fut.get(); bind() }.onFailure { fail("Kamera açılamadı") } }, ContextCompat.getMainExecutor(this))
        watchHeat()
    }

    private fun notif(): Notification = NotificationCompat.Builder(this, "cam").setSmallIcon(R.drawable.ic_stat_moto).setContentTitle("Yol kamerası kaydediyor")
        .setContentText("Durdurmak için MotoPlay'i aç").setOngoing(true)
        .setContentIntent(PendingIntent.getActivity(this, 43, Intent(this, MainActivity::class.java).putExtra("open", "cam").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()

    private fun bind() {
        val p = provider ?: return
        val st = Store.settings.value
        val rot = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0
        val q = if (st.camHd) Quality.FHD else Quality.HD
        val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(q))).build()
        val video = VideoCapture.Builder(recorder).setTargetRotation(rot).build()
        val prev = Preview.Builder().setTargetRotation(rot).build()
        val group = UseCaseGroup.Builder().addUseCase(prev).addUseCase(video)
        if (st.camOverlay) runCatching { overlay() }.getOrNull()?.let { effect = it; group.addEffect(it) }
        p.unbindAll()
        try { p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group.build()) }
        catch (e: Exception) {
            // bazı telefonlar yazı katmanını desteklemez: yazısız dene
            effect?.close(); effect = null
            p.unbindAll()
            p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, UseCaseGroup.Builder().addUseCase(prev).addUseCase(video).build())
        }
        lifecycleScope.launch { Dashcam.surface.collect { prev.setSurfaceProvider(it) } }
        segment(video)
        Dashcam.cutter = { if (!closing) runCatching { rec?.stop() } }
        Dashcam.set { it.copy(recording = true, startedAt = System.currentTimeMillis(), error = null) }
    }

    @SuppressLint("MissingPermission")
    private fun segment(video: VideoCapture<Recorder>) {
        if (closing) return
        Dashcam.prune(this)
        if (Dashcam.dir(this).usableSpace < 300L * 1024 * 1024) { fail("Telefonda yer kalmadı"); return }
        val st = Store.settings.value
        val f = File(Dashcam.dir(this), "MotoPlay_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date()) + ".mp4")
        Dashcam.current = f
        val opt = FileOutputOptions.Builder(f).setDurationLimitMillis(st.camSegmentMin * 60_000L).build()
        val pr = video.output.prepareRecording(this, opt)
        if (st.camAudio && has(Manifest.permission.RECORD_AUDIO)) pr.withAudioEnabled()
        rec = pr.start(ContextCompat.getMainExecutor(this)) { ev ->
            if (ev is VideoRecordEvent.Finalize) {
                if (Dashcam.current == f) Dashcam.current = null
                val fine = !ev.hasError() || ev.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED || ev.error == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE
                if (f.length() == 0L) f.delete() else Dashcam.finished(f)
                if (closing) return@start
                if (fine) { failures = 0; segment(video) } else if (++failures < 3) segment(video) else fail("Kayıt durdu (kamera hatası)")
            }
        }
    }

    /** Saat, hız ve konumu görüntüye yazar. */
    private fun overlay(): OverlayEffect {
        val t = HandlerThread("cam-overlay").apply { start() }.also { thread = it }
        val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale("tr"))
        return OverlayEffect(CameraEffect.VIDEO_CAPTURE, 0, Handler(t.looper)) { }.apply {
            setOnDrawListener { frame ->
                val c: Canvas = frame.overlayCanvas
                c.setMatrix(null)
                c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                val bw = frame.size.width.toFloat(); val bh = frame.size.height.toFloat()
                // görüntü oynatılırken saat yönünde döndürülür: yazıyı ters yönde çiz
                val rot = ((frame.rotationDegrees % 360) + 360) % 360
                val w = if (rot % 180 == 0) bw else bh; val h = if (rot % 180 == 0) bh else bw
                c.setMatrix(Matrix().apply { when (rot) {
                    90 -> { postRotate(-90f); postTranslate(0f, bh) }
                    180 -> { postRotate(180f); postTranslate(bw, bh) }
                    270 -> { postRotate(90f); postTranslate(bw, 0f) }
                } })
                val r = RideRepo.state.value
                val size = minOf(w, h) * 0.04f
                white.textSize = size
                c.drawRect(0f, h - size * 1.9f, w, h, shade)
                val y = h - size * 0.65f
                val gps = if (r.lat.isNaN()) "" else "%.5f, %.5f".format(Locale.US, r.lat, r.lon)
                c.drawText("${r.speedKmh.roundToInt()} km/sa   Yatış ${abs(r.leanDeg).roundToInt()}°", size, y, white)
                val right = fmt.format(Date()) + if (w > h && gps.isNotEmpty()) "   $gps" else ""
                c.drawText(right, w - size - white.measureText(right), y, white)
                true
            }
        }
    }

    private fun watchHeat() {
        if (Build.VERSION.SDK_INT < 29) return
        lifecycleScope.launch {
            val pm = getSystemService(PowerManager::class.java)
            while (true) { delay(10_000); if (pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) { fail("Telefon çok ısındı, kamera kapatıldı"); break } }
        }
    }

    private fun fail(msg: String) {
        Dashcam.set { it.copy(recording = false, error = msg) }
        RideRepo.alert("Yol kamerası: $msg", AlertKind.WARN)
        stopSelf()
    }

    override fun onDestroy() {
        closing = true
        Dashcam.cutter = null
        runCatching { rec?.stop() }
        runCatching { provider?.unbindAll() }
        runCatching { effect?.close() }
        thread?.quitSafely()
        Dashcam.set { it.copy(recording = false) }
        super.onDestroy()
    }
}
