package com.motoplay.app.ui

import android.view.KeyEvent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motoplay.app.data.Store
import com.motoplay.app.media.MediaHub
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ui.theme.LocalPalette
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

/** Gidona takılan Bluetooth kumandalar ve ses tuşları için olaylar. */
object RemoteKeys {
    enum class Act { NEXT_PAGE, PREV_PAGE, VOICE, BACK, PLAY_PAUSE, NEXT_TRACK, LOCK }
    val events = MutableSharedFlow<Act>(extraBufferCapacity = 8)
    /** Uygulama içinde bir alt ekran açık mı (açıkken yön tuşları ekrana bırakılır). */
    @Volatile var onDashboard = true

    /** true dönerse tuş tüketilir. */
    fun handle(e: KeyEvent): Boolean {
        val st = Store.settings.value
        if (e.action != KeyEvent.ACTION_DOWN) {
            return when (e.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> st.volumeKeysPages && onDashboard
                else -> false
            }
        }
        if (e.repeatCount > 0) return false
        val act: Act? = when (e.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> if (st.volumeKeysPages && onDashboard) Act.NEXT_PAGE else null
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (st.volumeKeysPages && onDashboard) Act.PREV_PAGE else null
            else -> if (!st.remoteKeys) null else when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_BUTTON_R1 -> if (onDashboard) Act.NEXT_PAGE else null
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_BUTTON_L1 -> if (onDashboard) Act.PREV_PAGE else null
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_CAMERA -> if (onDashboard) Act.VOICE else null
                KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> Act.BACK
                KeyEvent.KEYCODE_DPAD_UP -> if (onDashboard) Act.PLAY_PAUSE else null
                KeyEvent.KEYCODE_DPAD_DOWN -> if (onDashboard) Act.NEXT_TRACK else null
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_F1 -> Act.LOCK
                else -> null
            }
        }
        if (act == null) return false
        when (act) {
            Act.PLAY_PAUSE -> MediaHub.playPause(com.motoplay.app.MotoPlayApp.instance)
            Act.NEXT_TRACK -> MediaHub.next(com.motoplay.app.MotoPlayApp.instance)
            Act.LOCK -> TouchLock.toggle()
            else -> events.tryEmit(act)
        }
        return true
    }
}

/** Widget / bildirimden gelen "şu ekranı aç" isteği. */
object PendingOpen { val target = MutableStateFlow<String?>(null) }

/** Sürüşte yanlışlıkla dokunmayı engelleyen ekran kilidi. */
object TouchLock {
    val locked = MutableStateFlow(false)
    fun toggle() { locked.value = !locked.value; RideRepo.alert(if (locked.value) "Dokunma kilidi açık • açmak için kilide basılı tut" else "Dokunma kilidi kapandı") }
}

@Composable
fun TouchLockOverlay() {
    val locked by TouchLock.locked.collectAsState()
    val st by Store.settings.collectAsState()
    val s by RideRepo.state.collectAsState()
    // otomatik kilit: hız 25 üstünde kilitle, durunca aç
    LaunchedEffect(st.touchLockAuto, s.speedKmh > 25f, s.speedKmh < 3f) {
        if (!st.touchLockAuto) return@LaunchedEffect
        if (s.speedKmh > 25f && !TouchLock.locked.value) TouchLock.locked.value = true
        if (s.speedKmh < 3f && TouchLock.locked.value) TouchLock.locked.value = false
    }
    if (!locked) return
    val p = LocalPalette.current
    var holding by remember { mutableStateOf(false) }
    val prog by animateFloatAsState(if (holding) 1f else 0f, tween(if (holding) 1200 else 150, easing = LinearEasing), label = "unlock")
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
    }) {
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp).clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.78f)).border(1.5.dp, p.accent, RoundedCornerShape(50))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    }, onLongPress = { TouchLock.locked.value = false })
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = { prog }, modifier = Modifier.size(34.dp), color = p.accent, strokeWidth = 3.dp, trackColor = Color.White.copy(alpha = 0.15f))
                Icon(Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text("Kilitli • açmak için basılı tut", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Panelin arkasında hafif hareketli arka plan. */
@Composable
fun AnimatedBackdrop(kind: String, modifier: Modifier = Modifier) {
    if (kind == "none") return
    val p = LocalPalette.current
    val inf = rememberInfiniteTransition(label = "bg")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "t")
    val parts = remember { List(46) { Triple(Random.nextFloat(), Random.nextFloat(), 0.4f + Random.nextFloat()) } }
    Canvas(modifier.fillMaxSize()) {
        when (kind) {
            "particles" -> parts.forEach { (x, y, s) ->
                val yy = ((y - t * s) % 1f + 1f) % 1f
                drawCircle(p.accent.copy(alpha = 0.10f + 0.12f * s), 2.dp.toPx() * s + 1f, Offset(x * size.width + sin((t * 6.28f + x * 10)) * 18f, yy * size.height))
            }
            "lines" -> {
                val k = 1f + (RideRepo.state.value.speedKmh / 40f).coerceAtMost(4f)
                parts.forEach { (x, y, s) ->
                    val xx = ((x - t * s * k * 2f) % 1f + 1f) % 1f
                    val len = size.width * (0.04f + 0.1f * s) * k * 0.6f
                    drawLine(p.accent.copy(alpha = 0.09f + 0.08f * s), Offset(xx * size.width, y * size.height), Offset(xx * size.width + len, y * size.height),
                        strokeWidth = 1.5.dp.toPx() * s)
                }
            }
            "aurora" -> {
                for (i in 0 until 3) {
                    val ph = t * 6.283f + i * 2.1f
                    val cx = size.width * (0.3f + 0.4f * ((sin(ph) + 1) / 2)); val cy = size.height * (0.25f + 0.5f * ((sin(ph * 0.7f + i) + 1) / 2))
                    val col = if (i == 1) p.accent2 else p.accent
                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.16f), Color.Transparent), Offset(cx, cy), size.maxDimension * 0.45f),
                        size.maxDimension * 0.45f, Offset(cx, cy))
                }
            }
            "grid" -> {
                val step = 48.dp.toPx(); val off = (t * step * 4) % step
                var y = size.height * 0.45f + off
                while (y < size.height) {
                    val f = (y - size.height * 0.45f) / (size.height * 0.55f)
                    drawLine(p.accent.copy(alpha = 0.05f + 0.12f * f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f + f * 2f)
                    y += step * (0.4f + f)
                }
                for (i in -8..8) {
                    val bx = size.width / 2 + i * size.width / 10
                    drawLine(p.accent.copy(alpha = 0.08f), Offset(size.width / 2 + i * 12f, size.height * 0.45f), Offset(bx * 1.8f - size.width * 0.4f, size.height), strokeWidth = 1f)
                }
            }
        }
    }
}
