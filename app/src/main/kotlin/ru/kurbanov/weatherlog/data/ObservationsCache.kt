package ru.kurbanov.weatherlog.data

import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.IOException

/**
 * Локальный кэш наблюдений. Все функции main-safe: тяжёлая работа с файлом уходит на
 * Dispatchers.IO внутри самих функций, вызывать их можно из любого потока.
 * Ошибки записи — [IOException].
 */
interface ObservationsCache {
    suspend fun loadAll(): List<WeatherObservation>

    /** Полностью заменяет содержимое кэша списком [items]. */
    suspend fun saveAll(items: List<WeatherObservation>)

    suspend fun load(uid: String): WeatherObservation?

    /** Создаёт или заменяет наблюдение с тем же uid. */
    suspend fun save(item: WeatherObservation)

    suspend fun delete(uid: String)
}
