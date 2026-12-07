package com.motoplay.app.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NowPlaying(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val art: Bitmap? = null,
    val playing: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val positionAt: Long = 0L,
    val speed: Float = 1f,
    val pkg: String? = null,
    val appName: String = "",
) {
    val hasMedia get() = title.isNotBlank()
    fun livePosition(now: Long = SystemClock.elapsedRealtime()): Long =
        if (playing && positionAt > 0) (positionMs + ((now - positionAt) * speed).toLong()).coerceAtMost(if (durationMs > 0) durationMs else Long.MAX_VALUE)
        else positionMs
}

/** Bildirim erişimi verildiğinde sistem tarafından başlatılır; müzik oturumlarına erişim sağlar. */
class MediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaHub.attach(this)
    }

    override fun onListenerDisconnected() {
        MediaHub.detach()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification?) {
        if (sbn != null) runCatching { com.motoplay.app.data.Store.init(this); NotifHub.onPosted(this, sbn) }
    }

    override fun onNotificationRemoved(sbn: android.service.notification.StatusBarNotification?) {
        if (sbn != null) runCatching { NotifHub.onRemoved(sbn) }
    }
}

/** Spotify, YouTube Music vb. çalan uygulamayı izler ve kontrol eder. */
object MediaHub {
    private val _now = MutableStateFlow(NowPlaying())
    val now: StateFlow<NowPlaying> = _now.asStateFlow()

    private val _access = MutableStateFlow(false)
    val access: StateFlow<Boolean> = _access.asStateFlow()

    private var appCtx: Context? = null
    private var msm: MediaSessionManager? = null
    private var controller: MediaController? = null
    private val main = Handler(Looper.getMainLooper())

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }

    private val cb = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() { controller = null; refresh() }
    }

    /** Ekran görüntüsü testleri için örnek veri. */
    fun preview(np: NowPlaying) { _now.value = np; _access.value = true }

    fun hasAccess(ctx: Context): Boolean {
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(ctx.packageName)
    }

    fun attach(ctx: Context) {
        appCtx = ctx.applicationContext
        try {
            val m = ctx.getSystemService(MediaSessionManager::class.java)
            msm = m
            val cn = ComponentName(ctx, MediaListenerService::class.java)
            m.addOnActiveSessionsChangedListener(sessionsListener, cn, main)
            pick(m.getActiveSessions(cn))
            _access.value = true
        } catch (e: SecurityException) {
            _access.value = false
        }
    }

    fun detach() {
        runCatching { msm?.removeOnActiveSessionsChangedListener(sessionsListener) }
        controller?.unregisterCallback(cb)
        controller = null
    }

    fun refresh() {
        val ctx = appCtx ?: return
        runCatching { pick(msm?.getActiveSessions(ComponentName(ctx, MediaListenerService::class.java))) }
    }

    private var sessions: List<MediaController> = emptyList()

    fun controllerFor(pkg: String): MediaController? = sessions.firstOrNull { it.packageName == pkg }

    private fun pick(list: List<MediaController>?) {
        sessions = list ?: emptyList()
        val pref = com.motoplay.app.data.Store.settings.value.musicApp
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list?.firstOrNull { it.packageName == pref } ?: list?.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(cb)
            controller = best
            best?.registerCallback(cb, main)
        }
        publish()
    }

    private fun publish() {
        val c = controller
        if (c == null) { _now.value = NowPlaying(); return }
        val md = c.metadata
        val ps = c.playbackState
        val art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val appName = runCatching {
            val pm = appCtx!!.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(c.packageName, 0)).toString()
        }.getOrDefault(c.packageName)
        _now.value = NowPlaying(
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "",
            artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
            album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
            art = art,
            playing = ps?.state == PlaybackState.STATE_PLAYING,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            positionMs = ps?.position ?: 0L,
            positionAt = ps?.lastPositionUpdateTime ?: 0L,
            speed = ps?.playbackSpeed ?: 1f,
            pkg = c.packageName,
            appName = appName,
        )
    }

    // ---------------- Kontroller ----------------
    // Bildirim erişimi yoksa medya tuşu olayı gönderilir (her uygulamada çalışır).
    private fun key(ctx: Context, code: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun playPause(ctx: Context) {
        val c = controller
        if (c != null) { if (_now.value.playing) c.transportControls.pause() else c.transportControls.play() }
        else startPreferred(ctx) ?: key(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    }

    /** Etkin oturum yoksa kullanıcının seçtiği müzik uygulamasında çalmayı başlatır. */
    private fun startPreferred(ctx: Context): Unit? {
        val pkg = com.motoplay.app.data.Store.settings.value.musicApp ?: return null
        MusicApps.play(ctx, pkg)
        return Unit
    }

    fun play(ctx: Context) { controller?.transportControls?.play() ?: startPreferred(ctx) ?: key(ctx, KeyEvent.KEYCODE_MEDIA_PLAY) }
    fun pause(ctx: Context) { controller?.transportControls?.pause() ?: key(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE) }
    fun next(ctx: Context) { controller?.transportControls?.skipToNext() ?: key(ctx, KeyEvent.KEYCODE_MEDIA_NEXT) }
    fun prev(ctx: Context) { controller?.transportControls?.skipToPrevious() ?: key(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
    fun seekTo(ms: Long) { controller?.transportControls?.seekTo(ms) }

    fun volume(ctx: Context, up: Boolean) {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
    }

    fun volumeLevel(ctx: Context): Float {
        val am = ctx.getSystemService(AudioManager::class.java)
        return am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
}
