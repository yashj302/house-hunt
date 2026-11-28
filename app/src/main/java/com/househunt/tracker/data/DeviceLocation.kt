package com.househunt.tracker.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat

object DeviceLocation {
    @SuppressLint("MissingPermission")
    fun fetch(context: Context, onResult: (LocationResult) -> Unit) {
        val manager = context.getSystemService(LocationManager::class.java)
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        if (providers.isEmpty()) {
            onResult(LocationResult.Failed("Location is turned off. Enter latitude and longitude instead."))
            return
        }
        val recent = providers.firstNotNullOfOrNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }
        if (recent != null && System.currentTimeMillis() - recent.time < 120_000) {
            onResult(LocationResult.Found(recent.latitude, recent.longitude))
            return
        }
        val provider = providers.first()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                manager.getCurrentLocation(provider, null, ContextCompat.getMainExecutor(context)) { location ->
                    deliver(location, recent, onResult)
                }
            } else {
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(
                    provider,
                    object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            deliver(location, recent, onResult)
                        }
                    },
                    Looper.getMainLooper(),
                )
            }
        } catch (_: SecurityException) {
            onResult(LocationResult.Failed("Location permission is off. Enter latitude and longitude instead."))
        } catch (_: IllegalArgumentException) {
            onResult(LocationResult.Failed("This device has no location provider. Enter latitude and longitude instead."))
        }
    }

    private fun deliver(location: Location?, fallback: Location?, onResult: (LocationResult) -> Unit) {
        val found = location ?: fallback
        if (found == null) {
            onResult(LocationResult.Failed("No GPS fix yet. Enter latitude and longitude instead."))
        } else {
            onResult(LocationResult.Found(found.latitude, found.longitude))
        }
    }
}

sealed interface LocationResult {
    data class Found(val latitude: Double, val longitude: Double) : LocationResult
    data class Failed(val message: String) : LocationResult
}
