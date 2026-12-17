package ru.kurbanov.weatherlog.data.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Текущее местоположение через системный [LocationManager], без Google Play Services.
 * Сначала используем свежий last known location, затем один запрос GPS/сети с таймаутом.
 */
class AndroidLocationProvider(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) : LocationProvider {

    override fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override suspend fun getCoordinates(): WeatherCoordinates? = withContext(ioDispatcher) {
        if (!hasLocationPermission()) return@withContext null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext null
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        // Сеть обычно отвечает быстрее и точности хватает для погоды; GPS — запасной вариант.
        val providers = buildList {
            add(LocationManager.NETWORK_PROVIDER)
            if (fineGranted) add(LocationManager.GPS_PROVIDER)
        }
        for (provider in providers) {
            val location = try {
                if (!manager.isProviderEnabled(provider)) {
                    null
                } else {
                    freshLastKnown(manager, provider) ?: requestCurrentLocation(manager, provider)
                }
            } catch (e: SecurityException) {
                null
            }
            if (location != null) {
                return@withContext WeatherCoordinates(location.latitude, location.longitude)
            }
        }
        null
    }

    @SuppressLint("MissingPermission")
    private fun freshLastKnown(manager: LocationManager, provider: String): Location? {
        val location = manager.getLastKnownLocation(provider) ?: return null
        val age = System.currentTimeMillis() - location.time
        return location.takeIf { age in 0..MAX_LAST_KNOWN_AGE_MS }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private suspend fun requestCurrentLocation(manager: LocationManager, provider: String): Location? =
        withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
            suspendCancellableCoroutine<Location?> { continuation ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val signal = CancellationSignal()
                    manager.getCurrentLocation(
                        provider,
                        signal,
                        ContextCompat.getMainExecutor(context),
                    ) { location ->
                        if (continuation.isActive) continuation.resume(location)
                    }
                    continuation.invokeOnCancellation { signal.cancel() }
                } else {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            manager.removeUpdates(this)
                            if (continuation.isActive) continuation.resume(location)
                        }

                        override fun onProviderEnabled(provider: String) = Unit

                        override fun onProviderDisabled(provider: String) = Unit

                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                    }
                    manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    continuation.invokeOnCancellation { manager.removeUpdates(listener) }
                }
            }
        }

    private companion object {
        const val LOCATION_TIMEOUT_MS = 8_000L
        const val MAX_LAST_KNOWN_AGE_MS = 10 * 60 * 1000L
    }
}
