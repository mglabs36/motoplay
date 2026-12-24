package com.motoplay.app.ride

import kotlin.math.*

/*
 * Android'e bağımlı olmayan sürüş hesapları. Hepsi birim testlerle denenir (LogicTest).
 */

object GeoMath {
    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Kuzeyden saat yönünde derece (0-360). */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val a = Math.toRadians(lat1); val b = Math.toRadians(lat2); val d = Math.toRadians(lon2 - lon1)
        val y = sin(d) * cos(b)
        val x = cos(a) * sin(b) - sin(a) * cos(b) * cos(d)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /** İki yön arasındaki en küçük fark (0-180). */
    fun angleDiff(a: Double, b: Double): Double {
        val d = abs(a - b) % 360
        return if (d > 180) 360 - d else d
    }
}

/**
 * Yatış açısı kestirimi. Sağa yatış pozitiftir.
 *
 * Virajda bileşke ivme motorun dikey ekseniyle hizalanır; bu yüzden yalnız ivmeölçere bakan bir ölçüm
 * uzun virajda 0'a doğru kayar. Burada üç kaynak birleşir:
 *  - jiroskopun yatma hızı (anlık değişim),
 *  - hareket halindeyken sin(yatış) = hız x dönüş hızı / g (viraj dengesi),
 *  - dururken yerçekimi yönü.
 *
 * Eksenler Android cihaz eksenleridir: x sağ, y yukarı, z ekrandan sürücüye doğru.
 */
class LeanEstimator {
    var lean = 0f
        private set
    /** Ekran düzlemindeki ham açı; kalibrasyon için kullanılır. */
    var tiltRaw = 0f
        private set
    /** Cihaz eksenlerinde "yukarı" yönü (süzülmüş). */
    var ux = 0f
        private set
    var uy = 1f
        private set
    var uz = 0f
        private set
    private var yaw = 0f
    private var hasUp = false
    private var lastNs = 0L

    fun reset() { lean = 0f; yaw = 0f; lastNs = 0L }

    fun onAccel(ax: Float, ay: Float, az: Float) {
        val n = sqrt(ax * ax + ay * ay + az * az)
        if (n < 4f || n > 25f) return // darbe / serbest düşüş: yön bilgisi güvenilmez
        val k = if (hasUp) 0.08f else 1f
        ux += k * (ax / n - ux); uy += k * (ay / n - uy); uz += k * (az / n - uz)
        val m = sqrt(ux * ux + uy * uy + uz * uz)
        if (m > 0.01f) { ux /= m; uy /= m; uz /= m }
        hasUp = true
        if (ux * ux + uy * uy > 0.09f) tiltRaw = Math.toDegrees(atan2(-ux.toDouble(), uy.toDouble())).toFloat()
    }

    /** @param offsetDeg motor dikken kaydedilmiş [tiltRaw] değeri. */
    fun onGyro(wx: Float, wy: Float, wz: Float, tNs: Long, speedMs: Float, offsetDeg: Float): Float {
        val dt = if (lastNs == 0L) 0f else ((tNs - lastNs) / 1e9f).coerceIn(0f, 0.1f)
        lastNs = tNs
        if (!hasUp || dt == 0f) return lean
        // motorun dikey ekseni etrafında dönüş: saat yönü (sağ viraj) negatiftir
        val r = -(wx * ux + wy * uy + wz * uz)
        yaw += 0.15f * (r - yaw)
        // öne-arkaya eksen: ekran normali (z), dikey bileşeni çıkarılmış
        var bx = -uz * ux; var by = -uz * uy; var bz = 1 - uz * uz
        val bn = sqrt(bx * bx + by * by + bz * bz)
        if (bn < 0.2f) return onTilt(offsetDeg, dt)
        bx /= bn; by /= bn; bz /= bn
        val rollRate = -Math.toDegrees((wx * bx + wy * by + wz * bz).toDouble()).toFloat()
        val moving = speedMs > 4f
        val target = if (moving) Math.toDegrees(asin((speedMs * yaw / 9.81f).coerceIn(-0.95f, 0.95f).toDouble())).toFloat()
        else normalize(tiltRaw - offsetDeg)
        val k = (dt / (if (moving) 0.6f else 0.35f)).coerceIn(0f, 1f)
        val predicted = lean + rollRate * dt
        lean = (predicted + normalize(target - predicted) * k).coerceIn(-180f, 180f)
        return lean
    }

    /** Jiroskopu olmayan telefonlar için yalnız eğime dayalı yedek. */
    fun onTilt(offsetDeg: Float, dt: Float = 0.02f): Float {
        val target = normalize(tiltRaw - offsetDeg)
        lean += (target - lean) * (dt / 0.25f).coerceIn(0f, 1f)
        return lean
    }

    companion object {
        fun normalize(a: Float): Float { var x = a; while (x > 180f) x -= 360f; while (x < -180f) x += 360f; return x }
    }
}

/** Rotada ilerleme takibi. Başlangıcı ve bitişi aynı olan (döngü) rotalarda da doğru çalışır. */
class RouteTracker(private val pts: List<Pair<Double, Double>>) {
    val cum = DoubleArray(pts.size)
    var idx = 0
        private set
    /** Rotaya dik uzaklık (m). */
    var offM = Double.MAX_VALUE
        private set

    init { for (i in 1 until pts.size) cum[i] = cum[i - 1] + GeoMath.distanceM(pts[i - 1].first, pts[i - 1].second, pts[i].first, pts[i].second) }

    val totalM: Double get() = if (cum.isEmpty()) 0.0 else cum.last()
    val doneM: Double get() = if (cum.isEmpty()) 0.0 else cum[idx]
    val remainingM: Double get() = totalM - doneM

    private fun segDist(i: Int, lat: Double, lon: Double): Double {
        if (i >= pts.size - 1) return GeoMath.distanceM(lat, lon, pts[i].first, pts[i].second)
        val k = cos(Math.toRadians(lat)) * 111_320.0
        val ax = (pts[i].second - lon) * k; val ay = (pts[i].first - lat) * 110_540.0
        val bx = (pts[i + 1].second - lon) * k; val by = (pts[i + 1].first - lat) * 110_540.0
        val dx = bx - ax; val dy = by - ay
        val l2 = dx * dx + dy * dy
        val t = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
        return hypot(ax + t * dx, ay + t * dy)
    }

    fun update(lat: Double, lon: Double) {
        if (pts.isEmpty()) return
        // 1) önce yakın ileri pencerede ara: döngü rotada bitiş noktasına atlamaz
        var best = idx; var bd = Double.MAX_VALUE
        var i = (idx - 3).coerceAtLeast(0)
        while (i < pts.size && cum[i] - cum[idx] <= 600.0) {
            val d = segDist(i, lat, lon)
            if (d < bd - 0.5) { bd = d; best = i }
            i++
        }
        // 2) bulunamadıysa tüm rotada, ama yalnız belirgin biçimde daha yakınsa
        if (bd > 80.0) for (j in pts.indices) {
            val d = segDist(j, lat, lon)
            if (d < 50.0 && d < bd - 30.0) { bd = d; best = j }
        }
        idx = best; offM = bd
    }

    /** Hedefe varıldı mı? Kuş uçuşu yakınlık yetmez; rotanın da sonuna gelinmiş olmalı. */
    fun arrived(straightM: Double, waypointsLeft: Int): Boolean =
        waypointsLeft == 0 && straightM < 40.0 && remainingM < 150.0
}

/** Hız kamerası. dir: OSM "direction" etiketi (kameranın baktığı yön), yoksa null. */
data class SpeedCam(val lat: Double, val lon: Double, val dir: Int? = null, val limit: Int? = null)

/** Kamera uyarı kararı: öndekileri seçer, geçtikten sonra yeniden kurulur. */
class CameraWatcher {
    private val warned = HashSet<SpeedCam>()
    data class Hit(val cam: SpeedCam, val distM: Double, val warn: Boolean)

    fun check(cams: List<SpeedCam>, lat: Double, lon: Double, headingDeg: Float, speedKmh: Float, filterDirection: Boolean): Hit? {
        // uzaklaşılan kameralar yeniden uyarabilir (dönüş yolu)
        warned.removeAll { GeoMath.distanceM(lat, lon, it.lat, it.lon) > 1500 }
        val moving = speedKmh > 10f
        val hit = cams.asSequence()
            .map { it to GeoMath.distanceM(lat, lon, it.lat, it.lon) }
            .filter { it.second < 1000 }
            .filter { (c, d) -> !moving || isRelevant(c, d, lat, lon, headingDeg, filterDirection) }
            .minByOrNull { it.second } ?: return null
        val limitM = if (speedKmh > 90) 800.0 else 600.0
        val warn = speedKmh > 20f && hit.second < limitM && warned.add(hit.first)
        return Hit(hit.first, hit.second, warn)
    }

    private fun isRelevant(c: SpeedCam, d: Double, lat: Double, lon: Double, heading: Float, filterDirection: Boolean): Boolean {
        if (d < 40) return true
        val rel = GeoMath.angleDiff(GeoMath.bearing(lat, lon, c.lat, c.lon), heading.toDouble())
        if (rel > 70) return false // arkada ya da yanda kaldı
        if (!filterDirection) return true
        // gidiş çizgisinden yanal uzaklık: paralel yol / yan sokak
        if (d * sin(Math.toRadians(rel)) > max(60.0, d * 0.35)) return false
        // kamera yolu dik kesen bir yöne bakıyorsa bizim yolumuz için değildir
        val dir = c.dir ?: return true
        val axis = GeoMath.angleDiff(dir.toDouble(), heading.toDouble()).let { min(it, 180 - it) }
        return axis <= 55
    }
}

enum class RoadRisk(val label: String) { NONE("Yol koşulu iyi"), CROSSWIND("Yan rüzgar"), GUST("Kuvvetli rüzgar"), ICE("Buzlanma riski"), WET("Kaygan zemin") }

object RoadConditions {
    /** Rüzgarın gidiş yönüne dik bileşeni (km/sa). windFrom: rüzgarın geldiği yön. */
    fun crosswind(windKmh: Float, windFrom: Int, heading: Float): Float =
        abs(windKmh * sin(Math.toRadians((windFrom - heading).toDouble()))).toFloat()

    fun evaluate(tempC: Float, humidity: Int, precipMm: Float, code: Int, windKmh: Float, gustKmh: Float, windFrom: Int, heading: Float): RoadRisk {
        val icyPrecip = code in 56..57 || code in 66..67 || code in 71..77 || code in 85..86
        if (icyPrecip || tempC <= 0f || (tempC <= 3f && (humidity >= 85 || precipMm > 0f))) return RoadRisk.ICE
        val g = max(windKmh, gustKmh)
        if (crosswind(g, windFrom, heading) >= 40f) return RoadRisk.CROSSWIND
        if (g >= 60f) return RoadRisk.GUST
        if (precipMm > 0.1f) return RoadRisk.WET
        return RoadRisk.NONE
    }
}

object OdoMath {
    fun km(baseKm: Double, baseTrackedM: Double, trackedM: Double, liveM: Double) = baseKm + (trackedM + liveM - baseTrackedM) / 1000.0
}

/**
 * ntfy.sh ücretsiz sınırı (IP başına günde 250 mesaj) için gönderim aralığı.
 * Konumlar başta sık, hak azaldıkça seyrek gönderilir: 250 hak yaklaşık 8 saate yayılır.
 */
object NtfyBudget {
    const val DAILY = 240
    fun intervalSec(sentToday: Int): Int? = when {
        sentToday < 90 -> 40
        sentToday < 160 -> 90
        sentToday < DAILY -> 200
        else -> null
    }
}

/** İki sürüşü mesafeye göre hizalayıp karşılaştırmak için: eşit aralıklı n örnek. */
object TripAlign {
    fun resample(dist: DoubleArray, v: FloatArray, n: Int): List<Float> {
        if (dist.isEmpty() || dist.last() <= 0.0) return emptyList()
        var j = 0
        return (0 until n).map { i ->
            val t = dist.last() * i / (n - 1)
            while (j < dist.size - 2 && dist[j + 1] < t) j++
            val a = dist[j]; val b = dist[min(j + 1, dist.size - 1)]
            val f = if (b > a) ((t - a) / (b - a)).coerceIn(0.0, 1.0).toFloat() else 0f
            v[j] + (v[min(j + 1, v.size - 1)] - v[j]) * f
        }
    }

    /** Aynı rota mı? Uçlar yakın ve uzunluk benzerse evet. */
    fun similar(aStart: Pair<Double, Double>, aEnd: Pair<Double, Double>, aLen: Double, bStart: Pair<Double, Double>, bEnd: Pair<Double, Double>, bLen: Double): Boolean {
        fun d(x: Pair<Double, Double>, y: Pair<Double, Double>) = GeoMath.distanceM(x.first, x.second, y.first, y.second)
        return d(aStart, bStart) < 700 && d(aEnd, bEnd) < 700 && abs(aLen - bLen) < max(aLen, bLen) * 0.15
    }
}

/** ELM327 yanıt çözücü. */
object Elm {
    /** "41 0C 1A F8" gibi yanıttan veri baytlarını alır; uygun değilse null. */
    fun bytes(resp: String, mode: Int, pid: Int): IntArray? {
        val head = "%02X%02X".format(mode + 0x40, pid)
        resp.uppercase().split('\r', '\n', '>').forEach { l ->
            val s = l.filter { it in '0'..'9' || it in 'A'..'F' }
            val i = s.indexOf(head)
            if (i >= 0 && i % 2 == 0) {
                val d = s.substring(i + 4)
                if (d.length >= 2) return IntArray(d.length / 2) { k -> d.substring(k * 2, k * 2 + 2).toInt(16) }
            }
        }
        return null
    }

    fun rpm(r: String): Int? = bytes(r, 1, 0x0C)?.takeIf { it.size >= 2 }?.let { (it[0] * 256 + it[1]) / 4 }
    fun coolant(r: String): Int? = bytes(r, 1, 0x05)?.let { it[0] - 40 }
    fun speed(r: String): Int? = bytes(r, 1, 0x0D)?.let { it[0] }
    fun load(r: String): Int? = bytes(r, 1, 0x04)?.let { it[0] * 100 / 255 }
    fun throttle(r: String): Int? = bytes(r, 1, 0x11)?.let { it[0] * 100 / 255 }
    fun voltage(r: String): Float? = Regex("(\\d{1,2}\\.\\d)\\s*V", RegexOption.IGNORE_CASE).find(r)?.groupValues?.get(1)?.toFloatOrNull()

    /** Kayıtlı hata kodları (mod 03). */
    fun dtcs(resp: String): List<String> {
        val out = LinkedHashSet<String>()
        resp.uppercase().split('\r', '\n', '>').forEach { l ->
            val s = l.substringAfter(':').filter { it in '0'..'9' || it in 'A'..'F' }
            if (!s.startsWith("43")) return@forEach
            var d = s.substring(2)
            // CAN yanıtında 43'ten sonra kod adedi gelir (toplam bayt sayısı çift olur)
            if (d.length % 4 == 2) d = d.substring(2)
            d.chunked(4).filter { it.length == 4 && it != "0000" }.forEach { c ->
                val a = c[0].digitToInt(16)
                out.add("${"PCBU"[a shr 2]}${a and 3}${c.substring(1)}")
            }
        }
        return out.toList()
    }
}

/** 0-100 ölçümü. GPS örnekleri arasında ara değer bulunur; yumuşatılmış değil ham hız kullanılır. */
class ZeroTimer {
    private var pv = 0f
    private var pt = 0L
    var startT = 0L
        private set
    var running = false
        private set
    fun reset() { running = false; startT = 0L; pt = 0L }

    /** Ölçüm biterse süreyi (ms) döndürür. */
    fun add(v: Float, t: Long): Long? {
        var res: Long? = null
        if (pt > 0 && t > pt) {
            if (!running && pv < 2f && v >= 2f) { running = true; startT = pt + ((t - pt) * ((1f - pv).coerceAtLeast(0f) / (v - pv))).toLong() }
            else if (running && v < 2f) running = false
            if (running && v >= 100f && pv < 100f) { res = pt + ((t - pt) * ((100f - pv) / (v - pv))).toLong() - startT; running = false }
        }
        pv = v; pt = t
        return res
    }
}

/**
 * Düşme algılama. Telefonun tutucuda nasıl durduğunu sürüş sırasında kendisi öğrenir: hareket halindeyken ortalama ivme yönü
 * (virajda bile) motorun dikey eksenidir. Böylece dikey, yatay ya da düz yatan telefonda elle sıfırlama gerekmez.
 *
 * Saniyede bir [tick] çağrılır. Alarm yalnız şu durumlarda çıkar:
 *  - darbe + duruş değişti (45°'den fazla) + 3 sn hareketsizlik,
 *  - darbe + 8 sn içinde durma + 10 sn hareketsizlik (motor dik kalsa da),
 *  - motor sürüşten hemen sonra 60°'den fazla devrildi + 5 sn hareketsizlik.
 */
class FallDetector {
    data class Fall(val at: Long, val kind: String)

    private var rx = 0f; private var ry = 0f; private var rz = 0f
    private var learned = 0
    private var remount = 0
    private var impactAt = 0L
    private var tiltSince = 0L
    private var stillSince = 0L
    private var lastMoving = 0L
    private var armed = false

    val ready: Boolean get() = learned >= LEARN_TICKS

    /** Telefon düz yatmıyorsa, motor dikken ekran düzlemindeki açı; bilinmiyorsa null. */
    fun uprightTilt(): Float? = if (!ready || rx * rx + ry * ry < 0.09f) null else Math.toDegrees(atan2(-rx.toDouble(), ry.toDouble())).toFloat()

    fun forgetMount() { learned = 0; remount = 0; tiltSince = 0L }
    fun cancel() { impactAt = 0L; tiltSince = 0L; armed = false }

    /** @param fast son 10 saniyede sürüş hızına çıkıldı mı */
    fun onImpact(now: Long, fast: Boolean) { if (fast && impactAt == 0L) impactAt = now }

    fun tick(now: Long, ux: Float, uy: Float, uz: Float, speedKmh: Float, still: Boolean): Fall? {
        val ang = if (ready) angle(ux, uy, uz) else null
        if (speedKmh > 15f) { learn(ux, uy, uz, ang); armed = true }
        if (still) { if (stillSince == 0L) stillSince = now } else { stillSince = 0L; lastMoving = now }
        if (ang != null && ang > 60f) { if (tiltSince == 0L) tiltSince = now } else tiltSince = 0L
        if (!armed) { impactAt = 0L; return null }
        val stillFor = if (stillSince > 0L) now - stillSince else -1L

        if (impactAt > 0L) {
            val dt = now - impactAt
            if (dt > 40_000 || (dt > 10_000 && speedKmh > 15f)) impactAt = 0L // sürüşe devam etti: çukurdu
            else if (ang != null && ang > 45f && stillFor >= 3000) return fire(impactAt, "Sert darbe ve devrilme")
            else if (stillFor >= 10_000 && stillSince - impactAt <= 8000) return fire(impactAt, "Sert darbe ve durma")
        }
        if (tiltSince > 0L && stillFor >= 5000 && tiltSince >= lastMoving - 8000 && tiltSince <= lastMoving + 5000) return fire(tiltSince, "Motor yere yattı")
        return null
    }

    private fun fire(at: Long, kind: String): Fall { cancel(); return Fall(at, kind) }

    private fun angle(x: Float, y: Float, z: Float): Float =
        Math.toDegrees(acos((x * rx + y * ry + z * rz).coerceIn(-1f, 1f).toDouble())).toFloat()

    private fun learn(x: Float, y: Float, z: Float, ang: Float?) {
        // Öğrenilen yönden çok saparsa: ya düşüyor ya da telefon başka türlü takılmış. Sürüş böyle sürüyorsa yeniden öğren.
        if (ang != null && ang > 45f) { if (++remount < 12) return; forgetMount() }
        remount = 0
        if (learned == 0) { rx = x; ry = y; rz = z }
        val k = if (learned < LEARN_TICKS) 0.3f else 0.08f
        rx += k * (x - rx); ry += k * (y - ry); rz += k * (z - rz)
        val m = sqrt(rx * rx + ry * ry + rz * rz)
        if (m > 0.01f) { rx /= m; ry /= m; rz /= m }
        if (learned < LEARN_TICKS) learned++
    }

    companion object {
        const val LEARN_TICKS = 8

        /**
         * Yatış göstergesi için sıfır noktası: kayıtlı değer telefonun gerçek duruşuna uymuyorsa düzeltir.
         * Sürüşte öğrenilen yön varsa o, yoksa en yakın çeyrek dönüş (dikey, yatay, ters) esas alınır.
         */
        fun zeroPoint(saved: Float, upright: Float?, tiltNow: Float): Float {
            if (upright != null) return if (abs(LeanEstimator.normalize(upright - saved)) > 25f) upright else saved
            return if (abs(LeanEstimator.normalize(tiltNow - saved)) > 45f) LeanEstimator.normalize(((tiltNow / 90f).roundToInt() * 90).toFloat()) else saved
        }
    }
}

/** Ayar araması: Türkçe karakter ve büyük-küçük harf ayrımı yapmaz; yazılan her kelime geçmeli. */
object SearchText {
    fun fold(s: String): String = s.lowercase(java.util.Locale("tr")).map { when (it) { 'ı' -> 'i'; 'ş' -> 's'; 'ğ' -> 'g'; 'ç' -> 'c'; 'ö' -> 'o'; 'ü' -> 'u'; 'â' -> 'a'; 'î' -> 'i'; else -> it } }.joinToString("")
    fun matches(query: String, text: String): Boolean { val t = fold(text); return fold(query).split(' ').filter { it.isNotBlank() }.all { it in t } }
}
