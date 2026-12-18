package com.gplroute.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gplroute.app.data.Api
import com.gplroute.app.data.LocationHelper
import com.gplroute.app.data.Place
import com.gplroute.app.data.Route
import com.gplroute.app.data.StationFinder
import com.gplroute.app.data.StationOnRoute
import com.gplroute.app.data.StationRepository
import com.gplroute.app.geo.IndexedRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Un champ d'adresse avec ses suggestions. */
class PlaceField {
    var text by mutableStateOf("")
    var selected by mutableStateOf<Place?>(null)
    var suggestions by mutableStateOf<List<Place>>(emptyList())
    internal var job: Job? = null
}

enum class SortMode { ROUTE_ORDER, PRICE }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = StationRepository(app)

    val from = PlaceField()
    val to = PlaceField()

    var radiusKm by mutableStateOf(5f)
    var sortMode by mutableStateOf(SortMode.ROUTE_ORDER)

    var loading by mutableStateOf(false)
        private set
    var status by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var route by mutableStateOf<Route?>(null)
        private set
    private var found by mutableStateOf<List<StationOnRoute>>(emptyList())

    private var indexedRoute: IndexedRoute? = null
    private var lastStations: List<com.gplroute.app.data.Station> = emptyList()

    val results: List<StationOnRoute>
        get() = when (sortMode) {
            SortMode.ROUTE_ORDER -> found
            SortMode.PRICE -> found.sortedBy { it.station.gplPrice ?: Double.MAX_VALUE }
        }

    fun onTextChanged(field: PlaceField, text: String) {
        field.text = text
        field.selected = null
        field.job?.cancel()
        if (text.trim().length < 3) {
            field.suggestions = emptyList()
            return
        }
        field.job = viewModelScope.launch {
            delay(350)
            field.suggestions = runCatching { Api.geocode(text.trim()) }.getOrDefault(emptyList())
        }
    }

    fun select(field: PlaceField, place: Place) {
        field.job?.cancel()
        field.selected = place
        field.text = place.label
        field.suggestions = emptyList()
    }

    fun useMyPosition() {
        viewModelScope.launch {
            from.text = "Recherche de la position…"
            val pos = LocationHelper.current(getApplication())
            if (pos == null) {
                from.text = ""
                error = "Position introuvable. Vérifie que la localisation est activée."
            } else {
                select(from, Place("Ma position", pos))
            }
        }
    }

    fun swap() {
        val t = from.text; val s = from.selected
        from.text = to.text; from.selected = to.selected
        to.text = t; to.selected = s
        from.suggestions = emptyList(); to.suggestions = emptyList()
    }

    private suspend fun resolve(field: PlaceField, name: String): Place {
        field.selected?.let { return it }
        val q = field.text.trim()
        if (q.isEmpty()) throw IllegalStateException("Indique le point de $name.")
        val p = Api.geocode(q, 1).firstOrNull()
            ?: throw IllegalStateException("Adresse de $name introuvable : « $q »")
        select(field, p)
        return p
    }

    fun search() {
        if (loading) return
        viewModelScope.launch {
            loading = true
            error = null
            try {
                status = "Recherche des adresses…"
                val a = resolve(from, "départ")
                val b = resolve(to, "arrivée")
                status = "Calcul de l'itinéraire…"
                val r = Api.route(a.position, b.position)
                route = r
                indexedRoute = withContext(Dispatchers.Default) { IndexedRoute(r.points) }
                status = "Chargement des stations GPL…"
                val res = repo.load()
                lastStations = res.stations
                refilter()
                status = null
            } catch (e: Exception) {
                status = null
                error = e.message ?: e.toString()
            } finally {
                loading = false
            }
        }
    }

    /** Relance le filtrage quand on change le rayon, sans tout retélécharger. */
    fun refilter() {
        val ir = indexedRoute ?: return
        viewModelScope.launch {
            val r = radiusKm * 1000.0
            found = withContext(Dispatchers.Default) { StationFinder.alongRoute(ir, lastStations, r) }
        }
    }

    fun clearError() { error = null }
}
