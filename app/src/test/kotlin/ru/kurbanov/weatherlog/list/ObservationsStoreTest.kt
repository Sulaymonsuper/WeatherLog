package ru.kurbanov.weatherlog.list

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation

class ObservationsStoreTest {

    private fun obs(uid: String) = WeatherObservation("text $uid", Intensity.NORMAL, uid = uid)

    /** Поддельный сервис: задержку и ответ на load задаём по номеру запроса. */
    private class FakeService(
        private val loads: Map<Int, Pair<Long, List<WeatherObservation>>>,
    ) : ObservationsService {
        val calls = mutableListOf<String>()

        override suspend fun load(requestId: Int): ListAction {
            calls += "load($requestId)"
            val (delayMs, items) = loads.getValue(requestId)
            delay(delayMs)
            return ListAction.Loaded(requestId, items)
        }

        override suspend fun save(item: WeatherObservation): ListAction {
            calls += "save(${item.uid})"
            return ListAction.Persisted
        }

        override suspend fun delete(uid: String): ListAction {
            calls += "delete($uid)"
            return ListAction.Persisted
        }

        override suspend fun restore(item: WeatherObservation, index: Int): ListAction {
            calls += "restore(${item.uid},$index)"
            return ListAction.Persisted
        }
    }

    @Test
    fun `slow first response does not overwrite fresher second response`() = runTest {
        val old = listOf(obs("old"))
        val fresh = listOf(obs("fresh"))
        // запрос №1 отвечает через 100 мс, запрос №2 — через 10 мс, то есть раньше
        val service = FakeService(mapOf(1 to (100L to old), 2 to (10L to fresh)))

        val store = ObservationsStore(service, this) // при создании уходит запрос №1
        store.dispatch(ListAction.Refresh) // запрос №2
        advanceUntilIdle()

        assertEquals(fresh, store.state.value.items)
        assertEquals(false, store.state.value.isLoading)
    }

    @Test
    fun `delete and undo go through the service`() = runTest {
        val items = listOf(obs("a"), obs("b"))
        val service = FakeService(mapOf(1 to (0L to items)))
        val store = ObservationsStore(service, this)
        advanceUntilIdle()

        store.dispatch(ListAction.Delete("a"))
        advanceUntilIdle()
        assertEquals(listOf(obs("b")), store.state.value.items)

        store.dispatch(ListAction.UndoDelete)
        advanceUntilIdle()
        assertEquals(items, store.state.value.items)
        assertEquals(listOf("load(1)", "delete(a)", "restore(a,0)"), service.calls)
    }
}
