package com.motoplay.app

import com.motoplay.app.ride.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class LogicTest {
    private val g = 9.81f

    /** Sabit yatışlı virajı benzetir: ivmeölçer motorun dikeyini, jiroskop dönüşü görür. */
    private fun steadyTurn(leanDeg: Float, speed: Float, seconds: Float): Float {
        val e = LeanEstimator()
        repeat(100) { e.onAccel(0f, g, 0f) }
        val phi = Math.toRadians(leanDeg.toDouble())
        var t = 1L
        val step = 20_000_000L
        // 1 sn'de yatış (sağa yatış: z etrafında negatif dönüş)
        repeat(50) { e.onAccel(0f, g, 0f); e.onGyro(0f, 0f, (-phi).toFloat(), t, speed, 0f); t += step }
        val omega = g * tan(phi) / speed // sağ viraj: saat yönü
        val a = (g / cos(phi)).toFloat()
        repeat((seconds * 50).toInt()) {
            e.onAccel(0f, a, 0f)
            e.onGyro((omega * sin(phi)).toFloat() * 0f, (-omega * cos(phi)).toFloat(), 0f, t, speed, 0f); t += step
        }
        return e.lean
    }

    @Test fun uzunVirajdaYatisKaymaz() {
        assertEquals(30f, steadyTurn(30f, 20f, 30f), 2f)
        assertEquals(-40f, steadyTurn(-40f, 25f, 30f), 2.5f)
        assertEquals(0f, steadyTurn(0f, 25f, 10f), 0.5f)
    }

    @Test fun dururkenYonDogru() {
        // sağa 20° eğik telefon: sağ kenar aşağıda, x ekseni negatif okur
        val e = LeanEstimator(); val a = Math.toRadians(20.0)
        var t = 1L
        repeat(300) { e.onAccel((-g * sin(a)).toFloat(), (g * cos(a)).toFloat(), 0f); e.onGyro(0f, 0f, 0f, t, 0f, 0f); t += 20_000_000L }
        assertEquals(20f, e.lean, 0.5f)
        // kalibrasyondan sonra aynı duruş 0 olmalı
        val off = e.tiltRaw
        repeat(300) { e.onGyro(0f, 0f, 0f, t, 0f, off); t += 20_000_000L }
        assertEquals(0f, e.lean, 0.5f)
    }

    @Test fun yatayTutucudaCalisir() {
        // telefon yatay takılı (x yukarı): kalibre edilince sıfır, viraj doğru
        val e = LeanEstimator(); var t = 1L
        repeat(200) { e.onAccel(g, 0f, 0f) }
        val off = e.tiltRaw
        repeat(200) { e.onGyro(0f, 0f, 0f, t, 0f, off); t += 20_000_000L }
        assertEquals(0f, e.lean, 0.5f)
        val phi = Math.toRadians(30.0); val v = 20f; val w = g * tan(phi) / v
        repeat(500) { e.onAccel((g / cos(phi)).toFloat(), 0f, 0f); e.onGyro((-w * cos(phi)).toFloat(), 0f, 0f, t, v, off); t += 20_000_000L }
        assertEquals(30f, e.lean, 1.5f)
    }

    private fun loop(): List<Pair<Double, Double>> = (0..200).map { i ->
        val a = 2 * PI * i / 200
        (41.0 + 0.02 * sin(a)) to (29.0 + 0.026 * (1 - cos(a)))
    }

    @Test fun donguRotaHemenBitmez() {
        val pts = loop(); val tr = RouteTracker(pts)
        tr.update(pts[0].first, pts[0].second)
        assertEquals(0, tr.idx)
        assertFalse("başlangıçta varış olmamalı", tr.arrived(0.0, 0))
        for (i in pts.indices) {
            tr.update(pts[i].first, pts[i].second)
            if (i < 195) assertFalse(tr.arrived(GeoMath.distanceM(pts[i].first, pts[i].second, pts.last().first, pts.last().second), 0))
        }
        assertTrue(tr.arrived(0.0, 0))
        assertTrue(tr.offM < 5)
    }

    @Test fun rotadanSapmaOlculur() {
        val pts = (0..100).map { 41.0 + it * 0.001 to 29.0 }
        val tr = RouteTracker(pts)
        tr.update(41.0205, 29.0)
        assertTrue(tr.offM < 5)
        tr.update(41.021, 29.002)
        assertEquals(168.0, tr.offM, 5.0)
        // rotada seyrek nokta olsa da çizgiye uzaklık ölçülür
        val sparse = RouteTracker(listOf(41.0 to 29.0, 41.05 to 29.0))
        sparse.update(41.025, 29.0)
        assertTrue(sparse.offM < 1)
    }

    @Test fun kameraDonusteYenidenUyarir() {
        val w = CameraWatcher(); val cams = listOf(SpeedCam(41.01, 29.0))
        fun pass(from: Double, to: Double, h: Float): Int {
            var n = 0; var x = from; val s = if (to > from) 0.0005 else -0.0005
            while ((to - x) * s > 0) { if (w.check(cams, x, 29.0, h, 80f, true)?.warn == true) n++; x += s }
            return n
        }
        assertEquals(1, pass(40.98, 41.04, 0f))
        assertEquals(1, pass(41.04, 40.98, 180f))
    }

    @Test fun kameraYonu() {
        val w = CameraWatcher()
        assertNull("geride kalan", w.check(listOf(SpeedCam(41.0, 29.0)), 41.003, 29.0, 0f, 80f, true))
        assertNull("yan sokak", w.check(listOf(SpeedCam(41.002, 29.004)), 41.0, 29.0, 0f, 80f, true))
        assertNull("dik yola bakan", w.check(listOf(SpeedCam(41.003, 29.0, dir = 90)), 41.0, 29.0, 0f, 80f, true))
        assertNotNull(w.check(listOf(SpeedCam(41.003, 29.0, dir = 180)), 41.0, 29.0, 0f, 80f, true))
        assertNotNull("süzgeç kapalı", w.check(listOf(SpeedCam(41.003, 29.0, dir = 90)), 41.0, 29.0, 0f, 80f, false))
    }

    @Test fun yolKosullari() {
        assertEquals(50f, RoadConditions.crosswind(50f, 90, 0f), 0.1f)
        assertEquals(0f, RoadConditions.crosswind(50f, 180, 0f), 0.1f)
        fun ev(t: Float, hum: Int = 50, mm: Float = 0f, code: Int = 1, w: Float = 5f, gust: Float = 10f, from: Int = 0, h: Float = 0f) =
            RoadConditions.evaluate(t, hum, mm, code, w, gust, from, h)
        assertEquals(RoadRisk.ICE, ev(-2f)); assertEquals(RoadRisk.ICE, ev(2f, hum = 92)); assertEquals(RoadRisk.NONE, ev(3f, hum = 60))
        assertEquals(RoadRisk.CROSSWIND, ev(15f, gust = 55f, from = 90)); assertEquals(RoadRisk.GUST, ev(15f, gust = 65f, from = 0))
        assertEquals(RoadRisk.WET, ev(15f, mm = 0.5f)); assertEquals(RoadRisk.NONE, ev(15f))
    }

    @Test fun kmSayaciSurusteGuncellenince() {
        // 100 km sürüldü, gösterge 10.100'e eşitlendi; kalan 20 km eklenince 10.120 olmalı
        val tracked = 500_000.0; val live = 100_000.0
        val base = tracked + live
        assertEquals(10_100.0, OdoMath.km(10_100.0, base, tracked, live), 0.001)
        assertEquals(10_120.0, OdoMath.km(10_100.0, base, tracked, 120_000.0), 0.001)
        assertEquals("kayıt bitince", 10_120.0, OdoMath.km(10_100.0, base, tracked + 120_000.0, 0.0), 0.001)
    }

    @Test fun ntfyHakkiYeter() {
        var sent = 0; var sec = 0L
        while (true) { val i = NtfyBudget.intervalSec(sent) ?: break; sec += i; sent++ }
        assertTrue(sent <= 250); assertTrue("en az 6 saat: $sec", sec >= 6 * 3600)
    }

    @Test fun surusHizalama() {
        val r = TripAlign.resample(doubleArrayOf(0.0, 100.0, 200.0), floatArrayOf(0f, 100f, 0f), 5)
        assertEquals(listOf(0f, 50f, 100f, 50f, 0f), r)
        assertTrue(TripAlign.similar(41.0 to 29.0, 41.1 to 29.1, 10000.0, 41.001 to 29.0, 41.1 to 29.101, 10500.0))
        assertFalse(TripAlign.similar(41.0 to 29.0, 41.1 to 29.1, 10000.0, 41.001 to 29.0, 41.1 to 29.101, 14000.0))
    }

    @Test fun obdCozumu() {
        assertEquals(1726, Elm.rpm("010C\r41 0C 1A F8 \r\r>"))
        assertEquals(83, Elm.coolant("41 05 7B\r>")); assertEquals(60, Elm.speed("410D3C\r>"))
        assertNull(Elm.rpm("NO DATA\r>")); assertNull(Elm.rpm("SEARCHING...\rUNABLE TO CONNECT\r>"))
        assertEquals(12.6f, Elm.voltage("12.6V\r>")!!, 0.01f)
        assertEquals(listOf("P0301", "P0420"), Elm.dtcs("43 02 03 01 04 20\r>"))
        assertEquals(listOf("P0113", "C1234"), Elm.dtcs("43 01 13 52 34 00 00\r>"))
        assertTrue(Elm.dtcs("43 00\r>").isEmpty()); assertTrue(Elm.dtcs("NO DATA").isEmpty())
    }

    @Test fun sifirYuzOlcumu() {
        // sabit ivme: 20 km/sa her saniye, 100'e tam 5 sn
        val z = ZeroTimer(); var r: Long? = null
        z.add(0f, 1000L)
        for (i in 1..8) z.add(20f * i, 1000L + i * 1000L)?.let { r = it }
        assertEquals(5000.0, r!!.toDouble(), 60.0)
    }
}
