package com.motoplay.app.ride

import com.motoplay.app.data.TripPoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Süren kaydı diske yazar. Android uygulamayı kapatırsa ya da telefon kapanırsa sürüş buradan kurtarılır.
 * Noktalar satır satır eklenir; yarım kalmış son satır okunurken atlanır.
 */
class LiveTrip(dir: File) {
    private val pts = File(dir, "live_points.txt")
    private val meta = File(dir, "live_meta.json")
    private var written = 0

    data class Saved(
        val start: Long, val savedAt: Long, val distanceM: Double, val movingMs: Long, val maxSpeed: Float, val corners: Int,
        val maxLeft: Float, val maxRight: Float, val best0100: Long, val title: String, val points: List<TripPoint>,
    )

    fun begin() { clear() }

    fun clear() { written = 0; pts.delete(); meta.delete(); File(meta.path + ".tmp").delete() }

    fun save(s: Saved) {
        if (s.points.size > written) {
            FileOutputStream(pts, true).bufferedWriter().use { w ->
                for (i in written until s.points.size) { val p = s.points[i]; w.write("${p.lat},${p.lon},${p.t},${p.speed},${p.lean}\n") }
            }
            written = s.points.size
        }
        val o = JSONObject().put("start", s.start).put("savedAt", s.savedAt).put("dist", s.distanceM).put("moving", s.movingMs).put("max", s.maxSpeed.toDouble())
            .put("corners", s.corners).put("ml", s.maxLeft.toDouble()).put("mr", s.maxRight.toDouble()).put("b", s.best0100).put("title", s.title)
        val tmp = File(meta.path + ".tmp")
        FileOutputStream(tmp).use { it.write(o.toString().toByteArray()); it.fd.sync() }
        tmp.renameTo(meta)
    }

    fun load(): Saved? = runCatching {
        if (!meta.exists()) return null
        val o = JSONObject(meta.readText())
        val list = if (pts.exists()) pts.readLines().mapNotNull { l ->
            val a = l.split(',')
            if (a.size != 5) null else runCatching { TripPoint(a[0].toDouble(), a[1].toDouble(), a[2].toLong(), a[3].toFloat(), a[4].toFloat()) }.getOrNull()
        } else emptyList()
        written = list.size
        Saved(o.getLong("start"), o.getLong("savedAt"), o.getDouble("dist"), o.getLong("moving"), o.getDouble("max").toFloat(), o.getInt("corners"),
            o.getDouble("ml").toFloat(), o.getDouble("mr").toFloat(), o.getLong("b"), o.optString("title"), list)
    }.getOrNull()
}

/** Kaza anı kaydı: düşmeden önceki 60 sn ve sonraki 15 sn. */
data class BoxSample(val t: Long, val lat: Double, val lon: Double, val speed: Float, val lean: Float, val g: Float)
data class Incident(val id: String, val time: Long, val kind: String, val peakG: Float, val samples: List<BoxSample>)

object BlackBox {
    private const val KEEP_MS = 60_000L
    private val buf = ArrayDeque<BoxSample>()
    private var peak = 0f
    private var lastAt = 0L

    @Synchronized fun impact(g: Float) { if (g > peak) peak = g }

    /** Saniyede 5 örnek; her örnekte o aralığın en yüksek G değeri tutulur. */
    @Synchronized fun sample(lat: Double, lon: Double, speed: Float, lean: Float) {
        val now = System.currentTimeMillis()
        if (now - lastAt < 200) return
        lastAt = now
        buf.addLast(BoxSample(now, lat, lon, speed, lean, peak)); peak = 0f
        while (buf.isNotEmpty() && now - buf.first().t > KEEP_MS + 15_000) buf.removeFirst()
    }

    private fun dir(files: File) = File(files, "incidents").apply { mkdirs() }

    @Synchronized fun save(files: File, at: Long, kind: String) {
        val s = buf.filter { it.t >= at - KEEP_MS && it.t <= at + 15_000 }
        if (s.isEmpty()) return
        val o = JSONObject().put("time", at).put("kind", kind).put("s", JSONArray().apply { s.forEach { b ->
            put(JSONArray().put(b.t).put(if (b.lat.isNaN()) JSONObject.NULL else b.lat).put(if (b.lon.isNaN()) JSONObject.NULL else b.lon)
                .put(b.speed.toDouble()).put(b.lean.toDouble()).put(b.g.toDouble())) } })
        runCatching { File(dir(files), "$at.json").writeText(o.toString()) }
    }

    fun list(files: File): List<Incident> = (dir(files).listFiles() ?: emptyArray()).filter { it.name.endsWith(".json") }.mapNotNull { f ->
        runCatching {
            val o = JSONObject(f.readText()); val a = o.getJSONArray("s")
            val s = (0 until a.length()).map { val x = a.getJSONArray(it)
                BoxSample(x.getLong(0), x.optDouble(1), x.optDouble(2), x.getDouble(3).toFloat(), x.getDouble(4).toFloat(), x.getDouble(5).toFloat()) }
            Incident(f.nameWithoutExtension, o.getLong("time"), o.optString("kind"), s.maxOfOrNull { it.g } ?: 0f, s)
        }.getOrNull()
    }.sortedByDescending { it.time }

    fun delete(files: File, id: String) { File(dir(files), "$id.json").delete() }

    fun csv(i: Incident): String = buildString {
        append("zaman_ms,saniye,enlem,boylam,hiz_kmh,yatis_derece,g\n")
        i.samples.forEach { append("${it.t},${"%.1f".format(java.util.Locale.US, (it.t - i.time) / 1000.0)},${it.lat},${it.lon},${it.speed},${it.lean},${it.g}\n") }
    }
}
