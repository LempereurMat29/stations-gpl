package com.gplroute.app.ui

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import com.gplroute.app.data.Route
import com.gplroute.app.data.StationOnRoute
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

/** Carte OpenStreetMap avec le trajet et les stations trouvées. */
@Composable
fun StationMap(routes: List<Route>, selected: Int, stations: List<StationOnRoute>, modifier: Modifier = Modifier) {
    AndroidView(
        // clipToBounds : sinon la carte osmdroid se dessine par-dessus les onglets et le reste de l'écran.
        modifier = modifier.clipToBounds(),
        factory = { ctx ->
            MapView(ctx).apply {
                outlineProvider = android.view.ViewOutlineProvider.BOUNDS
                clipToOutline = true
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
            }
        },
        update = { map ->
            map.overlays.clear()
            // Variantes en gris d'abord, puis l'itinéraire choisi en bleu par-dessus.
            routes.forEachIndexed { i, r ->
                if (i == selected) return@forEachIndexed
                map.overlays.add(Polyline(map).apply {
                    setPoints(r.points.map { GeoPoint(it.lat, it.lon) })
                    outlinePaint.color = Color.argb(160, 130, 130, 130)
                    outlinePaint.strokeWidth = 8f
                })
            }
            val pts = routes.getOrNull(selected)?.points.orEmpty().map { GeoPoint(it.lat, it.lon) }
            map.overlays.add(Polyline(map).apply {
                setPoints(pts)
                outlinePaint.color = Color.rgb(25, 118, 210)
                outlinePaint.strokeWidth = 10f
            })
            stations.forEach { s ->
                map.overlays.add(Marker(map).apply {
                    position = GeoPoint(s.station.position.lat, s.station.position.lon)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    title = s.station.gplPrice?.let { "GPL %.3f €/L".format(it) } ?: "GPL"
                    snippet = "${s.station.address}, ${s.station.city}<br>km %.0f".format(s.distanceFromStartM / 1000)
                })
            }
            map.invalidate()
            val all = routes.flatMap { r -> r.points.map { GeoPoint(it.lat, it.lon) } }
            if (all.size >= 2) {
                val box = BoundingBox.fromGeoPoints(all)
                map.post { map.zoomToBoundingBox(box.increaseByScale(1.15f), false) }
            }
        },
    )
}
