package ru.kurbanov.weatherlog.data.weather

/** Координаты для запроса погоды. */
data class WeatherCoordinates(val latitude: Double, val longitude: Double)

/**
 * Геолокация устройства. Если разрешение не выдано, [hasLocationPermission] = false,
 * а [getCoordinates] возвращает null — тогда погода берётся по IP.
 */
interface LocationProvider {
    fun hasLocationPermission(): Boolean
    suspend fun getCoordinates(): WeatherCoordinates?
}
