package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.flow.Flow
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Репозиторий: объединяет локальный кэш и сеть.
 *
 * - список наблюдаем ([observeObservations] — Flow: текущее содержимое и новые версии
 *   после каждого изменения);
 * - разовый запрос и команды — suspend;
 * - команды сначала обновляют кэш (и Flow), затем вызывают сетевую заглушку. Если сеть
 *   упала, [java.io.IOException] выбрасывается ПОСЛЕ локального изменения: данные из кэша
 *   остаются на экране.
 */
interface ObservationsRepository {
    fun observeObservations(): Flow<List<WeatherObservation>>

    suspend fun getObservation(uid: String): WeatherObservation?

    suspend fun save(item: WeatherObservation)

    suspend fun delete(uid: String)

    /** Возвращает удалённое наблюдение на прежнее место (для «Отменить»). */
    suspend fun restore(item: WeatherObservation, index: Int)

    suspend fun refreshFromBackend()
}
