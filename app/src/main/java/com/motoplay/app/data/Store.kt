package com.motoplay.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.motoplay.app.ride.OdoMath
import com.motoplay.app.ride.RideRepo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Uygulamanın tüm kalıcı verisi. Tek nesne, StateFlow'larla arayüze bağlanır. */
object Store {
    private lateinit var prefs: SharedPreferences
    private lateinit var tripsDir: File
    lateinit var filesDir: File
        private set

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _profiles = MutableStateFlow<List<LayoutProfile>>(emptyList())
    val profiles: StateFlow<List<LayoutProfile>> = _profiles.asStateFlow()

    private val _fuel = MutableStateFlow<List<FuelEntry>>(emptyList())
    val fuel: StateFlow<List<FuelEntry>> = _fuel.asStateFlow()

    private val _maint = MutableStateFlow<List<MaintItem>>(emptyList())
    val maint: StateFlow<List<MaintItem>> = _maint.asStateFlow()

    private val _trips = MutableStateFlow<List<TripSummary>>(emptyList())
    val trips: StateFlow<List<TripSummary>> = _trips.asStateFlow()

    private var initialized = false

    @Synchronized
    fun init(ctx: Context) {
        if (initialized) return
        initialized = true
        prefs = ctx.getSharedPreferences("motoplay", Context.MODE_PRIVATE)
        filesDir = ctx.filesDir
        tripsDir = File(ctx.filesDir, "trips").apply { mkdirs() }

        _settings.value = prefs.getString("settings", null)?.let {
            runCatching { Json.settings(JSONObject(it)) }.getOrNull()
        } ?: AppSettings()

        val profs = prefs.getString("profiles", null)?.let {
            runCatching { Json.profiles(JSONArray(it)) }.getOrNull()
        }
        _profiles.value = if (profs.isNullOrEmpty() || _settings.value.layoutVersion < Defaults.LAYOUT_VERSION) Defaults.profiles() else profs
        if (_settings.value.layoutVersion < Defaults.LAYOUT_VERSION) _settings.value = _settings.value.copy(layoutVersion = Defaults.LAYOUT_VERSION, activeProfileId = "")
        if (_profiles.value.none { it.id == _settings.value.activeProfileId }) {
            _settings.value = _settings.value.copy(activeProfileId = _profiles.value.first().id)
        }

        // v4: yön kilidi artık otomatik değil, elle açılır
        if (_settings.value.settingsVersion < 4) _settings.value = _settings.value.copy(settingsVersion = 4, autoLandscapeLock = false, orientationLock = 0)

        // v6: sağ/sol yatış yönü düzeltildi; eski "ters çevir" telafisi artık gerekmez
        if (_settings.value.settingsVersion < 6) _settings.value = _settings.value.copy(settingsVersion = 6, leanInvert = false, leanOffset = -_settings.value.leanOffset)
        // v7: kazada telefon kapanırsa kaybolan görüntü kısalsın diye eski varsayılan 3 dk yerine 1 dk
        if (_settings.value.settingsVersion < 7) _settings.value = _settings.value.let { it.copy(settingsVersion = 7, camSegmentMin = if (it.camSegmentMin == 3) 1 else it.camSegmentMin) }
        if (_settings.value.bikeId.isBlank()) _settings.value = _settings.value.copy(bikeId = newId())
        _garage.value = prefs.getString("garage", null)?.let { runCatching { garageFrom(JSONArray(it)) }.getOrNull() } ?: emptyList()

        _fuel.value = prefs.getString("fuel", null)?.let { runCatching { Json.fuel(JSONArray(it)) }.getOrNull() } ?: emptyList()
        _maint.value = prefs.getString("maint", null)?.let { runCatching { Json.maint(JSONArray(it)) }.getOrNull() }
            ?: Defaults.maintenance()
        _trips.value = prefs.getString("trips", null)?.let {
            runCatching { val a = JSONArray(it); (0 until a.length()).map { i -> Json.summary(a.getJSONObject(i)) } }.getOrNull()
        } ?: emptyList()
        saveAll()
    }

    private fun saveAll() {
        prefs.edit()
            .putString("settings", Json.settings(_settings.value).toString())
            .putString("profiles", Json.profiles(_profiles.value).toString())
            .putString("fuel", Json.fuel(_fuel.value).toString())
            .putString("maint", Json.maint(_maint.value).toString())
            .apply()
    }

    // ---------------- Ayarlar ----------------
    @Synchronized
    fun updateSettings(f: (AppSettings) -> AppSettings) {
        _settings.value = f(_settings.value)
        prefs.edit().putString("settings", Json.settings(_settings.value).toString()).apply()
    }

    // ---------------- Düzen ----------------
    val activeProfile: LayoutProfile
        get() = _profiles.value.firstOrNull { it.id == _settings.value.activeProfileId } ?: _profiles.value.first()

    @Synchronized
    fun setProfiles(list: List<LayoutProfile>) {
        _profiles.value = list.ifEmpty { Defaults.profiles() }
        prefs.edit().putString("profiles", Json.profiles(_profiles.value).toString()).apply()
        if (_profiles.value.none { it.id == _settings.value.activeProfileId }) {
            updateSettings { it.copy(activeProfileId = _profiles.value.first().id) }
        }
    }

    fun updateActiveProfile(f: (LayoutProfile) -> LayoutProfile) {
        val id = activeProfile.id
        setProfiles(_profiles.value.map { if (it.id == id) f(it) else it })
    }

    fun updatePage(pageId: String, f: (DashPage) -> DashPage) =
        updateActiveProfile { p -> p.copy(pages = p.pages.map { if (it.id == pageId) f(it) else it }) }

    // ---------------- Yakıt / bakım ----------------
    @Synchronized
    fun setFuel(list: List<FuelEntry>) {
        _fuel.value = list.sortedBy { it.time }
        prefs.edit().putString("fuel", Json.fuel(_fuel.value).toString()).apply()
    }

    @Synchronized
    fun setMaint(list: List<MaintItem>) {
        _maint.value = list
        prefs.edit().putString("maint", Json.maint(_maint.value).toString()).apply()
    }

    // ---------------- Kilometre sayacı ----------------
    /** Motorun güncel km'si: kullanıcının girdiği değer + o andan sonra GPS ile ölçülen mesafe. */
    fun odometerKm(liveExtraM: Double = liveM()): Double {
        val s = _settings.value
        return OdoMath.km(s.odoBaseKm, s.odoBaseTrackedM, s.totalTrackedM, liveExtraM)
    }

    /** Süren kaydın henüz toplama eklenmemiş mesafesi. */
    fun liveM(): Double = RideRepo.state.value.let { if (it.recording) it.distanceM else 0.0 }

    /** Kayıt sürerken de doğru çalışır: o ana kadarki canlı mesafe yeni değere zaten dahildir. */
    fun setOdometer(km: Double) { val live = liveM(); updateSettings { it.copy(odoBaseKm = km, odoBaseTrackedM = it.totalTrackedM + live) } }

    /** Kaydedilmeyecek kadar kısa sürüşün mesafesi sayaçtan düşmesin. */
    fun addTracked(m: Double) = updateSettings { it.copy(totalTrackedM = it.totalTrackedM + m) }

    // ---------------- Garaj (birden fazla motor) ----------------
    private val _garage = MutableStateFlow<List<GarageBike>>(emptyList())
    /** Etkin olmayan motorlar. */
    val garage: StateFlow<List<GarageBike>> = _garage.asStateFlow()

    private fun garageFrom(a: JSONArray) = (0 until a.length()).map { val o = a.getJSONObject(it)
        GarageBike(o.getString("id"), o.optString("name"), o.optString("model"), o.optDouble("odoKm", 0.0), o.getJSONObject("data").toString()) }

    private fun garageJson() = JSONArray().apply { _garage.value.forEach { b ->
        put(JSONObject().put("id", b.id).put("name", b.name).put("model", b.model).put("odoKm", b.odoKm).put("data", JSONObject(b.data))) } }

    private fun saveGarage() = prefs.edit().putString("garage", garageJson().toString()).apply()

    private val bikeKeys = listOf("bikeName", "bikeModel", "bikeYear", "bikePhotoPath", "tankLiters", "odoBaseKm", "odoBaseTrackedM", "totalTrackedM",
        "tripAResetM", "tripAResetAt", "tripBResetM", "tripBResetAt", "docs", "expenses", "obdAddress", "obdName", "bikeId")

    private fun snapshotBike(): GarageBike {
        val s = _settings.value
        val all = Json.settings(s)
        val keep = JSONObject().apply { bikeKeys.forEach { k -> if (all.has(k)) put(k, all.get(k)) } }
        val data = JSONObject().put("settings", keep).put("fuel", Json.fuel(_fuel.value)).put("maint", Json.maint(_maint.value))
        return GarageBike(s.bikeId, s.bikeName, s.bikeModel, odometerKm(0.0), data.toString())
    }

    private fun loadBike(b: GarageBike) {
        val d = JSONObject(b.data); val bs = d.getJSONObject("settings")
        val merged = Json.settings(_settings.value).apply { bikeKeys.forEach { k -> if (bs.has(k)) put(k, bs.get(k)) else remove(k) } }
        updateSettings { Json.settings(merged) }
        setFuel(Json.fuel(d.optJSONArray("fuel") ?: JSONArray()))
        setMaint(Json.maint(d.optJSONArray("maint") ?: JSONArray()))
    }

    /** Motoru değiştirir. Kayıt sürerken izin verilmez (mesafe yanlış motora yazılmasın). */
    @Synchronized
    fun switchBike(id: String): Boolean {
        if (RideRepo.state.value.recording) return false
        val target = _garage.value.firstOrNull { it.id == id } ?: return false
        val cur = snapshotBike()
        _garage.value = _garage.value.filter { it.id != id } + cur
        saveGarage()
        loadBike(target)
        return true
    }

    @Synchronized
    fun addBike(name: String, model: String, odoKm: Double): Boolean {
        if (RideRepo.state.value.recording) return false
        _garage.value = _garage.value + snapshotBike(); saveGarage()
        updateSettings { it.copy(bikeId = newId(), bikeName = name, bikeModel = model, bikeYear = "", bikePhotoPath = null, tankLiters = 14f,
            odoBaseKm = odoKm, odoBaseTrackedM = 0.0, totalTrackedM = 0.0, tripAResetM = 0.0, tripAResetAt = 0L, tripBResetM = 0.0, tripBResetAt = 0L,
            docs = emptyList(), expenses = emptyList(), obdAddress = null, obdName = null) }
        setFuel(emptyList()); setMaint(Defaults.maintenance())
        return true
    }

    @Synchronized
    fun removeBike(id: String) { _garage.value = _garage.value.filter { it.id != id }; saveGarage() }

    fun bikeName(id: String): String? = if (id.isBlank()) null else if (id == _settings.value.bikeId) _settings.value.bikeName else _garage.value.firstOrNull { it.id == id }?.name

    // ---------------- Yedeğe girmeyen, cihaza özel değerler ----------------
    /** GitHub salt okunur anahtarı: yalnız bu telefonda durur, yedeğe ve paylaşıma yazılmaz. */
    var updateToken: String
        get() = prefs.getString("update_token", "") ?: ""
        set(v) { prefs.edit().putString("update_token", v.trim()).apply() }

    fun local(key: String): String? = prefs.getString("local_$key", null)
    fun setLocal(key: String, v: String?) = prefs.edit().putString("local_$key", v).apply()

    fun addRecent(p: Place) = updateSettings { st ->
        st.copy(recentPlaces = (listOf(p) + st.recentPlaces.filter { kotlin.math.abs(it.lat - p.lat) > 1e-4 || kotlin.math.abs(it.lon - p.lon) > 1e-4 }).take(10))
    }

    // ---------------- Trip sayaçları ----------------
    /** Uygulamanın ölçtüğü toplam mesafe (canlı kayıt dahil). */
    fun trackedM(liveM: Double) = _settings.value.totalTrackedM + liveM

    fun resetTrip(a: Boolean, liveM: Double) = updateSettings {
        if (a) it.copy(tripAResetM = it.totalTrackedM + liveM, tripAResetAt = System.currentTimeMillis())
        else it.copy(tripBResetM = it.totalTrackedM + liveM, tripBResetAt = System.currentTimeMillis())
    }

    // ---------------- Yedekleme ----------------
    fun backupJson(): String {
        val o = JSONObject()
        o.put("motoplayBackup", 2)
        o.put("created", System.currentTimeMillis())
        o.put("settings", Json.settings(_settings.value))
        o.put("profiles", Json.profiles(_profiles.value))
        o.put("fuel", Json.fuel(_fuel.value))
        o.put("maint", Json.maint(_maint.value))
        o.put("garage", garageJson())
        val trips = JSONArray()
        _trips.value.forEach { sum -> loadTrip(sum.id)?.let { trips.put(Json.trip(it)) } ?: trips.put(JSONObject().put("summary", Json.summary(sum))) }
        o.put("trips", trips)
        return o.toString()
    }

    /** Yedekten geri yükler. Dönüş: geri yüklenen sürüş sayısı. */
    @Synchronized
    fun restore(text: String): Int {
        val o = JSONObject(text)
        if (!o.has("motoplayBackup")) throw IllegalArgumentException("MotoPlay yedeği değil")
        val st = Json.settings(o.getJSONObject("settings")).copy(layoutVersion = Defaults.LAYOUT_VERSION, onboarded = true)
        // Dosya yolları başka cihazda geçersiz olabilir
        _settings.value = st.copy(
            wallpaperPath = st.wallpaperPath?.takeIf { File(it).exists() },
            bikePhotoPath = st.bikePhotoPath?.takeIf { File(it).exists() },
            leanInvert = st.leanInvert && st.settingsVersion >= 6, leanOffset = if (st.settingsVersion < 6) -st.leanOffset else st.leanOffset, camSegmentMin = if (st.settingsVersion < 7 && st.camSegmentMin == 3) 1 else st.camSegmentMin, settingsVersion = 7, bikeId = st.bikeId.ifBlank { newId() },
            backupFolder = _settings.value.backupFolder,
        )
        prefs.edit().putString("settings", Json.settings(_settings.value).toString()).apply()
        setProfiles(Json.profiles(o.getJSONArray("profiles")))
        setFuel(Json.fuel(o.optJSONArray("fuel") ?: JSONArray()))
        setMaint(Json.maint(o.optJSONArray("maint") ?: JSONArray()))
        _garage.value = o.optJSONArray("garage")?.let { runCatching { garageFrom(it) }.getOrNull() } ?: emptyList(); saveGarage()
        val ta = o.optJSONArray("trips") ?: JSONArray()
        val sums = ArrayList<TripSummary>()
        for (i in 0 until ta.length()) {
            val t = ta.getJSONObject(i)
            if (t.has("points")) {
                val trip = Json.trip(t)
                runCatching { File(tripsDir, "${trip.summary.id}.json").writeText(t.toString()) }
                sums.add(trip.summary)
            } else sums.add(Json.summary(t.getJSONObject("summary")))
        }
        _trips.value = sums.sortedByDescending { it.start }
        persistTripIndex()
        return sums.size
    }

    // ---------------- Sürüşler ----------------
    @Synchronized
    fun saveTrip(trip: Trip) {
        runCatching { File(tripsDir, "${trip.summary.id}.json").writeText(Json.trip(trip).toString()) }
        _trips.value = (listOf(trip.summary) + _trips.value.filter { it.id != trip.summary.id }).sortedByDescending { it.start }
        persistTripIndex()
        if (!trip.summary.imported) updateSettings { it.copy(totalTrackedM = it.totalTrackedM + trip.summary.distanceM) }
        runCatching { com.motoplay.app.widget.HomeWidget.updateAll(com.motoplay.app.MotoPlayApp.instance) }
    }

    fun loadTrip(id: String): Trip? =
        runCatching { Json.trip(JSONObject(File(tripsDir, "$id.json").readText())) }.getOrNull()

    @Synchronized
    fun deleteTrip(id: String) {
        File(tripsDir, "$id.json").delete()
        _trips.value = _trips.value.filter { it.id != id }
        persistTripIndex()
    }

    private fun persistTripIndex() {
        val a = JSONArray(); _trips.value.forEach { a.put(Json.summary(it)) }
        prefs.edit().putString("trips", a.toString()).apply()
    }
}

/** Varsayılan sayfalar, hazır düzenler ve bakım kalemleri. */
object Defaults {
    const val LAYOUT_VERSION = 2

    private fun w(t: WidgetType, w: Int, h: Int) = WidgetItem(type = t, w = w, h = h)

    fun cityPages() = listOf(
        DashPage(name = "Panel", icon = PageIcon.DASH, widgets = listOf(
            w(WidgetType.SPEED, 2, 2), w(WidgetType.MUSIC, 2, 1), w(WidgetType.WEATHER, 1, 1), w(WidgetType.TRIP_METER, 1, 1),
        )),
        DashPage(name = "Harita", icon = PageIcon.MAP, widgets = listOf(
            w(WidgetType.MAP, 2, 2), w(WidgetType.NAV_ETA, 2, 1), w(WidgetType.SPEED, 1, 1), w(WidgetType.SPEED_LIMIT, 1, 1),
        )),
        DashPage(name = "Sürüş", icon = PageIcon.RACE, widgets = listOf(
            w(WidgetType.LEAN, 2, 2), w(WidgetType.GFORCE, 2, 2),
        )),
        DashPage(name = "Bilgi", icon = PageIcon.STATS, widgets = listOf(
            w(WidgetType.RIDE_TIME, 1, 1), w(WidgetType.DISTANCE, 1, 1), w(WidgetType.AVG_SPEED, 1, 1), w(WidgetType.MAX_SPEED, 1, 1),
            w(WidgetType.FUEL, 1, 1), w(WidgetType.ODOMETER, 1, 1), w(WidgetType.MAINTENANCE, 1, 1), w(WidgetType.SUN, 1, 1),
        )),
        DashPage(name = "Araçlar", icon = PageIcon.STAR, widgets = listOf(
            w(WidgetType.RECORD, 2, 1), w(WidgetType.PARK, 1, 1), w(WidgetType.SOS, 1, 1), w(WidgetType.CONTACTS, 2, 1),
            w(WidgetType.NAV_SHORTCUTS, 2, 1),
        )),
    )

    fun minimal() = listOf(
        DashPage(name = "Minimal", icon = PageIcon.DASH, widgets = listOf(w(WidgetType.SPEED, 4, 2))),
        DashPage(name = "Müzik", icon = PageIcon.MUSIC, widgets = listOf(w(WidgetType.MUSIC, 4, 2))),
    )

    fun touring() = listOf(
        DashPage(name = "Tur", icon = PageIcon.MAP, widgets = listOf(
            w(WidgetType.MAP, 2, 2), w(WidgetType.SPEED, 1, 1), w(WidgetType.FUEL, 1, 1),
            w(WidgetType.NAV_ETA, 2, 1),
        )),
        DashPage(name = "Yol", icon = PageIcon.STAR, widgets = listOf(
            w(WidgetType.MUSIC, 2, 1), w(WidgetType.WEATHER, 1, 1), w(WidgetType.SUN, 1, 1),
            w(WidgetType.TRIP_METER, 2, 1), w(WidgetType.COMPASS, 1, 1), w(WidgetType.ALTITUDE, 1, 1),
        )),
        DashPage(name = "Araçlar", icon = PageIcon.STATS, widgets = listOf(
            w(WidgetType.RECORD, 2, 1), w(WidgetType.PARK, 1, 1), w(WidgetType.SOS, 1, 1),
            w(WidgetType.MAINTENANCE, 1, 1), w(WidgetType.BATTERY, 1, 1), w(WidgetType.CONTACTS, 2, 1),
        )),
    )

    fun track() = listOf(
        DashPage(name = "Pist", icon = PageIcon.RACE, widgets = listOf(
            w(WidgetType.LAP_TIMER, 2, 2), w(WidgetType.SPEED, 2, 1), w(WidgetType.MAX_LEAN, 2, 1),
        )),
        DashPage(name = "Dinamik", icon = PageIcon.STATS, widgets = listOf(
            w(WidgetType.LEAN, 2, 2), w(WidgetType.GFORCE, 2, 2),
        )),
        DashPage(name = "Performans", icon = PageIcon.STAR, widgets = listOf(
            w(WidgetType.ZERO_TO_100, 2, 2), w(WidgetType.MAX_SPEED, 1, 1), w(WidgetType.RIDE_TIME, 1, 1),
            w(WidgetType.RECORD, 2, 1),
        )),
    )

    fun presets(): List<Pair<String, () -> List<DashPage>>> = listOf(
        "Şehir içi (varsayılan)" to ::cityPages,
        "Minimal (sadece hız)" to ::minimal,
        "Tur (harita ağırlıklı)" to ::touring,
        "Pist (tur zamanı, yatış, G)" to ::track,
    )

    fun profiles() = listOf(
        LayoutProfile(name = "Şehir içi", pages = cityPages()),
        LayoutProfile(name = "Uzun yol", pages = touring()),
        LayoutProfile(name = "Pist", pages = track()),
    )

    fun maintenance() = listOf(
        MaintItem(name = "Motor yağı + filtre", intervalKm = 6000, intervalDays = 365),
        MaintItem(name = "Zincir yağlama", intervalKm = 600),
        MaintItem(name = "Zincir gerginliği", intervalKm = 1000),
        MaintItem(name = "Hava filtresi", intervalKm = 12000),
        MaintItem(name = "Buji", intervalKm = 12000),
        MaintItem(name = "Fren hidroliği", intervalDays = 730),
        MaintItem(name = "Lastik basıncı kontrolü", intervalDays = 14),
        MaintItem(name = "Fren balatası kontrolü", intervalKm = 5000),
        MaintItem(name = "Araç muayenesi", intervalDays = 730),
        MaintItem(name = "Trafik sigortası", intervalDays = 365),
    )
}
