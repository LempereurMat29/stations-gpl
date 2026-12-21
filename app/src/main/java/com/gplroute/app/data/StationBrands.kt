package com.gplroute.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Enseigne de chaque station (id officiel -> nom et identifiant Wikidata), calculée chaque semaine
 * sur GitHub à partir d'OpenStreetMap. Fichier livré avec l'appli, rafraîchi depuis le dépôt tous les 7 jours.
 */
class StationBrands(private val context: Context) {
    data class Brand(val name: String, val wikidata: String?)

    private val cache = File(context.filesDir, "stations-brands.json")

    suspend fun load(): Map<String, Brand> = withContext(Dispatchers.IO) {
        val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < 7L * 24 * 3600 * 1000
        if (!fresh) runCatching { cache.writeText(Api.get(URL)) }
        val text = runCatching { cache.readText() }.getOrNull()
            ?: runCatching { context.assets.open("stations-brands.json").bufferedReader().readText() }.getOrNull()
            ?: return@withContext emptyMap()
        runCatching { parse(text) }.getOrElse {
            cache.delete()
            emptyMap()
        }
    }

    private fun parse(text: String): Map<String, Brand> {
        val st = JSONObject(text).getJSONObject("stations")
        val out = HashMap<String, Brand>(st.length() * 2)
        st.keys().forEach { id ->
            val a = st.getJSONArray(id)
            out[id] = Brand(a.getString(0), a.optString(1).takeIf { it.startsWith("Q") })
        }
        return out
    }

    companion object {
        private const val URL =
            "https://raw.githubusercontent.com/LempereurMat29/stations-gpl/main/data/stations-brands.json"
    }
}
