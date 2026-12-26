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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * On-device live location lookup (city/locality, state) using Android LocationManager + Geocoder.
 * Zero backend server, zero background tracking, foreground/user-permitted only.
 */
object LocalLocationHelper {

    fun hasLocationPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    @SuppressLint("MissingPermission")
    suspend fun getCityState(context: Context): String? = withContext(Dispatchers.IO) {
        if (!hasLocationPermission(context)) return@withContext null
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val location = getFreshLocation(context, lm) ?: getBestLastKnown(lm) ?: return@withContext null
            reverseGeocode(context, location)
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun getFreshLocation(context: Context, lm: LocationManager): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val candidates = listOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else LocationManager.NETWORK_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER
        ).distinct()
        for (provider in candidates) {
            if (!runCatching { lm.isProviderEnabled(provider) }.getOrDefault(false)) continue
            val loc = withTimeoutOrNull(5000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    runCatching {
                        lm.getCurrentLocation(
                            provider,
                            null,
                            ContextCompat.getMainExecutor(context)
                        ) { l ->
                            if (cont.isActive) cont.resume(l)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            if (loc != null) return loc
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnown(lm: LocationManager): Location? {
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        return best
    }

    private suspend fun reverseGeocode(context: Context, location: Location): String? {
        val geocoder = Geocoder(context, Locale.getDefault())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(4000L) {
                suspendCancellableCoroutine<String?> { cont ->
                    geocoder.getFromLocation(location.latitude, location.longitude, 1) { list ->
                        val text = formatAddress(list.firstOrNull())
                        if (cont.isActive) cont.resume(text)
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            formatAddress(geocoder.getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull())
        }
    }

    private fun formatAddress(addr: android.location.Address?): String? {
        if (addr == null) return null
        val locality = addr.locality?.takeIf { it.isNotBlank() }
            ?: addr.subAdminArea?.takeIf { it.isNotBlank() }
            ?: addr.subLocality?.takeIf { it.isNotBlank() }
        val state = addr.adminArea?.takeIf { it.isNotBlank() }
        val parts = listOfNotNull(locality, state)
        return if (parts.isNotEmpty()) parts.joinToString(", ") else addr.getAddressLine(0)
    }
}
