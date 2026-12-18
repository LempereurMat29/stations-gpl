package com.gplroute.app.geo

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double)

/** Position d'un point par rapport à un itinéraire. */
data class RouteMatch(
    /** Distance à vol d'oiseau entre le point et le tracé, en mètres. */
    val distanceToRouteM: Double,
    /** Distance parcourue depuis le départ jusqu'au point du tracé le plus proche, en mètres. */
    val distanceAlongRouteM: Double,
)

/**
 * Itinéraire prétraité pour retrouver vite les points proches du tracé.
 * Code Kotlin pur (sans Android), testé dans src/test.
 */
class IndexedRoute(points: List<LatLon>) {
    private val lats = DoubleArray(points.size) { points[it].lat }
    private val lons = DoubleArray(points.size) { points[it].lon }

    /** Distance cumulée depuis le départ à chaque point, en mètres. */
    val cumulative: DoubleArray = DoubleArray(points.size).also { c ->
        for (i in 1 until points.size) c[i] = c[i - 1] + haversine(points[i - 1], points[i])
    }
    val lengthM: Double get() = if (cumulative.isEmpty()) 0.0 else cumulative.last()

    private val minLat = lats.minOrNull() ?: 0.0
    private val maxLat = lats.maxOrNull() ?: 0.0
    private val minLon = lons.minOrNull() ?: 0.0
    private val maxLon = lons.maxOrNull() ?: 0.0

    /** Renvoie null si le point est à plus de [maxDistanceM] du tracé. */
    fun match(p: LatLon, maxDistanceM: Double = Double.MAX_VALUE): RouteMatch? {
        if (lats.isEmpty()) return null
        val cosLat = cos(p.lat * DEG)
        val k = EARTH_RADIUS_M * DEG

        // Filtre rapide : hors de l'emprise du trajet élargie du rayon.
        if (maxDistanceM < Double.MAX_VALUE) {
            val dLat = maxDistanceM / k
            val dLon = maxDistanceM / (k * cosLat.coerceAtLeast(0.01))
            if (p.lat < minLat - dLat || p.lat > maxLat + dLat ||
                p.lon < minLon - dLon || p.lon > maxLon + dLon
            ) return null
        }

        if (lats.size == 1) {
            val d = haversine(p, LatLon(lats[0], lons[0]))
            return if (d <= maxDistanceM) RouteMatch(d, 0.0) else null
        }

        var best2 = Double.MAX_VALUE
        var bestAlong = 0.0
        for (i in 0 until lats.size - 1) {
            // Projection plane locale centrée sur p (précise à quelques mètres près à ces distances).
            val ax = (lons[i] - p.lon) * cosLat * k
            val ay = (lats[i] - p.lat) * k
            val bx = (lons[i + 1] - p.lon) * cosLat * k
            val by = (lats[i + 1] - p.lat) * k
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val cx = ax + t * dx
            val cy = ay + t * dy
            val d2 = cx * cx + cy * cy
            if (d2 < best2) {
                best2 = d2
                bestAlong = cumulative[i] + t * (cumulative[i + 1] - cumulative[i])
            }
        }
        val d = sqrt(best2)
        return if (d <= maxDistanceM) RouteMatch(d, bestAlong) else null
    }

    companion object {
        const val EARTH_RADIUS_M = 6_371_000.0
        private const val DEG = PI / 180.0

        fun haversine(a: LatLon, b: LatLon): Double {
            val dLat = (b.lat - a.lat) * DEG
            val dLon = (b.lon - a.lon) * DEG
            val h = sin(dLat / 2).let { it * it } +
                cos(a.lat * DEG) * cos(b.lat * DEG) * sin(dLon / 2).let { it * it }
            return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
        }
    }
}
