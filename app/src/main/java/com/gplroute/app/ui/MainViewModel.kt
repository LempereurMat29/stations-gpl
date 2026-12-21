package com.gplroute.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.viewModelScope
import com.gplroute.app.data.Api
import com.gplroute.app.data.Favorite
import com.gplroute.app.data.Fuel
import com.gplroute.app.data.SavedPlace
import com.gplroute.app.data.SavedPlacesStore
import com.gplroute.app.data.FuelPlan
import com.gplroute.app.data.FuelPlanner
import com.gplroute.app.data.FuelSettings
import com.gplroute.app.data.FavoritesStore
import java.time.LocalDateTime
import com.gplroute.app.data.LocationHelper
import com.gplroute.app.data.Place
import com.gplroute.app.data.Route
import com.gplroute.app.data.RouteDedup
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

    /** Nouvelle version disponible sur GitHub (vérifiée au démarrage), ou null. */
    var update by mutableStateOf<com.gplroute.app.data.UpdateInfo?>(null)
        private set
    fun dismissUpdate() { update = null }

    init {
        viewModelScope.launch {
            update = com.gplroute.app.data.UpdateChecker.check(com.gplroute.app.BuildConfig.VERSION_CODE)
        }
    }
    private val favStore = FavoritesStore(app)

    // --- Autonomie (réglages gardés dans les préférences) ---
    private val prefs = app.getSharedPreferences("vehicule", android.content.Context.MODE_PRIVATE)
    var fuelEnabled by mutableStateOf(prefs.getBoolean("actif", false))
        private set
    var tankText by mutableStateOf(prefs.getString("reservoir", "40") ?: "40")
        private set
    var consoText by mutableStateOf(prefs.getString("conso", "9") ?: "9")
        private set
    var levelPct by mutableStateOf(prefs.getFloat("niveau", 50f))
        private set

    fun enableFuel(v: Boolean) { fuelEnabled = v; prefs.edit().putBoolean("actif", v).apply() }
    fun setTank(v: String) { tankText = v; prefs.edit().putString("reservoir", v).apply() }
    fun setConso(v: String) { consoText = v; prefs.edit().putString("conso", v).apply() }
    fun setLevel(v: Float) { levelPct = v; prefs.edit().putFloat("niveau", v).apply() }

    val fuelSettings: FuelSettings?
        get() {
            if (!fuelEnabled) return null
            val tank = tankText.replace(',', '.').toDoubleOrNull() ?: return null
            val conso = consoText.replace(',', '.').toDoubleOrNull() ?: return null
            if (tank <= 0 || conso <= 0) return null
            return FuelSettings(tank, conso, levelPct.toDouble())
        }

    /** Plan des pleins sur l'itinéraire choisi (stations fermées à l'heure de passage exclues). */
    val fuelPlan: FuelPlan?
        get() {
            val fs = fuelSettings ?: return null
            if (aroundMe) return null
            val len = indexedRoutes.getOrNull(selectedRoute)?.lengthM ?: return null
            val usable = found.filter { s ->
                s.station.automate24 || s.station.hours?.isOpenAt(passageTime(s)) != false
            }
            return FuelPlanner.plan(len, usable, fs)
        }

    // --- Lieux enregistrés ---
    private val placesStore = SavedPlacesStore(app)
    var savedPlaces by mutableStateOf(placesStore.load())
        private set

    /** Enregistre (ou remplace, si le nom existe déjà) un lieu. */
    fun savePlace(name: String, place: Place) {
        val n = name.trim().ifEmpty { return }
        savedPlaces = savedPlaces.filterNot { it.name.equals(n, ignoreCase = true) } + SavedPlace(n, place)
        placesStore.save(savedPlaces)
    }

    fun deletePlace(sp: SavedPlace) {
        savedPlaces = savedPlaces - sp
        placesStore.save(savedPlaces)
    }

    // --- Prix vus par l'utilisateur (« J'ai vu ce prix ») ---
    private val seenPrefs = app.getSharedPreferences("prix_vus", android.content.Context.MODE_PRIVATE)
    /** id station -> (prix vu, date ISO) */
    var seenPrices by mutableStateOf(loadSeen())
        private set

    private fun loadSeen(): Map<String, Pair<Double, String>> = seenPrefs.all.mapNotNull { (k, v) ->
        val parts = (v as? String)?.split('|') ?: return@mapNotNull null
        val price = parts.getOrNull(0)?.toDoubleOrNull() ?: return@mapNotNull null
        k to (price to (parts.getOrNull(1) ?: return@mapNotNull null))
    }.toMap()

    fun confirmPrice(st: com.gplroute.app.data.Station) {
        val price = st.price ?: return
        val now = LocalDateTime.now().withNano(0).toString()
        seenPrefs.edit().putString(st.id, "$price|$now").apply()
        seenPrices = seenPrices + (st.id to (price to now))
    }

    /** Date à laquelle l'utilisateur a vu ce prix, si c'est toujours le même prix. */
    fun seenDate(st: com.gplroute.app.data.Station): String? =
        seenPrices[st.id]?.takeIf { (p, _) -> st.price != null && kotlin.math.abs(p - st.price) < 0.0005 }?.second

    // --- Signalement de position ---
    /** Station dont on corrige la position (ouvre l'écran de choix), ou null. */
    var reporting by mutableStateOf<StationOnRoute?>(null)
        private set
    fun startReport(s: StationOnRoute) { reporting = s }
    fun cancelReport() { reporting = null }

    /** Applique la correction tout de suite ici, et renvoie le lien de l'issue GitHub à ouvrir. */
    fun reportPosition(p: com.gplroute.app.geo.LatLon): String? {
        val s = reporting ?: return null
        reporting = null
        com.gplroute.app.data.PositionCorrections.saveLocal(getApplication(), s.station.id, p)
        fun fix(list: List<StationOnRoute>) = list.map {
            if (it.station.id == s.station.id) it.copy(station = it.station.copy(position = p)) else it
        }
        lastStations = lastStations.map { if (it.id == s.station.id) it.copy(position = p) else it }
        exploreStations = fix(exploreStations)
        foundPerRoute = foundPerRoute.map(::fix)
        refilter() // recalcule les distances au trajet avec la nouvelle position
        return com.gplroute.app.data.PositionCorrections.issueUrl(s.station, stationNames[s.station.id], p)
    }

    /** Trajets favoris. */
    var favorites by mutableStateOf(favStore.load())
        private set

    /** Mode « en route » : suit la position GPS et masque les stations déjà passées. */
    var tripActive by mutableStateOf(false)
        private set
    /** Distance parcourue sur l'itinéraire choisi (null : position inconnue ou hors trajet). */
    var currentAlongM by mutableStateOf<Double?>(null)
        private set
    var offRoute by mutableStateOf(false)
        private set
    private var tripJob: Job? = null
    private var searchTime: LocalDateTime = LocalDateTime.now()

    /** Mode « autour de moi » : stations proches de la position, sans itinéraire. */
    var aroundMe by mutableStateOf(false)
        private set
    private var aroundList by mutableStateOf<List<StationOnRoute>>(emptyList())
    private val aroundRadiusM = 50_000.0

    /** Stations en rupture de GPL masquées sur l'itinéraire choisi. */
    var hiddenRuptures by mutableStateOf(0)
        private set

    val from = PlaceField()
    val to = PlaceField()
    /** Étape facultative pour imposer un passage. */
    val via = PlaceField()

    var mapStyle by mutableStateOf(MapStyle.IGN_PLAN)

    /** Carburant recherché (GPL par défaut), mémorisé. */
    private val fuelPrefs = app.getSharedPreferences("carburant", android.content.Context.MODE_PRIVATE)
    var fuel by mutableStateOf(
        runCatching { Fuel.valueOf(fuelPrefs.getString("choix", Fuel.GPL.name)!!) }.getOrDefault(Fuel.GPL)
    )
        private set

    /** Change de carburant et relance la recherche en cours, s'il y en a une. */
    fun changeFuel(f: Fuel) {
        if (f == fuel) return
        fuel = f
        fuelPrefs.edit().putString("choix", f.name).apply()
        if (loading) return
        if (routes.isEmpty()) { lastBox?.let { exploreArea(it[0], it[1], it[2], it[3]) }; return }
        if (aroundMe) { searchAroundMe(); return }
        viewModelScope.launch {
            loading = true
            error = null
            try {
                status = "Chargement des stations ${f.label}…"
                lastStations = repo.load(f).stations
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

    /** Nom / enseigne des stations (id -> nom), complété au fur et à mesure via OpenStreetMap. */
    var stationNames by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    /** Identifiant Wikidata de l'enseigne de chaque station, et logos déjà chargés. */
    private var stationBrands = mapOf<String, String>()
    var brandLogos by mutableStateOf<Map<String, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap())
        private set
    private val logos = com.gplroute.app.data.BrandLogos(app)
    private val logosTried = mutableSetOf<String>()

    fun logoFor(stationId: String) = stationBrands[stationId]?.let { brandLogos[it] }
    private val namesTried = mutableSetOf<String>()

    var radiusKm by mutableStateOf(5f)
    var sortMode by mutableStateOf(SortMode.ROUTE_ORDER)

    var loading by mutableStateOf(false)
        private set
    var status by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Itinéraires proposés ; [selectedRoute] est l'indice de celui choisi. */
    var routes by mutableStateOf<List<Route>>(emptyList())
        private set
    var selectedRoute by mutableStateOf(0)
        private set
    /** Incrémenté à chaque recherche réussie (sert à replier le formulaire, même si l'itinéraire est identique). */
    var searchCount by mutableStateOf(0)
        private set
    /** Calculateur utilisé, affiché pour faciliter le diagnostic. */
    var routingSource by mutableStateOf("")
        private set
    val route: Route? get() = routes.getOrNull(selectedRoute)

    /** Stations trouvées pour chaque itinéraire. */
    var foundPerRoute by mutableStateOf<List<List<StationOnRoute>>>(emptyList())
        private set
    private val found: List<StationOnRoute> get() = foundPerRoute.getOrNull(selectedRoute).orEmpty()

    private var indexedRoutes: List<IndexedRoute> = emptyList()
    private var lastStations: List<com.gplroute.app.data.Station> = emptyList()

    val results: List<StationOnRoute>
        get() {
            if (aroundMe) return when (sortMode) {
                SortMode.ROUTE_ORDER -> aroundList
                SortMode.PRICE -> aroundList.sortedBy { it.station.price ?: Double.MAX_VALUE }
            }
            val cur = currentAlongM
            val ahead = if (tripActive && cur != null) found.filter { it.distanceFromStartM >= cur - 300 } else found
            return when (sortMode) {
                SortMode.ROUTE_ORDER -> ahead
                SortMode.PRICE -> ahead.sortedBy { it.station.price ?: Double.MAX_VALUE }
            }
        }

    /** Heure estimée de passage à la station (selon la durée de l'itinéraire). */
    fun passageTime(s: StationOnRoute): LocalDateTime {
        // Autour de moi : distance à vol d'oiseau x 1,3, à 60 km/h de moyenne.
        if (aroundMe) return LocalDateTime.now().plusSeconds((s.distanceFromStartM * 1.3 / (60_000.0 / 3600)).toLong())
        val r = route ?: return LocalDateTime.now()
        val len = r.points.let { indexedRoutes.getOrNull(selectedRoute)?.lengthM } ?: r.distanceM
        if (len <= 0) return LocalDateTime.now()
        val cur = currentAlongM
        return if (tripActive && cur != null) {
            LocalDateTime.now().plusSeconds(((s.distanceFromStartM - cur).coerceAtLeast(0.0) / len * r.durationS).toLong())
        } else {
            searchTime.plusSeconds((s.distanceFromStartM / len * r.durationS).toLong())
        }
    }

    /** Distance restante jusqu'à la station en mode « en route », sinon null. */
    fun remainingM(s: StationOnRoute): Double? =
        currentAlongM?.takeIf { tripActive }?.let { s.distanceFromStartM - it }

    /** Destination finale (pour la navigation « station puis destination »). */
    val destination: Place? get() = if (aroundMe) null else to.selected

    fun searchAroundMe() {
        if (loading) return
        viewModelScope.launch {
            loading = true
            error = null
            try {
                status = "Recherche de ta position…"
                val pos = LocationHelper.current(getApplication())
                    ?: throw IllegalStateException("Position introuvable. Vérifie que la localisation est activée.")
                status = "Chargement des stations ${fuel.label}…"
                val res = repo.load(fuel)
                lastStations = res.stations
                val (ok, ruptures) = res.stations.partition { it.rupture == null }
                fun near(list: List<com.gplroute.app.data.Station>) = list.mapNotNull { st ->
                    val d = IndexedRoute.haversine(pos, st.position)
                    if (d <= aroundRadiusM) StationOnRoute(st, d, d) else null
                }.sortedBy { it.distanceFromStartM }
                val found = withContext(Dispatchers.Default) { near(ok).take(40) }
                hiddenRuptures = withContext(Dispatchers.Default) { near(ruptures).size }
                stopTrip()
                routes = emptyList()
                indexedRoutes = emptyList()
                foundPerRoute = emptyList()
                aroundList = found
                aroundMe = true
                searchCount++
                status = null
                loadNames(found)
            } catch (e: Exception) {
                status = null
                error = e.message ?: e.toString()
            } finally {
                loading = false
            }
        }
    }

    fun startTrip() {
        if (tripActive) return
        tripActive = true
        tripJob = viewModelScope.launch {
            LocationHelper.updates(getApplication()).collect { pos ->
                val ir = indexedRoutes.getOrNull(selectedRoute) ?: return@collect
                val m = withContext(Dispatchers.Default) { ir.match(pos, 3_000.0) }
                offRoute = m == null
                if (m != null) currentAlongM = m.distanceAlongRouteM
            }
        }
    }

    fun stopTrip() {
        tripJob?.cancel()
        tripActive = false
        currentAlongM = null
        offRoute = false
    }

    // --- Favoris ---
    fun currentFavorite(): Favorite? {
        val a = from.selected ?: return null
        val b = to.selected ?: return null
        return Favorite(a, via.selected?.takeIf { via.text.isNotBlank() }, b)
    }

    fun isFavorite(): Boolean = currentFavorite()?.let { f -> favorites.any { it.label == f.label } } ?: false

    fun toggleFavorite() {
        val f = currentFavorite() ?: return
        favorites = if (favorites.any { it.label == f.label }) favorites.filterNot { it.label == f.label } else favorites + f
        favStore.save(favorites)
    }

    fun removeFavorite(f: Favorite) {
        favorites = favorites - f
        favStore.save(favorites)
    }

    /** Lance un trajet favori ; [reversed] : dans l'autre sens (arrivée -> départ). */
    fun applyFavorite(f: Favorite, reversed: Boolean = false) {
        select(from, if (reversed) f.to else f.from)
        if (f.via != null) select(via, f.via) else clearVia()
        select(to, if (reversed) f.from else f.to)
        search()
    }

    // --- Carte libre (sans itinéraire) ---
    /** Centre initial de la carte libre (ta position, sinon le centre de la France), et son zoom. */
    var exploreStart by mutableStateOf<Pair<com.gplroute.app.geo.LatLon, Double>?>(null)
        private set
    var exploreStations by mutableStateOf<List<StationOnRoute>>(emptyList())
        private set
    private var lastBox: DoubleArray? = null
    /** Vrai si la carte libre est partie de ta position (distances « de toi »), sinon distances du centre de la zone. */
    var exploreFromMe by mutableStateOf(false)
        private set

    fun initExplore() {
        if (exploreStart != null) return
        viewModelScope.launch {
            val pos = runCatching { LocationHelper.current(getApplication()) }.getOrNull()
            exploreFromMe = pos != null
            exploreStart = if (pos != null) pos to 13.0 else com.gplroute.app.geo.LatLon(46.6, 2.4) to 6.0
        }
    }

    /** Charge les stations du carburant choisi visibles dans la zone (nord, sud, est, ouest). */
    fun exploreArea(north: Double, south: Double, east: Double, west: Double) {
        lastBox = doubleArrayOf(north, south, east, west)
        viewModelScope.launch {
            loading = true
            error = null
            try {
                status = "Chargement des stations ${fuel.label}…"
                val all = repo.load(fuel).stations
                lastStations = all
                val center = exploreStart?.first?.takeIf { exploreFromMe }
                    ?: com.gplroute.app.geo.LatLon((north + south) / 2, (east + west) / 2)
                val inBox = withContext(Dispatchers.Default) {
                    all.filter {
                        it.rupture == null && it.position.lat in south..north && it.position.lon in west..east
                    }.map {
                        val d = IndexedRoute.haversine(center, it.position)
                        StationOnRoute(it, d, d)
                    }.sortedBy { it.distanceFromStartM }.take(150)
                }
                exploreStations = inBox
                status = if (inBox.isEmpty()) "Aucune station ${fuel.label} dans cette zone" else null
                loadNames(inBox)
            } catch (e: Exception) {
                status = null
                error = e.message ?: e.toString()
            } finally {
                loading = false
            }
        }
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
                val v = if (via.text.isBlank()) null else resolve(via, "l'étape")
                val wps = listOfNotNull(a.position, v?.position, b.position)
                status = "Calcul des itinéraires…"
                val mainLabel = if (v != null) "Par ${v.label.substringBefore(',')}" else "Le plus rapide"
                fun name(list: List<Route>, first: String) =
                    list.mapIndexed { i, r -> r.copy(label = if (i == 0) first else "Variante $i") }

                // 1) Valhalla : itinéraire + variantes, puis versions évitant péages / autoroutes.
                // 2) Si Valhalla ne répond pas : OSRM en secours.
                val main = runCatching { name(Api.valhallaRoutes(wps), mainLabel) }.getOrNull()
                val all = if (main != null && main.isNotEmpty()) {
                    val noToll = runCatching { Api.valhallaRoutes(wps, avoidTolls = true).take(1) }
                        .getOrDefault(emptyList()).map { it.copy(label = "Évite les péages") }
                    val noHighway = runCatching { Api.valhallaRoutes(wps, avoidHighways = true).take(1) }
                        .getOrDefault(emptyList()).map { it.copy(label = "Évite les autoroutes") }
                    routingSource = "Valhalla"
                    main + noToll + noHighway
                } else {
                    routingSource = "OSRM (Valhalla indisponible)"
                    val osrm = name(Api.routes(wps), mainLabel)
                    val extra = listOf("toll" to "Évite les péages", "motorway" to "Évite les autoroutes").flatMap { (ex, label) ->
                        runCatching { Api.routes(wps, ex).take(1).map { it.copy(label = label) } }.getOrDefault(emptyList())
                    }
                    osrm + extra
                }
                val rs = withContext(Dispatchers.Default) { RouteDedup.distinct(all) }
                if (rs.isEmpty()) throw IllegalStateException("Aucun itinéraire trouvé.")
                indexedRoutes = withContext(Dispatchers.Default) { rs.map { IndexedRoute(it.points) } }
                foundPerRoute = emptyList()
                stopTrip()
                searchTime = LocalDateTime.now()
                selectedRoute = 0
                aroundMe = false
                routes = rs
                searchCount++
                status = "Chargement des stations ${fuel.label}…"
                val res = repo.load(fuel)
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
        val irs = indexedRoutes
        if (irs.isEmpty()) return
        viewModelScope.launch {
            val r = radiusKm * 1000.0
            val (ok, ruptures) = lastStations.partition { it.rupture == null }
            foundPerRoute = withContext(Dispatchers.Default) {
                irs.map { StationFinder.alongRoute(it, ok, r) }
            }
            hiddenRuptures = withContext(Dispatchers.Default) {
                irs.getOrNull(selectedRoute)?.let { StationFinder.alongRoute(it, ruptures, r).size } ?: 0
            }
            loadNames(foundPerRoute.flatten())
        }
    }

    /** Cherche les noms des stations trouvées qui n'en ont pas encore (par paquets de 40). */
    private val brandsSource = com.gplroute.app.data.StationBrands(app)
    private var brands: Map<String, com.gplroute.app.data.StationBrands.Brand>? = null

    private suspend fun loadNames(list: List<StationOnRoute>) {
        // 1) Enseignes calculées chaque semaine (OpenStreetMap rapproché du flux officiel).
        val b = brands ?: brandsSource.load().also { brands = it }
        val known = list.map { it.station.id }.distinct().filter { it !in stationNames }.mapNotNull { id -> b[id]?.let { id to it } }
        if (known.isNotEmpty()) {
            stationNames = stationNames + known.associate { (id, br) -> id to br.name }
            val q = known.mapNotNull { (id, br) -> (br.wikidata ?: logos.qidForName(br.name))?.let { id to it } }.toMap()
            stationBrands = stationBrands + q
            q.values.distinct().filter { logosTried.add(it) }.forEach { id ->
                logos.load(id)?.let { brandLogos = brandLogos + (id to it.asImageBitmap()) }
            }
            namesTried += known.map { it.first }
        }
        // 2) Les autres : recherche directe dans OpenStreetMap.
        val todo = list.map { it.station }.distinctBy { it.id }
            .filter { it.id !in namesTried }
        todo.chunked(40).forEach { chunk ->
            namesTried += chunk.map { it.id }
            runCatching { Api.stationNames(chunk) }.onSuccess { found ->
                stationNames = stationNames + found.mapValues { it.value.name }
                val brands = found.mapNotNull { (id, o) -> (o.brandWikidata ?: logos.qidForName(o.name))?.let { id to it } }.toMap()
                stationBrands = stationBrands + brands
                brands.values.distinct().filter { logosTried.add(it) }.forEach { q ->
                    logos.load(q)?.let { brandLogos = brandLogos + (q to it.asImageBitmap()) }
                }
            }
        }
    }

    fun clearVia() {
        via.job?.cancel()
        via.text = ""; via.selected = null; via.suggestions = emptyList()
    }

    fun selectRoute(i: Int) {
        if (i in routes.indices && i != selectedRoute) {
            selectedRoute = i
            currentAlongM = null
            refilter()
        }
    }

    fun clearError() { error = null }
}
