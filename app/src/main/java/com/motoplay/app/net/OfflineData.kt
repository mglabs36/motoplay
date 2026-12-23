package com.motoplay.app.net

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.motoplay.app.data.Store
import com.motoplay.app.ride.GeoMath
import com.motoplay.app.ride.SpeedCam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import kotlin.math.abs

/** Türkiye'nin tamamı için çevrimdışı harita dosyası ve hız kamerası listesi. */
object OfflineData {
    const val MAP_URL = "https://download.mapsforge.org/maps/v5/europe/turkey.map"
    const val MAP_MB = 586
    private var cams: List<SpeedCam>? = null

    fun mapFile(ctx: Context) = File(ctx.getExternalFilesDir("maps") ?: File(ctx.filesDir, "maps").apply { mkdirs() }, "turkey.map")
    private fun camFile(ctx: Context) = File(ctx.filesDir, "cameras_tr.json")

    /** Yarım inmiş dosya harita sayılmaz. */
    fun hasMap(ctx: Context): Boolean = mapFile(ctx).length() > 50L * 1024 * 1024 && downloadId() == null

    private fun downloadId(): Long? = Store.local("map_dl")?.toLongOrNull()

    fun startMapDownload(ctx: Context): Boolean = runCatching {
        val dm = ctx.getSystemService(DownloadManager::class.java)
        downloadId()?.let { dm.remove(it) }
        mapFile(ctx).delete()
        val r = DownloadManager.Request(Uri.parse(MAP_URL)).setTitle("MotoPlay: Türkiye haritası")
            .setDescription("Çevrimdışı harita indiriliyor").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(false).setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(ctx, "maps", "turkey.map")
        Store.setLocal("map_dl", dm.enqueue(r).toString())
        true
    }.getOrDefault(false)

    data class Dl(val pct: Int, val waiting: Boolean, val failed: Boolean)

    /** İndirme sürüyorsa durumu; bitti ya da hiç başlamadıysa null. */
    fun mapProgress(ctx: Context): Dl? {
        val id = downloadId() ?: return null
        val dm = ctx.getSystemService(DownloadManager::class.java)
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) { Store.setLocal("map_dl", null); return null }
            val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val tot = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).takeIf { it > 0 } ?: (MAP_MB * 1024L * 1024)
            return when (st) {
                DownloadManager.STATUS_SUCCESSFUL -> { Store.setLocal("map_dl", null); null }
                DownloadManager.STATUS_FAILED -> { dm.remove(id); Store.setLocal("map_dl", null); mapFile(ctx).delete(); Dl(0, waiting = false, failed = true) }
                else -> Dl((got * 100 / tot).toInt().coerceIn(0, 100), st != DownloadManager.STATUS_RUNNING, false)
            }
        }
        return null
    }

    fun cancelMap(ctx: Context) { downloadId()?.let { ctx.getSystemService(DownloadManager::class.java).remove(it) }; Store.setLocal("map_dl", null); mapFile(ctx).delete() }

    // ---------------------------------------------------------------- kameralar
    suspend fun downloadCameras(ctx: Context): Int {
        val list = OsmApi.allCameras()
        if (list.isEmpty()) throw RuntimeException("Liste boş geldi")
        withContext(Dispatchers.IO) {
            val a = JSONArray(); list.forEach { a.put(JSONArray().put(it.lat).put(it.lon).put(it.dir ?: -1).put(it.limit ?: 0)) }
            val tmp = File(ctx.filesDir, "cameras_tr.tmp"); tmp.writeText(a.toString()); tmp.renameTo(camFile(ctx))
        }
        cams = list
        return list.size
    }

    fun cameraInfo(ctx: Context): Pair<Int, Long>? { val f = camFile(ctx); return if (f.exists()) load(ctx).size to f.lastModified() else null }

    @Synchronized private fun load(ctx: Context): List<SpeedCam> = cams ?: runCatching {
        val a = JSONArray(camFile(ctx).readText())
        (0 until a.length()).map { val x = a.getJSONArray(it); SpeedCam(x.getDouble(0), x.getDouble(1), x.getInt(2).takeIf { d -> d >= 0 }, x.getInt(3).takeIf { l -> l > 0 }) }
    }.getOrDefault(emptyList()).also { cams = it }

    suspend fun camerasNear(ctx: Context, lat: Double, lon: Double, radiusM: Int): List<SpeedCam> = withContext(Dispatchers.IO) {
        val d = radiusM / 80_000.0
        load(ctx).filter { abs(it.lat - lat) < d && abs(it.lon - lon) < d * 1.5 && GeoMath.distanceM(lat, lon, it.lat, it.lon) < radiusM }
    }
}
