package com.motoplay.app.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.Color as AColor
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.motoplay.app.R
import com.motoplay.app.data.Place
import com.motoplay.app.data.Store
import com.motoplay.app.data.TripPoint
import com.motoplay.app.ui.components.RoundIconButton
import com.motoplay.app.ui.theme.LocalPalette
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.ScaleBarOverlay

// ------------------------------------------------------------------ Harita stilleri
// Not: CARTO artık API anahtarı istiyor; tüm stiller anahtarsız kaynaklardan gelir.
object MapStyles {
    /** ArcGIS (z/y/x) karo kaynağı. */
    private class Arc(name: String, maxZ: Int, url: String, credit: String, ext: String = "") :
        OnlineTileSourceBase(name, 0, maxZ, 256, ext, arrayOf(url), credit) {
        override fun getTileURLString(pMapTileIndex: Long): String =
            baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" + MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex)
    }
    private const val AGS = "https://server.arcgisonline.com/ArcGIS/rest/services/"
    private const val AGS2 = "https://services.arcgisonline.com/ArcGIS/rest/services/"

    data class Style(val id: String, val label: String, val credit: String, val darkUi: Boolean = false)

    val styles = listOf(
        Style("auto", "Otomatik (temaya göre)", "© OpenStreetMap"),
        Style("night", "Gece (detaylı)", "© OpenStreetMap", true),
        Style("dark", "Gece (sade)", "© Esri, HERE, OSM", true),
        Style("osm", "Gündüz (standart)", "© OpenStreetMap"),
        Style("street", "Sokak (Esri)", "© Esri, HERE, OSM"),
        Style("light", "Sade açık", "© Esri, HERE, OSM"),
        Style("hot", "Canlı renkler", "© OpenStreetMap, HOT"),
        Style("sat", "Uydu (etiketli)", "© Esri, Maxar", true),
        Style("topo", "Arazi", "© OpenStreetMap © OpenTopoMap"),
        Style("offline", "Çevrimdışı Türkiye", "© OpenStreetMap, mapsforge"),
    )

    private val cache = HashMap<String, ITileSource>()

    fun resolveId(id: String, dark: Boolean): String {
        val known = styles.any { it.id == id }
        return if (id == "auto" || !known) (if (dark) "night" else "osm") else id
    }

    /** İnen Türkiye dosyasından çizen sağlayıcı; dosya yoksa ya da okunamazsa null. */
    fun offlineProvider(ctx: Context): org.osmdroid.tileprovider.MapTileProviderBase? = runCatching {
        if (!com.motoplay.app.net.OfflineData.hasMap(ctx)) return null
        org.osmdroid.mapsforge.MapsForgeTileSource.createInstance(ctx.applicationContext as android.app.Application)
        val src = org.osmdroid.mapsforge.MapsForgeTileSource.createFromFiles(arrayOf(com.motoplay.app.net.OfflineData.mapFile(ctx)))
        org.osmdroid.mapsforge.MapsForgeTileProvider(org.osmdroid.tileprovider.util.SimpleRegisterReceiver(ctx), src, null)
    }.getOrNull()

    fun online(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    /** Ana karo kaynağı. */
    fun source(id: String): ITileSource = cache.getOrPut(id) {
        when (id) {
            "dark" -> Arc("EsriDarkGray", 16, AGS2 + "Canvas/World_Dark_Gray_Base/MapServer/tile/", "© Esri")
            "street" -> Arc("EsriStreet", 19, AGS + "World_Street_Map/MapServer/tile/", "© Esri")
            "light" -> Arc("EsriLightGray", 16, AGS2 + "Canvas/World_Light_Gray_Base/MapServer/tile/", "© Esri")
            "sat" -> Arc("EsriUydu", 19, AGS + "World_Imagery/MapServer/tile/", "© Esri, Maxar")
            "hot" -> XYTileSource("OsmHot", 0, 19, 256, ".png",
                arrayOf("https://a.tile.openstreetmap.fr/hot/", "https://b.tile.openstreetmap.fr/hot/", "https://c.tile.openstreetmap.fr/hot/"), "© OSM HOT")
            "topo" -> XYTileSource("OpenTopo", 0, 17, 256, ".png",
                arrayOf("https://a.tile.opentopomap.org/", "https://b.tile.opentopomap.org/", "https://c.tile.opentopomap.org/"), "© OpenTopoMap")
            else -> TileSourceFactory.MAPNIK
        }
    }

    /** Üstüne bindirilen etiket katmanları (varsa). */
    fun labels(id: String): List<ITileSource> = when (id) {
        "dark" -> listOf(cache.getOrPut("darkref") { Arc("EsriDarkRef", 16, AGS2 + "Canvas/World_Dark_Gray_Reference/MapServer/tile/", "© Esri") })
        "light" -> listOf(cache.getOrPut("lightref") { Arc("EsriLightRef", 16, AGS2 + "Canvas/World_Light_Gray_Reference/MapServer/tile/", "© Esri") })
        "sat" -> listOf(
            cache.getOrPut("trans") { Arc("EsriTrans", 19, AGS + "Reference/World_Transportation/MapServer/tile/", "© Esri") },
            cache.getOrPut("places") { Arc("EsriPlaces", 19, AGS + "Reference/World_Boundaries_and_Places/MapServer/tile/", "© Esri") },
        )
        else -> emptyList()
    }

    /** "Gece (detaylı)": standart OSM karolarını koyu, okunaklı bir gece paletine çevirir. */
    fun nightFilter(): android.graphics.ColorFilter {
        val inv = android.graphics.ColorMatrix(floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ))
        // ters çevirince kaybolan renk tonlarını 180° döndürerek geri getir (yollar turuncu/sarı kalır)
        val hue = android.graphics.ColorMatrix(floatArrayOf(
            -0.574f, 1.43f, 0.144f, 0f, 0f,
            0.426f, 0.43f, 0.144f, 0f, 0f,
            0.426f, 1.43f, -0.856f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
        val sat = android.graphics.ColorMatrix().apply { setSaturation(0.55f) }
        val dim = android.graphics.ColorMatrix(floatArrayOf(
            0.86f, 0f, 0f, 0f, 0f,
            0f, 0.9f, 0f, 0f, 0f,
            0f, 0f, 1.0f, 0f, 6f,
            0f, 0f, 0f, 1f, 0f,
        ))
        inv.postConcat(hue); inv.postConcat(sat); inv.postConcat(dim)
        return android.graphics.ColorMatrixColorFilter(inv)
    }

    fun credit(id: String) = styles.firstOrNull { it.id == id }?.credit ?: "© OpenStreetMap"

    /** Görünen bölgeyi çevrimdışı kullanım için indirir. */
    fun downloadArea(view: MapView, maxZoom: Int, onProgress: (Int, Int) -> Unit, onDone: (Boolean) -> Unit): Boolean = runCatching {
        val bb = view.boundingBox
        val z0 = view.zoomLevelDouble.toInt().coerceAtLeast(8)
        val z1 = maxZoom.coerceAtMost(view.tileProvider.tileSource.maximumZoomLevel).coerceAtLeast(z0)
        val cm = org.osmdroid.tileprovider.cachemanager.CacheManager(view)
        cm.downloadAreaAsyncNoUI(view.context, bb, z0, z1, object : org.osmdroid.tileprovider.cachemanager.CacheManager.CacheManagerCallback {
            override fun onTaskComplete() = onDone(true)
            override fun onTaskFailed(errors: Int) = onDone(errors < 20)
            override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) = onProgress(progress, -1)
            override fun downloadStarted() {}
            override fun setPossibleTilesInArea(total: Int) = onProgress(0, total)
        })
        true
    }.getOrDefault(false)

    fun estimateTiles(view: MapView, maxZoom: Int): Int {
        val z0 = view.zoomLevelDouble.toInt().coerceAtLeast(8)
        val z1 = maxZoom.coerceAtMost(view.tileProvider.tileSource.maximumZoomLevel).coerceAtLeast(z0)
        return org.osmdroid.tileprovider.cachemanager.CacheManager.getTilesCoverage(view.boundingBox, z0, z1).size
    }
}

// ------------------------------------------------------------------ Görünüm
class MotoMapView(ctx: Context) : MapView(ctx) {
    var interactive = true
    var onUserGesture: (() -> Unit)? = null
    private var downX = 0f
    private var downY = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (!interactive) return false
        if (ev != null) when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y }
            MotionEvent.ACTION_POINTER_DOWN -> onUserGesture?.invoke()
            MotionEvent.ACTION_MOVE -> if (Math.abs(ev.x - downX) + Math.abs(ev.y - downY) > 24) onUserGesture?.invoke()
        }
        return super.dispatchTouchEvent(ev)
    }
}

/** Konum oku: hareket varken yön oku, dururken nokta; doğruluk halkası. */
private class MeOverlay : Overlay() {
    var pos: GeoPoint? = null
    var bearing = 0f
    var moving = false
    var accuracyM = 0f
    var color = AColor.RED
    private val pt = Point()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = AColor.WHITE }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 }

    override fun draw(c: Canvas, mv: MapView, shadowPass: Boolean) {
        if (shadowPass) return
        val p = pos ?: return
        mv.projection.toPixels(p, pt)
        val d = mv.context.resources.displayMetrics.density
        val accPx = mv.projection.metersToPixels(accuracyM)
        if (accPx > 20 * d) {
            halo.color = (color and 0x00FFFFFF) or 0x22000000
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), accPx, halo)
        }
        fill.color = color
        stroke.strokeWidth = 3.5f * d
        if (moving) {
            c.save()
            c.rotate(bearing, pt.x.toFloat(), pt.y.toFloat())
            val s = 17f * d
            val path = Path().apply {
                moveTo(pt.x.toFloat(), pt.y - s * 1.15f)
                lineTo(pt.x + s * 0.85f, pt.y + s * 0.85f)
                lineTo(pt.x.toFloat(), pt.y + s * 0.35f)
                lineTo(pt.x - s * 0.85f, pt.y + s * 0.85f)
                close()
            }
            c.save(); c.translate(0f, 3 * d); c.drawPath(path, shadow); c.restore()
            c.drawPath(path, fill)
            c.drawPath(path, stroke)
            c.restore()
        } else {
            c.drawCircle(pt.x.toFloat(), pt.y + 2 * d, 11 * d, shadow)
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 10 * d, fill)
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 10 * d, stroke)
        }
    }
}

enum class PinKind { DEST, POI, FAV, SELECTED, FRIEND }

data class MapPin(val place: Place, val kind: PinKind = PinKind.POI)

/** Haritayı dışarıdan yönetmek için durum: takip, yakınlaştırma, sığdırma. */
class MapState {
    var follow by mutableStateOf(true)
    var headingUp by mutableStateOf(false)
    internal var view: MotoMapView? = null
    internal var lastMe: GeoPoint? = null

    fun zoomIn() { view?.controller?.zoomIn() }
    fun zoomOut() { view?.controller?.zoomOut() }
    fun recenter() {
        follow = true
        val v = view ?: return
        lastMe?.let { v.controller.animateTo(it, maxOf(v.zoomLevelDouble, 16.0), 600L) }
    }
    fun fit(points: List<Pair<Double, Double>>) {
        val v = view ?: return
        if (points.isEmpty()) return
        follow = false
        if (points.size < 2) { val f = points.first(); v.controller.animateTo(GeoPoint(f.first, f.second), 16.5, 600L); return }
        val box = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.first, it.second) })
        v.post { runCatching { v.mapOrientation = 0f; v.zoomToBoundingBox(box.increaseByScale(1.35f), true, 80) } }
    }
}

@Composable
fun rememberMapState() = remember { MapState() }

private class MapHandle(val view: MotoMapView) {
    val me = MeOverlay()
    val pins = ArrayList<Marker>()
    var pinsKey: List<MapPin>? = null
    var routeOutline: Polyline? = null
    var route: Polyline? = null
    var routeKey: List<TripPoint>? = null
    var styleId: String? = null
    val tracks = ArrayList<Polyline>()
    var tracksKey: List<List<Pair<Double, Double>>>? = null
    val labelLayers = ArrayList<org.osmdroid.views.overlay.TilesOverlay>()
    var lastFollow = 0L
    var accent = 0
}

/**
 * OpenStreetMap tabanlı harita (anahtar gerekmez).
 * Kullanıcı haritayı kaydırınca takip kendiliğinden kapanır; [MapState.recenter] ile geri döner.
 */
@Composable
fun OsmMap(
    modifier: Modifier,
    lat: Double,
    lon: Double,
    dark: Boolean,
    accent: Color,
    interactive: Boolean,
    state: MapState = rememberMapState(),
    zoom: Double = 16.0,
    bearing: Float = 0f,
    moving: Boolean = false,
    accuracyM: Float = 0f,
    pins: List<MapPin> = emptyList(),
    route: List<TripPoint>? = null,
    tracks: List<List<Pair<Double, Double>>> = emptyList(),
    onPinClick: ((Place) -> Unit)? = null,
    onLongPress: ((Double, Double) -> Unit)? = null,
    showScale: Boolean = interactive,
) {
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    // internet kesilince inen haritaya geç, gelince geri dön
    val useOffline by produceState(st.mapStyle == "offline", st.mapStyle) {
        while (true) { value = com.motoplay.app.net.OfflineData.hasMap(ctx) && (st.mapStyle == "offline" || !MapStyles.online(ctx)); kotlinx.coroutines.delay(10_000) }
    }
    val styleId = if (useOffline) (if (dark) "offline-night" else "offline") else MapStyles.resolveId(if (st.mapStyle == "offline") "auto" else st.mapStyle, dark)
    val handle = remember {
        val mv = MotoMapView(ctx).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(zoom)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 20.0
            isVerticalMapRepetitionEnabled = false
        }
        MapHandle(mv).also { h ->
            mv.overlays.add(h.me)
            if (lat.isFinite() && lon.isFinite()) mv.controller.setCenter(GeoPoint(lat, lon))
        }
    }
    val longPress by rememberUpdatedState(onLongPress)
    val pinClick by rememberUpdatedState(onPinClick)
    DisposableEffect(Unit) {
        state.view = handle.view
        handle.view.onUserGesture = { if (state.follow) state.follow = false }
        val events = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?) = false
            override fun longPressHelper(p: GeoPoint?): Boolean {
                val cb = longPress ?: return false
                p?.let { cb(it.latitude, it.longitude) }
                return true
            }
        })
        handle.view.overlays.add(0, events)
        if (showScale) {
            val d = ctx.resources.displayMetrics.density
            handle.view.overlays.add(ScaleBarOverlay(handle.view).apply {
                setUnitsOfMeasure(ScaleBarOverlay.UnitsOfMeasure.metric)
                setScaleBarOffset((16 * d).toInt(), (16 * d).toInt())
                setTextSize(12f * d)
            })
        }
        handle.view.onResume()
        onDispose { handle.view.onPause(); handle.view.onDetach(); if (state.view === handle.view) state.view = null }
    }
    AndroidView(factory = { handle.view }, modifier = modifier, update = { mv ->
        mv.interactive = interactive
        if (handle.styleId != styleId) {
            val wasOffline = handle.styleId?.startsWith("offline") == true
            handle.styleId = styleId
            val off = if (styleId.startsWith("offline")) MapStyles.offlineProvider(mv.context) else null
            if (off != null) mv.tileProvider = off
            else {
                val id = if (styleId.startsWith("offline")) MapStyles.resolveId("auto", dark) else styleId
                if (wasOffline) mv.tileProvider = org.osmdroid.tileprovider.MapTileProviderBasic(mv.context.applicationContext, MapStyles.source(id)) else mv.setTileSource(MapStyles.source(id))
            }
            mv.isTilesScaledToDpi = true
            mv.overlayManager.tilesOverlay.setColorFilter(if (styleId.endsWith("night")) MapStyles.nightFilter() else null)
            handle.labelLayers.forEach { mv.overlays.remove(it) }
            handle.labelLayers.clear()
            MapStyles.labels(styleId).forEach { src ->
                val prov = org.osmdroid.tileprovider.MapTileProviderBasic(mv.context, src)
                val ov = org.osmdroid.views.overlay.TilesOverlay(prov, mv.context).apply {
                    loadingBackgroundColor = AColor.TRANSPARENT; setLoadingLineColor(AColor.TRANSPARENT)
                }
                prov.tileRequestCompleteHandlers.add(mv.tileRequestCompleteHandler)
                handle.labelLayers.add(ov); mv.overlays.add(0, ov)
            }
            mv.overlayManager.tilesOverlay.setLoadingBackgroundColor(if (dark) 0xFF111214.toInt() else 0xFFE8E8E8.toInt())
            mv.overlayManager.tilesOverlay.setLoadingLineColor(if (dark) 0xFF1A1B1E.toInt() else 0xFFDDDDDD.toInt())
        }
        val accArgb = accent.toArgb()
        // Konum
        if (lat.isFinite() && lon.isFinite()) {
            val gp = GeoPoint(lat, lon)
            state.lastMe = gp
            handle.me.pos = gp
            handle.me.bearing = bearing
            handle.me.moving = moving
            handle.me.accuracyM = accuracyM
            handle.me.color = accArgb
            if (state.follow) {
                val now = System.currentTimeMillis()
                if (now - handle.lastFollow > 900) { mv.controller.animateTo(gp, null, 800L); handle.lastFollow = now }
                val targetOrient = if (state.headingUp && moving) -bearing else 0f
                if (Math.abs(mv.mapOrientation - targetOrient) > 2f) mv.mapOrientation = targetOrient
            }
        }
        // Rota (kenarlıklı çizgi)
        if (handle.routeKey != route || handle.accent != accArgb) {
            handle.routeKey = route; handle.accent = accArgb
            handle.routeOutline?.let { mv.overlays.remove(it) }; handle.route?.let { mv.overlays.remove(it) }
            handle.routeOutline = null; handle.route = null
            if (route != null && route.size > 1) {
                val pts = route.map { GeoPoint(it.lat, it.lon) }
                val d = mv.context.resources.displayMetrics.density
                val outline = Polyline(mv).apply {
                    setPoints(pts); outlinePaint.color = if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                    outlinePaint.strokeWidth = 11f * d; outlinePaint.strokeCap = Paint.Cap.ROUND; outlinePaint.strokeJoin = Paint.Join.ROUND
                    outlinePaint.isAntiAlias = true
                }
                val line = Polyline(mv).apply {
                    setPoints(pts); outlinePaint.color = accArgb
                    outlinePaint.strokeWidth = 7f * d; outlinePaint.strokeCap = Paint.Cap.ROUND; outlinePaint.strokeJoin = Paint.Join.ROUND
                    outlinePaint.isAntiAlias = true
                }
                val idx = mv.overlays.indexOf(handle.me).coerceAtLeast(0)
                mv.overlays.add(idx, line); mv.overlays.add(idx, outline)
                handle.routeOutline = outline; handle.route = line
            }
        }
        // Isı haritası: yarı saydam çizgiler üst üste bindikçe koyulaşır
        if (handle.tracksKey !== tracks) {
            handle.tracksKey = tracks
            handle.tracks.forEach { mv.overlays.remove(it) }; handle.tracks.clear()
            val d = mv.context.resources.displayMetrics.density
            tracks.forEach { t ->
                val l = Polyline(mv).apply {
                    setPoints(t.map { GeoPoint(it.first, it.second) })
                    outlinePaint.color = (accArgb and 0x00FFFFFF) or 0x5A000000
                    outlinePaint.strokeWidth = 4.5f * d; outlinePaint.strokeCap = Paint.Cap.ROUND; outlinePaint.strokeJoin = Paint.Join.ROUND; outlinePaint.isAntiAlias = true
                    setInfoWindow(null)
                }
                handle.tracks.add(l); mv.overlays.add(0, l)
            }
        }
        // İğneler
        if (handle.pinsKey != pins) {
            handle.pinsKey = pins
            handle.pins.forEach { mv.overlays.remove(it) }
            handle.pins.clear()
            pins.forEach { pin ->
                val m = Marker(mv).apply {
                    position = GeoPoint(pin.place.lat, pin.place.lon)
                    title = pin.place.name
                    icon = ContextCompat.getDrawable(mv.context, when (pin.kind) {
                        PinKind.DEST, PinKind.SELECTED -> R.drawable.ic_pin_dest
                        PinKind.FAV -> R.drawable.ic_pin_fav
                        PinKind.POI -> R.drawable.ic_map_pin
                        PinKind.FRIEND -> R.drawable.ic_pin_friend
                    })
                    if (pin.kind == PinKind.FRIEND) setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER) else setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setInfoWindow(null)
                    setOnMarkerClickListener { _, _ -> pinClick?.invoke(pin.place); true }
                }
                handle.pins.add(m); mv.overlays.add(m)
            }
        }
        mv.invalidate()
    })
}

/** Harita üzerindeki kontrol düğmeleri: katman, yön, yakınlaştır, uzaklaştır, konuma dön. */
@Composable
fun MapControls(state: MapState, modifier: Modifier = Modifier, size: Dp = 50.dp, showHeading: Boolean = true, showZoom: Boolean = true) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    var layers by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    if (offline) OfflineDialog(state) { offline = false }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            RoundIconButton(Icons.Filled.Layers, size = size, desc = "Harita stili") { layers = true }
            DropdownMenu(expanded = layers, onDismissRequest = { layers = false }, containerColor = p.surface2) {
                MapStyles.styles.filter { it.id != "offline" || com.motoplay.app.net.OfflineData.hasMap(ctx) }.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(s.label, color = if (st.mapStyle == s.id) p.accent else p.text) },
                        leadingIcon = { Icon(if (st.mapStyle == s.id) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked, null, tint = p.accent) },
                        onClick = { Store.updateSettings { it.copy(mapStyle = s.id) }; layers = false },
                    )
                }
                androidx.compose.material3.HorizontalDivider(color = p.stroke)
                DropdownMenuItem(
                    text = { Text("Bu bölgeyi çevrimdışı indir", color = p.text) },
                    leadingIcon = { Icon(Icons.Filled.DownloadForOffline, null, tint = p.accent) },
                    onClick = { layers = false; offline = true },
                )
            }
        }
        if (showHeading) RoundIconButton(if (state.headingUp) Icons.Filled.Navigation else Icons.Filled.Explore, size = size, desc = "Yön",
            tint = if (state.headingUp) p.accent else null) { state.headingUp = !state.headingUp; if (!state.headingUp) state.view?.mapOrientation = 0f }
        if (showZoom) {
            RoundIconButton(Icons.Filled.Add, size = size, desc = "Yakınlaştır") { state.zoomIn() }
            RoundIconButton(Icons.Filled.Remove, size = size, desc = "Uzaklaştır") { state.zoomOut() }
        }
        RoundIconButton(if (state.follow) Icons.Filled.MyLocation else Icons.Filled.LocationSearching, size = size, desc = "Konumuma dön",
            filled = !state.follow) { state.recenter() }
    }
}

/** Harita telif notu. */
@Composable
fun MapCredit(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val st by Store.settings.collectAsState()
    Text(MapStyles.credit(MapStyles.resolveId(st.mapStyle, !p.isLight)), color = Color.White, fontSize = 9.sp,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 6.dp, vertical = 2.dp))
}

/** Görünen bölgeyi çevrimdışı kullanım için indirme penceresi. */
@Composable
private fun OfflineDialog(state: MapState, onClose: () -> Unit) {
    val p = LocalPalette.current
    val view = state.view
    var maxZ by remember { mutableIntStateOf(16) }
    var total by remember { mutableIntStateOf(0) }
    var done by remember { mutableIntStateOf(-1) }
    var finished by remember { mutableStateOf<Boolean?>(null) }
    var blocked by remember { mutableStateOf(false) }
    val est = remember(maxZ, view) { view?.let { runCatching { MapStyles.estimateTiles(it, maxZ) }.getOrDefault(0) } ?: 0 }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (done < 0 || finished != null) onClose() },
        containerColor = p.surface,
        title = { Text("Çevrimdışı harita", color = p.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    view == null -> Text("Harita hazır değil.", color = p.muted)
                    blocked -> Text("Bu harita stili toplu indirmeye izin vermiyor. Katmanlardan \"Sokak (Esri)\" ya da \"Uydu\" seçip tekrar dene.", color = p.text)
                    finished != null -> Text(if (finished == true) "İndirme tamamlandı. Bu bölge internet olmadan da görünecek." else "Bazı parçalar indirilemedi. Tekrar deneyebilirsin.", color = p.text)
                    done >= 0 -> {
                        Text("İndiriliyor… $done / ${if (total > 0) total else est}", color = p.text)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { if ((if (total > 0) total else est) > 0) done.toFloat() / (if (total > 0) total else est) else 0f },
                            modifier = Modifier.fillMaxWidth(), color = p.accent, trackColor = p.track)
                    }
                    else -> {
                        Text("Ekranda görünen bölge, seçilen yakınlığa kadar indirilecek. Seçili harita stili kullanılır.", color = p.muted, fontSize = 14.sp)
                        Text("Detay seviyesi: $maxZ", color = p.text)
                        com.motoplay.app.ui.components.MotoSlider(maxZ.toFloat(), { maxZ = it.toInt() }, valueRange = 12f..17f, steps = 4)
                        Text("Yaklaşık $est parça (~${est * 15 / 1024 + 1} MB)", color = if (est > 12000) p.danger else p.muted, fontSize = 13.sp)
                        if (est > 12000) Text("Alan çok büyük; haritayı yakınlaştır veya detay seviyesini düşür.", color = p.danger, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (view != null && done < 0 && est in 1..12000) androidx.compose.material3.TextButton(onClick = {
                done = 0
                val ok = MapStyles.downloadArea(view, maxZ, { prog, tot -> if (tot > 0) total = tot else done = prog }) { r -> finished = r }
                if (!ok) { finished = false; blocked = true }
            }) { Text("İndir", color = p.accent) }
            else if (finished != null || view == null) androidx.compose.material3.TextButton(onClick = onClose) { Text("Tamam", color = p.accent) }
        },
        dismissButton = { if (done < 0) androidx.compose.material3.TextButton(onClick = onClose) { Text("Vazgeç", color = p.muted) } },
    )
}
