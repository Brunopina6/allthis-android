package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.MapFrame
import com.allthis.ios.data.MapPin
import com.allthis.ios.data.PinTone
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.cValue
import platform.CoreLocation.CLLocationCoordinate2D
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKAnnotationView
import platform.MapKit.MKCircle
import platform.MapKit.MKCircleRenderer
import platform.MapKit.MKCoordinateRegion
import platform.MapKit.MKMapView
import platform.MapKit.MKMapViewDelegateProtocol
import platform.MapKit.MKMarkerAnnotationView
import platform.MapKit.MKOverlayProtocol
import platform.MapKit.MKOverlayRenderer
import platform.MapKit.MKPointAnnotation
import platform.MapKit.addOverlay
import platform.MapKit.overlays
import platform.MapKit.removeOverlays
import platform.UIKit.UIColor
import platform.darwin.NSObject

/** Pin de AllThis dentro de MapKit: recuerda su id y su color. */
private class PinAnnotation(val pinId: String, val tone: PinTone) : MKPointAnnotation()

private fun Color.ui(alpha: Float = this.alpha): UIColor =
    UIColor.colorWithRed(red.toDouble(), green.toDouble(), blue.toDouble(), alpha.toDouble())

@OptIn(ExperimentalForeignApi::class)
private fun coord(p: LatLon) = cValue<CLLocationCoordinate2D> { this.latitude = p.lat; this.longitude = p.lon }

/** Delegado del mapa: dibuja pines y círculos y avisa del pin tocado. Clase con instancia retenida (MKMapView.delegate es débil). */
@OptIn(ExperimentalForeignApi::class)
private class MapDelegate : NSObject(), MKMapViewDelegateProtocol {
    var onTap: (String) -> Unit = {}

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, viewForAnnotation: MKAnnotationProtocol): MKAnnotationView? {
        val a = viewForAnnotation as? PinAnnotation ?: return null
        val v = (mapView.dequeueReusableAnnotationViewWithIdentifier("pin") as? MKMarkerAnnotationView)
            ?: MKMarkerAnnotationView(annotation = a, reuseIdentifier = "pin")
        v.annotation = a
        v.markerTintColor = pinColor(a.tone).ui()
        v.glyphText = if (a.tone == PinTone.ME) "•" else null
        v.displayPriority = 1000f // siempre visibles: son pocos y el precio importa
        v.canShowCallout = false
        return v
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, didSelectAnnotationView: MKAnnotationView) {
        val a = didSelectAnnotationView.annotation as? PinAnnotation ?: return
        if (a.tone == PinTone.ME) { mapView.deselectAnnotation(a, false); return }
        onTap(a.pinId)
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, rendererForOverlay: MKOverlayProtocol): MKOverlayRenderer {
        val c = rendererForOverlay as? MKCircle ?: return MKOverlayRenderer(overlay = rendererForOverlay)
        return MKCircleRenderer(circle = c).apply {
            val color = pinColor(PinTone.PLACE)
            fillColor = color.ui(0.18f)
            strokeColor = color.ui()
            lineWidth = 2.0
        }
    }
}

/** Lo que el mapa necesita conservar entre recomposiciones. */
private class MapHolder {
    val delegate = MapDelegate()
    var pins: List<MapPin>? = null
    var me: LatLon? = null
    var frame: MapFrame? = null
    val annotations = mutableMapOf<String, PinAnnotation>()
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun AllThisMap(pins: List<MapPin>, frame: MapFrame?, selected: String?, onPinTap: (String) -> Unit, modifier: Modifier, me: LatLon?) {
    val holder = remember { MapHolder() }
    val tap = rememberUpdatedState(onPinTap)
    holder.delegate.onTap = { tap.value(it) }
    UIKitView(
        factory = {
            MKMapView().apply {
                delegate = holder.delegate
                showsCompass = true
                showsScale = true
                pitchEnabled = false
            }
        },
        modifier = modifier,
        update = { map ->
            if (holder.pins != pins || holder.me != me) {
                holder.pins = pins; holder.me = me
                map.removeAnnotations(map.annotations)
                map.removeOverlays(map.overlays)
                holder.annotations.clear()
                pins.forEach { p ->
                    val a = PinAnnotation(p.id, p.tone)
                    a.setCoordinate(coord(p.position))
                    // El título se lee bajo el pin: en las gasolineras, el precio.
                    a.setTitle(p.label.ifBlank { p.title })
                    a.setSubtitle(if (p.label.isNotBlank()) p.title else null)
                    holder.annotations[p.id] = a
                    map.addAnnotation(a)
                    p.radiusMeters?.let { r -> map.addOverlay(MKCircle.circleWithCenterCoordinate(coord(p.position), r.toDouble())) }
                }
                me?.let { m ->
                    val a = PinAnnotation("", PinTone.ME)
                    a.setCoordinate(coord(m)); a.setTitle("Tú")
                    map.addAnnotation(a)
                }
            }
            if (frame != null && frame != holder.frame) {
                val first = holder.frame == null
                holder.frame = frame
                val region = cValue<MKCoordinateRegion> {
                    this.center.latitude = frame.center.lat; this.center.longitude = frame.center.lon
                    this.span.latitudeDelta = frame.latSpan; this.span.longitudeDelta = frame.lonSpan
                }
                map.setRegion(map.regionThatFits(region), animated = !first)
            }
            val want = selected?.let { holder.annotations[it] }
            map.selectedAnnotations.filterIsInstance<PinAnnotation>().filter { it !== want }.forEach { map.deselectAnnotation(it, false) }
            if (want != null && map.selectedAnnotations.none { it === want }) map.selectAnnotation(want, true)
        },
        onRelease = { map -> map.delegate = null },
    )
}
