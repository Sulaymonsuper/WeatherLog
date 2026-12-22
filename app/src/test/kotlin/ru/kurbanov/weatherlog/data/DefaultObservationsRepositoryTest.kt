@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation

class DefaultObservationsRepositoryTest {

    private fun obs(uid: String, text: String = "text $uid") =
        WeatherObservation(text, Intensity.NORMAL, uid = uid)

    private class InMemoryCache(initial: List<WeatherObservation> = emptyList()) : ObservationsCache {
        private val state = MutableStateFlow(initial)
        val stored: List<WeatherObservation> get() = state.value

        override fun observeAll(): Flow<List<WeatherObservation>> = state
        override suspend fun loadAll() = state.value
        override suspend fun saveAll(items: List<WeatherObservation>) { state.value = items }
        override suspend fun load(uid: String) = state.value.firstOrNull { it.uid == uid }
        override suspend fun save(item: WeatherObservation) { state.value = state.value.upserted(item) }
        override suspend fun delete(uid: String) { state.value = state.value.filterNot { it.uid == uid } }
    }

    private class InMemoryOpsStore : PendingOperationsStore {
        override suspend fun load(): List<PendingOperation> = emptyList()
        override suspend fun save(operations: List<PendingOperation>) = Unit
    }

    private class FakeBackend : ObservationsBackend {
        val upserts = mutableListOf<WeatherObservation>()
        val deletes = mutableListOf<String>()
        val syncs = mutableListOf<List<WeatherObservation>>()
        var syncResult: (List<WeatherObservation>) -> List<WeatherObservation> = { it }
        var syncGate: CompletableDeferred<Unit>? = null
        var revisionResets = 0

        override fun resetRevision() {
            revisionResets++
        }

        override suspend fun sync(local: List<WeatherObservation>): List<WeatherObservation> {
            syncs += local
            syncGate?.await()
            return syncResult(local)
        }

        override suspend fun upsert(item: WeatherObservation) { upserts += item }
        override suspend fun delete(uid: String) { deletes += uid }
    }

    private class InMemoryBackupStore : LocalBackupStore {
        private val backups = mutableMapOf<String, LocalBackup>()

        override suspend fun save(
            profileKey: String,
            observations: List<WeatherObservation>,
            operations: List<PendingOperation>,
        ) {
            backups[profileKey] = LocalBackup(observations, operations)
        }

        override suspend fun restore(profileKey: String): LocalBackup? = backups.remove(profileKey)
    }

    private class Fixture(scope: kotlinx.coroutines.CoroutineScope, initial: List<WeatherObservation> = emptyList()) {
        val cache = InMemoryCache(initial)
        val backend = FakeBackend()
        val backup = InMemoryBackupStore()
        var now = 1_000L
        val repository = DefaultObservationsRepository(
            cache = cache,
            backend = backend,
            queue = SyncQueue(InMemoryOpsStore(), scope, listOf(100L)),
            backupStore = backup,
            nowSeconds = { now },
        )
    }

    @Test
    fun `observe emits the cache content first`() = runTest {
        val f = Fixture(backgroundScope, listOf(obs("1")))
        assertEquals(listOf(obs("1")), f.repository.observeObservations().first())
    }

    @Test
    fun `save stamps timestamps, updates cache and flow and sends the item to the backend`() = runTest {
        val f = Fixture(backgroundScope)

        f.repository.save(obs("1"))
        runCurrent()

        val expected = obs("1").copy(createdAt = 1_000L, changedAt = 1_000L)
        assertEquals(listOf(expected), f.cache.stored)
        assertEquals(listOf(expected), f.repository.observeObservations().first())
        assertEquals(listOf(expected), f.backend.upserts)
    }

    @Test
    fun `editing keeps created_at and moves changed_at strictly forward`() = runTest {
        val f = Fixture(backgroundScope)
        f.repository.save(obs("1"))

        f.repository.save(obs("1", "edited")) // то же «сейчас» — changed_at всё равно должен вырасти
        runCurrent()

        val saved = f.cache.stored.single()
        assertEquals("edited", saved.text)
        assertEquals(1_000L, saved.createdAt)
        assertEquals(1_001L, saved.changedAt)
    }

    @Test
    fun `delete removes from cache and flow and sends a delete to the backend`() = runTest {
        val f = Fixture(backgroundScope, listOf(obs("1"), obs("2")))

        f.repository.delete("1")
        runCurrent()

        assertEquals(listOf(obs("2")), f.cache.stored)
        assertEquals(listOf(obs("2")), f.repository.observeObservations().first())
        assertEquals(listOf("1"), f.backend.deletes)
    }

    @Test
    fun `restore puts the item back at its position and uploads it`() = runTest {
        val f = Fixture(backgroundScope, listOf(obs("1"), obs("3")))

        f.repository.restore(obs("2"), 1)
        runCurrent()

        assertEquals(listOf("1", "2", "3"), f.cache.stored.map { it.uid })
        assertEquals(listOf("2"), f.backend.upserts.map { it.uid })
    }

    @Test
    fun `refresh syncs and trusts the server answer`() = runTest {
        val f = Fixture(backgroundScope, listOf(obs("1", "old"), obs("2")))
        f.backend.syncResult = { listOf(obs("1", "from server"), obs("9")) } // 2 сервер удалил, 9 пришёл с другого устройства

        f.repository.refreshFromBackend()
        runCurrent()

        assertEquals(listOf(obs("1", "old"), obs("2")), f.backend.syncs.single())
        assertEquals(listOf(obs("1", "from server"), obs("9")), f.repository.observeObservations().first())
        assertEquals(listOf(obs("1", "from server"), obs("9")), f.cache.stored)
    }

    @Test
    fun `edit made during a sync is not lost and goes to the server afterwards`() = runTest {
        val f = Fixture(backgroundScope, listOf(obs("a", "v1")))
        val gate = CompletableDeferred<Unit>()
        f.backend.syncGate = gate
        f.backend.syncResult = { listOf(obs("a", "server version")) }

        f.repository.refreshFromBackend()
        runCurrent() // sync начался и ждёт ответа сервера
        f.repository.save(obs("a", "v2")) // правка во время запроса
        gate.complete(Unit)
        runCurrent()

        assertEquals("v2", f.repository.observeObservations().first().single().text)
        assertEquals(listOf("v2"), f.backend.upserts.map { it.text })
    }

    @Test
    fun `get observation reads a single item from the cache`() = runTest {
        val f = Fixture(backgroundScope, listOf(obs("1")))
        assertEquals(obs("1"), f.repository.getObservation("1"))
        assertNull(f.repository.getObservation("nope"))
    }

    @Test
    fun `credential change clears local cache, pending queue and server revision`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val f = Fixture(backgroundScope, listOf(obs("old")))
        f.backend.syncGate = gate

        f.repository.refreshFromBackend() // Sync старого профиля уже выполняется
        runCurrent()
        f.repository.save(obs("new", "local")) // отложено в очереди за Sync
        f.repository.clearLocalData()
        gate.complete(Unit)
        runCurrent()

        assertTrue(f.cache.stored.isEmpty())
        assertEquals(1, f.backend.revisionResets)
        assertTrue(f.backend.upserts.isEmpty()) // операция нового/старого профиля не отправилась
    }

    @Test
    fun `local backup preserves unsynced notes and restores their pending operation`() = runTest {
        val f = Fixture(backgroundScope, listOf(obs("1")))
        f.repository.save(obs("2"))

        f.repository.saveLocalBackup("yandex:1")
        f.repository.clearLocalData()
        assertTrue(f.cache.stored.isEmpty())

        assertTrue(f.repository.restoreLocalBackup("yandex:1"))
        assertEquals(listOf("1", "2"), f.cache.stored.map { it.uid })
        runCurrent()
        assertEquals(listOf("2"), f.backend.upserts.map { it.uid })
    }
}
