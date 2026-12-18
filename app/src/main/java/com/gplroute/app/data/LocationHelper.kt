package com.gplroute.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import android.os.Build
import com.gplroute.app.geo.LatLon
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object LocationHelper {
    /** Positions successives pendant le trajet (toutes les ~5 s ou 50 m). */
    @SuppressLint("MissingPermission")
    fun updates(context: Context): Flow<LatLon> = callbackFlow {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = LocationListener { loc -> trySend(LatLon(loc.latitude, loc.longitude)) }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        providers.forEach { lm.requestLocationUpdates(it, 5_000L, 50f, listener, Looper.getMainLooper()) }
        awaitClose { lm.removeUpdates(listener) }
    }

    /** Position actuelle (permission déjà accordée), ou null. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): LatLon? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            for (p in providers) {
                val loc = withTimeoutOrNull(10_000) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        lm.getCurrentLocation(p, null, context.mainExecutor) { cont.resume(it) }
                    }
                }
                if (loc != null) return LatLon(loc.latitude, loc.longitude)
            }
        }
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        return last?.let { LatLon(it.latitude, it.longitude) }
    }
}
