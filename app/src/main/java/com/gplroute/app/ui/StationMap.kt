package com.gplroute.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.gplroute.app.data.Route
import com.gplroute.app.data.StationOnRoute
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.util.Locale

/** Carte libre : point de départ et action « Actualiser cette zone » (nord, sud, est, ouest). */
class ExploreOptions(
    val center: com.gplroute.app.geo.LatLon,
    val zoom: Double,
    val onRefresh: (Double, Double, Double, Double) -> Unit,
)

/** Fonds de carte proposés. */
enum class MapStyle(val label: String) { IGN_PLAN("Plan IGN"), IGN_PHOTO("Photos"), OSM("OpenStreetMap") }

/** Tuiles IGN Géoplateforme (WMTS, gratuit et sans clé). */
private class IgnTileSource(name: String, private val layer: String, private val format: String, ext: String) :
    OnlineTileSourceBase(name, 0, 19, 256, ext, arrayOf("https://data.geopf.fr/wmts"), "© IGN") {
    override fun getTileURLString(index: Long): String =
        "${baseUrl}?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=$layer&STYLE=normal" +
            "&TILEMATRIXSET=PM&FORMAT=$format&TILEMATRIX=${MapTileIndex.getZoom(index)}" +
            "&TILEROW=${MapTileIndex.getY(index)}&TILECOL=${MapTileIndex.getX(index)}"
}

private val IGN_PLAN: ITileSource = IgnTileSource("IGNPlanV2", "GEOGRAPHICALGRIDSYSTEMS.PLANIGNV2", "image/png", ".png")
private val IGN_PHOTO: ITileSource = IgnTileSource("IGNOrtho", "ORTHOIMAGERY.ORTHOPHOTOS", "image/jpeg", ".jpg")

internal fun MapStyle.tilesForReport(): ITileSource = tiles()

private fun MapStyle.tiles(): ITileSource = when (this) {
    MapStyle.IGN_PLAN -> IGN_PLAN
    MapStyle.IGN_PHOTO -> IGN_PHOTO
    MapStyle.OSM -> TileSourceFactory.MAPNIK
}

private fun hasLocationPermission(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Carte avec le trajet, les stations (prix + nom) et la position GPS en direct. */
@Composable
fun StationMap(
    routes: List<Route>,
    selected: Int,
    stations: List<StationOnRoute>,
    names: Map<String, String>,
    style: MapStyle,
    onStyle: (MapStyle) -> Unit,
    fitKey: Int,
    onStationClick: (StationOnRoute) -> Unit,
    modifier: Modifier = Modifier,
    explore: ExploreOptions? = null,
) {
    val ctx = LocalContext.current
    val holder = remember { MapHolder(ctx) }

    DisposableEffect(Unit) {
        holder.map.onResume()
        onDispose {
            holder.myLocation.disableMyLocation()
            holder.map.onPause()
            holder.map.onDetach()
        }
    }

    Box(modifier.clipToBounds()) {
        AndroidView(
            modifier = Modifier.fillMaxSize().clipToBounds(),
            factory = { holder.map },
            update = { holder.update(routes, selected, stations, names, style, fitKey, onStationClick, explore) },
        )
        Row(
            Modifier.align(Alignment.TopCenter).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MapStyle.entries.forEach { s ->
                FilterChip(
                    selected = s == style,
                    onClick = { onStyle(s) },
                    label = { Text(s.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            }
        }
        if (explore != null) {
            androidx.compose.material3.Button(
                onClick = { holder.refresh(explore) },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 60.dp),
            ) { Text("🔄 Actualiser cette zone") }
        }
        if (stations.isNotEmpty()) PriceLegend(Modifier.align(Alignment.BottomStart).padding(12.dp))
        if (hasLocationPermission(ctx)) {
            // Me recentrer : ramène la carte sur ma position, une seule fois (pas de suivi continu).
            val iconColor = MaterialTheme.colorScheme.primary
            androidx.compose.material3.FloatingActionButton(
                onClick = {
                    val here = holder.myLocation.myLocation
                    if (here != null) {
                        if (holder.map.zoomLevelDouble < 13.0) holder.map.controller.setZoom(14.0)
                        holder.map.controller.animateTo(here)
                    } else {
                        android.widget.Toast.makeText(ctx, "Position pas encore trouvée", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                shape = androidx.compose.foundation.shape.CircleShape,
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).size(52.dp),
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(24.dp).semantics { contentDescription = "Me recentrer" }) {
                    val r = size.minDimension / 2
                    val st = androidx.compose.ui.graphics.drawscope.Stroke(width = r * 0.18f)
                    drawCircle(iconColor, radius = r * 0.62f, style = st)
                    drawCircle(iconColor, radius = r * 0.26f)
                    val cx = size.width / 2; val cy = size.height / 2
                    listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f).forEach { (dx, dy) ->
                        drawLine(iconColor, androidx.compose.ui.geometry.Offset(cx + dx * r * 0.62f, cy + dy * r * 0.62f),
                            androidx.compose.ui.geometry.Offset(cx + dx * r, cy + dy * r), strokeWidth = r * 0.18f)
                    }
                }
            }
        }
    }
}

private class MapHolder(ctx: Context) {
    val map = MapView(ctx).apply {
        outlineProvider = android.view.ViewOutlineProvider.BOUNDS
        clipToOutline = true
        setMultiTouchControls(true)
        zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
    }
    // Sans cap, osmdroid garde toujours le petit bonhomme (au lieu de la flèche de direction).
    val myLocation = MyLocationNewOverlay(object : GpsMyLocationProvider(ctx) {
        @Suppress("DEPRECATION")
        override fun onLocationChanged(location: android.location.Location) {
            location.removeBearing()
            super.onLocationChanged(location)
        }
    }, map)
    private var lastFit: Int? = null
    private var explored = false

    fun refresh(explore: ExploreOptions) {
        val b = map.boundingBox
        explore.onRefresh(b.latNorth, b.latSouth, b.lonEast, b.lonWest)
    }
    private var lastStyle: MapStyle? = null
    private val density = ctx.resources.displayMetrics.density

    fun update(
        routes: List<Route>, selected: Int, stations: List<StationOnRoute>, names: Map<String, String>,
        style: MapStyle, fitKey: Int, onStationClick: (StationOnRoute) -> Unit,
        explore: ExploreOptions? = null,
    ) {
        if (style != lastStyle) {
            map.setTileSource(style.tiles())
            lastStyle = style
        }
        map.overlays.clear()

        // Variantes en gris, puis l'itinéraire choisi en bleu par-dessus.
        routes.forEachIndexed { i, r ->
            if (i == selected) return@forEachIndexed
            map.overlays.add(Polyline(map).apply {
                setPoints(r.points.map { GeoPoint(it.lat, it.lon) })
                outlinePaint.color = Color.argb(170, 120, 120, 120)
                outlinePaint.strokeWidth = 8f
            })
        }
        routes.getOrNull(selected)?.let { r ->
            map.overlays.add(Polyline(map).apply {
                setPoints(r.points.map { GeoPoint(it.lat, it.lon) })
                outlinePaint.color = Color.rgb(25, 118, 210)
                outlinePaint.strokeWidth = 11f
            })
        }

        fun isStale(st: com.gplroute.app.data.Station) =
            com.gplroute.app.data.PriceAge.status(st.priceUpdated, st.lastActivity) == com.gplroute.app.data.PriceStatus.STALE
        val tiers = com.gplroute.app.data.PriceTiers.of(stations.map { it.station }.filter { !isStale(it) }.mapNotNull { it.price })
        stations.forEach { s ->
            val st = s.station
            val name = names[st.id]
            val price = st.price?.let { "%.3f €".format(Locale.FRANCE, it) } ?: "prix ?"
            map.overlays.add(Marker(map).apply {
                position = GeoPoint(st.position.lat, st.position.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                val stale = isStale(st)
                icon = labelIcon(name ?: st.city, price, if (stale) null else st.price?.let { tiers.tier(it) })
                title = "${name ?: "Station"} : $price"
                setOnMarkerClickListener { _, _ -> onStationClick(s); true }
                snippet = "${st.address}, ${st.postalCode} ${st.city}<br>km %.0f du trajet".format(s.distanceFromStartM / 1000)
            })
        }

        if (hasLocationPermission(map.context)) {
            myLocation.enableMyLocation()
            map.overlays.add(myLocation)
        }
        map.invalidate()

        // Carte libre : centrage une seule fois, puis chargement automatique de la zone visible.
        if (explore != null) {
            if (!explored) {
                explored = true
                map.controller.setZoom(explore.zoom)
                map.controller.setCenter(GeoPoint(explore.center.lat, explore.center.lon))
                if (explore.zoom >= 9) map.postDelayed({ refresh(explore) }, 300)
            }
            return
        }
        // Recadrage seulement après une nouvelle recherche (pas à chaque changement de fond).
        if (fitKey != lastFit) {
            lastFit = fitKey
            val all = routes.flatMap { r -> r.points.map { GeoPoint(it.lat, it.lon) } }
                .ifEmpty { stations.map { GeoPoint(it.station.position.lat, it.station.position.lon) } }
            if (all.size >= 2) {
                val box = BoundingBox.fromGeoPoints(all)
                map.post { map.zoomToBoundingBox(box.increaseByScale(1.15f), false) }
            }
        }
    }

    /** Étiquette avec le nom et le prix, colorée selon le niveau de prix (gris : prix ancien ou inconnu). */
    private fun labelIcon(name: String, price: String, tier: com.gplroute.app.data.PriceTier?): BitmapDrawable {
        val d = density
        val title = if (name.length > 18) name.take(17) + "…" else name
        val textColor = if (tier == com.gplroute.app.data.PriceTier.MEDIUM) Color.rgb(26, 18, 6) else Color.WHITE
        val pName = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textColor; textSize = 11 * d }
        val pPrice = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor; textSize = 15 * d; typeface = Typeface.DEFAULT_BOLD
        }
        val pad = 6 * d
        val arrow = 7 * d
        val w = maxOf(pName.measureText(title), pPrice.measureText(price)) + 2 * pad
        val h = pName.textSize + pPrice.textSize + 2 * pad + 2 * d
        val bmp = Bitmap.createBitmap(w.toInt() + 1, (h + arrow).toInt() + 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (tier) {
                com.gplroute.app.data.PriceTier.CHEAP -> Color.rgb(19, 138, 74)
                com.gplroute.app.data.PriceTier.MEDIUM -> Color.rgb(240, 138, 0)
                com.gplroute.app.data.PriceTier.EXPENSIVE -> Color.rgb(198, 40, 40)
                null -> Color.rgb(130, 130, 130)
            }
        }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.5f * d
        }
        val rect = RectF(d, d, w - d, h)
        c.drawRoundRect(rect, 9 * d, 9 * d, bg)
        c.drawRoundRect(rect, 9 * d, 9 * d, border)
        val path = Path().apply {
            moveTo(w / 2 - arrow, h - d); lineTo(w / 2, h + arrow); lineTo(w / 2 + arrow, h - d); close()
        }
        c.drawPath(path, bg)
        c.drawText(title, (w - pName.measureText(title)) / 2, pad + pName.textSize - 2 * d, pName)
        c.drawText(price, (w - pPrice.measureText(price)) / 2, pad + pName.textSize + pPrice.textSize, pPrice)
        return BitmapDrawable(map.resources, bmp)
    }
}

/** Légende des couleurs de prix sur la carte. */
@Composable
private fun PriceLegend(modifier: Modifier) {
    androidx.compose.material3.Surface(
        modifier = modifier,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            listOf(
                androidx.compose.ui.graphics.Color(0xFF138A4A) to "Moins cher",
                androidx.compose.ui.graphics.Color(0xFFF08A00) to "Moyen",
                androidx.compose.ui.graphics.Color(0xFFC62828) to "Plus cher",
            ).forEachIndexed { i, (c, t) ->
                if (i > 0) androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
                androidx.compose.foundation.layout.Box(
                    Modifier.size(10.dp).background(c, androidx.compose.foundation.shape.CircleShape)
                )
                Text(t, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
