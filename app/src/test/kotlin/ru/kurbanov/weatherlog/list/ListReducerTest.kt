package ru.kurbanov.weatherlog.list

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import ru.kurbanov.weatherlog.data.weather.CurrentWeather
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation

/** Тесты исполнителя действий: без Android, хранилища и корутин. */
class ListReducerTest {

    private fun obs(uid: String) = WeatherObservation("text $uid", Intensity.NORMAL, uid = uid)

    private val a = obs("a")
    private val b = obs("b")
    private val c = obs("c")

    @Test
    fun `refresh starts loading and increments request id`() {
        val state = reduce(ListState(latestRequestId = 4), ListAction.Refresh)
        assertEquals(true, state.isLoading)
        assertEquals(5, state.latestRequestId)
    }

    @Test
    fun `refresh finished for current request stops loading`() {
        val start = ListState(isLoading = true, latestRequestId = 2)
        assertEquals(false, reduce(start, ListAction.RefreshFinished(2)).isLoading)
    }

    @Test
    fun `refresh finished for stale request is ignored`() {
        val start = ListState(isLoading = true, latestRequestId = 2)
        assertSame(start, reduce(start, ListAction.RefreshFinished(1)))
    }

    @Test
    fun `items changed replaces the list`() {
        val state = reduce(ListState(items = listOf(c)), ListAction.ItemsChanged(listOf(a, b)))
        assertEquals(listOf(a, b), state.items)
    }

    @Test
    fun `save does not touch the list - it arrives through the repository flow`() {
        val start = ListState(items = listOf(a))
        assertSame(start, reduce(start, ListAction.Save(b)))
    }

    @Test
    fun `delete remembers item and position for undo`() {
        val start = ListState(items = listOf(a, b, c))
        val state = reduce(start, ListAction.Delete("b"))
        assertEquals(DeletedItem(b, 1), state.pendingUndo)
        assertEquals(start.items, state.items)
    }

    @Test
    fun `delete of unknown uid changes nothing`() {
        val start = ListState(items = listOf(a))
        assertSame(start, reduce(start, ListAction.Delete("nope")))
    }

    @Test
    fun `undo and undo expired clear the pending deletion`() {
        val pending = ListState(pendingUndo = DeletedItem(a, 0))
        assertNull(reduce(pending, ListAction.UndoDelete).pendingUndo)
        assertNull(reduce(pending, ListAction.UndoExpired).pendingUndo)
    }

    @Test
    fun `refresh failure with current request stops loading`() {
        val start = ListState(isLoading = true, latestRequestId = 2)
        assertEquals(false, reduce(start, ListAction.Failed("boom", requestId = 2)).isLoading)
    }

    @Test
    fun `failure of a stale refresh is ignored`() {
        val start = ListState(isLoading = true, latestRequestId = 2)
        assertSame(start, reduce(start, ListAction.Failed("boom", requestId = 1)))
    }

    @Test
    fun `command failure does not touch loading`() {
        val start = ListState(isLoading = true, latestRequestId = 2)
        assertSame(start, reduce(start, ListAction.Failed("boom")))
    }

    @Test
    fun `persisted does not change state`() {
        val start = ListState(items = listOf(a))
        assertSame(start, reduce(start, ListAction.Persisted))
    }

    @Test
    fun `fetch weather sets loading and ignores repeated tap`() {
        val loading = reduce(ListState(), ListAction.FetchWeather)
        assertEquals(true, loading.isLoadingWeather)
        assertSame(loading, reduce(loading, ListAction.FetchWeather))
    }

    @Test
    fun `weather result clears weather loading`() {
        val loading = ListState(isLoadingWeather = true)
        val weather = CurrentWeather(7, "Небольшой дождь", Intensity.MILD, "Казань")
        assertFalse(
            reduce(loading, ListAction.WeatherFetched(weather, locationResolved = false)).isLoadingWeather,
        )
        assertFalse(reduce(loading, ListAction.WeatherFailed("boom")).isLoadingWeather)
    }

    @Test
    fun `default city weather waits for location permission`() {
        val weather = CurrentWeather(7, "Небольшой дождь", Intensity.MILD, "Москва")
        val state = reduce(
            ListState(isLoadingWeather = true),
            ListAction.WeatherFetched(weather, locationResolved = false),
        )
        assertFalse(state.isLoadingWeather)
        assertEquals(weather, state.pendingWeather)
    }

    @Test
    fun `weather fetched by coordinates is saved without waiting`() {
        val weather = CurrentWeather(7, "Небольшой дождь", Intensity.MILD, "Москва")
        val state = reduce(
            ListState(isLoadingWeather = true),
            ListAction.WeatherFetched(weather, locationResolved = true),
        )
        assertFalse(state.isLoadingWeather)
        assertNull(state.pendingWeather)
    }

    @Test
    fun `granted location permission starts loading and keeps pending weather`() {
        val weather = CurrentWeather(7, "Небольшой дождь", Intensity.MILD, "Москва")
        val state = reduce(
            ListState(pendingWeather = weather),
            ListAction.LocationPermissionResult(granted = true),
        )
        assertEquals(true, state.isLoadingWeather)
        assertEquals(weather, state.pendingWeather)
    }

    @Test
    fun `denied location permission clears pending weather`() {
        val weather = CurrentWeather(7, "Небольшой дождь", Intensity.MILD, "Москва")
        val state = reduce(
            ListState(isLoadingWeather = true, pendingWeather = weather),
            ListAction.LocationPermissionResult(granted = false),
        )
        assertFalse(state.isLoadingWeather)
        assertNull(state.pendingWeather)
    }
}
