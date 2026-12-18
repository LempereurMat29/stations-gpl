package com.gplroute.app.data

import com.gplroute.app.geo.IndexedRoute

object StationFinder {
    /** Stations à moins de [radiusM] du tracé, dans l'ordre où on les croise. */
    fun alongRoute(route: IndexedRoute, stations: List<Station>, radiusM: Double): List<StationOnRoute> =
        stations.mapNotNull { s ->
            route.match(s.position, radiusM)?.let { m ->
                StationOnRoute(s, m.distanceToRouteM, m.distanceAlongRouteM)
            }
        }.sortedBy { it.distanceFromStartM }
}

object RouteDedup {
    /**
     * Vrai si [b] suit quasiment le même tracé que [a] :
     * au moins 90 % de ses points (échantillonnés) à moins de 300 m de [a].
     */
    fun isSameRoute(a: IndexedRoute, b: Route): Boolean {
        val pts = b.points
        if (pts.isEmpty()) return true
        val step = maxOf(1, pts.size / 60)
        val sample = pts.indices.step(step).map { pts[it] }
        val close = sample.count { a.match(it, 300.0) != null }
        return close >= 0.9 * sample.size
    }

    /** Garde les itinéraires dans l'ordre, sans les doublons. */
    fun distinct(routes: List<Route>, max: Int = 5): List<Route> {
        val kept = mutableListOf<Pair<Route, IndexedRoute>>()
        for (r in routes) {
            if (kept.size >= max) break
            if (kept.none { (_, ir) -> isSameRoute(ir, r) }) kept += r to IndexedRoute(r.points)
        }
        return kept.map { it.first }
    }
}
