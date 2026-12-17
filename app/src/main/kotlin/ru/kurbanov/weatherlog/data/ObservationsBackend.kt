package ru.kurbanov.weatherlog.data

import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.IOException

/** Сетевой слой. Ошибки связи — [IOException]. */
interface ObservationsBackend {
    suspend fun fetchAll(): List<WeatherObservation>

    suspend fun push(items: List<WeatherObservation>)

    suspend fun delete(uid: String)
}
