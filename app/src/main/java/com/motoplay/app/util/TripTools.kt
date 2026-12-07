package com.motoplay.app.util

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import androidx.core.content.FileProvider
import com.motoplay.app.R
import com.motoplay.app.data.Store
import com.motoplay.app.data.Trip
import com.motoplay.app.data.TripPoint
import com.motoplay.app.data.TripSummary
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

object TripTools {

    /** Sürüş özetini sosyal medyada paylaşılabilir 1080x1350 görsel olarak çizer. */
    fun shareCard(ctx: Context, trip: Trip, accentArgb: Int) {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFF14161B.toInt(), 0xFF07080A.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = RadialGradient(w * 0.85f, 120f, 700f, (accentArgb and 0x00FFFFFF) or 0x55000000, 0, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null

        // logo
        runCatching {
            val logo = BitmapFactory.decodeResource(ctx.resources, R.drawable.motoplay_logo)
            val dst = RectF(60f, 60f, 220f, 220f)
            val path = Path().apply { addRoundRect(dst, 36f, 36f, Path.Direction.CW) }
            c.save(); c.clipPath(path); c.drawBitmap(logo, null, dst, paint); c.restore()
        }
        val sm = trip.summary
        val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fun text(t: String, x: Float, y: Float, size: Float, color: Int, tf: Typeface = bold, align: Paint.Align = Paint.Align.LEFT) {
            paint.textSize = size; paint.color = color; paint.typeface = tf; paint.textAlign = align; c.drawText(t, x, y, paint)
        }
        text("MotoPlay", 250f, 135f, 64f, Color.WHITE)
        text(SimpleDateFormat("d MMMM yyyy, EEEE", Locale("tr")).format(Date(sm.start)), 250f, 195f, 36f, 0xFF9AA0A8.toInt(), Typeface.DEFAULT)
        if (sm.title.isNotBlank()) text("→ " + sm.title.take(34), 60f, 300f, 48f, Color.WHITE)

        // rota
        val box = RectF(60f, 340f, w - 60f, 860f)
        paint.color = 0xFF1A1D23.toInt(); c.drawRoundRect(box, 40f, 40f, paint)
        val pts = trip.points
        if (pts.size > 1) {
            val minLat = pts.minOf { it.lat }; val maxLat = pts.maxOf { it.lat }
            val minLon = pts.minOf { it.lon }; val maxLon = pts.maxOf { it.lon }
            val k = Math.cos(Math.toRadians((minLat + maxLat) / 2))
            val spanX = ((maxLon - minLon) * k).coerceAtLeast(1e-6); val spanY = (maxLat - minLat).coerceAtLeast(1e-6)
            val inner = RectF(box.left + 60, box.top + 60, box.right - 60, box.bottom - 60)
            val scale = minOf(inner.width() / spanX, inner.height() / spanY)
            val ox = inner.centerX() - (spanX * scale / 2).toFloat(); val oy = inner.centerY() + (spanY * scale / 2).toFloat()
            fun px(p: TripPoint) = PointF(ox + ((p.lon - minLon) * k * scale).toFloat(), oy - ((p.lat - minLat) * scale).toFloat())
            val path = Path()
            pts.forEachIndexed { i, p -> val q = px(p); if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
            paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
            paint.color = (accentArgb and 0x00FFFFFF) or 0x44000000; paint.strokeWidth = 26f; c.drawPath(path, paint)
            paint.color = accentArgb; paint.strokeWidth = 10f; c.drawPath(path, paint)
            paint.style = Paint.Style.FILL
            val a = px(pts.first()); val b = px(pts.last())
            paint.color = 0xFF30D158.toInt(); c.drawCircle(a.x, a.y, 18f, paint)
            paint.color = Color.WHITE; c.drawCircle(b.x, b.y, 18f, paint)
            paint.color = 0xFFFF3B30.toInt(); c.drawCircle(b.x, b.y, 11f, paint)
        }
        paint.style = Paint.Style.FILL

        // istatistik
        val stats = listOf(
            "%.1f".format(Locale("tr"), sm.distanceM / 1000) to "KM",
            Fmt.duration(sm.movingMs) to "SÜRE",
            sm.avgSpeed.roundToInt().toString() to "ORT. KM/SA",
            sm.maxSpeed.roundToInt().toString() to "MAKS. KM/SA",
            "${maxOf(sm.maxLeanLeft, sm.maxLeanRight).roundToInt()}°" to "MAKS. YATIŞ",
            sm.corners.toString() to "VİRAJ",
        )
        stats.forEachIndexed { i, (v, l) ->
            val col = i % 3; val row = i / 3
            val x = 60f + col * (w - 120f) / 3 + (w - 120f) / 6
            val y = 980f + row * 170f
            text(v, x, y, 76f, Color.WHITE, bold, Paint.Align.CENTER)
            text(l, x, y + 46f, 28f, 0xFF8E949C.toInt(), bold, Paint.Align.CENTER)
        }
        text("MGLabs by Mahsun", w / 2f, h - 50f, 30f, 0xFF5E636B.toInt(), Typeface.DEFAULT, Paint.Align.CENTER)

        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "motoplay-kart-${sm.id}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, "MotoPlay ile %.1f km sürdüm 🏍️".format(sm.distanceM / 1000))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Sürüş kartını paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** GPX dosyasını (trk/rte/wpt) okuyup sürüş listesine "içe aktarılan rota" olarak ekler. */
    fun importGpx(ctx: Context, uri: Uri): Trip? = runCatching {
        val pts = ArrayList<TripPoint>()
        var name = ""
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            val xp = android.util.Xml.newPullParser()
            xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            xp.setInput(input, null)
            var lat = Double.NaN; var lon = Double.NaN; var t = 0L
            var inPt = false; var tag = ""; var depthName = false
            val wpts = ArrayList<TripPoint>()
            while (xp.next() != XmlPullParser.END_DOCUMENT) {
                when (xp.eventType) {
                    XmlPullParser.START_TAG -> {
                        tag = xp.name.substringAfter(':')
                        if (tag == "trkpt" || tag == "rtept" || tag == "wpt") {
                            lat = xp.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: Double.NaN
                            lon = xp.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: Double.NaN
                            t = 0L; inPt = true
                        }
                        if (tag == "name" && !inPt && name.isBlank()) depthName = true
                    }
                    XmlPullParser.TEXT -> {
                        if (inPt && tag == "time") t = runCatching { iso.parse(xp.text.trim().take(19))?.time ?: 0L }.getOrDefault(0L)
                        if (depthName) { name = xp.text.trim(); depthName = false }
                    }
                    XmlPullParser.END_TAG -> {
                        val n = xp.name.substringAfter(':')
                        if ((n == "trkpt" || n == "rtept" || n == "wpt") && !lat.isNaN() && !lon.isNaN()) {
                            val p = TripPoint(lat, lon, t, 0f, 0f)
                            if (n == "wpt") wpts.add(p) else pts.add(p)
                            inPt = false
                        }
                        tag = ""
                    }
                }
            }
            if (pts.isEmpty()) pts.addAll(wpts)
        }
        if (pts.size < 2) return null
        var dist = 0.0
        for (i in 1 until pts.size) dist += Geo.distanceM(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
        val now = System.currentTimeMillis()
        val hasTime = pts.first().t > 0 && pts.last().t > pts.first().t
        val start = if (hasTime) pts.first().t else now
        val end = if (hasTime) pts.last().t else now
        val mv = if (hasTime) end - start else 0L
        val sm = TripSummary(
            id = "gpx" + com.motoplay.app.data.newId(), start = start, end = end, distanceM = dist, movingMs = mv,
            maxSpeed = 0f, avgSpeed = if (mv > 0) (dist / 1000 / (mv / 3_600_000.0)).toFloat() else 0f,
            maxLeanLeft = 0f, maxLeanRight = 0f, corners = 0, best0100Ms = 0L,
            title = (name.ifBlank { "İçe aktarılan rota" }).take(40),
        )
        val trip = Trip(sm, pts.map { it.copy(t = if (it.t > 0) it.t else start) })
        Store.saveTrip(trip)
        trip
    }.getOrNull()

    /** Kayıtlı bir rotanın üzerinden geçecek şekilde en fazla [max] ara nokta seçer. */
    fun viaPoints(points: List<TripPoint>, max: Int = 22): List<com.motoplay.app.data.Place> {
        if (points.size < 3) return emptyList()
        var total = 0.0
        val cum = DoubleArray(points.size)
        for (i in 1 until points.size) { total += Geo.distanceM(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon); cum[i] = total }
        val n = (total / 3000).toInt().coerceIn(1, max)
        return (1..n).map { k ->
            val target = total * k / (n + 1)
            val i = cum.indexOfFirst { it >= target }.coerceAtLeast(0)
            com.motoplay.app.data.Place("Rota noktası $k", points[i].lat, points[i].lon)
        }
    }
}
