package com.motoplay.app.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.motoplay.app.BuildConfig
import com.motoplay.app.MainActivity
import com.motoplay.app.R
import com.motoplay.app.data.Calc
import com.motoplay.app.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Günde bir: belge ve bakım hatırlatması, otomatik yedek, güncelleme kontrolü. */
class DailyWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext)
        runCatching { if (Store.settings.value.bgReminders) Reminders.check(applicationContext) }
        runCatching { AutoBackup.runIfDue(applicationContext) }
        runCatching { if (Store.settings.value.updateCheck) Updates.check()?.let { Updates.notify(applicationContext, it) } }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            runCatching {
                WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("daily", ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<DailyWorker>(24, TimeUnit.HOURS).setInitialDelay(3, TimeUnit.HOURS).build())
            }
        }
    }
}

object Reminders {
    private const val CH = "reminders"

    fun notify(ctx: Context, id: Int, title: String, text: String, intent: Intent) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "Bakım ve belge hatırlatmaları", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching { nm.notify(id, NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_stat_moto).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(pi).build()) }
    }

    private fun open(ctx: Context, screen: String) = Intent(ctx, MainActivity::class.java).putExtra("open", screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Belge metinleri: 30, 14, 7, 3, 1 gün kala ve bittikten sonra haftada bir. */
    fun docLines(docs: List<Pair<String, Int>>): List<String> = docs.filter { (_, d) -> d in listOf(30, 14, 7, 3, 2, 1, 0) || (d < 0 && -d % 7 == 1) }
        .sortedBy { it.second }.map { (n, d) -> if (d < 0) "$n: süresi ${-d} gün önce doldu" else if (d == 0) "$n: bugün doluyor" else "$n: $d gün kaldı" }

    fun check(ctx: Context) {
        val st = Store.settings.value; val now = System.currentTimeMillis()
        val docs = docLines(st.docs.map { it.name to Math.floorDiv(it.expiry - now, 86_400_000L).toInt() })
        if (docs.isNotEmpty()) notify(ctx, 71, "Belge hatırlatması", docs.joinToString("\n"), open(ctx, "docs"))
        val odo = Store.odometerKm()
        val due = Store.maint.value.map { Calc.maint(it, odo) }.filter { it.due || it.soon }
        // aynı liste için haftada birden fazla rahatsız etme
        val key = due.joinToString("|") { it.item.id + it.due }
        val last = Store.local("maint_notif")?.split("#")
        if (due.isNotEmpty() && (last == null || last[0] != key || now - (last.getOrNull(1)?.toLongOrNull() ?: 0L) > 7 * 86_400_000L)) {
            Store.setLocal("maint_notif", "$key#$now")
            notify(ctx, 72, "${st.bikeName}: bakım zamanı", due.joinToString("\n") { m ->
                m.item.name + ": " + listOfNotNull(m.kmLeft?.let { if (it <= 0) "km doldu" else "${it.toInt()} km kaldı" }, m.daysLeft?.let { if (it <= 0) "süre doldu" else "$it gün kaldı" }).joinToString(", ")
            }, open(ctx, "maint"))
        }
    }
}

object AutoBackup {
    private const val KEEP = 7

    suspend fun runIfDue(ctx: Context) { if (Store.settings.value.backupFolder != null && System.currentTimeMillis() - Store.settings.value.lastBackupAt > 20 * 3_600_000L) run(ctx) }

    /** Seçilen klasöre yedek yazar, en yeni 7 yedeği tutar. */
    suspend fun run(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        val uri = Store.settings.value.backupFolder?.let { Uri.parse(it) } ?: return@withContext false
        runCatching {
            val dir = DocumentFile.fromTreeUri(ctx, uri)!!
            val name = "MotoPlay-otomatik-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json"
            val f = dir.createFile("application/json", name)!!
            ctx.contentResolver.openOutputStream(f.uri)!!.use { it.write(Store.backupJson().toByteArray()) }
            dir.listFiles().filter { it.name?.startsWith("MotoPlay-otomatik-") == true }.sortedByDescending { it.name }.drop(KEEP).forEach { it.delete() }
            Store.updateSettings { it.copy(lastBackupAt = System.currentTimeMillis()) }
        }.isSuccess
    }
}

/** Depo herkese açıkken anahtar gerekmez. Yeniden özel yapılırsa salt okunur anahtar girilebilir; yalnız bu telefonda saklanır. */
object Updates {
    data class Info(val tag: String, val build: Int, val url: String)

    fun buildOf(tag: String): Int? = tag.substringAfterLast('.').toIntOrNull()

    suspend fun latest(): Info = withContext(Dispatchers.IO) {
        val c = URL("https://api.github.com/repos/mglabs36/motoplay/releases/latest").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 10_000
            c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "MotoPlay")
            Store.updateToken.takeIf { it.isNotBlank() }?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            if (c.responseCode in listOf(401, 403, 404)) throw RuntimeException("Depoya erişilemedi: anahtarı kontrol et")
            if (c.responseCode !in 200..299) throw RuntimeException("GitHub yanıtı: ${c.responseCode}")
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            Info(o.getString("tag_name"), buildOf(o.getString("tag_name")) ?: 0, o.getString("html_url"))
        } finally { c.disconnect() }
    }

    suspend fun check(): Info? = latest().takeIf { it.build > BuildConfig.VERSION_CODE }

    fun notify(ctx: Context, i: Info) = Reminders.notify(ctx, 73, "MotoPlay ${i.tag} hazır", "İndirme sayfasını açmak için dokun", Intent(Intent.ACTION_VIEW, Uri.parse(i.url)))
}
