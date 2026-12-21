package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.flow.Flow
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Репозиторий: объединяет локальный кэш и сервер.
 *
 * - список наблюдаем ([observeObservations] — Flow: текущее содержимое и новые версии
 *   после каждого изменения);
 * - команды сначала обновляют кэш (и Flow) и сразу возвращаются; отправка на сервер идёт
 *   в фоне через очередь с повторами, ошибки связи экран не блокируют;
 * - сообщения о проблемах синхронизации приходят отдельным потоком [syncMessages].
 */
interface ObservationsRepository {
    fun observeObservations(): Flow<List<WeatherObservation>>

    /** Одноразовые сообщения для пользователя о ходе синхронизации (ошибки связи, токена и т.п.). */
    val syncMessages: Flow<String>

    suspend fun getObservation(uid: String): WeatherObservation?

    suspend fun save(item: WeatherObservation)

    suspend fun delete(uid: String)

    /** Возвращает удалённое наблюдение на прежнее место (для «Отменить»). */
    suspend fun restore(item: WeatherObservation, index: Int)

    /** Ставит в очередь полную синхронизацию с сервером («верим серверу»). */
    suspend fun refreshFromBackend()
}
