package com.motoplay.app.net

import com.motoplay.app.ride.Poi
import com.motoplay.app.ride.Weather
import com.motoplay.app.ride.HourWx
import com.motoplay.app.ride.DayWx
import com.motoplay.app.util.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    private const val UA = "MotoPlay/5.0 (Android; MGLabs by Mahsun)"
    // overpass-api.de sık sık "kapasite dolu" (502) dönüyor; çalışan aynalar önce denenir.
    private val overpassHosts = listOf(
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )
    @Volatile private var preferredHost = 0

    private fun open(url: String, timeoutMs: Int): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "tr")
        return c
    }

    private fun get(url: String, timeoutMs: Int = 12000): String {
        val c = open(url, timeoutMs)
        try {
            if (c.responseCode !in 200..299) throw RuntimeException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun post(url: String, form: String, timeoutMs: Int): String {
        val c = open(url, timeoutMs)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            c.outputStream.use { it.write(form.toByteArray()) }
            if (c.responseCode !in 200..299) throw RuntimeException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun overpass(query: String, timeoutMs: Int = 20000): JSONArray {
        var last: Exception? = null
        val order = overpassHosts.indices.map { (it + preferredHost) % overpassHosts.size }
        for (i in order) {
            try {
                val body = post(overpassHosts[i], "data=" + URLEncoder.encode(query, "UTF-8"), timeoutMs).trim()
                // Bazı sunucular hata durumunda HTTP 200 ile HTML döner
                if (!body.startsWith("{")) throw RuntimeException("Geçersiz yanıt")
                val arr = JSONObject(body).optJSONArray("elements") ?: JSONArray()
                preferredHost = i
                return arr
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

    private fun cam(o: JSONObject): com.motoplay.app.ride.SpeedCam? {
        if (!o.has("lat")) return null
        val t = o.optJSONObject("tags")
        val dirs = mapOf("N" to 0, "NE" to 45, "E" to 90, "SE" to 135, "S" to 180, "SW" to 225, "W" to 270, "NW" to 315)
        val d = t?.optString("direction")?.trim()?.uppercase(Locale.US)?.let { dirs[it] ?: it.toDoubleOrNull()?.toInt() }
        return com.motoplay.app.ride.SpeedCam(o.getDouble("lat"), o.getDouble("lon"), d, t?.optString("maxspeed")?.takeIf { it.isNotBlank() }?.let { parseMaxSpeed(it) })
    }

    /** Yakındaki hız kameraları. */
    suspend fun speedCameras(lat: Double, lon: Double, radiusM: Int = 5000): List<com.motoplay.app.ride.SpeedCam> = withContext(Dispatchers.IO) {
        val q = "[out:json][timeout:15];(node(around:$radiusM,${f(lat)},${f(lon)})[highway=speed_camera];" +
                "node(around:$radiusM,${f(lat)},${f(lon)})[enforcement=maxspeed];);out 100;"
        val els = overpass(q)
        (0 until els.length()).mapNotNull { cam(els.getJSONObject(it)) }
    }

    /** Türkiye'deki tüm hız kameraları (çevrimdışı kullanım için). */
    suspend fun allCameras(): List<com.motoplay.app.ride.SpeedCam> = withContext(Dispatchers.IO) {
        val els = overpass("[out:json][timeout:90];area[\"ISO3166-1\"=\"TR\"][admin_level=2]->.a;node(area.a)[highway=speed_camera];out;", 100_000)
        (0 until els.length()).mapNotNull { cam(els.getJSONObject(it)) }
    }

    /** Verilen noktalar için, her noktaya varış saatindeki hava tahmini. */
    suspend fun routeWeather(pts: List<Triple<Double, Pair<Double, Double>, Long>>): List<com.motoplay.app.ride.RouteWx> = withContext(Dispatchers.IO) {
        if (pts.isEmpty()) return@withContext emptyList()
        val url = "https://api.open-meteo.com/v1/forecast?latitude=" + pts.joinToString(",") { f(it.second.first) } + "&longitude=" + pts.joinToString(",") { f(it.second.second) } +
                "&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,wind_gusts_10m&forecast_hours=24&timeformat=unixtime&timezone=UTC"
        val body = get(url, 15000).trim()
        val arr = if (body.startsWith("[")) JSONArray(body) else JSONArray().put(JSONObject(body))
        pts.mapIndexedNotNull { i, (dist, ll, eta) ->
            val h = arr.optJSONObject(i)?.optJSONObject("hourly") ?: return@mapIndexedNotNull null
            val t = h.getJSONArray("time")
            if (t.length() == 0) return@mapIndexedNotNull null
            val k = (0 until t.length()).minByOrNull { kotlin.math.abs(t.getLong(it) * 1000 - eta) }!!
            fun v(n: String) = h.optJSONArray(n)?.optDouble(k)?.takeIf { !it.isNaN() } ?: 0.0
            com.motoplay.app.ride.RouteWx(dist, eta, ll.first, ll.second, v("temperature_2m").toFloat(), v("weather_code").toInt(),
                v("precipitation_probability").toInt(), v("precipitation").toFloat(), v("wind_gusts_10m").toFloat())
        }
    }

    enum class PoiKind(val label: String, val filter: String, val tag: String, val q: String) {
        FUEL("Benzinlik", "[amenity=fuel]", "amenity:fuel", "fuel"),
        CHARGE("Şarj istasyonu", "[amenity=charging_station]", "amenity:charging_station", "charging"),
        MOTO_PARK("Motosiklet parkı", "[amenity=motorcycle_parking]", "amenity:motorcycle_parking", "motorcycle parking"),
        PARKING("Otopark", "[amenity=parking]", "amenity:parking", "parking"),
        MOTO_SHOP("Motosiklet servisi", "[shop=motorcycle]", "shop:motorcycle", "motorcycle"),
        REPAIR("Oto / moto tamir", "[shop=car_repair]", "shop:car_repair", "repair"),
        CAFE("Kafe / mola", "[amenity=cafe]", "amenity:cafe", "cafe"),
        RESTAURANT("Restoran", "[amenity=restaurant]", "amenity:restaurant", "restaurant"),
        HOSPITAL("Hastane", "[amenity=hospital]", "amenity:hospital", "hospital"),
        PHARMACY("Eczane", "[amenity=pharmacy]", "amenity:pharmacy", "pharmacy"),
        ATM("ATM", "[amenity=atm]", "amenity:atm", "atm"),
    }

    private val nearbyCache = HashMap<String, Pair<Long, List<Poi>>>()

    /**
     * Yakındaki yerler: Photon (hızlı) ve Overpass (ayrıntılı) aynı anda sorgulanır, sonuçlar birleştirilir.
     * [onPartial] ilk gelen sonuçla hemen çağrılır.
     */
    suspend fun nearby(lat: Double, lon: Double, kind: PoiKind, radiusM: Int = 6000, onPartial: ((List<Poi>) -> Unit)? = null): List<Poi> = coroutineScope {
        val key = "${kind.name}_${(lat * 100).toInt()}_${(lon * 100).toInt()}"
        nearbyCache[key]?.let { (t, l) -> if (System.currentTimeMillis() - t < 5 * 60_000 && l.isNotEmpty()) return@coroutineScope l }
        val ph = async(Dispatchers.IO) { runCatching { photon(lat, lon, kind, radiusM) } }
        val ov = async(Dispatchers.IO) {
            runCatching {
                val q = "[out:json][timeout:25];(node(around:$radiusM,${f(lat)},${f(lon)})${kind.filter};" +
                        "way(around:$radiusM,${f(lat)},${f(lon)})${kind.filter};);out center 40;"
                val els = overpass(q, 25000)
                (0 until els.length()).mapNotNull {
                    val o = els.getJSONObject(it)
                    val la = if (o.has("lat")) o.getDouble("lat") else o.optJSONObject("center")?.optDouble("lat") ?: return@mapNotNull null
                    val lo = if (o.has("lon")) o.getDouble("lon") else o.optJSONObject("center")?.optDouble("lon") ?: return@mapNotNull null
                    val tags = o.optJSONObject("tags")
                    val name = tags?.optString("name")?.ifBlank { null } ?: tags?.optString("brand")?.ifBlank { null } ?: kind.label
                    Poi(name, la, lo, Geo.distanceM(lat, lon, la, lo), kind.label)
                }
            }
        }
        val first = ph.await()
        first.getOrNull()?.takeIf { it.isNotEmpty() }?.let { onPartial?.invoke(it) }
        val second = ov.await()
        val merged = ArrayList<Poi>()
        (second.getOrNull() ?: emptyList()).forEach { merged.add(it) }
        (first.getOrNull() ?: emptyList()).forEach { p -> if (merged.none { Geo.distanceM(it.lat, it.lon, p.lat, p.lon) < 50f }) merged.add(p) }
        if (merged.isEmpty() && first.isFailure && second.isFailure) throw second.exceptionOrNull() ?: RuntimeException("Bağlantı hatası")
        val res = merged.sortedBy { it.distanceM }
        nearbyCache[key] = System.currentTimeMillis() to res
        res
    }

    private fun photon(lat: Double, lon: Double, kind: PoiKind, radiusM: Int): List<Poi> {
        val d = radiusM / 111_000.0
        val dl = d / kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(0.2)
        val url = "https://photon.komoot.io/api/?q=" + URLEncoder.encode(kind.q, "UTF-8") +
                "&limit=40&osm_tag=" + kind.tag + "&lat=${f(lat)}&lon=${f(lon)}" +
                "&bbox=${f(lon - dl)},${f(lat - d)},${f(lon + dl)},${f(lat + d)}"
        val feats = JSONObject(get(url, 15000)).optJSONArray("features") ?: JSONArray()
        return (0 until feats.length()).mapNotNull {
            val ft = feats.getJSONObject(it)
            val c = ft.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
            val lo = c.getDouble(0); val la = c.getDouble(1)
            val pr = ft.optJSONObject("properties")
            val name = pr?.optString("name")?.ifBlank { null } ?: kind.label
            val street = pr?.optString("street")?.ifBlank { null }
            Poi(if (street != null && name == kind.label) "$name, $street" else name, la, lo, Geo.distanceM(lat, lon, la, lo), kind.label)
        }.filter { it.distanceM <= radiusM * 1.5f }.sortedBy { it.distanceM }
    }

    data class SearchResult(val title: String, val subtitle: String, val lat: Double, val lon: Double, val kind: String = "") {
        val name: String get() = if (subtitle.isBlank()) title else "$title, $subtitle"
    }

    private fun photonSearch(query: String, lat: Double?, lon: Double?): List<SearchResult> {
        var url = "https://photon.komoot.io/api/?limit=10&q=" + URLEncoder.encode(query, "UTF-8")
        if (lat != null && lon != null && !lat.isNaN()) url += "&lat=${f(lat)}&lon=${f(lon)}&location_bias_scale=0.4"
        val feats = JSONObject(get(url, 10000)).optJSONArray("features") ?: JSONArray()
        return (0 until feats.length()).mapNotNull {
            val ft = feats.getJSONObject(it)
            val c = ft.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
            val pr = ft.optJSONObject("properties") ?: JSONObject()
            fun g(k: String) = pr.optString(k, "").trim()
            val street = listOf(g("street"), g("housenumber")).filter { it.isNotBlank() }.joinToString(" ")
            val title = g("name").ifBlank { street }.ifBlank { g("district") }.ifBlank { g("city") }.ifBlank { return@mapNotNull null }
            val sub = listOf(if (title != street) street else "", g("district"), g("city").ifBlank { g("county") }, g("state"), g("country"))
                .filter { it.isNotBlank() && it != title }.distinct().take(4).joinToString(", ")
            SearchResult(title, sub, c.getDouble(1), c.getDouble(0), g("osm_value"))
        }
    }

    private fun nominatimSearch(query: String, lat: Double?, lon: Double?): List<SearchResult> {
        var url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=10&addressdetails=1&dedupe=1&accept-language=tr&q=" +
                URLEncoder.encode(query, "UTF-8")
        if (lat != null && lon != null && !lat.isNaN()) {
            val d = 0.6
            url += "&viewbox=${f(lon - d)},${f(lat + d)},${f(lon + d)},${f(lat - d)}"
        }
        val a = JSONArray(get(url, 10000))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            val ad = o.optJSONObject("address") ?: JSONObject()
            fun g(k: String) = ad.optString(k, "").trim()
            val street = listOf(g("road"), g("house_number")).filter { s -> s.isNotBlank() }.joinToString(" ")
            val title = o.optString("name").ifBlank { street }.ifBlank { o.optString("display_name").substringBefore(",") }
            val sub = listOf(if (title != street) street else "", g("suburb").ifBlank { g("neighbourhood") }, g("town").ifBlank { g("city_district") }.ifBlank { g("county") },
                g("city").ifBlank { g("province") }.ifBlank { g("state") }, g("country"))
                .filter { s -> s.isNotBlank() && s != title }.distinct().take(4).joinToString(", ")
            SearchResult(title, sub, o.optString("lat").toDouble(), o.optString("lon").toDouble(), o.optString("type"))
        }
    }

    /** İki arama servisini birlikte kullanır; yakın ve isme en çok uyan sonuçlar öne çıkar. */
    suspend fun search(query: String, nearLat: Double?, nearLon: Double?): List<SearchResult> = withContext(Dispatchers.IO) {
        val ph = async { runCatching { photonSearch(query, nearLat, nearLon) } }
        val no = async { runCatching { nominatimSearch(query, nearLat, nearLon) } }
        val r1 = ph.await(); val r2 = no.await()
        if (r1.isFailure && r2.isFailure) throw r1.exceptionOrNull() ?: RuntimeException("Arama başarısız")
        val all = ArrayList<Pair<SearchResult, Double>>()
        val q = query.lowercase(Locale("tr")).trim()
        fun score(r: SearchResult, rank: Int): Double {
            var sc = rank.toDouble()
            val t = r.title.lowercase(Locale("tr"))
            if (t == q) sc -= 6 else if (t.startsWith(q)) sc -= 4 else if (t.contains(q)) sc -= 2
            q.split(" ").filter { it.length > 2 }.forEach { w -> if (!(r.title + " " + r.subtitle).lowercase(Locale("tr")).contains(w)) sc += 3 }
            if (nearLat != null && nearLon != null && !nearLat.isNaN()) {
                val km = Geo.distanceM(nearLat, nearLon, r.lat, r.lon) / 1000.0
                sc += when { km < 20 -> 0.0; km < 100 -> 1.5; km < 500 -> 3.0; else -> 5.0 }
            }
            return sc
        }
        (r1.getOrNull() ?: emptyList()).forEachIndexed { i, r -> all.add(r to score(r, i)) }
        (r2.getOrNull() ?: emptyList()).forEachIndexed { i, r ->
            if (all.none { (o, _) -> Geo.distanceM(o.lat, o.lon, r.lat, r.lon) < 60f }) all.add(r to score(r, i) + 0.5)
        }
        all.sortedBy { it.second }.map { it.first }.take(12)
    }

    /** Koordinattan adres (haritada uzun basınca). */
    suspend fun reverse(lat: Double, lon: Double): SearchResult = withContext(Dispatchers.IO) {
        val o = JSONObject(get("https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&addressdetails=1&accept-language=tr&lat=${f(lat)}&lon=${f(lon)}", 10000))
        val ad = o.optJSONObject("address") ?: JSONObject()
        fun g(k: String) = ad.optString(k, "").trim()
        val street = listOf(g("road"), g("house_number")).filter { it.isNotBlank() }.joinToString(" ")
        val title = o.optString("name").ifBlank { street }.ifBlank { "Seçilen nokta" }
        val sub = listOf(g("suburb").ifBlank { g("neighbourhood") }, g("town").ifBlank { g("county") }, g("city").ifBlank { g("province") })
            .filter { it.isNotBlank() && it != title }.distinct().joinToString(", ")
        SearchResult(title, sub, lat, lon)
    }

    suspend fun weather(lat: Double, lon: Double): Weather = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${f(lat)}&longitude=${f(lon)}" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,wind_speed_10m," +
                "wind_direction_10m,wind_gusts_10m,surface_pressure,uv_index,is_day" +
                "&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,wind_speed_10m,visibility&forecast_hours=25" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max,sunrise,sunset,uv_index_max" +
                "&forecast_days=7&timezone=auto"
        val root = JSONObject(get(url))
        val c = root.getJSONObject("current")
        val off = root.optInt("utc_offset_seconds", 0) * 1000L
        val h = root.optJSONObject("hourly")
        val ht = h?.optJSONArray("time")
        val probs = h?.optJSONArray("precipitation_probability")
        val prec = h?.optJSONArray("precipitation")
        var prob = 0
        var rainIn: Int? = null
        for (i in 0 until minOf(2, probs?.length() ?: 0)) prob = maxOf(prob, probs!!.optInt(i))
        for (i in 0 until minOf(3, prec?.length() ?: 0)) if (prec!!.optDouble(i) >= 0.2) { rainIn = i * 60; break }
        val hourly = (0 until minOf(25, ht?.length() ?: 0)).map { i ->
            HourWx(parseLocal(ht!!.optString(i), off), h!!.optJSONArray("temperature_2m")?.optDouble(i)?.toFloat() ?: 0f,
                h!!.optJSONArray("weather_code")?.optInt(i) ?: 0, probs?.optInt(i) ?: 0, h!!.optJSONArray("wind_speed_10m")?.optDouble(i)?.toFloat() ?: 0f)
        }
        val vis = h?.optJSONArray("visibility")?.optDouble(0)?.takeIf { !it.isNaN() }?.let { (it / 1000).toFloat() }
        val d = root.optJSONObject("daily")
        val dt = d?.optJSONArray("time")
        val daily = (0 until (dt?.length() ?: 0)).map { i ->
            DayWx(parseLocal(dt!!.optString(i) + "T12:00", off), d!!.optJSONArray("weather_code")?.optInt(i) ?: 0,
                d!!.optJSONArray("temperature_2m_max")?.optDouble(i)?.toFloat() ?: 0f, d!!.optJSONArray("temperature_2m_min")?.optDouble(i)?.toFloat() ?: 0f,
                d!!.optJSONArray("precipitation_probability_max")?.optInt(i) ?: 0, d!!.optJSONArray("wind_speed_10m_max")?.optDouble(i)?.toFloat() ?: 0f,
                d!!.optJSONArray("uv_index_max")?.optDouble(i)?.toFloat() ?: 0f,
                d!!.optJSONArray("sunrise")?.optString(i)?.substringAfter('T')?.take(5), d!!.optJSONArray("sunset")?.optString(i)?.substringAfter('T')?.take(5))
        }
        val sr = d?.optJSONArray("sunrise")?.optString(0)
        val ss = d?.optJSONArray("sunset")?.optString(0)
        fun cf(k: String) = c.optDouble(k).let { if (it.isNaN()) 0f else it.toFloat() }
        Weather(
            cf("temperature_2m"), c.optInt("weather_code"), cf("wind_speed_10m"), System.currentTimeMillis(),
            rainProb = prob, rainInMin = rainIn,
            sunrise = sr?.substringAfter('T')?.take(5), sunset = ss?.substringAfter('T')?.take(5),
            sunriseMs = parseLocal(sr, off), sunsetMs = parseLocal(ss, off),
            feelsC = cf("apparent_temperature"), humidity = c.optInt("relative_humidity_2m"), windDir = c.optInt("wind_direction_10m"),
            gustKmh = cf("wind_gusts_10m"), pressure = cf("surface_pressure"), uv = cf("uv_index"), precipMm = cf("precipitation"),
            isDay = c.optInt("is_day", 1) == 1, visibilityKm = vis, hourly = hourly, daily = daily,
        )
    }

    private fun parseLocal(s: String?, offsetMs: Long): Long {
        if (s.isNullOrBlank()) return 0L
        return runCatching {
            val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            f.parse(s)!!.time - offsetMs
        }.getOrDefault(0L)
    }

    data class Step(
        val lat: Double, val lon: Double, val type: String, val modifier: String?, val exit: Int?,
        val name: String, val distanceM: Double, val durationS: Double, val ref: String = "",
    )

    data class Route(
        val points: List<Pair<Double, Double>>, val distanceM: Double, val durationS: Double, val steps: List<Step> = emptyList(),
        val motorwayM: Double = 0.0, val tollM: Double = 0.0, val twistPerKm: Double = 0.0,
    )

    val routePrefs = listOf("fast" to "En hızlı", "nohighway" to "Otoyolsuz", "notoll" to "Ücretsiz yollar", "twisty" to "Virajlı / keyifli")

    private fun parseRoute(r: JSONObject): Route {
        val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
        val pts = (0 until coords.length()).map { val a = coords.getJSONArray(it); a.getDouble(1) to a.getDouble(0) }
        val steps = ArrayList<Step>()
        var mw = 0.0; var toll = 0.0
        val legs = r.optJSONArray("legs") ?: JSONArray()
        for (l in 0 until legs.length()) {
            val st = legs.getJSONObject(l).optJSONArray("steps") ?: continue
            for (i in 0 until st.length()) {
                val s = st.getJSONObject(i)
                val m = s.getJSONObject("maneuver")
                val loc = m.getJSONArray("location")
                val dist = s.optDouble("distance")
                // yol sınıfları (otoyol / paralı) kavşak bilgisinden
                val ints = s.optJSONArray("intersections")
                var isMw = false; var isToll = false
                if (ints != null) for (k in 0 until ints.length()) {
                    val cl = ints.getJSONObject(k).optJSONArray("classes") ?: continue
                    for (c in 0 until cl.length()) when (cl.optString(c)) { "motorway" -> isMw = true; "toll" -> isToll = true }
                }
                if (isMw) mw += dist
                if (isToll) toll += dist
                steps.add(Step(
                    loc.getDouble(1), loc.getDouble(0), m.optString("type"), m.optString("modifier").ifBlank { null },
                    if (m.has("exit")) m.optInt("exit") else null, s.optString("name"), dist, s.optDouble("duration"),
                    s.optString("ref"),
                ))
            }
        }
        // kıvrımlılık: ~40 m aralıklı noktalarda toplam yön değişimi / km
        var turn = 0.0; var lastB: Double? = null; var acc = 0.0
        var prev = pts.firstOrNull()
        for (i in 1 until pts.size) {
            val p0 = prev ?: break; val p1 = pts[i]
            val d = com.motoplay.app.util.Geo.distanceM(p0.first, p0.second, p1.first, p1.second)
            acc += d
            if (acc < 40) continue
            val b = Math.toDegrees(Math.atan2(p1.second - p0.second, p1.first - p0.first))
            lastB?.let { lb -> var dd = Math.abs(b - lb); if (dd > 180) dd = 360 - dd; if (dd > 8) turn += dd }
            lastB = b; prev = p1; acc = 0.0
        }
        val dist = r.optDouble("distance")
        return Route(pts, dist, r.optDouble("duration"), steps, mw, toll, if (dist > 0) turn / (dist / 1000) else 0.0)
    }

    /** OSRM ile rota (sürüş profili), adım adım yönlendirme, ara duraklar ve rota tercihiyle. */
    suspend fun route(
        fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, bearing: Float? = null,
        via: List<Pair<Double, Double>> = emptyList(), pref: String = "fast",
    ): Route = withContext(Dispatchers.IO) {
        val all = listOf(fromLat to fromLon) + via + listOf(toLat to toLon)
        val alts = via.isEmpty() && pref != "fast"
        var url = "https://router.project-osrm.org/route/v1/driving/" + all.joinToString(";") { "${f(it.second)},${f(it.first)}" } +
                "?overview=full&geometries=geojson&steps=true" + (if (alts) "&alternatives=3" else "")
        if (bearing != null) url += "&bearings=${bearing.toInt().coerceIn(0, 359)},60" + ";".repeat(all.size - 1)
        val arr = JSONObject(get(url, 20000)).getJSONArray("routes")
        val routes = (0 until arr.length()).map { parseRoute(arr.getJSONObject(it)) }
        val fastest = routes.minOf { it.durationS }.coerceAtLeast(1.0)
        when (pref) {
            "nohighway" -> routes.minBy { it.motorwayM / it.distanceM.coerceAtLeast(1.0) * 4 + it.durationS / fastest }
            "notoll" -> routes.minBy { it.tollM / it.distanceM.coerceAtLeast(1.0) * 6 + it.durationS / fastest }
            "twisty" -> routes.filter { it.durationS <= fastest * 1.6 }.maxBy { it.twistPerKm - (it.durationS / fastest) * 20 }
            else -> routes.first()
        }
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
