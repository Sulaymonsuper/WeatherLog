package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Единственный источник правды для списка — кэш; в памяти держится его актуальная копия
 * в виде [MutableStateFlow] (null — кэш ещё не прочитан). Зависимости приходят через
 * конструктор. Работа с файлом и потоками — внутри кэша, поэтому репозиторий main-safe.
 */
class DefaultObservationsRepository(
    private val cache: ObservationsCache,
    private val backend: ObservationsBackend,
) : ObservationsRepository {

    private val mutex = Mutex()
    private val items = MutableStateFlow<List<WeatherObservation>?>(null)

    override fun observeObservations(): Flow<List<WeatherObservation>> =
        items.onStart { ensureLoaded() }.filterNotNull()

    override suspend fun getObservation(uid: String): WeatherObservation? =
        mutex.withLock {
            loadLocked()
            cache.load(uid)
        }

    override suspend fun save(item: WeatherObservation) {
        mutex.withLock {
            loadLocked()
            cache.save(item)
            items.value = current().upserted(item)
        }
        backend.push(listOf(item))
    }

    override suspend fun delete(uid: String) {
        mutex.withLock {
            loadLocked()
            cache.delete(uid)
            items.value = current().filterNot { it.uid == uid }
        }
        backend.delete(uid)
    }

    override suspend fun restore(item: WeatherObservation, index: Int) {
        mutex.withLock {
            loadLocked()
            val updated = current().inserted(item, index)
            cache.saveAll(updated)
            items.value = updated
        }
        backend.push(listOf(item))
    }

    /**
     * Заглушка бэкенда данных не возвращает, а настоящий ответ сливается в кэш по uid:
     * локальные наблюдения при этом не теряются.
     */
    override suspend fun refreshFromBackend() {
        ensureLoaded()
        val remote = backend.fetchAll()
        if (remote.isEmpty()) return
        mutex.withLock {
            val merged = remote.fold(current()) { acc, item -> acc.upserted(item) }
            cache.saveAll(merged)
            items.value = merged
        }
    }

    private suspend fun ensureLoaded() = mutex.withLock { loadLocked() }

    // Вызывать только под mutex.
    private suspend fun loadLocked() {
        if (items.value == null) items.value = cache.loadAll()
    }

    private fun current(): List<WeatherObservation> = items.value.orEmpty()
}
