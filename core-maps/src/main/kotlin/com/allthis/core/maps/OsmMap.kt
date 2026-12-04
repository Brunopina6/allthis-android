package com.allthis.core.maps

import android.content.Context
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.mobility.LatLon
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.io.File

data class MapMarker(val id: String, val position: LatLon, val title: String, val color: Color, val big: Boolean = false)
data class MapCircle(val center: LatLon, val radiusMeters: Int, val color: Color)

/**
 * NODE-MAP · Configuración de osmdroid conforme a la política de teselas de OpenStreetMap:
 * agente de usuario propio, caché local y atribución visible. Sin claves ni servicios de pago.
 */
object Maps {
    const val ATTRIBUTION = "© colaboradores de OpenStreetMap"
    @Volatile private var configured = false

    fun configure(context: Context) {
        if (configured) return
        val c = Configuration.getInstance()
        c.load(context, context.getSharedPreferences("allthis_osmdroid", Context.MODE_PRIVATE))
        c.userAgentValue = "AllThis/0.5 (Android; ${context.packageName})"
        c.osmdroidBasePath = File(context.cacheDir, "osmdroid")
        c.osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        c.tileFileSystemCacheMaxBytes = 60L * 1024 * 1024
        c.tileFileSystemCacheTrimBytes = 45L * 1024 * 1024
        configured = true
    }
}

private fun dot(color: Color, big: Boolean): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    val px = if (big) 54 else 40
    setSize(px, px)
    setColor(color.toArgb())
    setStroke(if (big) 7 else 5, android.graphics.Color.WHITE)
}

/**
 * Mapa de OpenStreetMap. [onTap] recibe el punto pulsado (selector de lugar); [onMarker] el id del marcador.
 * El mapa se recoloca solo cuando cambia [center] (no al refrescar marcadores).
 */
@Composable
fun OsmMap(
    center: LatLon,
    zoom: Double,
    markers: List<MapMarker>,
    modifier: Modifier = Modifier,
    circles: List<MapCircle> = emptyList(),
    me: LatLon? = null,
    onMarker: (String) -> Unit = {},
    onTap: ((LatLon) -> Unit)? = null,
    onCenterChanged: ((LatLon) -> Unit)? = null,
) {
    val context = LocalContext.current
    val tap = rememberUpdatedState(onTap)
    val markerTap = rememberUpdatedState(onMarker)
    val moved = rememberUpdatedState(onCenterChanged)
    val map = remember {
        Maps.configure(context.applicationContext)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 4.0; maxZoomLevel = 19.0
            isTilesScaledToDpi = true
            controller.setZoom(zoom)
            controller.setCenter(GeoPoint(center.lat, center.lon))
            addMapListener(object : org.osmdroid.events.MapListener {
                override fun onScroll(event: org.osmdroid.events.ScrollEvent?): Boolean { moved.value?.invoke(mapCenter.let { LatLon(it.latitude, it.longitude) }); return false }
                override fun onZoom(event: org.osmdroid.events.ZoomEvent?): Boolean = false
            })
        }
    }
    DisposableEffect(Unit) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    val lastCenter = remember { arrayOf(center) }
    Box(modifier) {
        AndroidView(factory = { map }, modifier = Modifier, update = { v ->
            if (lastCenter[0] != center) { lastCenter[0] = center; v.controller.animateTo(GeoPoint(center.lat, center.lon)) }
            v.overlays.clear()
            v.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint): Boolean { tap.value?.invoke(LatLon(p.latitude, p.longitude)); return tap.value != null }
                override fun longPressHelper(p: GeoPoint): Boolean = false
            }))
            circles.forEach { c ->
                v.overlays.add(Polygon(v).apply {
                    points = Polygon.pointsAsCircle(GeoPoint(c.center.lat, c.center.lon), c.radiusMeters.toDouble())
                    fillPaint.color = c.color.copy(alpha = 0.18f).toArgb()
                    outlinePaint.color = c.color.toArgb(); outlinePaint.strokeWidth = 4f
                    setOnClickListener { _, _, _ -> false }
                })
            }
            markers.forEach { m ->
                v.overlays.add(Marker(v).apply {
                    position = GeoPoint(m.position.lat, m.position.lon)
                    title = m.title
                    icon = dot(m.color, m.big)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    setInfoWindow(null)
                    setOnMarkerClickListener { _, _ -> markerTap.value(m.id); true }
                })
            }
            me?.let {
                v.overlays.add(Marker(v).apply {
                    position = GeoPoint(it.lat, it.lon); title = "Tú"
                    icon = dot(Color(0xFF3F86D6), true)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); setInfoWindow(null)
                })
            }
            v.invalidate()
        })
        Text(Maps.ATTRIBUTION, fontSize = 10.sp, color = AllThisColors.InkSoft,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

/** Centro de la península como vista inicial cuando aún no hay ubicación. */
val SPAIN_CENTER = LatLon(40.4168, -3.7038)
