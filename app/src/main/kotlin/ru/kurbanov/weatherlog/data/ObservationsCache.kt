package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.flow.Flow
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.IOException

/**
 * Локальный кэш наблюдений и единственный источник правды для списка. Все функции main-safe.
 * Реализация — Room ([ru.kurbanov.weatherlog.data.local.RoomObservationsCache]).
 * Ошибки записи — [IOException] или исключения базы.
 */
interface ObservationsCache {
    /** Наблюдаемый список: текущее содержимое и новая версия после каждого изменения. */
    fun observeAll(): Flow<List<WeatherObservation>>

    suspend fun loadAll(): List<WeatherObservation>

    /** Полностью заменяет содержимое кэша списком [items] (порядок сохраняется). */
    suspend fun saveAll(items: List<WeatherObservation>)

    suspend fun load(uid: String): WeatherObservation?

    /** Создаёт дело (в конец списка) или изменяет существующее на его месте. */
    suspend fun save(item: WeatherObservation)

    suspend fun delete(uid: String)
}
