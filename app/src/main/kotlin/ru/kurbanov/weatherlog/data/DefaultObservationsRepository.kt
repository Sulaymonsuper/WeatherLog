package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Источник правды для экрана — кэш; в памяти держится его копия в виде [MutableStateFlow]
 * (null — кэш ещё не прочитан). Все обращения к серверу идут через [queue]: операции
 * выполняются строго по очереди, с повторами при ошибках. Зависимости приходят через
 * конструктор.
 *
 * @param nowSeconds текущее Unix-время в секундах (для меток created_at / changed_at).
 */
class DefaultObservationsRepository(
    private val cache: ObservationsCache,
    private val backend: ObservationsBackend,
    private val queue: SyncQueue,
    private val nowSeconds: () -> Long,
) : ObservationsRepository {

    private val mutex = Mutex()
    private val items = MutableStateFlow<List<WeatherObservation>?>(null)

    override val syncMessages: Flow<String> = queue.problems

    init {
        queue.start { operation -> execute(operation) }
    }

    override fun observeObservations(): Flow<List<WeatherObservation>> =
        items.onStart { ensureLoaded() }.filterNotNull()

    override suspend fun getObservation(uid: String): WeatherObservation? =
        mutex.withLock {
            loadLocked()
            cache.load(uid)
        }

    override suspend fun save(item: WeatherObservation) {
        val stamped = mutex.withLock {
            loadLocked()
            val existing = current().firstOrNull { it.uid == item.uid }
            val result = stamp(item, existing)
            cache.save(result)
            items.value = current().upserted(result)
            result
        }
        queue.enqueue(PendingOperation.Upsert(stamped.uid))
    }

    override suspend fun delete(uid: String) {
        mutex.withLock {
            loadLocked()
            cache.delete(uid)
            items.value = current().filterNot { it.uid == uid }
        }
        queue.enqueue(PendingOperation.Delete(uid))
    }

    override suspend fun restore(item: WeatherObservation, index: Int) {
        val stamped = stamp(item, existing = null)
        mutex.withLock {
            loadLocked()
            val updated = current().inserted(stamped, index)
            cache.saveAll(updated)
            items.value = updated
        }
        queue.enqueue(PendingOperation.Upsert(stamped.uid))
    }

    override suspend fun refreshFromBackend() {
        ensureLoaded()
        queue.enqueue(PendingOperation.Sync)
    }

    // ---------- выполнение операций очереди ----------

    private suspend fun execute(operation: PendingOperation) {
        when (operation) {
            is PendingOperation.Upsert -> {
                // Берём актуальную версию из кэша; если наблюдение уже удалено — отправлять нечего.
                val item = mutex.withLock {
                    loadLocked()
                    current().firstOrNull { it.uid == operation.uid }
                } ?: return
                backend.upsert(item)
            }
            is PendingOperation.Delete -> backend.delete(operation.uid)
            PendingOperation.Sync -> sync()
        }
    }

    /**
     * «Верим серверу»: отправляем локальный список, итог сервера заменяет локальный,
     * но правки, сделанные за время запроса, не теряются ([mergeSyncResult]).
     */
    private suspend fun sync() {
        val sent = mutex.withLock {
            loadLocked()
            current()
        }
        val result = backend.sync(sent)
        mutex.withLock {
            val merged = mergeSyncResult(current(), sent, result)
            if (merged != current()) {
                cache.saveAll(merged)
                items.value = merged
            }
        }
    }

    /** Проставляет метки времени; changed_at строго растёт, чтобы сервер не счёл правку «не новее». */
    private fun stamp(item: WeatherObservation, existing: WeatherObservation?): WeatherObservation {
        val now = nowSeconds()
        val previousChange = existing?.changedAt ?: item.changedAt
        val created = existing?.createdAt?.takeIf { it != 0L }
            ?: item.createdAt.takeIf { it != 0L }
            ?: now
        return item.copy(createdAt = created, changedAt = maxOf(now, previousChange + 1))
    }

    private suspend fun ensureLoaded() = mutex.withLock { loadLocked() }

    // Вызывать только под mutex.
    private suspend fun loadLocked() {
        if (items.value == null) items.value = cache.loadAll()
    }

    private fun current(): List<WeatherObservation> = items.value.orEmpty()
}
