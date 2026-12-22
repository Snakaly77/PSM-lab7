package com.example.lab7

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds

sealed interface LocationResult {
    data class Success(val lat: Double, val lon: Double) : LocationResult
    data object LocationDisabled : LocationResult
    data object Unavailable : LocationResult
    data object NoPermission : LocationResult
}

object LocationHelper {

    private const val TAG = "LOCATION_GPS"
    private val PROVIDER_TIMEOUT = 4.seconds

    suspend fun fetchCurrentLocation(context: Context): LocationResult {
        val appContext = context.applicationContext
        val hasFine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            return LocationResult.NoPermission
        }

        val locationManager =
            appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

        if (!LocationManagerCompat.isLocationEnabled(locationManager)) {
            Log.w(TAG, "Usługi lokalizacji są wyłączone")
            return LocationResult.LocationDisabled
        }

        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                locationManager.allProviders.contains(LocationManager.FUSED_PROVIDER) &&
                locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (hasFine && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }

        Log.d(
            TAG,
            "allProviders=${locationManager.allProviders}, wybrane=$providers, hasFine=$hasFine, hasCoarse=$hasCoarse"
        )

        if (providers.isEmpty()) {
            Log.w(TAG, "Brak aktywnych dostawców lokalizacji")
            return LocationResult.LocationDisabled
        }

        for (provider in providers) {
            val location = requestFromProvider(appContext, locationManager, provider)
            if (location != null) {
                Log.d(
                    TAG,
                    "Pobrano bieżące współrzędne ($provider): lat=${location.latitude}, lon=${location.longitude}, accuracy=${location.accuracy}m"
                )
                return LocationResult.Success(
                    lat = location.latitude,
                    lon = location.longitude
                )
            }
            Log.d(TAG, "Dostawca $provider zwrócił pusty wynik lub przekroczył czas")
        }

        val fallbackProviders = buildList {
            addAll(providers)
            if (locationManager.allProviders.contains(LocationManager.PASSIVE_PROVIDER)) {
                add(LocationManager.PASSIVE_PROVIDER)
            }
        }
        val lastKnown = getBestLastKnownLocation(locationManager, fallbackProviders)
        if (lastKnown != null) {
            Log.d(
                TAG,
                "Fallback getLastKnownLocation (${lastKnown.provider}): lat=${lastKnown.latitude}, lon=${lastKnown.longitude}, accuracy=${lastKnown.accuracy}m"
            )
            return LocationResult.Success(
                lat = lastKnown.latitude,
                lon = lastKnown.longitude
            )
        }

        Log.w(TAG, "Nie udało się ustalić bieżącego położenia")
        return LocationResult.Unavailable
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFromProvider(
        context: Context,
        locationManager: LocationManager,
        provider: String
    ): Location? = withTimeoutOrNull(PROVIDER_TIMEOUT) {
        suspendCancellableCoroutine { continuation ->
            val cancellationSignal = CancellationSignal()
            continuation.invokeOnCancellation {
                cancellationSignal.cancel()
            }

            try {
                Log.d(TAG, "Wywołuję getCurrentLocation dla provider=$provider")
                LocationManagerCompat.getCurrentLocation(
                    locationManager,
                    provider,
                    cancellationSignal,
                    ContextCompat.getMainExecutor(context)
                ) { location ->
                    Log.d(TAG, "Callback $provider zwrócił: $location")
                    if (continuation.isActive) {
                        continuation.resume(location)
                    }
                }
            } catch (e: SecurityException) {
                Log.e(TAG, "Brak uprawnień dla dostawcy $provider", e)
                if (continuation.isActive) continuation.resume(null)
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "Nieobsługiwany dostawca $provider", e)
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(
        locationManager: LocationManager,
        providers: List<String>
    ): Location? {
        var best: Location? = null
        for (provider in providers.distinct()) {
            val candidate = try {
                locationManager.getLastKnownLocation(provider)
            } catch (e: SecurityException) {
                Log.w(TAG, "Brak uprawnień do lastKnownLocation dla $provider", e)
                null
            } catch (e: IllegalArgumentException) {
                null
            }
            Log.d(TAG, "lastKnownLocation($provider) = $candidate")
            if (candidate != null && (best == null || candidate.time > best.time)) {
                best = candidate
            }
        }
        return best
    }
}