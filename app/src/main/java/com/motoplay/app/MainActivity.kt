package com.motoplay.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.motoplay.app.data.Store
import com.motoplay.app.media.MediaHub
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.RideService
import com.motoplay.app.ui.MotoPlayRoot
import com.motoplay.app.util.has
import com.motoplay.app.util.toast
import kotlinx.coroutines.launch

/** Ekran yönü kilidi: yataya çevrilince otomatik kilitlenir, kullanıcı açana kadar kalır. */
object OrientState {
    /** Kilit yatay konumdayken açıldıysa, cihaz dik konuma gelene kadar yeniden kilitleme. */
    var suppressAutoLock = false

    /** Ekran döndüğünde kısa süre gösterilen "bu yönde kilitle" önerisi: (zaman, yatay mı). */
    val hint = kotlinx.coroutines.flow.MutableStateFlow(0L to false)

    fun unlock() {
        suppressAutoLock = true
        Store.updateSettings { it.copy(orientationLock = 0) }
    }

    fun lockCurrent(landscape: Boolean) {
        Store.updateSettings { it.copy(orientationLock = if (landscape) 1 else 2) }
    }
}

/** Küçük pencere (resim içinde resim) durumu. */
object PipState { val active = kotlinx.coroutines.flow.MutableStateFlow(false) }

class MainActivity : ComponentActivity() {


    private val voiceText = mutableStateOf<String?>(null)

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val list = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        list?.firstOrNull()?.let { voiceText.value = it }
    }

    private val locationLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        startRideServiceIfPossible()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        intent?.getStringExtra("open")?.let { com.motoplay.app.ui.PendingOpen.target.value = it }
        checkAutoLock(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()

        // Ekranı açık tut ayarı
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Store.settings.collect { s ->
                    if (s.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val wanted = when (s.orientationLock) {
                        1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    }
                    if (requestedOrientation != wanted) requestedOrientation = wanted
                    val lp = window.attributes
                    val b = if (s.sunMode) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    if (lp.screenBrightness != b) { lp.screenBrightness = b; window.attributes = lp }
                }
            }
        }

        setContent {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
                MotoPlayRoot(voiceText, onVoice = ::startVoice, onOnboarded = { requestLocationIfNeeded() })
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        checkAutoLock(newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }

    private var lastLandscape: Boolean? = null

    private fun checkAutoLock(landscape: Boolean) {
        val s = Store.settings.value
        if (PipState.active.value || (android.os.Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode)) return
        if (lastLandscape != null && lastLandscape != landscape && s.orientationLock == 0 && s.rotationHint) {
            OrientState.hint.value = System.currentTimeMillis() to landscape
        }
        lastLandscape = landscape
        if (!landscape) { OrientState.suppressAutoLock = false; return }
        if (s.autoLandscapeLock && s.orientationLock == 0 && !OrientState.suppressAutoLock) {
            OrientState.lockCurrent(true)
            RideRepo.alert("Yatay konum kilitlendi")
        }
    }

    /** Kayıt ya da navigasyon sürerken ana ekrana / başka uygulamaya geçince küçük pencerede devam et. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val s = RideRepo.state.value
        if (android.os.Build.VERSION.SDK_INT < 26 || !Store.settings.value.pip || !(s.recording || s.destination != null) || s.crashCountdown != null) return
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching { enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipState.active.value = isInPictureInPictureMode
    }

    override fun onStop() {
        RideRepo.uiVisible = false
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        RideRepo.uiVisible = true
        if (Store.settings.value.onboarded) requestLocationIfNeeded()
        if (MediaHub.hasAccess(this)) MediaHub.refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        // Kayıt yoksa ve uygulama tamamen kapatılıyorsa servisi durdur
        if (isFinishing && !RideRepo.state.value.recording) RideService.stop(this)
        super.onDestroy()
    }

    private fun hideSystemBars() {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun requestLocationIfNeeded() {
        if (has(Manifest.permission.ACCESS_FINE_LOCATION)) startRideServiceIfPossible()
        else locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    private fun startRideServiceIfPossible() {
        if (has(Manifest.permission.ACCESS_FINE_LOCATION)) RideService.start(this)
        else toast("Konum izni olmadan hız ve harita çalışmaz")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("open")?.let { com.motoplay.app.ui.PendingOpen.target.value = it }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (com.motoplay.app.ui.RemoteKeys.handle(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        com.motoplay.app.ui.screens.DocReminder.check()
        com.motoplay.app.work.Updates.autoCheck(this)
        com.motoplay.app.widget.HomeWidget.updateAll(this)
    }

    private fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Komut söyle: \"sonraki şarkı\", \"eve git\", \"benzinlik\"…")
        try { voiceLauncher.launch(i) } catch (e: ActivityNotFoundException) { toast("Ses tanıma bu cihazda yok") }
    }
}
