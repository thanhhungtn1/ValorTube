package com.valortube.android.data.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * The country the device is currently in, for Region ▸ Automatic.
 *
 * Platform location only; no coordinates ever leave the device — only the
 * derived country code is kept, and only in memory for this process.
 */
object DeviceRegion {

    private const val TAG = "DeviceRegion"

    private val isoCountries: Set<String> by lazy { Locale.getISOCountries().toSet() }

    @Volatile private var cachedCountry: String? = null
    @Volatile private var cachedAt = 0L

    /** A two-letter ISO country code, or null for anything else. */
    fun validCountry(code: String?): String? {
        val c = code?.trim()?.uppercase(Locale.US) ?: return null
        return c.takeIf { it.length == 2 && it in isoCountries }
    }

    /**
     * The region sources actually use: the explicit setting wins; Automatic
     * follows [deviceCountry] (the device's current location), then the
     * system locale, then US.
     */
    fun resolveRegion(
        explicit: String,
        deviceCountry: String?,
        localeCountry: String = Locale.getDefault().country,
    ): String =
        explicit.trim().uppercase(Locale.US).takeIf { it.isNotEmpty() }
            ?: validCountry(deviceCountry)
            ?: validCountry(localeCountry)
            ?: "US"

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * The country of the device's current location, or null when permission
     * is missing, no provider can fix a position, or reverse geocoding is
     * unavailable (some TVs/car boxes). Cached for an hour per process.
     */
    suspend fun currentCountry(context: Context, force: Boolean = false): String? {
        val now = System.currentTimeMillis()
        if (!force) cachedCountry?.takeIf { now - cachedAt < FRESH_MS }?.let { return it }
        val country = runCatching { locateCountry(context) }.getOrNull() ?: return cachedCountry
        cachedCountry = country
        cachedAt = System.currentTimeMillis()
        return country
    }

    private suspend fun locateCountry(context: Context): String? {
        if (!hasPermission(context)) {
            Log.d(TAG, "no location permission")
            return null
        }
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        @Suppress("MissingPermission") // hasPermission checked above
        val lastKnown = PROVIDERS.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        Log.d(TAG, "last known: ${lastKnown?.provider} age=${lastKnown?.let { (System.currentTimeMillis() - it.time) / 1000 }}s")
        // A fix from the last hour is enough to name the country; older fixes
        // may predate crossing a border, so try for a fresh one first.
        if (lastKnown != null && System.currentTimeMillis() - lastKnown.time < FRESH_MS) {
            countryAt(context, lastKnown)?.let { return it }
        }
        freshFix(lm)?.let { fix -> countryAt(context, fix)?.let { return it } }
        return lastKnown?.let { countryAt(context, it) }
    }

    /** One-shot position from the first enabled provider that answers. */
    private suspend fun freshFix(lm: LocationManager): Location? {
        val providers = PROVIDERS.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        Log.d(TAG, "fresh fix from $providers")
        if (providers.isEmpty()) return null
        return withTimeoutOrNull(FIX_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        runCatching { lm.removeUpdates(this) }
                        if (cont.isActive) cont.resume(location)
                    }

                    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit
                }
                @Suppress("MissingPermission") // hasPermission checked by the caller
                providers.forEach { runCatching { lm.requestLocationUpdates(it, 0L, 0f, listener, Looper.getMainLooper()) } }
                cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
            }
        }
    }

    private suspend fun countryAt(context: Context, location: Location): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) {
            Log.d(TAG, "geocoder not present")
            return@withContext null
        }
        val geocoder = Geocoder(context, Locale.US)
        val code: String? = if (Build.VERSION.SDK_INT >= 33) {
            withTimeoutOrNull(GEOCODE_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(
                        location.latitude, location.longitude, 1,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<android.location.Address>) {
                                if (cont.isActive) cont.resume(addresses?.firstOrNull()?.countryCode)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                    )
                }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()?.countryCode }
                .getOrNull()
        }
        Log.d(TAG, "geocoded country=$code")
        validCountry(code)
    }

    // Fused/network/passive first: a country needs only city-level accuracy,
    // and coarse-only grants may not unlock GPS on every Android version.
    private val PROVIDERS = listOf(
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER,
        LocationManager.GPS_PROVIDER,
    ) + if (Build.VERSION.SDK_INT >= 31) listOf(LocationManager.FUSED_PROVIDER) else emptyList()

    private const val FRESH_MS = 3600_000L
    private const val FIX_TIMEOUT_MS = 6_000L
    private const val GEOCODE_TIMEOUT_MS = 5_000L
}
