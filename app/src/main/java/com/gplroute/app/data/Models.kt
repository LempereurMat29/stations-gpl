package com.gplroute.app.data

import com.gplroute.app.geo.LatLon

data class Place(val label: String, val position: LatLon)

data class Route(
    val points: List<LatLon>,
    val distanceM: Double,
    val durationS: Double,
    /** Nom affiché : « Le plus rapide », « Sans péage »… */
    val label: String = "",
)

data class Station(
    val id: String,
    val address: String,
    val city: String,
    val postalCode: String,
    val position: LatLon,
    /** Prix du GPLc en €/L. */
    val gplPrice: Double?,
    /** Date de dernière mise à jour du prix (ISO 8601). */
    val gplUpdated: String?,
)

data class StationOnRoute(
    val station: Station,
    val distanceToRouteM: Double,
    val distanceFromStartM: Double,
)
