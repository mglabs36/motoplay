package com.motoplay.app.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AColor
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.motoplay.app.data.Place
import com.motoplay.app.data.TripPoint
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay

/** Panel kartında sayfa kaydırmayı engellememesi için dokunmayı istenirse geçiren harita. */
class MotoMapView(ctx: Context) : MapView(ctx) {
    var interactive = true
    @SuppressLint("ClickableViewAccessibility")
    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = if (interactive) super.dispatchTouchEvent(ev) else false
}

class MapHandle(val view: MotoMapView) {
    val me = Marker(view).apply {
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        setInfoWindow(null)
    }
    val extra = ArrayList<Marker>()
    var route: Polyline? = null
    var fitted = false
    var lastFollow = 0L
    var iconColor = 0
    var markersKey: List<Place>? = null
    var routeKey: List<TripPoint>? = null
}

/**
 * OpenStreetMap haritası (API anahtarı gerekmez).
 * @param follow konumu otomatik takip et
 * @param heading harita sürüş yönüne dönsün mü
 */
@Composable
fun OsmMap(
    modifier: Modifier,
    lat: Double,
    lon: Double,
    dark: Boolean,
    accent: Color,
    interactive: Boolean,
    follow: Boolean = true,
    zoom: Double = 16.0,
    heading: Float? = null,
    markers: List<Place> = emptyList(),
    route: List<TripPoint>? = null,
    onMarkerClick: ((Place) -> Unit)? = null,
    fitRoute: Boolean = true,
) {
    val ctx = LocalContext.current
    val handle = remember {
        val mv = MotoMapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(zoom)
            isTilesScaledToDpi = true
            minZoomLevel = 4.0
        }
        MapHandle(mv)
    }
    DisposableEffect(Unit) {
        handle.view.onResume()
        onDispose { handle.view.onPause(); handle.view.onDetach() }
    }
    AndroidView(factory = { handle.view }, modifier = modifier, update = { mv ->
        mv.interactive = interactive
        mv.overlayManager.tilesOverlay.setColorFilter(if (dark) TilesOverlay.INVERT_COLORS else null)
        mv.overlayManager.tilesOverlay.setLoadingBackgroundColor(if (dark) AColor.BLACK else AColor.LTGRAY)

        // Konum işaretçisi
        val hasLoc = !lat.isNaN() && !lon.isNaN()
        if (hasLoc) {
            val gp = GeoPoint(lat, lon)
            handle.me.position = gp
            if (handle.iconColor != accent.toArgb() || handle.me.icon == null) {
                handle.iconColor = accent.toArgb()
                handle.me.icon = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accent.toArgb())
                    setStroke(6, AColor.WHITE)
                    setSize(44, 44)
                }
            }
            if (!mv.overlays.contains(handle.me)) mv.overlays.add(handle.me)
            if (follow) {
                val now = System.currentTimeMillis()
                if (now - handle.lastFollow > 800) { mv.controller.animateTo(gp); handle.lastFollow = now }
                if (heading != null) mv.mapOrientation = -heading
            }
        }

        // Ek işaretçiler (sadece liste değişince yeniden oluştur)
        if (handle.markersKey != markers) {
        handle.markersKey = markers
        handle.extra.forEach { mv.overlays.remove(it) }
        handle.extra.clear()
        markers.forEach { pl ->
            val m = Marker(mv).apply {
                position = GeoPoint(pl.lat, pl.lon)
                title = pl.name
                icon = androidx.core.content.ContextCompat.getDrawable(mv.context, com.motoplay.app.R.drawable.ic_map_pin)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                if (onMarkerClick != null) setOnMarkerClickListener { _, _ -> onMarkerClick(pl); true }
            }
            handle.extra.add(m); mv.overlays.add(m)
        }
        }

        // Rota (liste değişince yeniden çiz)
        if (handle.routeKey != route) {
            handle.routeKey = route
            handle.route?.let { mv.overlays.remove(it) }
            handle.route = null
            if (route != null && route.size > 1) {
                val line = Polyline(mv).apply {
                    setPoints(route.map { GeoPoint(it.lat, it.lon) })
                    outlinePaint.color = accent.toArgb()
                    outlinePaint.strokeWidth = 14f
                    outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                }
                handle.route = line
                mv.overlays.add(0, line)
                if (fitRoute && !handle.fitted) {
                    handle.fitted = true
                    val box = BoundingBox.fromGeoPoints(route.map { GeoPoint(it.lat, it.lon) })
                    mv.post { runCatching { mv.zoomToBoundingBox(box.increaseByScale(1.25f), false) } }
                }
            }
        }
        mv.invalidate()
    })
}
