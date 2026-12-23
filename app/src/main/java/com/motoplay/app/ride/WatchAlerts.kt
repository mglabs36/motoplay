package com.motoplay.app.ride

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.motoplay.app.R
import com.motoplay.app.data.Store

/**
 * Dönüş, hız kamerası ve yol uyarılarını kısa bildirim olarak gönderir. Zepp, Wear OS ve benzeri
 * saat uygulamaları telefon bildirimlerini saate yansıttığı için saat titrer. Telefonda ses çıkarmaz.
 */
object WatchAlerts {
    const val CH = "watch"
    private const val ID = 61

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "Akıllı saat uyarıları", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Dönüş ve yol uyarıları saate yansısın diye"; setSound(null, null); enableVibration(false)
            })
    }

    fun show(ctx: Context, title: String, text: String) {
        if (!Store.settings.value.watchAlerts) return
        createChannel(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        // aynı kimlik güncellenince saatler titremeyebilir: önce kaldır, sonra yeniden gönder
        nm.cancel(ID)
        val n = NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_stat_moto).setContentTitle(title).setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT).setCategory(NotificationCompat.CATEGORY_NAVIGATION).setTimeoutAfter(15_000).setAutoCancel(true).build()
        runCatching { nm.notify(ID, n) }
    }
}
