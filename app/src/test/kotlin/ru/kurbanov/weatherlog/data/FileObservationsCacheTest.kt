@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.File

class FileObservationsCacheTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun obs(uid: String) = WeatherObservation("text $uid", Intensity.NORMAL, uid = uid)

    private fun newCache(dispatcher: kotlinx.coroutines.CoroutineDispatcher) =
        FileObservationsCache(FileStorage(File(tmp.root, "obs.json")), dispatcher)

    @Test
    fun `save load and delete work through a fresh instance`() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        newCache(d).save(obs("1"))
        newCache(d).save(obs("2"))

        val reader = newCache(d)
        assertEquals(listOf(obs("1"), obs("2")), reader.loadAll())
        assertEquals(obs("2"), reader.load("2"))

        reader.delete("1")
        assertEquals(listOf(obs("2")), newCache(d).loadAll())
        assertNull(newCache(d).load("1"))
    }

    @Test
    fun `saveAll replaces the whole content`() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        newCache(d).save(obs("old"))

        newCache(d).saveAll(listOf(obs("a"), obs("b")))

        assertEquals(listOf(obs("a"), obs("b")), newCache(d).loadAll())
    }

    @Test
    fun `load from missing file gives empty list`() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        assertEquals(emptyList<WeatherObservation>(), newCache(d).loadAll())
    }
}
