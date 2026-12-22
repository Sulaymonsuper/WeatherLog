package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Источник правды для экрана — кэш (Room): список наблюдается прямо из него, а Room сам
 * присылает новую версию после каждой записи. Все обращения к серверу идут через [queue]:
 * операции выполняются строго по одной, с повторами при ошибках. Зависимости приходят
 * через конструктор.
 *
 * Mutex сериализует цепочки «прочитать из кэша → изменить → записать».
 *
 * @param nowSeconds текущее Unix-время в секундах (для меток created_at / changed_at).
 */
class DefaultObservationsRepository(
    private val cache: ObservationsCache,
    private val backend: ObservationsBackend,
    private val queue: SyncQueue,
    private val backupStore: LocalBackupStore,
    private val nowSeconds: () -> Long,
) : ObservationsRepository {

    private val mutex = Mutex()

    /**
     * Поколение локальных данных. Растёт при смене учётных данных (OAuth-профиля), чтобы
     * уже отправленный старым профилем Sync не записал свой ответ обратно в кэш нового.
     */
    @Volatile
    private var generation = 0L

    override val syncMessages: Flow<String> = queue.problems

    init {
        queue.start { operation -> execute(operation) }
    }

    override fun observeObservations(): Flow<List<WeatherObservation>> = cache.observeAll()

    override suspend fun getObservation(uid: String): WeatherObservation? = cache.load(uid)

    override suspend fun save(item: WeatherObservation) {
        val saved = mutex.withLock {
            val stamped = stamp(item, existing = cache.load(item.uid))
            cache.save(stamped)
            stamped
        }
        queue.enqueue(PendingOperation.Upsert(saved.uid))
    }

    override suspend fun delete(uid: String) {
        mutex.withLock { cache.delete(uid) }
        queue.enqueue(PendingOperation.Delete(uid))
    }

    override suspend fun restore(item: WeatherObservation, index: Int) {
        val stamped = stamp(item, existing = null)
        mutex.withLock { cache.saveAll(cache.loadAll().inserted(stamped, index)) }
        queue.enqueue(PendingOperation.Upsert(stamped.uid))
    }

    override suspend fun refreshFromBackend() {
        queue.enqueue(PendingOperation.Sync)
    }

    /**
     * Смена учётных данных (вход/выход Яндекс ID): кэш и очередь предыдущего профиля
     * больше не должны попасть на сервер под новым токеном. Сначала увеличиваем поколение
     * и очищаем кэш/ревизию, затем отменяем очередь (включая выполняющуюся операцию).
     */
    override suspend fun clearLocalData() {
        mutex.withLock {
            generation++
            cache.saveAll(emptyList())
            backend.resetRevision()
        }
        queue.clear()
    }

    override suspend fun checkBackendAuth() {
        backend.checkAuth()
    }

    override suspend fun awaitPendingSync() {
        queue.awaitIdle()
    }

    override suspend fun saveLocalBackup(profileKey: String) {
        val observations = mutex.withLock { cache.loadAll() }
        backupStore.save(profileKey, observations, queue.snapshot())
    }

    override suspend fun restoreLocalBackup(profileKey: String): Boolean {
        val backup = backupStore.restore(profileKey) ?: return false
        mutex.withLock { cache.saveAll(backup.observations) }
        queue.restore(backup.operations)
        return true
    }

    // ---------- выполнение операций очереди ----------

    private suspend fun execute(operation: PendingOperation) {
        when (operation) {
            is PendingOperation.Upsert -> {
                // Берём актуальную версию из кэша; если наблюдение уже удалено — отправлять нечего.
                val item = cache.load(operation.uid) ?: return
                backend.upsert(item)
            }
            is PendingOperation.Delete -> backend.delete(operation.uid)
            PendingOperation.Sync -> sync()
        }
    }

    /**
     * «Верим серверу»: отправляем локальный список, итог сервера заменяет локальный,
     * но правки, сделанные пока шёл запрос, не теряются ([mergeSyncResult]).
     *
     * Если за время запроса сменились учётные данные (поколение выросло), ответ старого
     * профиля игнорируется: иначе PATCH/ответ предыдущего аккаунта попал бы в новый кэш.
     */
    private suspend fun sync() {
        val (startGeneration, sent) = mutex.withLock {
            generation to cache.loadAll()
        }
        val result = backend.sync(sent)
        mutex.withLock {
            if (startGeneration != generation) return
            val current = cache.loadAll()
            val merged = mergeSyncResult(current, sent, result)
            if (merged != current) cache.saveAll(merged)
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
}
