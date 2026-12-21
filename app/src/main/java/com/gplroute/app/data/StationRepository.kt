package com.gplroute.app.data

import android.content.Context
import java.io.File

/**
 * Télécharge la liste des stations d'un carburant et la garde en cache (un fichier par carburant),
 * pour fonctionner quand le flux officiel ne répond pas.
 */
class StationRepository(private val context: Context) {
    private val maxAgeMs = 60 * 60 * 1000L // 1 h : les prix bougent peu dans la journée

    data class Result(val stations: List<Station>, val fromCache: Boolean, val cacheTime: Long)

    private fun cacheFile(fuel: Fuel) = File(context.filesDir, "stations_${fuel.key}_v4.json")

    /** Stations du carburant, positions corrigées si besoin (voir [PositionCorrections]). */
    suspend fun load(fuel: Fuel): Result {
        PositionCorrections.ensureLoaded(context)
        val r = loadRaw(fuel)
        return r.copy(stations = r.stations.map(PositionCorrections::apply))
    }

    private suspend fun loadRaw(fuel: Fuel): Result {
        val cacheFile = cacheFile(fuel)
        if (cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < maxAgeMs) {
            runCatching { Api.parseStations(cacheFile.readText(), fuel) }.getOrNull()?.let {
                if (it.isNotEmpty()) return Result(it, true, cacheFile.lastModified())
            }
        }
        return try {
            val raw = Api.stationsRaw(fuel)
            val stations = Api.parseStations(raw, fuel)
            if (stations.isNotEmpty()) cacheFile.writeText(raw)
            Result(stations, false, System.currentTimeMillis())
        } catch (e: Exception) {
            if (cacheFile.exists()) {
                Result(Api.parseStations(cacheFile.readText(), fuel), true, cacheFile.lastModified())
            } else {
                throw e
            }
        }
    }
}
