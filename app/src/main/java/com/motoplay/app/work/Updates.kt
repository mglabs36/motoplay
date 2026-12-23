package com.motoplay.app.work

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.motoplay.app.BuildConfig
import com.motoplay.app.data.Store
import com.motoplay.app.ride.RideRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Uygulama içi güncelleme: GitHub Releases'teki en yeni sürümü bulur, indirir, doğrular ve Android'in kurulum ekranını açar.
 * Depo herkese açıkken anahtar gerekmez. Yeniden özel yapılırsa salt okunur anahtar girilebilir; yalnız bu telefonda saklanır.
 */
object Updates {
    /** [apiUrl] özel depoda anahtarla, [apkUrl] herkese açık depoda anahtarsız indirmek için. */
    data class Info(val tag: String, val build: Int, val page: String, val apkUrl: String? = null, val apiUrl: String? = null, val size: Long = 0, val sha256: String? = null)

    enum class Phase { IDLE, CHECKING, DOWNLOADING, READY }
    data class State(val info: Info? = null, val phase: Phase = Phase.IDLE, val progress: Float = 0f, val message: String? = null, val snoozed: Boolean = false)

    val state = MutableStateFlow(State())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var lastAuto = 0L
    private var waitingPermission = false
    private const val REPO = "https://github.com/mglabs36/motoplay"
    private const val AUTO_MS = 3 * 3_600_000L
    private const val SNOOZE_MS = 24 * 3_600_000L

    fun buildOf(tag: String): Int? = tag.substringAfterLast('.').toIntOrNull()

    fun parse(json: String): Info {
        val o = JSONObject(json)
        val tag = o.getString("tag_name")
        val list = o.optJSONArray("assets")
        val apk = (0 until (list?.length() ?: 0)).map { list!!.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") }
        return Info(tag, buildOf(tag) ?: 0, o.getString("html_url"), apk?.optString("browser_download_url"), apk?.optString("url"), apk?.optLong("size") ?: 0L,
            apk?.optString("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase())
    }

    /**
     * Önce API (boyut ve SHA-256 verir). Anahtarsız API, IP başına saatte 60 istekle sınırlı; mobil ağda IP paylaşıldığı için
     * dolabilir. O zaman sınırsız olan "releases/latest" yönlendirmesinden sürüm adı okunur.
     */
    suspend fun latest(): Info = try { fromApi() } catch (e: CancellationException) { throw e } catch (e: Exception) {
        Log.w("MotoPlayUpdate", "API: ${e.message}")
        if (Store.updateToken.isNotBlank() || e is IOException) throw e
        runCatching { fromRedirect() }.onFailure { Log.w("MotoPlayUpdate", "Yönlendirme: ${it.message}") }.getOrNull() ?: throw e
    }

    fun fromLocation(loc: String?): Info? {
        val tag = loc?.substringAfter("/releases/tag/", "")?.takeIf { Regex("v[0-9.]+").matches(it) } ?: return null
        return Info(tag, buildOf(tag) ?: return null, "$REPO/releases/tag/$tag", "$REPO/releases/download/$tag/MotoPlay-$tag.apk")
    }

    private suspend fun fromRedirect(): Info? = withContext(Dispatchers.IO) {
        val c = URL("$REPO/releases/latest").openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", "MotoPlay")
            c.responseCode; fromLocation(c.getHeaderField("Location"))
        } finally { c.disconnect() }
    }

    private suspend fun fromApi(): Info = withContext(Dispatchers.IO) {
        val c = URL("https://api.github.com/repos/mglabs36/motoplay/releases/latest").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 10_000
            c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "MotoPlay")
            val token = Store.updateToken
            if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
            when (c.responseCode) {
                in 200..299 -> {}
                401 -> throw RuntimeException("Anahtar geçersiz")
                404 -> throw RuntimeException("Depoya erişilemedi. Depo özel yapıldıysa anahtar gir.")
                403, 429 -> throw RuntimeException("GitHub şu an yanıt vermiyor, biraz sonra yeniden dene")
                else -> throw RuntimeException("GitHub yanıtı: ${c.responseCode}")
            }
            parse(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }

    suspend fun check(): Info? = latest().takeIf { it.build > BuildConfig.VERSION_CODE }

    /** Uygulama açılınca sessizce denetler; hata göstermez. */
    fun autoCheck(ctx: Context) {
        val app = ctx.applicationContext
        if (waitingPermission) { waitingPermission = false; if (canInstall(app)) { install(app); return } }
        val now = System.currentTimeMillis()
        if (!Store.settings.value.updateCheck || now - lastAuto < AUTO_MS || state.value.phase != Phase.IDLE) return
        lastAuto = now
        scope.launch {
            try {
                val i = check()
                if (state.value.phase == Phase.IDLE) state.update { it.copy(info = i, snoozed = i != null && isSnoozed(i.tag)) }
                if (i == null) withContext(Dispatchers.IO) { dir(app).deleteRecursively() }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { lastAuto = 0L; Log.w("MotoPlayUpdate", "Denetim: ${e.message}") }
        }
    }

    fun checkNow() {
        if (state.value.phase == Phase.CHECKING || state.value.phase == Phase.DOWNLOADING) return
        state.update { it.copy(phase = Phase.CHECKING, message = null) }
        scope.launch {
            try {
                val i = check()
                state.update { it.copy(info = i, phase = Phase.IDLE, message = if (i == null) "En yeni sürüm yüklü" else null) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { state.update { it.copy(phase = Phase.IDLE, message = friendly(e)) } }
        }
    }

    private fun friendly(e: Exception) = if (e is IOException) "İnternet bağlantısı yok ya da kesildi" else e.message ?: "İşlem tamamlanamadı"

    private fun isSnoozed(tag: String): Boolean {
        val s = Store.local("upd_snooze")?.split("#") ?: return false
        return s[0] == tag && System.currentTimeMillis() - (s.getOrNull(1)?.toLongOrNull() ?: 0L) < SNOOZE_MS
    }

    fun snooze() {
        state.value.info?.let { Store.setLocal("upd_snooze", "${it.tag}#${System.currentTimeMillis()}") }
        state.update { it.copy(snoozed = true) }
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "update")
    private fun apk(ctx: Context, i: Info) = File(dir(ctx), "MotoPlay-${i.build}.apk")

    /** İndirir, doğrular ve kurulum ekranını açar. Ekrandan çıkılsa da sürer. */
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        val i = state.value.info ?: return
        if (state.value.phase == Phase.READY) { install(app); return }
        if (state.value.phase != Phase.IDLE) return
        if (i.apkUrl == null) { state.update { it.copy(message = "Bu sürümde kurulum dosyası yok") }; return }
        state.update { it.copy(phase = Phase.DOWNLOADING, progress = 0f, message = null) }
        job = scope.launch {
            try {
                val f = apk(app, i)
                withContext(Dispatchers.IO) {
                    if (!(f.exists() && matches(f, i))) {
                        dir(app).deleteRecursively(); dir(app).mkdirs()
                        val token = Store.updateToken
                        download(if (token.isNotBlank() && i.apiUrl != null) i.apiUrl else i.apkUrl, token, f, i) { p -> state.update { it.copy(progress = p) } }
                    }
                    verifyPackage(app, f)
                }
                state.update { it.copy(phase = Phase.READY, progress = 1f) }
                install(app)
            } catch (e: CancellationException) {
                state.update { it.copy(phase = Phase.IDLE, progress = 0f) }; throw e
            } catch (e: Exception) { state.update { it.copy(phase = Phase.IDLE, progress = 0f, message = friendly(e)) } }
        }
    }

    fun cancel() { job?.cancel() }

    fun matches(f: File, i: Info): Boolean = (i.size <= 0 || f.length() == i.size) && (i.sha256 == null || sha256(f) == i.sha256)

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256"); val b = ByteArray(64 * 1024)
        f.inputStream().use { s -> while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Yarım ya da bozuk inen dosya kurulmaz: boyut ve SHA-256 GitHub'ın bildirdiğiyle aynı olmalı. */
    suspend fun download(url: String, token: String, to: File, i: Info, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val part = File(to.path + ".part")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "MotoPlay"); c.setRequestProperty("Accept", "application/octet-stream")
            if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
            if (c.responseCode !in 200..299) throw RuntimeException("Dosya indirilemedi (${c.responseCode})")
            val total = if (i.size > 0) i.size else c.contentLength.toLong()
            var got = 0L; var shown = -1
            c.inputStream.use { s -> part.outputStream().use { o ->
                val b = ByteArray(64 * 1024)
                while (true) {
                    if (!isActive) throw CancellationException()
                    val n = s.read(b); if (n < 0) break
                    o.write(b, 0, n); got += n
                    if (total > 0) { val pc = (got * 100 / total).toInt(); if (pc != shown) { shown = pc; onProgress((pc / 100f).coerceAtMost(1f)) } }
                }
            } }
            if (!matches(part, i)) throw RuntimeException("İnen dosya bozuk, yeniden dene")
            if (!part.renameTo(to)) throw RuntimeException("Dosya kaydedilemedi")
        } finally { c.disconnect(); part.delete() }
    }

    private fun verifyPackage(ctx: Context, f: File) {
        val pi = ctx.packageManager.getPackageArchiveInfo(f.path, 0) ?: throw RuntimeException("Kurulum dosyası okunamadı")
        if (pi.packageName != ctx.packageName || PackageInfoCompat.getLongVersionCode(pi) <= BuildConfig.VERSION_CODE) { f.delete(); throw RuntimeException("Dosya bu uygulamanın yeni sürümü değil") }
    }

    fun canInstall(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Kurulum uygulamayı kapatır; bu yüzden sürüş kaydı sürerken başlatılmaz. İmza denetimini Android yapar. */
    fun install(ctx: Context) {
        val i = state.value.info ?: return
        val f = apk(ctx, i)
        if (!f.exists()) { state.update { it.copy(phase = Phase.IDLE, message = "Dosya silinmiş, yeniden indir") }; return }
        if (RideRepo.state.value.recording) { state.update { it.copy(message = "Önce sürüş kaydını bitir, güncelleme uygulamayı kapatır") }; return }
        try {
            if (!canInstall(ctx)) {
                waitingPermission = true
                state.update { it.copy(message = "MotoPlay için \"Bu kaynaktan izin ver\"i aç, sonra geri dön") }
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            state.update { it.copy(message = null) }
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { waitingPermission = false; state.update { it.copy(message = "Kurulum ekranı açılamadı") } }
    }

    /** Her sürüm için bir kez bildirim; dokununca uygulamadaki güncelleme ekranı açılır. */
    fun notifyOnce(ctx: Context, i: Info) {
        if (Store.local("upd_notified") == i.tag) return
        Store.setLocal("upd_notified", i.tag)
        Reminders.notify(ctx, 73, "MotoPlay ${i.tag} hazır", "Güncellemek için dokun", Reminders.open(ctx, "update"))
    }
}
