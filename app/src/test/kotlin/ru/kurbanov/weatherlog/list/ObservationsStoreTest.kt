@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ru.kurbanov.weatherlog.list

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kurbanov.weatherlog.data.ObservationsRepository
import ru.kurbanov.weatherlog.data.weather.CurrentWeather
import ru.kurbanov.weatherlog.data.weather.LocationProvider
import ru.kurbanov.weatherlog.data.weather.WeatherCoordinates
import ru.kurbanov.weatherlog.data.weather.WeatherService
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.IOException

class ObservationsStoreTest {

    private fun obs(uid: String) = WeatherObservation("text $uid", Intensity.NORMAL, uid = uid)

    /** Поддельный репозиторий: список в MutableStateFlow, задержки refresh и ошибку save задаёт тест. */
    private class FakeRepository(
        initial: List<WeatherObservation> = emptyList(),
        private val refreshDelays: List<Long> = emptyList(),
        private val refreshErrors: List<IOException?> = emptyList(),
        private val saveError: IOException? = null,
    ) : ObservationsRepository {
        private val items = MutableStateFlow(initial)
        val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
        override val syncMessages: Flow<String> = messages
        private var refreshCount = 0
        val calls = mutableListOf<String>()

        override fun observeObservations(): Flow<List<WeatherObservation>> = items

        override suspend fun getObservation(uid: String) = items.value.firstOrNull { it.uid == uid }

        override suspend fun save(item: WeatherObservation) {
            calls += "save(${item.uid})"
            saveError?.let { throw it }
            items.value = items.value.filterNot { it.uid == item.uid } + item
        }

        override suspend fun delete(uid: String) {
            calls += "delete($uid)"
            items.value = items.value.filterNot { it.uid == uid }
        }

        override suspend fun restore(item: WeatherObservation, index: Int) {
            calls += "restore(${item.uid},$index)"
            items.value = items.value.toMutableList().also { it.add(index, item) }
        }

        override suspend fun refreshFromBackend() {
            calls += "refresh"
            val index = refreshCount++
            delay(refreshDelays.getOrElse(index) { 0L })
            refreshErrors.getOrNull(index)?.let { throw it }
        }

        override suspend fun clearLocalData() {
            calls += "clearLocalData"
            items.value = emptyList()
        }
    }

    private class FakeWeatherService(
        private val weather: CurrentWeather = CurrentWeather(
            temperatureC = 7,
            condition = "Небольшой дождь",
            intensity = Intensity.MILD,
            place = "Казань",
        ),
        private val weatherByCoordinates: CurrentWeather? = null,
        private val error: IOException? = null,
    ) : WeatherService {
        var calls = 0
            private set
        val requestedCoordinates = mutableListOf<WeatherCoordinates?>()

        override suspend fun fetchCurrentWeather(coordinates: WeatherCoordinates?): CurrentWeather {
            calls++
            requestedCoordinates += coordinates
            error?.let { throw it }
            return if (coordinates != null) weatherByCoordinates ?: weather else weather
        }
    }

    private class FakeLocationProvider(
        var permissionGranted: Boolean = false,
        var coordinates: WeatherCoordinates? = null,
    ) : LocationProvider {
        override fun hasLocationPermission(): Boolean = permissionGranted

        override suspend fun getCoordinates(): WeatherCoordinates? = coordinates
    }

    @Test
    fun `state follows the repository flow`() = runTest {
        val repo = FakeRepository(initial = listOf(obs("a")))
        val store = ObservationsStore(repo, FakeWeatherService(), FakeLocationProvider(), backgroundScope)
        // Store живёт в backgroundScope, поэтому advanceUntilIdle() его не дождётся —
        // прокручиваем текущие задачи явно.
        runCurrent()
        assertEquals(listOf(obs("a")), store.state.value.items)

        repo.save(obs("b"))
        runCurrent()
        assertEquals(listOf(obs("a"), obs("b")), store.state.value.items)
    }

    @Test
    fun `finishing an older refresh does not stop the loading of a newer one`() = runTest {
        // запрос №1 завершится через 10 мс, запрос №2 — через 100 мс
        val repo = FakeRepository(refreshDelays = listOf(10L, 100L))
        val store = ObservationsStore(repo, FakeWeatherService(), FakeLocationProvider(), backgroundScope) // запрос №1
        store.dispatch(ListAction.Refresh) // запрос №2

        advanceTimeBy(50)
        runCurrent()
        assertTrue("новый запрос ещё идёт", store.state.value.isLoading)

        advanceTimeBy(50)
        runCurrent()
        assertFalse(store.state.value.isLoading)
    }

    @Test
    fun `failing an older refresh does not stop the loading of a newer one`() = runTest {
        // запрос №1 упадёт через 10 мс, запрос №2 завершится через 100 мс
        val repo = FakeRepository(
            refreshDelays = listOf(10L, 100L),
            refreshErrors = listOf(IOException("old"), null),
        )
        val store = ObservationsStore(repo, FakeWeatherService(), FakeLocationProvider(), backgroundScope) // запрос №1
        store.dispatch(ListAction.Refresh) // запрос №2

        advanceTimeBy(50)
        runCurrent()
        assertTrue("новый запрос ещё идёт", store.state.value.isLoading)

        advanceTimeBy(50)
        runCurrent()
        assertFalse(store.state.value.isLoading)
    }

    @Test
    fun `command failure does not stop loading of a refresh in progress`() = runTest {
        val repo = FakeRepository(refreshDelays = listOf(100L), saveError = IOException("boom"))
        val store = ObservationsStore(repo, FakeWeatherService(), FakeLocationProvider(), backgroundScope) // запрос №1, идёт 100 мс
        store.dispatch(ListAction.Save(obs("x")))

        advanceTimeBy(1)
        runCurrent()
        assertTrue("refresh ещё идёт", store.state.value.isLoading)

        advanceTimeBy(100)
        runCurrent()
        assertFalse(store.state.value.isLoading)
    }

    @Test
    fun `delete emits a one-time undo event`() = runTest {
        val repo = FakeRepository(initial = listOf(obs("a")))
        val store = ObservationsStore(repo, FakeWeatherService(), FakeLocationProvider(), backgroundScope)
        runCurrent()

        store.dispatch(ListAction.Delete("a"))
        runCurrent()

        assertEquals(UiEvent.ShowUndo, store.events.first())
    }

    @Test
    fun `delete and undo go through the repository`() = runTest {
        val repo = FakeRepository(initial = listOf(obs("a"), obs("b")))
        val store = ObservationsStore(repo, FakeWeatherService(), FakeLocationProvider(), backgroundScope)
        runCurrent()

        store.dispatch(ListAction.Delete("a"))
        runCurrent()
        assertEquals(listOf(obs("b")), store.state.value.items)

        store.dispatch(ListAction.UndoDelete)
        runCurrent()
        assertEquals(listOf(obs("a"), obs("b")), store.state.value.items)
        assertEquals(listOf("refresh", "delete(a)", "restore(a,0)"), repo.calls)
    }

    @Test
    fun `repository error becomes a one-time event and data stays`() = runTest {
        val repo = FakeRepository(initial = listOf(obs("a")), saveError = IOException("boom"))
        val store = ObservationsStore(repo, FakeWeatherService(), FakeLocationProvider(), backgroundScope)
        runCurrent()

        store.dispatch(ListAction.Save(obs("x")))
        runCurrent()

        assertEquals(UiEvent.ShowMessage("boom"), store.events.first())
        assertEquals(listOf(obs("a")), store.state.value.items)
        assertFalse(store.state.value.isLoading)
    }

    @Test
    fun `weather fetch adds an observation`() = runTest {
        val repo = FakeRepository()
        val weather = FakeWeatherService()
        val store = ObservationsStore(repo, weather, FakeLocationProvider(), backgroundScope)
        runCurrent()

        store.dispatch(ListAction.FetchWeather)
        runCurrent()

        assertFalse(store.state.value.isLoadingWeather)
        assertEquals(1, weather.calls)
        assertEquals(listOf<WeatherCoordinates?>(null), weather.requestedCoordinates)
        val item = store.state.value.items.single()
        assertEquals("Погода: +7°C, небольшой дождь, Казань", item.text)
        assertEquals(Intensity.MILD, item.intensity)
        assertEquals("save(${item.uid})", repo.calls.last())
        assertEquals(
            UiEvent.ShowMessage("Добавлено наблюдение: +7°C, небольшой дождь, Казань"),
            store.events.first(),
        )
    }

    @Test
    fun `weather fetch failure becomes a message and stops loading`() = runTest {
        val weather = FakeWeatherService(error = IOException("Нет подключения к интернету"))
        val store = ObservationsStore(FakeRepository(), weather, FakeLocationProvider(), backgroundScope)
        runCurrent()

        store.dispatch(ListAction.FetchWeather)
        runCurrent()

        assertFalse(store.state.value.isLoadingWeather)
        assertTrue(store.state.value.items.isEmpty())
        assertEquals(UiEvent.ShowMessage("Нет подключения к интернету"), store.events.first())
    }

    @Test
    fun `moscow ip weather asks for location and denial saves ip weather`() = runTest {
        val moscow = CurrentWeather(7, "Небольшой дождь", Intensity.MILD, "Москва")
        val repo = FakeRepository()
        val store = ObservationsStore(
            repo,
            FakeWeatherService(weather = moscow),
            FakeLocationProvider(permissionGranted = false),
            backgroundScope,
        )
        runCurrent()

        store.dispatch(ListAction.FetchWeather)
        runCurrent()

        assertEquals(moscow, store.state.value.pendingWeather)
        assertTrue(store.state.value.items.isEmpty())
        assertEquals(UiEvent.RequestLocationPermission, store.events.first())

        store.dispatch(ListAction.LocationPermissionResult(granted = false))
        runCurrent()

        assertFalse(store.state.value.isLoadingWeather)
        assertNull(store.state.value.pendingWeather)
        assertEquals("Погода: +7°C, небольшой дождь, Москва", store.state.value.items.single().text)
        assertEquals(
            UiEvent.ShowMessage("Добавлено наблюдение: +7°C, небольшой дождь, Москва"),
            store.events.first(),
        )
    }

    @Test
    fun `moscow ip weather asks for location and granted permission uses coordinates`() = runTest {
        val moscow = CurrentWeather(7, "Небольшой дождь", Intensity.MILD, "Москва")
        val kazan = CurrentWeather(2, "Ясно", Intensity.MILD, "Казань")
        val coordinates = WeatherCoordinates(55.7963, 49.1088)
        val weather = FakeWeatherService(weather = moscow, weatherByCoordinates = kazan)
        val location = FakeLocationProvider(permissionGranted = false, coordinates = coordinates)
        val store = ObservationsStore(FakeRepository(), weather, location, backgroundScope)
        runCurrent()

        store.dispatch(ListAction.FetchWeather)
        runCurrent()
        assertEquals(UiEvent.RequestLocationPermission, store.events.first())
        assertEquals(moscow, store.state.value.pendingWeather)

        location.permissionGranted = true
        store.dispatch(ListAction.LocationPermissionResult(granted = true))
        runCurrent()

        assertEquals(listOf<WeatherCoordinates?>(null, coordinates), weather.requestedCoordinates)
        assertFalse(store.state.value.isLoadingWeather)
        assertNull(store.state.value.pendingWeather)
        assertEquals("Погода: +2°C, ясно, Казань", store.state.value.items.single().text)
        assertEquals(
            UiEvent.ShowMessage("Добавлено наблюдение: +2°C, ясно, Казань"),
            store.events.first(),
        )
    }

    @Test
    fun `weather fetch with existing location permission uses coordinates immediately`() = runTest {
        val coordinates = WeatherCoordinates(55.7963, 49.1088)
        val weather = FakeWeatherService(
            weather = CurrentWeather(2, "Ясно", Intensity.MILD, "Казань"),
        )
        val location = FakeLocationProvider(permissionGranted = true, coordinates = coordinates)
        val store = ObservationsStore(FakeRepository(), weather, location, backgroundScope)
        runCurrent()

        store.dispatch(ListAction.FetchWeather)
        runCurrent()

        assertEquals(listOf<WeatherCoordinates?>(coordinates), weather.requestedCoordinates)
        assertEquals("Погода: +2°C, ясно, Казань", store.state.value.items.single().text)
    }

    @Test
    fun `sync problem from the repository becomes a one-time event`() = runTest {
        val repo = FakeRepository()
        val store = ObservationsStore(
            repo,
            FakeWeatherService(),
            FakeLocationProvider(),
            backgroundScope,
        )
        runCurrent()

        val event = async { store.events.first() }
        runCurrent()
        repo.messages.emit("Нет связи с сервером. Повторю автоматически.")
        runCurrent()

        assertEquals(
            UiEvent.ShowMessage("Нет связи с сервером. Повторю автоматически."),
            event.await(),
        )
    }
}
