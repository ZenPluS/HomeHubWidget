package com.homehub.widget.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume

object LocationHelper {
    private const val TAG = "HomeHubLocation"
    private val executor = Executors.newSingleThreadExecutor()

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Current coordinates, or the freshest last-known fix, or null. City-level accuracy is enough for weather. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): Pair<Double, Double>? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
        }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }

        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.elapsedRealtimeNanos }
        val lastAgeMs = last?.let { (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000 }
        if (last != null && lastAgeMs != null && lastAgeMs < 10 * 60_000) return last.latitude to last.longitude

        // A fresh GPS-only fix can take minutes indoors, so only ask the fast providers.
        for ((p, timeout) in listOf(LocationManager.FUSED_PROVIDER to 10_000L, LocationManager.NETWORK_PROVIDER to 6_000L)) {
            if (p !in providers) continue
            val loc = try {
                withTimeoutOrNull(timeout) { currentFrom(lm, p) }
            } catch (e: SecurityException) {
                Log.w(TAG, "No permission for $p", e)
                null
            }
            if (loc != null) return loc.latitude to loc.longitude
        }
        return last?.let { it.latitude to it.longitude }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentFrom(lm: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            lm.getCurrentLocation(provider, signal, executor) { loc ->
                if (cont.isActive) cont.resume(loc)
            }
        }

    /** Human readable locality for the coordinates. */
    suspend fun placeName(context: Context, lat: Double, lon: Double): String? {
        val fromGeocoder = if (Geocoder.isPresent()) geocoder(context, lat, lon) else null
        if (!fromGeocoder.isNullOrBlank()) return fromGeocoder
        return withContext(Dispatchers.IO) {
            try {
                val j = Http.json(
                    "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=$lat&longitude=$lon&localityLanguage=${Locale.getDefault().language}"
                )
                listOf("city", "locality", "principalSubdivision").map { j.optString(it) }.firstOrNull { it.isNotBlank() }
            } catch (e: Exception) {
                Log.w(TAG, "Reverse geocoding failed", e)
                null
            }
        }
    }

    private suspend fun geocoder(context: Context, lat: Double, lon: Double): String? {
        val g = Geocoder(context, Locale.getDefault())
        val address = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(8_000) {
                    suspendCancellableCoroutine { cont ->
                        g.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<android.location.Address>) {
                                if (cont.isActive) cont.resume(addresses.firstOrNull())
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        })
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    g.getFromLocation(lat, lon, 1)?.firstOrNull()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Geocoder failed", e)
            null
        }
        return address?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
    }
}
