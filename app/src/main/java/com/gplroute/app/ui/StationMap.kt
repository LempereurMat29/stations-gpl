package com.gplroute.app.ui

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
fun StationMap(route: Route, stations: List<StationOnRoute>, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
            }
        },
        update = { map ->
            map.overlays.clear()
            val pts = route.points.map { GeoPoint(it.lat, it.lon) }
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
            if (pts.size >= 2) {
                val box = BoundingBox.fromGeoPoints(pts)
                map.post { map.zoomToBoundingBox(box.increaseByScale(1.15f), false) }
            }
        },
    )
}
