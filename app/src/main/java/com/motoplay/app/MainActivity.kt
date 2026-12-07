package com.motoplay.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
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
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()

        // Ekranı açık tut ayarı
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Store.settings.collect { s ->
                    if (s.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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

    override fun onStart() {
        super.onStart()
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

    private fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Komut söyle: \"sonraki şarkı\", \"eve git\", \"benzinlik\"…")
        try { voiceLauncher.launch(i) } catch (e: ActivityNotFoundException) { toast("Ses tanıma bu cihazda yok") }
    }
}
