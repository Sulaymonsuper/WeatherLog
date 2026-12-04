package ru.kurbanov.weatherlog.list

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Реализация поверх [FileStorage]. Все зависимости приходят через конструктор — значений
 * по умолчанию нет, собирает их контейнер (AppGraph). Работа с файлом уходит на
 * [ioDispatcher]; Mutex исключает одновременный доступ к FileStorage из разных корутин.
 */
class FileObservationsService(
    private val storage: FileStorage,
    private val ioDispatcher: CoroutineDispatcher,
) : ObservationsService {

    private val mutex = Mutex()

    override suspend fun load(requestId: Int): ListAction = withStorage {
        storage.load()
        ListAction.Loaded(requestId, storage.items)
    }

    override suspend fun save(item: WeatherObservation): ListAction = withStorage {
        storage.add(item)
        persisted()
    }

    override suspend fun delete(uid: String): ListAction = withStorage {
        storage.remove(uid)
        persisted()
    }

    override suspend fun restore(item: WeatherObservation, index: Int): ListAction = withStorage {
        storage.insert(item, index)
        persisted()
    }

    private fun persisted(): ListAction =
        if (storage.save()) ListAction.Persisted else ListAction.Failed("Не удалось сохранить изменения")

    private suspend fun withStorage(block: () -> ListAction): ListAction =
        withContext(ioDispatcher) { mutex.withLock { block() } }
}
