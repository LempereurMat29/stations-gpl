package com.gplroute.app.data

/** Réglages du véhicule pour le calcul d'autonomie. */
data class FuelSettings(
    /** Contenance utile du réservoir GPL, en litres. */
    val tankL: Double,
    /** Consommation de GPL, en L/100 km. */
    val consoL100: Double,
    /** Niveau au départ, en % du réservoir. */
    val levelPct: Double,
    /** Marge de sécurité gardée en permanence, en km. */
    val reserveKm: Double = 30.0,
) {
    val fullRangeM: Double get() = if (consoL100 <= 0) 0.0 else tankL / consoL100 * 100_000.0
    val startRangeM: Double get() = fullRangeM * levelPct.coerceIn(0.0, 100.0) / 100.0
    fun litersForM(m: Double): Double = m / 100_000.0 * consoL100
}

data class FuelPlan(
    /** Stations où faire le plein, dans l'ordre du trajet. */
    val stops: List<StationOnRoute>,
    /** Autonomie restante à l'arrivée (m), null si l'arrivée n'est pas atteignable au GPL. */
    val arrivalRangeM: Double?,
    /** Si le GPL ne suffit pas : distance depuis le départ (m) à partir de laquelle il manque. */
    val shortfallFromM: Double?,
    /** Autonomie restante en arrivant à chaque station (m, négatif = hors de portée), par id. */
    val rangeAtStation: Map<String, Double>,
)

/**
 * Choisit les pleins à faire : à chaque fois, la station atteignable la plus lointaine
 * (moins d'arrêts), en gardant la réserve de sécurité. Code Kotlin pur, testé.
 */
object FuelPlanner {
    fun plan(routeLengthM: Double, stations: List<StationOnRoute>, s: FuelSettings): FuelPlan {
        val reserve = s.reserveKm * 1000
        val sorted = stations.sortedBy { it.distanceFromStartM }
        val stops = mutableListOf<StationOnRoute>()
        // (position sur le trajet, autonomie à cette position) après chaque plein, départ compris.
        val legs = mutableListOf(0.0 to s.startRangeM)
        var pos = 0.0
        var range = s.startRangeM
        var arrival: Double? = null
        var shortfall: Double? = null

        while (true) {
            if (routeLengthM - pos <= range - reserve) {
                arrival = range - (routeLengthM - pos)
                break
            }
            val best = sorted
                .filter { it.distanceFromStartM > pos + 1 && (it.distanceFromStartM - pos) + it.distanceToRouteM <= range - reserve }
                .maxByOrNull { it.distanceFromStartM }
            if (best == null) {
                shortfall = pos + (range - reserve).coerceAtLeast(0.0)
                break
            }
            stops += best
            pos = best.distanceFromStartM
            range = s.fullRangeM - best.distanceToRouteM // retour sur l'itinéraire après le plein
            legs += pos to range
        }

        val rangeAt = sorted.associate { st ->
            val (p, r) = legs.last { it.first < st.distanceFromStartM || it.first == 0.0 }
            st.station.id to (r - (st.distanceFromStartM - p) - st.distanceToRouteM)
        }
        return FuelPlan(stops, arrival, shortfall, rangeAt)
    }
}
