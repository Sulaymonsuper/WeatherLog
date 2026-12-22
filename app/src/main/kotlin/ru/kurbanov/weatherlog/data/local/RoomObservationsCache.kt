package ru.kurbanov.weatherlog.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.kurbanov.weatherlog.data.ObservationsCache
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Кэш на Room вместо файла. Интерфейс [ObservationsCache] не изменился, поэтому репозиторий,
 * ViewModel и экраны остались прежними. Suspend-методы DAO main-safe: Room сам уводит запросы
 * с главного потока.
 *
 * Записи в кэш сериализует репозиторий (Mutex), поэтому «прочитать позицию и записать»
 * в [save] не гоняется само с собой.
 */
class RoomObservationsCache(private val dao: ObservationDao) : ObservationsCache {

    override fun observeAll(): Flow<List<WeatherObservation>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun loadAll(): List<WeatherObservation> = dao.getAll().map { it.toDomain() }

    override suspend fun saveAll(items: List<WeatherObservation>) {
        dao.replaceAll(items.mapIndexed { index, item -> item.toEntity(index) })
    }

    override suspend fun load(uid: String): WeatherObservation? = dao.get(uid)?.toDomain()

    /** Существующее дело обновляется на своём месте, новое добавляется в конец списка. */
    override suspend fun save(item: WeatherObservation) {
        val position = dao.getPosition(item.uid)
        if (position != null) {
            dao.update(item.toEntity(position))
        } else {
            dao.upsert(item.toEntity((dao.maxPosition() ?: -1) + 1))
        }
    }

    override suspend fun delete(uid: String) = dao.delete(uid)
}
