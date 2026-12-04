package ru.kurbanov.weatherlog.list

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.File

class FileObservationsServiceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun service(dispatcher: kotlinx.coroutines.CoroutineDispatcher) =
        FileObservationsService(FileStorage(File(tmp.root, "obs.json")), dispatcher)

    @Test
    fun `save then load returns the item as a Loaded action`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val item = WeatherObservation("Ясно", Intensity.NORMAL, uid = "1")

        assertEquals(ListAction.Persisted, service(dispatcher).save(item))
        // новый экземпляр сервиса читает тот же файл
        assertEquals(ListAction.Loaded(7, listOf(item)), service(dispatcher).load(7))
    }
}
