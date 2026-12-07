package com.motoplay.app.net

import com.motoplay.app.ride.Poi
import com.motoplay.app.ride.Weather
import com.motoplay.app.util.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Ücretsiz, anahtarsız açık servisler:
 *  - OpenStreetMap Overpass: hız sınırı, hız kameraları, benzinlik vb.
 *  - Nominatim: adres arama
 *  - Open-Meteo: hava durumu
 */
object OsmApi {
    private const val UA = "MotoPlay/1.0 (Android motosiklet paneli)"
    private val overpassHosts = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )

    private fun get(url: String, timeoutMs: Int = 12000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "tr")
        try {
            if (c.responseCode !in 200..299) throw RuntimeException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun overpass(query: String): JSONArray {
        var last: Exception? = null
        for (h in overpassHosts) {
            try {
                val body = get("$h?data=" + URLEncoder.encode(query, "UTF-8"), 15000)
                return JSONObject(body).optJSONArray("elements") ?: JSONArray()
            } catch (e: Exception) { last = e }
        }
        throw last ?: RuntimeException("Overpass")
    }

    private fun f(d: Double) = String.format(Locale.US, "%.6f", d)

    /** Konumdaki yolun hız sınırı (km/sa). */
    suspend fun speedLimit(lat: Double, lon: Double): Int? = withContext(Dispatchers.IO) {
        val q = "[out:json][timeout:10];way(around:25,${f(lat)},${f(lon)})[highway][maxspeed];out tags 3;"
        val els = overpass(q)
        for (i in 0 until els.length()) {
            val ms = els.getJSONObject(i).optJSONObject("tags")?.optString("maxspeed") ?: continue
            parseMaxSpeed(ms)?.let { return@withContext it }
        }
        // Etiket yoksa yol tipinden tahmin (Türkiye varsayılanları)
        val q2 = "[out:json][timeout:10];way(around:20,${f(lat)},${f(lon)})[highway];out tags 1;"
        val e2 = overpass(q2)
        if (e2.length() > 0) {
            when (e2.getJSONObject(0).optJSONObject("tags")?.optString("highway")) {
                "motorway", "motorway_link" -> 120
                "trunk", "trunk_link" -> 110
                "primary", "secondary", "tertiary" -> null
                "residential", "living_street", "service" -> 50
                else -> null
            }
        } else null
    }

    fun parseMaxSpeed(raw: String): Int? {
        val s = raw.trim().lowercase(Locale.US)
        s.split(";").firstOrNull()?.let { first ->
            val num = Regex("\\d+").find(first)?.value?.toIntOrNull()
            if (num != null) return if (first.contains("mph")) (num * 1.609).toInt() else num
        }
        return when {
            s.contains("motorway") -> 120
            s.contains("trunk") -> 110
            s.contains("rural") -> 90
            s.contains("urban") -> 50
            s.contains("living_street") || s.contains("walk") -> 20
            else -> null
        }
    }

    /** Yakındaki hız kameraları. */
    suspend fun speedCameras(lat: Double, lon: Double, radiusM: Int = 5000): List<Pair<Double, Double>> = withContext(Dispatchers.IO) {
        val q = "[out:json][timeout:15];(node(around:$radiusM,${f(lat)},${f(lon)})[highway=speed_camera];" +
                "node(around:$radiusM,${f(lat)},${f(lon)})[enforcement=maxspeed];);out 100;"
        val els = overpass(q)
        (0 until els.length()).mapNotNull {
            val o = els.getJSONObject(it)
            if (o.has("lat")) o.getDouble("lat") to o.getDouble("lon") else null
        }
    }

    enum class PoiKind(val label: String, val filter: String) {
        FUEL("Benzinlik", "[amenity=fuel]"),
        CHARGE("Şarj istasyonu", "[amenity=charging_station]"),
        MOTO_PARK("Motosiklet parkı", "[amenity=motorcycle_parking]"),
        PARKING("Otopark", "[amenity=parking]"),
        MOTO_SHOP("Motosiklet servisi", "[shop=motorcycle]"),
        CAFE("Kafe / mola", "[amenity=cafe]"),
        HOSPITAL("Hastane", "[amenity=hospital]"),
    }

    suspend fun nearby(lat: Double, lon: Double, kind: PoiKind, radiusM: Int = 6000): List<Poi> = withContext(Dispatchers.IO) {
        val q = "[out:json][timeout:15];(node(around:$radiusM,${f(lat)},${f(lon)})${kind.filter};" +
                "way(around:$radiusM,${f(lat)},${f(lon)})${kind.filter};);out center 40;"
        val els = overpass(q)
        (0 until els.length()).mapNotNull {
            val o = els.getJSONObject(it)
            val la = if (o.has("lat")) o.getDouble("lat") else o.optJSONObject("center")?.optDouble("lat") ?: return@mapNotNull null
            val lo = if (o.has("lon")) o.getDouble("lon") else o.optJSONObject("center")?.optDouble("lon") ?: return@mapNotNull null
            val tags = o.optJSONObject("tags")
            val name = tags?.optString("name")?.ifBlank { null }
                ?: tags?.optString("brand")?.ifBlank { null } ?: kind.label
            Poi(name, la, lo, Geo.distanceM(lat, lon, la, lo), kind.label)
        }.sortedBy { it.distanceM }
    }

    data class SearchResult(val name: String, val lat: Double, val lon: Double)

    suspend fun search(query: String, nearLat: Double?, nearLon: Double?): List<SearchResult> = withContext(Dispatchers.IO) {
        var url = "https://nominatim.openstreetmap.org/search?format=json&limit=10&accept-language=tr&q=" +
                URLEncoder.encode(query, "UTF-8")
        if (nearLat != null && nearLon != null && !nearLat.isNaN()) {
            val d = 1.0
            url += "&viewbox=${f(nearLon - d)},${f(nearLat + d)},${f(nearLon + d)},${f(nearLat - d)}"
        }
        val a = JSONArray(get(url))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            SearchResult(o.optString("display_name"), o.optString("lat").toDouble(), o.optString("lon").toDouble())
        }
    }

    suspend fun weather(lat: Double, lon: Double): Weather = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${f(lat)}&longitude=${f(lon)}" +
                "&current=temperature_2m,weather_code,wind_speed_10m&hourly=precipitation_probability,precipitation" +
                "&forecast_hours=3&daily=sunrise,sunset&forecast_days=1&timezone=auto"
        val root = JSONObject(get(url))
        val c = root.getJSONObject("current")
        val h = root.optJSONObject("hourly")
        val probs = h?.optJSONArray("precipitation_probability")
        val prec = h?.optJSONArray("precipitation")
        var prob = 0
        var rainIn: Int? = null
        for (i in 0 until minOf(2, probs?.length() ?: 0)) prob = maxOf(prob, probs!!.optInt(i))
        for (i in 0 until minOf(3, prec?.length() ?: 0)) if (prec!!.optDouble(i) >= 0.2) { rainIn = i * 60; break }
        val d = root.optJSONObject("daily")
        val sr = d?.optJSONArray("sunrise")?.optString(0)
        val ss = d?.optJSONArray("sunset")?.optString(0)
        val off = root.optInt("utc_offset_seconds", 0) * 1000L
        Weather(
            c.optDouble("temperature_2m").toFloat(), c.optInt("weather_code"), c.optDouble("wind_speed_10m").toFloat(), System.currentTimeMillis(),
            rainProb = prob, rainInMin = rainIn,
            sunrise = sr?.substringAfter('T')?.take(5), sunset = ss?.substringAfter('T')?.take(5),
            sunriseMs = parseLocal(sr, off), sunsetMs = parseLocal(ss, off),
        )
    }

    private fun parseLocal(s: String?, offsetMs: Long): Long {
        if (s.isNullOrBlank()) return 0L
        return runCatching {
            val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            f.parse(s)!!.time - offsetMs
        }.getOrDefault(0L)
    }

    data class Route(val points: List<Pair<Double, Double>>, val distanceM: Double, val durationS: Double)

    /** OSRM ile rota (sürüş profili). */
    suspend fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): Route = withContext(Dispatchers.IO) {
        val url = "https://router.project-osrm.org/route/v1/driving/${f(fromLon)},${f(fromLat)};${f(toLon)},${f(toLat)}" +
                "?overview=full&geometries=geojson"
        val r = JSONObject(get(url, 15000)).getJSONArray("routes").getJSONObject(0)
        val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
        val pts = (0 until coords.length()).map { val a = coords.getJSONArray(it); a.getDouble(1) to a.getDouble(0) }
        Route(pts, r.optDouble("distance"), r.optDouble("duration"))
    }

    fun weatherText(code: Int): String = when (code) {
        0 -> "Açık"
        1, 2 -> "Az bulutlu"
        3 -> "Bulutlu"
        45, 48 -> "Sisli"
        51, 53, 55, 56, 57 -> "Çisenti"
        61, 63, 65, 66, 67, 80, 81, 82 -> "Yağmurlu"
        71, 73, 75, 77, 85, 86 -> "Karlı"
        95, 96, 99 -> "Fırtına"
        else -> "—"
    }

    fun isRainy(code: Int) = code in 51..67 || code in 80..82 || code >= 95
}
