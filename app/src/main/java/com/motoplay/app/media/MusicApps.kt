package com.motoplay.app.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import com.motoplay.app.data.Store

/** Cihazdaki gerçek müzik / podcast / radyo uygulamalarını simgeleriyle bulur. */
object MusicApps {
    /** Bilinen müzik uygulamaları (öncelik sırasıyla). Mesajlaşma, video vb. uygulamalar listeye alınmaz. */
    val known = listOf(
        "com.spotify.music", "com.spotify.lite", "com.google.android.apps.youtube.music", "com.apple.android.music",
        "deezer.android.app", "com.turkcell.gncplay", "com.avea.muud", "com.amazon.mp3", "com.soundcloud.android",
        "com.aspiro.tidal", "com.qobuz.music", "ru.yandex.music", "com.anghami", "com.boomplay.music",
        "com.sec.android.app.music", "com.samsung.android.app.music.chn", "com.miui.player", "com.huawei.music",
        "com.heytap.music", "com.oppo.music", "com.android.bbkmusic", "com.google.android.music", "com.android.music",
        "com.maxmpz.audioplayer", "in.krosbits.musicolet", "code.name.monkey.retromusic", "com.kabouzeid.gramophone",
        "com.rhmsoft.pulsar", "com.musicplayer.blackplayerfree", "org.videolan.vlc",
        "au.com.shiftyjelly.pocketcasts", "com.bambuna.podcastaddict", "fm.castbox.audiobook.radio.podcast",
        "com.google.android.apps.podcasts", "tunein.player", "radio.fm.onlineradio", "com.audible.application",
        "com.radio.pocketfm", "com.fmplay.radio",
    )

    /** Asla müzik kaynağı sayılmayacak uygulamalar. */
    private val blocked = setOf(
        "org.telegram.messenger", "org.telegram.plus", "app.nicegram", "com.whatsapp", "com.whatsapp.w4b",
        "com.google.android.youtube", "com.samsung.android.bixby.agent", "com.samsung.android.app.interpreter",
        "com.samsung.android.app.notes", "com.instagram.android", "com.facebook.katana", "com.facebook.orca",
        "com.android.chrome", "com.google.android.googlequicksearchbox",
    )

    data class App(val pkg: String, val name: String, val icon: Bitmap?)

    @Volatile private var cache: List<App>? = null

    fun list(ctx: Context): List<App> {
        cache?.let { return it }
        val pm = ctx.packageManager
        val pkgs = LinkedHashSet<String>()
        known.forEach { if (pm.getLaunchIntentForPackage(it) != null) pkgs.add(it) }
        runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), 0).forEach { pkgs.add(it.activityInfo.packageName) }
        }
        runCatching { pm.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MUSIC_PLAYER), 0).forEach { pkgs.add(it.activityInfo.packageName) } }
        val res = pkgs.filter { it != ctx.packageName && it !in blocked && pm.getLaunchIntentForPackage(it) != null }
            .map { App(it, NotifHub.appName(ctx, it), NotifHub.icon(ctx, it)) }
            .sortedWith(compareBy({ known.indexOf(it.pkg).let { i -> if (i < 0) 999 else i } }, { it.name }))
        cache = res
        return res
    }

    fun isMusicApp(ctx: Context, pkg: String?) = pkg != null && list(ctx).any { it.pkg == pkg }

    private val main = Handler(Looper.getMainLooper())
    private var browser: MediaBrowser? = null

    /**
     * Seçilen uygulamada çalmayı başlatır:
     * 1) Uygulamanın etkin oturumu varsa doğrudan "oynat",
     * 2) Yoksa uygulamanın medya servisine bağlanıp "oynat",
     * 3) O da olmazsa uygulamaya medya tuşu gönderir ve uygulamayı açar.
     */
    fun play(ctx: Context, pkg: String) {
        Store.updateSettings { it.copy(musicApp = pkg) }
        MediaHub.controllerFor(pkg)?.let { it.transportControls.play(); return }
        val svc = runCatching {
            ctx.packageManager.queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0).firstOrNull()?.serviceInfo
        }.getOrNull()
        var done = false
        val fallback = Runnable {
            if (done) return@Runnable
            done = true
            runCatching { browser?.disconnect() }
            sendMediaKey(ctx, pkg)
            ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        if (svc == null) { fallback.run(); return }
        runCatching { browser?.disconnect() }
        val b = MediaBrowser(ctx.applicationContext, ComponentName(svc.packageName, svc.name), object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                if (done) return
                done = true
                runCatching {
                    MediaController(ctx.applicationContext, browser!!.sessionToken).transportControls.play()
                }.onFailure { done = false; fallback.run() }
                main.postDelayed({ MediaHub.refresh() }, 800)
            }
            override fun onConnectionFailed() { fallback.run() }
            override fun onConnectionSuspended() {}
        }, null)
        browser = b
        runCatching { b.connect() }.onFailure { fallback.run() }
        main.postDelayed(fallback, 3000)
    }

    private fun sendMediaKey(ctx: Context, pkg: String) {
        val t = SystemClock.uptimeMillis()
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
            val i = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(t, t, action, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
            runCatching { ctx.sendBroadcast(i) }
        }
    }
}
