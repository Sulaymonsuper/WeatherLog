package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.IOException

/**
 * Кэш на [FileStorage]. Диспетчер приходит через конструктор (в приложении — Dispatchers.IO,
 * в тестах — тестовый); Mutex исключает одновременный доступ к файлу из разных корутин.
 */
class FileObservationsCache(
    private val storage: FileStorage,
    private val ioDispatcher: CoroutineDispatcher,
) : ObservationsCache {

    private val mutex = Mutex()
    private var loaded = false

    override suspend fun loadAll(): List<WeatherObservation> = onIo {
        storage.load()
        loaded = true
        storage.items
    }

    override suspend fun saveAll(items: List<WeatherObservation>) = onIo {
        storage.clear()
        loaded = true
        items.forEach { storage.add(it) }
        flush()
    }

    override suspend fun load(uid: String): WeatherObservation? = onIo {
        ensureLoaded()
        storage.items.firstOrNull { it.uid == uid }
    }

    override suspend fun save(item: WeatherObservation) = onIo {
        ensureLoaded()
        storage.add(item)
        flush()
    }

    override suspend fun delete(uid: String) = onIo {
        ensureLoaded()
        storage.remove(uid)
        flush()
    }

    private fun ensureLoaded() {
        if (!loaded) {
            storage.load()
            loaded = true
        }
    }

    private fun flush() {
        if (!storage.save()) throw IOException("Не удалось сохранить данные на устройстве")
    }

    private suspend fun <T> onIo(block: () -> T): T =
        withContext(ioDispatcher) { mutex.withLock { block() } }
}
