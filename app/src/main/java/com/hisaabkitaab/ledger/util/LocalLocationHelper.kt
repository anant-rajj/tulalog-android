package com.hisaabkitaab.ledger.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * On-device coarse location lookup (city, state) using Android LocationManager + Geocoder.
 * Zero backend server, zero background tracking, foreground/user-permitted only.
 */
object LocalLocationHelper {

    fun hasLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun getCityState(context: Context): String? = withContext(Dispatchers.IO) {
        if (!hasLocationPermission(context)) return@withContext null
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            var best: Location? = null
            for (p in providers) {
                val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
                if (best == null || loc.time > best.time) best = loc
            }
            val location = best ?: return@withContext null
            val geocoder = Geocoder(context, Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                var result: String? = null
                val lock = Object()
                geocoder.getFromLocation(location.latitude, location.longitude, 1) { list ->
                    val addr = list.firstOrNull()
                    if (addr != null) {
                        val parts = listOfNotNull(addr.locality, addr.adminArea).filter { it.isNotBlank() }
                        if (parts.isNotEmpty()) result = parts.joinToString(", ")
                    }
                    synchronized(lock) { lock.notifyAll() }
                }
                synchronized(lock) { lock.wait(3000) }
                result
            } else {
                @Suppress("DEPRECATION")
                val addr = geocoder.getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
                if (addr != null) {
                    val parts = listOfNotNull(addr.locality, addr.adminArea).filter { it.isNotBlank() }
                    if (parts.isNotEmpty()) parts.joinToString(", ") else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
