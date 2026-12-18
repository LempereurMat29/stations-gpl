package com.gplroute.app.data

import android.content.Context
import java.io.File

/**
 * Télécharge la liste des stations GPL et la garde en cache,
 * pour fonctionner quand le flux officiel ne répond pas.
 */
class StationRepository(context: Context) {
    private val cacheFile = File(context.filesDir, "stations_gpl_v2.json")
    private val maxAgeMs = 60 * 60 * 1000L // 1 h : les prix bougent peu dans la journée

    data class Result(val stations: List<Station>, val fromCache: Boolean, val cacheTime: Long)

    suspend fun load(): Result {
        if (cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < maxAgeMs) {
            runCatching { Api.parseStations(cacheFile.readText()) }.getOrNull()?.let {
                if (it.isNotEmpty()) return Result(it, true, cacheFile.lastModified())
            }
        }
        return try {
            val raw = Api.gplStationsRaw()
            val stations = Api.parseStations(raw)
            if (stations.isNotEmpty()) cacheFile.writeText(raw)
            Result(stations, false, System.currentTimeMillis())
        } catch (e: Exception) {
            if (cacheFile.exists()) {
                Result(Api.parseStations(cacheFile.readText()), true, cacheFile.lastModified())
            } else {
                throw e
            }
        }
    }
}
