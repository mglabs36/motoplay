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
object MapStyles {
    private fun carto(name: String, path: String) = XYTileSource(
        name, 0, 20, 256, "@2x.png",
        arrayOf("a", "b", "c", "d").map { "https://$it.basemaps.cartocdn.com/$path/" }.toTypedArray(),
        "© OpenStreetMap © CARTO"
    )

    private class Esri : OnlineTileSourceBase(
        "EsriUydu", 0, 19, 256, "",
        arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"), "© Esri, Maxar"
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String =
            baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" + MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex)
    }

    data class Style(val id: String, val label: String, val credit: String)

    val styles = listOf(
        Style("auto", "Otomatik (temaya göre)", "© OpenStreetMap © CARTO"),
        Style("dark", "Gece", "© OpenStreetMap © CARTO"),
        Style("voyager", "Gündüz", "© OpenStreetMap © CARTO"),
        Style("light", "Sade açık", "© OpenStreetMap © CARTO"),
        Style("osm", "Standart (OSM)", "© OpenStreetMap"),
        Style("sat", "Uydu", "© Esri, Maxar"),
        Style("topo", "Arazi", "© OpenStreetMap © OpenTopoMap"),
    )

    private val cache = HashMap<String, ITileSource>()

    fun resolveId(id: String, dark: Boolean) = if (id == "auto") (if (dark) "dark" else "voyager") else id

    fun source(id: String): ITileSource = cache.getOrPut(id) {
        when (id) {
            "dark" -> carto("CartoDark", "dark_all")
            "voyager" -> carto("CartoVoyager", "rastertiles/voyager")
            "light" -> carto("CartoLight", "light_all")
            "sat" -> Esri()
            "topo" -> XYTileSource("OpenTopo", 0, 17, 256, ".png",
                arrayOf("https://a.tile.opentopomap.org/", "https://b.tile.opentopomap.org/", "https://c.tile.opentopomap.org/"), "© OpenTopoMap")
            else -> TileSourceFactory.MAPNIK
        }
    }

    fun credit(id: String) = styles.firstOrNull { it.id == id }?.credit ?: "© OpenStreetMap"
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

enum class PinKind { DEST, POI, FAV, SELECTED }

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
    onPinClick: ((Place) -> Unit)? = null,
    onLongPress: ((Double, Double) -> Unit)? = null,
    showScale: Boolean = interactive,
) {
    val ctx = LocalContext.current
    val st by Store.settings.collectAsState()
    val styleId = MapStyles.resolveId(st.mapStyle, dark)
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
                setAlignBottom(true); setUnitsOfMeasure(ScaleBarOverlay.UnitsOfMeasure.metric)
                setScaleBarOffset((16 * d).toInt(), (20 * d).toInt())
            })
        }
        handle.view.onResume()
        onDispose { handle.view.onPause(); handle.view.onDetach(); if (state.view === handle.view) state.view = null }
    }
    AndroidView(factory = { handle.view }, modifier = modifier, update = { mv ->
        mv.interactive = interactive
        if (handle.styleId != styleId) {
            handle.styleId = styleId
            mv.setTileSource(MapStyles.source(styleId))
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
                    })
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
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
    val st by Store.settings.collectAsState()
    var layers by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            RoundIconButton(Icons.Filled.Layers, size = size, desc = "Harita stili") { layers = true }
            DropdownMenu(expanded = layers, onDismissRequest = { layers = false }, containerColor = p.surface2) {
                MapStyles.styles.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(s.label, color = if (st.mapStyle == s.id) p.accent else p.text) },
                        leadingIcon = { Icon(if (st.mapStyle == s.id) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked, null, tint = p.accent) },
                        onClick = { Store.updateSettings { it.copy(mapStyle = s.id) }; layers = false },
                    )
                }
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
