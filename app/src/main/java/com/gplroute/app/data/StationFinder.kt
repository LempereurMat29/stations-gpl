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
