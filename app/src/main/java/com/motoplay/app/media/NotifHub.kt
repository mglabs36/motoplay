package com.motoplay.app.media

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import com.motoplay.app.data.Store
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.util.Speaker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class InAppNotif(
    val key: String,
    val pkg: String,
    val appName: String,
    val title: String,
    val text: String,
    val time: Long,
    val contentIntent: PendingIntent?,
    val replyAction: Notification.Action?,
    val seen: Boolean = false,
)

data class AppInfo(val pkg: String, val name: String)

/** Seçilen uygulamaların bildirimlerini uygulama içinde gösterir. */
object NotifHub {
    private val _list = MutableStateFlow<List<InAppNotif>>(emptyList())
    val list: StateFlow<List<InAppNotif>> = _list.asStateFlow()

    /** Ekranın üstünde kısa süre gösterilecek son bildirim. */
    private val _banner = MutableStateFlow<InAppNotif?>(null)
    val banner: StateFlow<InAppNotif?> = _banner.asStateFlow()

    private val iconCache = HashMap<String, Bitmap?>()

    /** Varsayılan olarak önerilen mesajlaşma uygulamaları. */
    val suggested = listOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
        "com.instagram.android", "com.facebook.orca", "com.google.android.gm", "com.discord",
        "com.google.android.dialer", "com.samsung.android.dialer",
    )

    fun icon(ctx: Context, pkg: String): Bitmap? = iconCache.getOrPut(pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96) }.getOrNull()
    }

    fun appName(ctx: Context, pkg: String): String = runCatching {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** Başlatıcıda görünen tüm uygulamalar (bildirim seçimi için). */
    fun launcherApps(ctx: Context): List<AppInfo> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val res = runCatching {
            pm.queryIntentActivities(i, PackageManager.MATCH_ALL)
        }.getOrDefault(emptyList())
        return res.map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != ctx.packageName }
            .distinctBy { it.pkg }
            .sortedWith(compareBy({ it.pkg !in suggested }, { it.name.lowercase() }))
    }

    fun onPosted(ctx: Context, sbn: StatusBarNotification) {
        if (sbn.packageName == ctx.packageName) return
        val st = Store.settings.value
        if (!st.notifEnabled || sbn.packageName !in st.notifApps) return
        val n = sbn.notification ?: return
        if (sbn.isOngoing || (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_PROGRESS) return
        val ex = n.extras ?: Bundle()
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
        if (title.isBlank() && text.isBlank()) return
        val reply = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        val item = InAppNotif(sbn.key, sbn.packageName, appName(ctx, sbn.packageName), title, text, sbn.postTime, n.contentIntent, reply)
        // Aynı sohbetten gelen güncellemeler tek satırda tutulur
        _list.update { (listOf(item) + it.filter { o -> o.key != item.key }).take(60) }
        _banner.value = item
        if (st.notifRead && (RideRepo.state.value.recording || st.notifReadAlways)) {
            Speaker.init(ctx)
            Speaker.say("${item.appName}. $title: ${text.take(160)}", force = true)
        }
    }

    fun onRemoved(sbn: StatusBarNotification) {
        _list.update { it.filter { o -> o.key != sbn.key } }
        if (_banner.value?.key == sbn.key) _banner.value = null
    }

    fun dismissBanner() { _banner.value = null }

    /** Ekran görüntüsü testleri için örnek veri. */
    fun preview(items: List<InAppNotif>, showBanner: Boolean) { _list.value = items; _banner.value = if (showBanner) items.firstOrNull() else null }
    fun markAllSeen() = _list.update { l -> l.map { it.copy(seen = true) } }
    fun clear() { _list.value = emptyList(); _banner.value = null }
    fun remove(key: String) = _list.update { it.filter { o -> o.key != key } }

    fun open(ctx: Context, n: InAppNotif) {
        runCatching { n.contentIntent?.send() }.onFailure {
            ctx.packageManager.getLaunchIntentForPackage(n.pkg)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        remove(n.key)
        if (_banner.value?.key == n.key) _banner.value = null
    }

    /** Bildirimin kendi "Yanıtla" eylemiyle (WhatsApp, Telegram, SMS…) hızlı yanıt gönderir. */
    fun reply(ctx: Context, n: InAppNotif, text: String): Boolean {
        val a = n.replyAction ?: return false
        return runCatching {
            val inputs = a.remoteInputs ?: return false
            val intent = Intent()
            val b = Bundle()
            inputs.forEach { b.putCharSequence(it.resultKey, text) }
            RemoteInput.addResultsToIntent(inputs, intent, b)
            a.actionIntent.send(ctx, 0, intent)
            true
        }.getOrDefault(false).also { if (it) { remove(n.key); if (_banner.value?.key == n.key) _banner.value = null } }
    }
}
