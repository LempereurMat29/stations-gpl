package com.gplroute.app.data

import com.gplroute.app.geo.IndexedRoute
import com.gplroute.app.geo.LatLon
import com.gplroute.app.geo.Polyline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Accès aux services web gratuits utilisés par l'appli. */
object Api {
    private const val USER_AGENT = "StationsGPL-Android/1.0 (usage personnel)"

    /** Géocodage IGN Géoplateforme (successeur de l'API Adresse, sans clé). */
    private const val GEOCODE_URL = "https://data.geopf.fr/geocodage/search"

    /** Serveur public OSRM (sans clé, usage modéré). */
    private const val OSRM_URL = "https://router.project-osrm.org/route/v1/driving/"

    /** Serveur public Valhalla de FOSSGIS (sans clé, usage raisonnable). */
    private const val VALHALLA_URL = "https://valhalla1.openstreetmap.de/route"

    /** Overpass (OpenStreetMap), pour retrouver le nom / l'enseigne des stations. */
    private const val OVERPASS_URL = "https://overpass-api.de/api/interpreter"

    /** Flux officiel des prix des carburants (data.economie.gouv.fr). */
    private const val FUEL_URL =
        "https://data.economie.gouv.fr/api/explore/v2.1/catalog/datasets/" +
            "prix-des-carburants-en-france-flux-instantane-v2/exports/json"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun post(url: String, body: String, contentType: String = "application/json"): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Content-Type", contentType)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }?.take(200)
                throw IOException("HTTP $code sur ${URL(url).host}${if (err != null) " : $err" else ""}")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Itinéraires Valhalla. Sans étape, demande aussi 2 variantes.
     * [avoidTolls] / [avoidHighways] : évite au maximum péages / autoroutes.
     */
    suspend fun valhallaRoutes(
        waypoints: List<LatLon>,
        avoidTolls: Boolean = false,
        avoidHighways: Boolean = false,
    ): List<Route> = withContext(Dispatchers.IO) {
        val req = JSONObject().apply {
            put("locations", JSONArray().apply {
                waypoints.forEach { put(JSONObject().put("lat", it.lat).put("lon", it.lon)) }
            })
            put("costing", "auto")
            put("costing_options", JSONObject().put("auto", JSONObject().apply {
                if (avoidTolls) put("use_tolls", 0.0)
                if (avoidHighways) put("use_highways", 0.0)
            }))
            if (waypoints.size == 2) put("alternates", 2)
            put("directions_type", "none")
            put("units", "kilometers")
        }
        val json = JSONObject(post(VALHALLA_URL, req.toString()))
        val trips = buildList {
            json.optJSONObject("trip")?.let { add(it) }
            json.optJSONArray("alternates")?.let { a ->
                for (i in 0 until a.length()) a.getJSONObject(i).optJSONObject("trip")?.let { add(it) }
            }
        }
        trips.map { trip ->
            val legs = trip.getJSONArray("legs")
            val pts = (0 until legs.length()).flatMap { Polyline.decode(legs.getJSONObject(it).getString("shape")) }
            val sum = trip.getJSONObject("summary")
            Route(pts, sum.optDouble("length") * 1000.0, sum.optDouble("time"))
        }
    }

    internal fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }?.take(200)
                throw IOException("HTTP $code sur ${URL(url).host}${if (err != null) " : $err" else ""}")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun geocode(query: String, limit: Int = 5): List<Place> = withContext(Dispatchers.IO) {
        val json = JSONObject(get("$GEOCODE_URL?q=${enc(query)}&limit=$limit"))
        val features = json.optJSONArray("features") ?: JSONArray()
        (0 until features.length()).mapNotNull { i ->
            val f = features.getJSONObject(i)
            val c = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
            val label = f.optJSONObject("properties")?.optString("label").orEmpty()
            Place(label, LatLon(c.getDouble(1), c.getDouble(0)))
        }
    }

    /**
     * Itinéraire passant par [waypoints] (départ, étapes éventuelles, arrivée).
     * Sans étape, OSRM ajoute ses propres variantes (3 au maximum).
     * [exclude] : "toll" (sans péage) ou "motorway" (sans autoroute).
     */
    suspend fun routes(waypoints: List<LatLon>, exclude: String? = null): List<Route> = withContext(Dispatchers.IO) {
        val coords = waypoints.joinToString(";") { "${it.lon},${it.lat}" }
        val alt = if (waypoints.size == 2) "&alternatives=3" else ""
        val ex = if (exclude != null) "&exclude=$exclude" else ""
        val url = OSRM_URL + coords + "?overview=full&geometries=geojson$alt$ex"
        val json = JSONObject(get(url))
        if (json.optString("code") != "Ok") {
            throw IOException("Itinéraire introuvable (${json.optString("message", json.optString("code"))})")
        }
        val arr = json.getJSONArray("routes")
        (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
            val pts = (0 until coords.length()).map {
                val c = coords.getJSONArray(it)
                LatLon(c.getDouble(1), c.getDouble(0))
            }
            Route(pts, r.optDouble("distance"), r.optDouble("duration"))
        }
    }

    /**
     * Nom ou enseigne de chaque station, d'après les stations-service OpenStreetMap
     * à moins de 250 m. Renvoie id de station -> nom (stations non trouvées absentes).
     */
    suspend fun stationNames(stations: List<Station>): Map<String, OsmStation> = withContext(Dispatchers.IO) {
        if (stations.isEmpty()) return@withContext emptyMap()
        val parts = stations.joinToString("") {
            "nwr[\"amenity\"=\"fuel\"](around:250,${it.position.lat},${it.position.lon});"
        }
        val query = "[out:json][timeout:25];($parts);out center tags;"
        val json = JSONObject(post(OVERPASS_URL, "data=" + enc(query), "application/x-www-form-urlencoded"))
        val els = json.optJSONArray("elements") ?: JSONArray()
        val osm = (0 until els.length()).mapNotNull { i ->
            val e = els.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: return@mapNotNull null
            val name = tags.optString("brand").ifBlank { tags.optString("name") }.ifBlank { return@mapNotNull null }
            val ref = tags.optString("ref:FR:prix-carburants")
            val brandQ = tags.optString("brand:wikidata").takeIf { it.matches(Regex("Q[0-9]+")) }
            val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: return@mapNotNull null
            val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: return@mapNotNull null
            Triple(LatLon(lat, lon), OsmStation(name, brandQ), ref)
        }
        stations.mapNotNull { s ->
            // Lien officiel OSM <-> flux carburants s'il existe, sinon la station OSM la plus proche.
            osm.firstOrNull { it.third.isNotBlank() && it.third == s.id }?.let { return@mapNotNull s.id to it.second }
            osm.map { (p, n, _) -> IndexedRoute.haversine(p, s.position) to n }
                .filter { it.first <= 250 }
                .minByOrNull { it.first }
                ?.let { s.id to it.second }
        }.toMap()
    }
    /** Texte JSON brut de toutes les stations vendant ce carburant (mis en cache par l'appli). */
    suspend fun stationsRaw(fuel: Fuel): String = withContext(Dispatchers.IO) {
        val k = fuel.key
        val where = enc("${k}_prix is not null")
        val select = enc("id,adresse,ville,cp,pop,geom,latitude,longitude,${k}_prix,${k}_rupture_type," +
            "horaires_automate_24_24,horaires," + ALL_FUEL_KEYS.joinToString(",") { "${it}_maj" })
        get("$FUEL_URL?where=$where&select=$select")
    }

    fun parseStations(raw: String, fuel: Fuel): List<Station> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { i -> parseStation(arr.getJSONObject(i), fuel) }
    }

    private fun parseStation(o: JSONObject, fuel: Fuel): Station? {
        val k = fuel.key
        val pos = o.optJSONObject("geom")?.let { g ->
            val lat = g.optDouble("lat")
            val lon = g.optDouble("lon")
            if (lat.isNaN() || lon.isNaN()) null else LatLon(lat, lon)
        } ?: run {
            // Ancien format : coordonnées multipliées par 100 000.
            val lat = o.optString("latitude").toDoubleOrNull()
            val lon = o.optString("longitude").toDoubleOrNull()
            if (lat == null || lon == null) null else LatLon(lat / 100_000.0, lon / 100_000.0)
        } ?: return null

        val price = when (val p = o.opt("${k}_prix")) {
            is Number -> p.toDouble()
            is String -> p.replace(',', '.').toDoubleOrNull()
            else -> null
        }?.let { if (it > 100) it / 1000.0 else it } // certains flux donnent le prix en millièmes d'euro

        return Station(
            id = o.opt("id")?.toString().orEmpty(),
            address = o.optString("adresse").trim(),
            city = o.optString("ville").trim(),
            postalCode = o.optString("cp").trim(),
            position = pos,
            price = price,
            priceUpdated = o.optString("${k}_maj").takeIf { it.isNotBlank() && it != "null" },
            lastActivity = ALL_FUEL_KEYS.filter { it != k }.map { "${it}_maj" }
                .map { o.optString(it) }.filter { it.isNotBlank() && it != "null" }
                .maxByOrNull { PriceAge.parse(it) ?: java.time.LocalDateTime.MIN },
            rupture = o.optString("${k}_rupture_type").takeIf { it.isNotBlank() && it != "null" },
            automate24 = o.optString("horaires_automate_24_24").equals("Oui", ignoreCase = true),
            hours = runCatching { parseHours(o.opt("horaires")) }.getOrNull(),
            onHighway = o.optString("pop") == "A",
        )
    }

    /**
     * Horaires du flux officiel : texte JSON du type
     * {"@automate-24-24":"1","jour":[{"@id":"1","@nom":"Lundi","@ferme":"","horaire":{"@ouverture":"07.00","@fermeture":"19.00"}}]}
     * (« horaire » peut être un objet ou une liste).
     */
    private fun parseHours(raw: Any?): WeekHours? {
        val obj = when (raw) {
            is JSONObject -> raw
            is String -> if (raw.isBlank() || raw == "null") return null else JSONObject(raw)
            else -> return null
        }
        val jours = when (val j = obj.opt("jour")) {
            is JSONArray -> (0 until j.length()).mapNotNull { j.optJSONObject(it) }
            is JSONObject -> listOf(j)
            else -> return null
        }
        val days = jours.mapNotNull { d ->
            val id = d.optString("@id").toIntOrNull() ?: return@mapNotNull null
            val closed = d.optString("@ferme") == "1"
            val plages = when (val h = d.opt("horaire")) {
                is JSONArray -> (0 until h.length()).mapNotNull { h.optJSONObject(it) }
                is JSONObject -> listOf(h)
                else -> emptyList()
            }
            val ranges = plages.mapNotNull { h ->
                val o = WeekHours.parseTime(h.optString("@ouverture")) ?: return@mapNotNull null
                val f = WeekHours.parseTime(h.optString("@fermeture")) ?: return@mapNotNull null
                o to f
            }
            id to DayHours(closed, ranges)
        }.toMap()
        return if (days.isEmpty()) null else WeekHours(days)
    }
}

/** Nom d'une station dans OpenStreetMap et identifiant Wikidata de son enseigne. */
data class OsmStation(val name: String, val brandWikidata: String?)
