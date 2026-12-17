package ru.kurbanov.weatherlog.data.weather

import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation

/** Текущая погода, полученная из сети. */
data class CurrentWeather(
    val temperatureC: Int,
    val condition: String,
    val intensity: Intensity,
    val place: String? = null,
) {
    /** Короткое описание для снекбара и текста наблюдения. */
    val summary: String
        get() = buildString {
            append(formatTemperature(temperatureC))
            append(", ")
            append(condition.lowercase())
            if (!place.isNullOrBlank()) {
                append(", ")
                append(place)
            }
        }

    /** Превращает погоду в обычное наблюдение дневника. */
    fun toObservation(): WeatherObservation = WeatherObservation(
        text = "Погода: $summary",
        intensity = intensity,
    )
}

private fun formatTemperature(temperatureC: Int): String =
    if (temperatureC > 0) "+$temperatureC°C" else "$temperatureC°C"

/**
 * Яндекс при неопределённом по IP городе отдаёт Москву — это повод уточнить
 * местоположение через геолокацию устройства.
 */
fun CurrentWeather.isLikelyDefaultLocation(): Boolean =
    place.isNullOrBlank() || place.equals("Москва", ignoreCase = true)
