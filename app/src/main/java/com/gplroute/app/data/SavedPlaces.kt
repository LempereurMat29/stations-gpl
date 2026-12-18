package com.gplroute.app.data

import android.content.Context
import com.gplroute.app.geo.LatLon
import org.json.JSONArray
import org.json.JSONObject

/** Lieu enregistré sous un nom (Domicile, Travail…). */
data class SavedPlace(val name: String, val place: Place) {
    val emoji: String
        get() = when (name.trim().lowercase()) {
            "domicile", "maison" -> "🏠"
            "travail", "bureau", "boulot" -> "💼"
            else -> "📍"
        }
}

class SavedPlacesStore(context: Context) {
    private val prefs = context.getSharedPreferences("lieux", Context.MODE_PRIVATE)

    fun load(): List<SavedPlace> = runCatching {
        val arr = JSONArray(prefs.getString("liste", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SavedPlace(o.getString("nom"), Place(o.getString("label"), LatLon(o.getDouble("lat"), o.getDouble("lon"))))
        }
    }.getOrDefault(emptyList())

    fun save(list: List<SavedPlace>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("nom", it.name).put("label", it.place.label)
                .put("lat", it.place.position.lat).put("lon", it.place.position.lon))
        }
        prefs.edit().putString("liste", arr.toString()).apply()
    }
}
