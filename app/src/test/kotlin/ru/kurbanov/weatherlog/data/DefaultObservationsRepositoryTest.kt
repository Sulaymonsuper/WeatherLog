package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.IOException

class DefaultObservationsRepositoryTest {

    private fun obs(uid: String, text: String = "text $uid") =
        WeatherObservation(text, Intensity.NORMAL, uid = uid)

    private class InMemoryCache(initial: List<WeatherObservation> = emptyList()) : ObservationsCache {
        var stored: List<WeatherObservation> = initial
        override suspend fun loadAll() = stored
        override suspend fun saveAll(items: List<WeatherObservation>) { stored = items }
        override suspend fun load(uid: String) = stored.firstOrNull { it.uid == uid }
        override suspend fun save(item: WeatherObservation) { stored = stored.upserted(item) }
        override suspend fun delete(uid: String) { stored = stored.filterNot { it.uid == uid } }
    }

    private class FakeBackend(
        var failPush: Boolean = false,
        val remote: List<WeatherObservation> = emptyList(),
    ) : ObservationsBackend {
        val pushed = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        override suspend fun fetchAll() = remote
        override suspend fun push(items: List<WeatherObservation>) {
            pushed += items.map { it.uid }
            if (failPush) throw IOException("offline")
        }
        override suspend fun delete(uid: String) { deleted += uid }
    }

    @Test
    fun `observe emits the cache content first`() = runTest {
        val repo = DefaultObservationsRepository(InMemoryCache(listOf(obs("1"))), FakeBackend())
        assertEquals(listOf(obs("1")), repo.observeObservations().first())
    }

    @Test
    fun `save updates cache and flow and pushes to backend`() = runTest {
        val cache = InMemoryCache()
        val backend = FakeBackend()
        val repo = DefaultObservationsRepository(cache, backend)

        repo.save(obs("1"))

        assertEquals(listOf(obs("1")), cache.stored)
        assertEquals(listOf(obs("1")), repo.observeObservations().first())
        assertEquals(listOf("1"), backend.pushed)
    }

    @Test
    fun `network failure keeps local data and still throws`() = runTest {
        val cache = InMemoryCache()
        val repo = DefaultObservationsRepository(cache, FakeBackend(failPush = true))

        var thrown: IOException? = null
        try {
            repo.save(obs("1"))
        } catch (e: IOException) {
            thrown = e
        }

        assertNotNull(thrown)
        assertEquals(listOf(obs("1")), cache.stored)
        assertEquals(listOf(obs("1")), repo.observeObservations().first())
    }

    @Test
    fun `delete removes from cache and flow and notifies backend`() = runTest {
        val cache = InMemoryCache(listOf(obs("1"), obs("2")))
        val backend = FakeBackend()
        val repo = DefaultObservationsRepository(cache, backend)

        repo.delete("1")

        assertEquals(listOf(obs("2")), cache.stored)
        assertEquals(listOf(obs("2")), repo.observeObservations().first())
        assertEquals(listOf("1"), backend.deleted)
    }

    @Test
    fun `restore puts the item back at its position`() = runTest {
        val cache = InMemoryCache(listOf(obs("1"), obs("3")))
        val repo = DefaultObservationsRepository(cache, FakeBackend())

        repo.restore(obs("2"), 1)

        assertEquals(listOf(obs("1"), obs("2"), obs("3")), cache.stored)
    }

    @Test
    fun `refresh merges remote items into the cache and keeps local ones`() = runTest {
        val cache = InMemoryCache(listOf(obs("1"), obs("2", "old")))
        val backend = FakeBackend(remote = listOf(obs("2", "new"), obs("3")))
        val repo = DefaultObservationsRepository(cache, backend)

        repo.refreshFromBackend()

        assertEquals(listOf(obs("1"), obs("2", "new"), obs("3")), cache.stored)
    }

    @Test
    fun `refresh with empty answer changes nothing`() = runTest {
        val cache = InMemoryCache(listOf(obs("1")))
        val repo = DefaultObservationsRepository(cache, FakeBackend())

        repo.refreshFromBackend()

        assertEquals(listOf(obs("1")), cache.stored)
    }

    @Test
    fun `get observation reads a single item from the cache`() = runTest {
        val repo = DefaultObservationsRepository(InMemoryCache(listOf(obs("1"))), FakeBackend())
        assertEquals(obs("1"), repo.getObservation("1"))
        assertNull(repo.getObservation("nope"))
    }
}
