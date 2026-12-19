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
    /** Type de rupture de GPL (« temporaire », « definitive »), null si disponible. */
    val gplRupture: String? = null,
    /** Automate 24h/24 (paiement par carte). */
    val automate24: Boolean = false,
    /** Horaires d'ouverture, null si inconnus. */
    val hours: WeekHours? = null,
    /** Dernière mise à jour d'un autre carburant (ISO 8601) : montre que la station transmet ses prix. */
    val lastActivity: String? = null,
    /** Station d'autoroute. */
    val onHighway: Boolean = false,
)

data class StationOnRoute(
    val station: Station,
    val distanceToRouteM: Double,
    val distanceFromStartM: Double,
)
