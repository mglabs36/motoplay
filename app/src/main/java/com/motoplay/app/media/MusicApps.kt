package com.motoplay.app.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore

/** Cihazdaki müzik / podcast / radyo uygulamalarını simgeleriyle bulur. */
object MusicApps {
    private val known = listOf(
        "com.spotify.music", "com.google.android.apps.youtube.music", "com.apple.android.music", "deezer.android.app",
        "com.turkcell.gncplay", "com.avea.muud", "com.amazon.mp3", "com.soundcloud.android", "com.aspiro.tidal",
        "com.google.android.youtube", "com.google.android.apps.podcasts", "tunein.player", "com.audible.application",
        "com.samsung.android.app.music.chn", "com.sec.android.app.music", "com.miui.player", "com.huawei.music",
        "com.shazam.android", "radio.fm.onlineradio", "com.radio.pocketfm", "au.com.shiftyjelly.pocketcasts",
        "com.maxmpz.audioplayer", "in.krosbits.musicolet", "com.google.android.music",
    )

    data class App(val pkg: String, val name: String, val icon: Bitmap?)

    @Volatile private var cache: List<App>? = null

    fun list(ctx: Context): List<App> {
        cache?.let { return it }
        val pm = ctx.packageManager
        val pkgs = LinkedHashSet<String>()
        known.forEach { if (pm.getLaunchIntentForPackage(it) != null) pkgs.add(it) }
        runCatching { pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0).forEach { pkgs.add(it.serviceInfo.packageName) } }
        runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), 0).forEach { pkgs.add(it.activityInfo.packageName) }
        }
        runCatching { pm.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MUSIC_PLAYER), 0).forEach { pkgs.add(it.activityInfo.packageName) } }
        val res = pkgs.filter { it != ctx.packageName && pm.getLaunchIntentForPackage(it) != null }
            .map { App(it, NotifHub.appName(ctx, it), NotifHub.icon(ctx, it)) }
            .sortedWith(compareBy({ known.indexOf(it.pkg).let { i -> if (i < 0) 999 else i } }, { it.name }))
        cache = res
        return res
    }
}
