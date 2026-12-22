package ru.kurbanov.weatherlog.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation

/** Кэш на Room в базе «в памяти»: порядок, изменение на месте, удаление, замена списка, Flow. */
@RunWith(AndroidJUnit4::class)
class RoomObservationsCacheTest {

    private lateinit var db: AppDatabase
    private lateinit var cache: RoomObservationsCache

    private fun obs(uid: String, text: String = "text $uid") =
        WeatherObservation(text, Intensity.NORMAL, uid = uid)

    @Before
    fun createDb() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        cache = RoomObservationsCache(db.observationDao())
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun savedItemsKeepInsertionOrder() = runBlocking {
        cache.save(obs("1"))
        cache.save(obs("2"))
        cache.save(obs("3"))
        assertEquals(listOf("1", "2", "3"), cache.loadAll().map { it.uid })
    }

    @Test
    fun savingAnExistingItemChangesItInPlace() = runBlocking {
        cache.save(obs("1"))
        cache.save(obs("2"))

        cache.save(obs("1", "edited"))

        assertEquals(listOf("edited", "text 2"), cache.loadAll().map { it.text })
        assertEquals("edited", cache.load("1")?.text)
    }

    @Test
    fun deleteRemovesOnlyThatItem() = runBlocking {
        cache.save(obs("1"))
        cache.save(obs("2"))

        cache.delete("1")

        assertEquals(listOf("2"), cache.loadAll().map { it.uid })
        assertNull(cache.load("1"))
    }

    @Test
    fun saveAllReplacesContentAndKeepsTheGivenOrder() = runBlocking {
        cache.save(obs("old"))

        cache.saveAll(listOf(obs("b"), obs("a"), obs("c")))

        assertEquals(listOf("b", "a", "c"), cache.loadAll().map { it.uid })
    }

    @Test
    fun observeAllEmitsTheNewListAfterEveryChange() = runBlocking {
        cache.save(obs("1"))
        assertEquals(listOf("1"), cache.observeAll().first().map { it.uid })

        cache.save(obs("2"))
        assertEquals(listOf("1", "2"), cache.observeAll().first().map { it.uid })
    }
}
