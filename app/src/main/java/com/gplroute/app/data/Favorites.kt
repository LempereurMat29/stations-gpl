package com.gplroute.app.data

import android.content.Context
import com.gplroute.app.geo.LatLon
import org.json.JSONArray
import org.json.JSONObject

/** Trajet enregistré. */
data class Favorite(val from: Place, val via: Place?, val to: Place) {
    val label: String
        get() = listOfNotNull(from, via, to).joinToString(" → ") { it.label.substringBefore(',') }
}

/** Trajets favoris, gardés dans les préférences de l'appli. */
class FavoritesStore(context: Context) {
    private val prefs = context.getSharedPreferences("favoris", Context.MODE_PRIVATE)

    fun load(): List<Favorite> = runCatching {
        val arr = JSONArray(prefs.getString("liste", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Favorite(place(o.getJSONObject("from")), o.optJSONObject("via")?.let(::place), place(o.getJSONObject("to")))
        }
    }.getOrDefault(emptyList())

    fun save(list: List<Favorite>) {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(JSONObject().apply {
                put("from", json(f.from))
                f.via?.let { put("via", json(it)) }
                put("to", json(f.to))
            })
        }
        prefs.edit().putString("liste", arr.toString()).apply()
    }

    private fun json(p: Place) = JSONObject().put("label", p.label).put("lat", p.position.lat).put("lon", p.position.lon)
    private fun place(o: JSONObject) = Place(o.getString("label"), LatLon(o.getDouble("lat"), o.getDouble("lon")))
}
