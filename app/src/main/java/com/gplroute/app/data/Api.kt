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

    private fun get(url: String): String {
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
    suspend fun stationNames(stations: List<Station>): Map<String, String> = withContext(Dispatchers.IO) {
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
            val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: return@mapNotNull null
            val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: return@mapNotNull null
            LatLon(lat, lon) to name
        }
        stations.mapNotNull { s ->
            osm.map { (p, n) -> IndexedRoute.haversine(p, s.position) to n }
                .filter { it.first <= 250 }
                .minByOrNull { it.first }
                ?.let { s.id to it.second }
        }.toMap()
    }

    /** Texte JSON brut de toutes les stations vendant du GPLc (mis en cache par l'appli). */
    suspend fun gplStationsRaw(): String = withContext(Dispatchers.IO) {
        val where = enc("gplc_prix is not null")
        val select = enc("id,adresse,ville,cp,geom,latitude,longitude,gplc_prix,gplc_maj")
        get("$FUEL_URL?where=$where&select=$select")
    }

    fun parseStations(raw: String): List<Station> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { i -> parseStation(arr.getJSONObject(i)) }
    }

    private fun parseStation(o: JSONObject): Station? {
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

        val price = when (val p = o.opt("gplc_prix")) {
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
            gplPrice = price,
            gplUpdated = o.optString("gplc_maj").takeIf { it.isNotBlank() && it != "null" },
        )
    }
}
