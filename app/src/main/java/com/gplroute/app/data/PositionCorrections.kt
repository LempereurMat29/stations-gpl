package com.gplroute.app.data

import android.content.Context
import android.net.Uri
import com.gplroute.app.geo.LatLon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

/**
 * Corrections de position des stations :
 * - celles validées dans le dépôt GitHub (corrections/positions.json), pour tous les utilisateurs ;
 * - celles signalées depuis ce téléphone, appliquées tout de suite en local.
 */
object PositionCorrections {
    private const val URL = "https://raw.githubusercontent.com/${UpdateChecker.REPO}/main/corrections/positions.json"
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    @Volatile private var remote: Map<String, LatLon> = emptyMap()
    @Volatile private var local: Map<String, LatLon> = emptyMap()
    @Volatile private var loaded = false

    fun parse(raw: String): Map<String, LatLon> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.opt("id")?.toString() ?: return@mapNotNull null
            val lat = o.optDouble("lat"); val lon = o.optDouble("lon")
            if (lat.isNaN() || lon.isNaN()) null else id to LatLon(lat, lon)
        }.toMap()
    }

    /** Charge les corrections (fichier distant mis en cache 24 h + corrections locales). */
    suspend fun ensureLoaded(context: Context) = withContext(Dispatchers.IO) {
        if (loaded) return@withContext
        val prefs = context.getSharedPreferences("corrections", Context.MODE_PRIVATE)
        local = prefs.all.mapNotNull { (k, v) ->
            val p = (v as? String)?.split(',') ?: return@mapNotNull null
            val lat = p.getOrNull(0)?.toDoubleOrNull(); val lon = p.getOrNull(1)?.toDoubleOrNull()
            if (lat == null || lon == null) null else k to LatLon(lat, lon)
        }.toMap()
        val cache = File(context.filesDir, "corrections.json")
        val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < MAX_AGE_MS
        val raw = if (fresh) cache.readText() else runCatching { Api.get(URL) }
            .onSuccess { cache.writeText(it) }
            .getOrElse { if (cache.exists()) cache.readText() else "[]" }
        remote = runCatching { parse(raw) }.getOrDefault(emptyMap())
        loaded = true
    }

    /** Position corrigée d'une station (correction locale prioritaire), sinon la position officielle. */
    fun apply(s: Station): Station {
        val p = local[s.id] ?: remote[s.id] ?: return s
        return s.copy(position = p)
    }

    /** Enregistre une correction locale, appliquée immédiatement sur ce téléphone. */
    fun saveLocal(context: Context, id: String, p: LatLon) {
        context.getSharedPreferences("corrections", Context.MODE_PRIVATE).edit()
            .putString(id, "${p.lat},${p.lon}").apply()
        local = local + (id to p)
    }

    /** Lien vers une issue GitHub préremplie pour faire valider la correction. */
    fun issueUrl(s: Station, name: String?, p: LatLon): String {
        val title = "Position : ${name ?: "Station"} ${s.address}, ${s.city} (${s.id})"
        val body = buildString {
            appendLine("Signalement depuis l'appli Stations GPL.")
            appendLine()
            appendLine("- Station : ${name ?: ""} ${s.address}, ${s.postalCode} ${s.city}")
            appendLine("- Position officielle : ${s.position.lat}, ${s.position.lon}")
            appendLine("- Position proposée : https://www.openstreetmap.org/?mlat=${p.lat}&mlon=${p.lon}#map=19/${p.lat}/${p.lon}")
            appendLine()
            appendLine("Pour valider, ajouter l'étiquette `position-validee` à cette issue.")
            appendLine()
            appendLine("```json")
            appendLine("{\"id\": \"${s.id}\", \"lat\": ${"%.6f".format(java.util.Locale.US, p.lat)}, \"lon\": ${"%.6f".format(java.util.Locale.US, p.lon)}}")
            appendLine("```")
        }
        return "https://github.com/${UpdateChecker.REPO}/issues/new?labels=position" +
            "&title=${Uri.encode(title)}&body=${Uri.encode(body)}"
    }
}
