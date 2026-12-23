package com.motoplay.app.data

import org.json.JSONArray
import org.json.JSONObject

/** org.json ile elle yazılmış dönüştürücüler (ek kütüphane gerektirmez). */
object Json {

    private inline fun <T> JSONArray.mapObj(f: (JSONObject) -> T): List<T> =
        (0 until length()).map { f(getJSONObject(it)) }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, def: E): E =
        try { if (name == null) def else enumValueOf<E>(name) } catch (e: Exception) { def }

    // ---------- Kişi / yer ----------
    fun contact(c: Contact) = JSONObject().put("name", c.name).put("phone", c.phone)
    fun contact(o: JSONObject) = Contact(o.optString("name"), o.optString("phone"))
    fun place(p: Place) = JSONObject().put("name", p.name).put("lat", p.lat).put("lon", p.lon)
    fun place(o: JSONObject?) = o?.let { Place(it.optString("name"), it.optDouble("lat"), it.optDouble("lon")) }

    // ---------- Ayarlar ----------
    fun settings(s: AppSettings): JSONObject = JSONObject().apply {
        put("themeId", s.themeId); put("accentArgb", s.accentArgb); put("autoDayNight", s.autoDayNight)
        put("dayThemeId", s.dayThemeId); put("gaugeStyle", s.gaugeStyle.name); put("gaugeMax", s.gaugeMax)
        put("wallpaperPath", s.wallpaperPath ?: ""); put("wallpaperDim", s.wallpaperDim.toDouble())
        put("transition", s.transition.name); put("indicator", s.indicator.name)
        put("swipeSensitivity", s.swipeSensitivity.toDouble()); put("keepScreenOn", s.keepScreenOn)
        put("hudMirror", s.hudMirror)
        put("autoRecord", s.autoRecord); put("leanOffset", s.leanOffset.toDouble()); put("leanInvert", s.leanInvert)
        put("speedLimitAlerts", s.speedLimitAlerts); put("speedTolerance", s.speedTolerance)
        put("cameraAlerts", s.cameraAlerts); put("voiceAlerts", s.voiceAlerts); put("breakReminderMin", s.breakReminderMin)
        put("crashDetection", s.crashDetection); put("crashG", s.crashG.toDouble())
        put("crashCountdownSec", s.crashCountdownSec); put("sosMessage", s.sosMessage)
        put("emergencyContacts", JSONArray().apply { s.emergencyContacts.forEach { put(contact(it)) } })
        put("periodicLocationSms", s.periodicLocationSms); put("periodicLocationMin", s.periodicLocationMin)
        put("favoriteContacts", JSONArray().apply { s.favoriteContacts.forEach { put(contact(it)) } })
        put("autoReply", s.autoReply); put("autoReplyText", s.autoReplyText); put("readMessages", s.readMessages)
        put("callCard", s.callCard)
        put("navApp", s.navApp.name)
        s.home?.let { put("home", place(it)) }
        s.work?.let { put("work", place(it)) }
        put("savedPlaces", JSONArray().apply { s.savedPlaces.forEach { put(place(it)) } })
        s.parked?.let { put("parked", place(it)) }
        put("parkedAt", s.parkedAt)
        put("btDeviceAddress", s.btDeviceAddress ?: ""); put("btDeviceName", s.btDeviceName ?: "")
        put("btAutoOpen", s.btAutoOpen)
        put("bikeName", s.bikeName); put("bikeModel", s.bikeModel); put("bikeYear", s.bikeYear)
        put("bikePhotoPath", s.bikePhotoPath ?: ""); put("tankLiters", s.tankLiters.toDouble())
        put("odoBaseKm", s.odoBaseKm); put("odoBaseTrackedM", s.odoBaseTrackedM); put("totalTrackedM", s.totalTrackedM)
        put("activeProfileId", s.activeProfileId); put("onboarded", s.onboarded)
        put("layoutVersion", s.layoutVersion)
        put("tripAResetM", s.tripAResetM); put("tripAResetAt", s.tripAResetAt)
        put("tripBResetM", s.tripBResetM); put("tripBResetAt", s.tripBResetAt)
        put("speedAlarm", s.speedAlarm); put("sunMode", s.sunMode); put("rainAlerts", s.rainAlerts); put("haptics", s.haptics)
        put("notifEnabled", s.notifEnabled); put("notifApps", JSONArray().apply { s.notifApps.forEach { put(it) } })
        put("notifRead", s.notifRead); put("notifReadAlways", s.notifReadAlways)
        put("autoLandscapeLock", s.autoLandscapeLock); put("orientationLock", s.orientationLock); put("navVoiceDefault", s.navVoiceDefault)
        put("settingsVersion", s.settingsVersion); put("musicApp", s.musicApp ?: ""); put("mapStyle", s.mapStyle)
        put("customThemes", JSONArray().apply { s.customThemes.forEach { put(customTheme(it)) } })
        put("recentPlaces", JSONArray().apply { s.recentPlaces.forEach { put(place(it)) } })
        put("rotationHint", s.rotationHint)
        put("riderName", s.riderName); put("groupMyId", s.groupMyId); put("groupCode", s.groupCode ?: "")
        put("liveTopic", s.liveTopic ?: ""); put("liveSharing", s.liveSharing); put("liveIntervalSec", s.liveIntervalSec)
        put("routePref", s.routePref); put("curveAlerts", s.curveAlerts); put("remoteKeys", s.remoteKeys)
        put("volumeKeysPages", s.volumeKeysPages); put("bgAnim", s.bgAnim); put("cardAnim", s.cardAnim); put("docsWarnedDay", s.docsWarnedDay); put("touchLockAuto", s.touchLockAuto)
        put("cameraDirection", s.cameraDirection); put("roadAlerts", s.roadAlerts); put("routeWxAlerts", s.routeWxAlerts)
        put("autoCall", s.autoCall); put("pip", s.pip); put("bgReminders", s.bgReminders); put("watchAlerts", s.watchAlerts)
        put("backupFolder", s.backupFolder ?: ""); put("lastBackupAt", s.lastBackupAt); put("updateCheck", s.updateCheck)
        put("obdAddress", s.obdAddress ?: ""); put("obdName", s.obdName ?: ""); put("obdAuto", s.obdAuto); put("obdMaxTemp", s.obdMaxTemp)
        put("camAudio", s.camAudio); put("camOverlay", s.camOverlay); put("camAuto", s.camAuto); put("camSegmentMin", s.camSegmentMin)
        put("camMaxGb", s.camMaxGb); put("camHd", s.camHd); put("bikeId", s.bikeId)
        put("docs", JSONArray().apply { s.docs.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("expiry", it.expiry).put("note", it.note)) } })
        put("expenses", JSONArray().apply { s.expenses.forEach { put(JSONObject().put("id", it.id).put("time", it.time).put("cat", it.category).put("amount", it.amount.toDouble()).put("note", it.note)) } })
    }

    fun customTheme(t: CustomTheme): JSONObject = JSONObject().apply {
        put("id", t.id); put("name", t.name); put("isLight", t.isLight)
        put("bg", t.bg); put("surface", t.surface); put("surface2", t.surface2); put("accent", t.accent); put("accent2", t.accent2)
        put("text", t.text); put("muted", t.muted); put("track", t.track); put("danger", t.danger); put("good", t.good); put("warn", t.warn)
        put("glow", t.glow); put("carbon", t.carbon); put("digitFont", t.digitFont); put("radius", t.radius); put("gauge", t.gauge)
    }

    fun customTheme(o: JSONObject): CustomTheme {
        val d = CustomTheme()
        fun l(k: String, def: Long) = if (o.has(k)) o.optLong(k, def) else def
        return CustomTheme(
            id = o.optString("id", d.id), name = o.optString("name", d.name), isLight = o.optBoolean("isLight", d.isLight),
            bg = l("bg", d.bg), surface = l("surface", d.surface), surface2 = l("surface2", d.surface2), accent = l("accent", d.accent),
            accent2 = l("accent2", d.accent2), text = l("text", d.text), muted = l("muted", d.muted), track = l("track", d.track),
            danger = l("danger", d.danger), good = l("good", d.good), warn = l("warn", d.warn),
            glow = o.optBoolean("glow", d.glow), carbon = o.optBoolean("carbon", d.carbon), digitFont = o.optInt("digitFont", 0),
            radius = o.optInt("radius", 26), gauge = o.optString("gauge", "ANALOG"),
        )
    }

    fun settings(o: JSONObject): AppSettings {
        val d = AppSettings()
        fun str(k: String, def: String) = if (o.has(k)) o.optString(k, def) else def
        fun nstr(k: String): String? = o.optString(k, "").ifBlank { null }
        fun bool(k: String, def: Boolean) = if (o.has(k)) o.optBoolean(k, def) else def
        fun int(k: String, def: Int) = if (o.has(k)) o.optInt(k, def) else def
        fun flt(k: String, def: Float) = if (o.has(k)) o.optDouble(k, def.toDouble()).toFloat() else def
        fun dbl(k: String, def: Double) = if (o.has(k)) o.optDouble(k, def) else def
        return AppSettings(
            themeId = str("themeId", d.themeId),
            accentArgb = if (o.has("accentArgb")) o.optLong("accentArgb") else 0L,
            autoDayNight = bool("autoDayNight", d.autoDayNight),
            dayThemeId = str("dayThemeId", d.dayThemeId),
            gaugeStyle = enumOr(o.optString("gaugeStyle", null), d.gaugeStyle),
            gaugeMax = int("gaugeMax", d.gaugeMax),
            wallpaperPath = nstr("wallpaperPath"),
            wallpaperDim = flt("wallpaperDim", d.wallpaperDim),
            transition = enumOr(o.optString("transition", null), d.transition),
            indicator = enumOr(o.optString("indicator", null), d.indicator),
            swipeSensitivity = flt("swipeSensitivity", d.swipeSensitivity),
            keepScreenOn = bool("keepScreenOn", d.keepScreenOn),
            hudMirror = bool("hudMirror", d.hudMirror),
            autoRecord = bool("autoRecord", d.autoRecord),
            leanOffset = flt("leanOffset", d.leanOffset),
            leanInvert = bool("leanInvert", d.leanInvert),
            speedLimitAlerts = bool("speedLimitAlerts", d.speedLimitAlerts),
            speedTolerance = int("speedTolerance", d.speedTolerance),
            cameraAlerts = bool("cameraAlerts", d.cameraAlerts),
            voiceAlerts = bool("voiceAlerts", d.voiceAlerts),
            breakReminderMin = int("breakReminderMin", d.breakReminderMin),
            crashDetection = bool("crashDetection", d.crashDetection),
            crashG = flt("crashG", d.crashG),
            crashCountdownSec = int("crashCountdownSec", d.crashCountdownSec),
            sosMessage = str("sosMessage", d.sosMessage),
            emergencyContacts = o.optJSONArray("emergencyContacts")?.mapObj { contact(it) } ?: emptyList(),
            periodicLocationSms = bool("periodicLocationSms", d.periodicLocationSms),
            periodicLocationMin = int("periodicLocationMin", d.periodicLocationMin),
            favoriteContacts = o.optJSONArray("favoriteContacts")?.mapObj { contact(it) } ?: emptyList(),
            autoReply = bool("autoReply", d.autoReply),
            autoReplyText = str("autoReplyText", d.autoReplyText),
            readMessages = bool("readMessages", d.readMessages),
            callCard = bool("callCard", d.callCard),
            navApp = enumOr(o.optString("navApp", null), d.navApp),
            home = place(o.optJSONObject("home")),
            work = place(o.optJSONObject("work")),
            savedPlaces = o.optJSONArray("savedPlaces")?.mapObj { place(it)!! } ?: emptyList(),
            parked = place(o.optJSONObject("parked")),
            parkedAt = if (o.has("parkedAt")) o.optLong("parkedAt") else 0L,
            btDeviceAddress = nstr("btDeviceAddress"),
            btDeviceName = nstr("btDeviceName"),
            btAutoOpen = bool("btAutoOpen", d.btAutoOpen),
            bikeName = str("bikeName", d.bikeName),
            bikeModel = str("bikeModel", d.bikeModel),
            bikeYear = str("bikeYear", d.bikeYear),
            bikePhotoPath = nstr("bikePhotoPath"),
            tankLiters = flt("tankLiters", d.tankLiters),
            odoBaseKm = dbl("odoBaseKm", d.odoBaseKm),
            odoBaseTrackedM = dbl("odoBaseTrackedM", d.odoBaseTrackedM),
            totalTrackedM = dbl("totalTrackedM", d.totalTrackedM),
            activeProfileId = str("activeProfileId", d.activeProfileId),
            onboarded = bool("onboarded", d.onboarded),
            layoutVersion = int("layoutVersion", 0),
            tripAResetM = dbl("tripAResetM", 0.0),
            tripAResetAt = if (o.has("tripAResetAt")) o.optLong("tripAResetAt") else 0L,
            tripBResetM = dbl("tripBResetM", 0.0),
            tripBResetAt = if (o.has("tripBResetAt")) o.optLong("tripBResetAt") else 0L,
            speedAlarm = int("speedAlarm", 0),
            sunMode = bool("sunMode", false),
            rainAlerts = bool("rainAlerts", true),
            haptics = bool("haptics", true),
            notifEnabled = bool("notifEnabled", true),
            notifApps = o.optJSONArray("notifApps")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: d.notifApps,
            notifRead = bool("notifRead", false),
            notifReadAlways = bool("notifReadAlways", false),
            autoLandscapeLock = bool("autoLandscapeLock", true),
            orientationLock = int("orientationLock", 0),
            navVoiceDefault = bool("navVoiceDefault", true),
            settingsVersion = int("settingsVersion", 0),
            musicApp = nstr("musicApp"),
            mapStyle = str("mapStyle", "auto"),
            customThemes = o.optJSONArray("customThemes")?.mapObj { customTheme(it) } ?: emptyList(),
            recentPlaces = o.optJSONArray("recentPlaces")?.mapObj { place(it)!! } ?: emptyList(),
            rotationHint = bool("rotationHint", true),
            riderName = str("riderName", ""), groupMyId = str("groupMyId", ""), groupCode = nstr("groupCode"),
            liveTopic = nstr("liveTopic"), liveSharing = bool("liveSharing", false), liveIntervalSec = int("liveIntervalSec", 30),
            routePref = str("routePref", "fast"), curveAlerts = bool("curveAlerts", true), remoteKeys = bool("remoteKeys", true),
            volumeKeysPages = bool("volumeKeysPages", false), bgAnim = str("bgAnim", "none"), cardAnim = bool("cardAnim", true),
            docsWarnedDay = int("docsWarnedDay", 0), touchLockAuto = bool("touchLockAuto", false),
            cameraDirection = bool("cameraDirection", true), roadAlerts = bool("roadAlerts", true), routeWxAlerts = bool("routeWxAlerts", true),
            autoCall = bool("autoCall", false), pip = bool("pip", true), bgReminders = bool("bgReminders", true), watchAlerts = bool("watchAlerts", false),
            backupFolder = nstr("backupFolder"), lastBackupAt = if (o.has("lastBackupAt")) o.optLong("lastBackupAt") else 0L, updateCheck = bool("updateCheck", false),
            obdAddress = nstr("obdAddress"), obdName = nstr("obdName"), obdAuto = bool("obdAuto", true), obdMaxTemp = int("obdMaxTemp", 110),
            camAudio = bool("camAudio", false), camOverlay = bool("camOverlay", true), camAuto = bool("camAuto", false), camSegmentMin = int("camSegmentMin", 3),
            camMaxGb = int("camMaxGb", 8), camHd = bool("camHd", true), bikeId = str("bikeId", ""),
            docs = o.optJSONArray("docs")?.mapObj { DocItem(it.optString("id"), it.optString("name"), it.optLong("expiry"), it.optString("note")) } ?: emptyList(),
            expenses = o.optJSONArray("expenses")?.mapObj { Expense(it.optString("id"), it.optLong("time"), it.optString("cat"), it.optDouble("amount").toFloat(), it.optString("note")) } ?: emptyList(),
        )
    }

    /** Sadece görünümle ilgili ayarlar: tema paylaşımı için. */
    fun themeOnly(s: AppSettings): JSONObject = JSONObject().apply {
        put("motoplayTheme", 1)
        s.customThemes.firstOrNull { it.id == s.themeId }?.let { put("custom", customTheme(it)) }
        put("themeId", s.themeId); put("accentArgb", s.accentArgb); put("autoDayNight", s.autoDayNight)
        put("dayThemeId", s.dayThemeId); put("gaugeStyle", s.gaugeStyle.name); put("gaugeMax", s.gaugeMax)
        put("transition", s.transition.name); put("indicator", s.indicator.name); put("wallpaperDim", s.wallpaperDim.toDouble())
    }

    fun applyTheme(s: AppSettings, o: JSONObject): AppSettings {
        if (!o.has("motoplayTheme")) throw IllegalArgumentException("MotoPlay tema dosyası değil")
        val custom = o.optJSONObject("custom")?.let { customTheme(it).copy(id = "c_" + newId()) }
        val base = if (custom != null) s.copy(customThemes = s.customThemes + custom) else s
        return base.copy(
            themeId = custom?.id ?: o.optString("themeId", s.themeId),
            accentArgb = o.optLong("accentArgb", s.accentArgb),
            autoDayNight = o.optBoolean("autoDayNight", s.autoDayNight),
            dayThemeId = o.optString("dayThemeId", s.dayThemeId),
            gaugeStyle = enumOr(o.optString("gaugeStyle", null), s.gaugeStyle),
            gaugeMax = o.optInt("gaugeMax", s.gaugeMax),
            transition = enumOr(o.optString("transition", null), s.transition),
            indicator = enumOr(o.optString("indicator", null), s.indicator),
            wallpaperDim = o.optDouble("wallpaperDim", s.wallpaperDim.toDouble()).toFloat(),
        )
    }

    // ---------- Düzen profilleri ----------
    fun profiles(list: List<LayoutProfile>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject().put("id", p.id).put("name", p.name).put("pages", JSONArray().apply {
                p.pages.forEach { pg ->
                    put(JSONObject().put("id", pg.id).put("name", pg.name).put("icon", pg.icon.name)
                        .put("widgets", JSONArray().apply {
                            pg.widgets.forEach { w ->
                                put(JSONObject().put("id", w.id).put("type", w.type.name).put("w", w.w).put("h", w.h))
                            }
                        }))
                }
            }))
        }
    }

    fun profiles(a: JSONArray): List<LayoutProfile> = a.mapObj { p ->
        LayoutProfile(
            id = p.optString("id"), name = p.optString("name"),
            pages = p.optJSONArray("pages")?.mapObj { pg ->
                DashPage(
                    id = pg.optString("id"), name = pg.optString("name"),
                    icon = enumOr(pg.optString("icon", null), PageIcon.DASH),
                    widgets = pg.optJSONArray("widgets")?.mapObj { w ->
                        val t = try { WidgetType.valueOf(w.optString("type")) } catch (e: Exception) { null }
                        t?.let { WidgetItem(w.optString("id"), it, w.optInt("w", 1), w.optInt("h", 1)) }
                    }?.filterNotNull() ?: emptyList()
                )
            } ?: emptyList()
        )
    }

    // ---------- Yakıt / bakım ----------
    fun fuel(list: List<FuelEntry>) = JSONArray().apply {
        list.forEach {
            put(JSONObject().put("id", it.id).put("time", it.time).put("liters", it.liters.toDouble())
                .put("price", it.price.toDouble()).put("odoKm", it.odoKm).put("full", it.full))
        }
    }

    fun fuel(a: JSONArray) = a.mapObj {
        FuelEntry(it.optString("id"), it.optLong("time"), it.optDouble("liters").toFloat(),
            it.optDouble("price").toFloat(), it.optDouble("odoKm"), it.optBoolean("full", true))
    }

    fun maint(list: List<MaintItem>) = JSONArray().apply {
        list.forEach {
            put(JSONObject().put("id", it.id).put("name", it.name).put("intervalKm", it.intervalKm)
                .put("intervalDays", it.intervalDays).put("lastKm", it.lastKm).put("lastTime", it.lastTime))
        }
    }

    fun maint(a: JSONArray) = a.mapObj {
        MaintItem(it.optString("id"), it.optString("name"), it.optInt("intervalKm"), it.optInt("intervalDays"),
            it.optDouble("lastKm", 0.0), it.optLong("lastTime"))
    }

    // ---------- Sürüşler ----------
    fun summary(s: TripSummary) = JSONObject().apply {
        put("id", s.id); put("start", s.start); put("end", s.end); put("distanceM", s.distanceM)
        put("movingMs", s.movingMs); put("maxSpeed", s.maxSpeed.toDouble()); put("avgSpeed", s.avgSpeed.toDouble())
        put("maxLeanLeft", s.maxLeanLeft.toDouble()); put("maxLeanRight", s.maxLeanRight.toDouble())
        put("corners", s.corners); put("best0100Ms", s.best0100Ms); put("title", s.title); put("bikeId", s.bikeId)
    }

    fun summary(o: JSONObject) = TripSummary(
        o.optString("id"), o.optLong("start"), o.optLong("end"), o.optDouble("distanceM"),
        o.optLong("movingMs"), o.optDouble("maxSpeed").toFloat(), o.optDouble("avgSpeed").toFloat(),
        o.optDouble("maxLeanLeft").toFloat(), o.optDouble("maxLeanRight").toFloat(),
        o.optInt("corners"), o.optLong("best0100Ms"), o.optString("title", ""), o.optString("bikeId", "")
    )

    fun trip(t: Trip) = JSONObject().put("summary", summary(t.summary)).put("points", JSONArray().apply {
        t.points.forEach { p ->
            put(JSONArray().put(p.lat).put(p.lon).put(p.t).put(p.speed.toDouble()).put(p.lean.toDouble()))
        }
    })

    fun trip(o: JSONObject): Trip {
        val pts = o.optJSONArray("points") ?: JSONArray()
        val list = (0 until pts.length()).map {
            val a = pts.getJSONArray(it)
            TripPoint(a.getDouble(0), a.getDouble(1), a.getLong(2), a.getDouble(3).toFloat(), a.getDouble(4).toFloat())
        }
        return Trip(summary(o.getJSONObject("summary")), list)
    }
}
