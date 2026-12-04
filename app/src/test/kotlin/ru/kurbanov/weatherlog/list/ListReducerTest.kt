package ru.kurbanov.weatherlog.list

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation

/** Тесты исполнителя действий: без Android, без хранилища, без корутин. */
class ListReducerTest {

    private fun obs(uid: String, text: String = "text $uid") =
        WeatherObservation(text, Intensity.NORMAL, uid = uid)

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
    fun `loaded with current request id replaces items`() {
        val start = ListState(isLoading = true, latestRequestId = 2)
        val state = reduce(start, ListAction.Loaded(requestId = 2, items = listOf(a, b)))
        assertEquals(listOf(a, b), state.items)
        assertEquals(false, state.isLoading)
    }

    @Test
    fun `loaded with stale request id is ignored`() {
        val start = ListState(items = listOf(c), isLoading = true, latestRequestId = 2)
        val state = reduce(start, ListAction.Loaded(requestId = 1, items = listOf(a, b)))
        assertSame(start, state)
    }

    @Test
    fun `save appends new item and replaces existing by uid`() {
        val s1 = reduce(ListState(items = listOf(a)), ListAction.Save(b))
        assertEquals(listOf(a, b), s1.items)

        val changed = a.copy(text = "changed")
        val s2 = reduce(s1, ListAction.Save(changed))
        assertEquals(listOf(changed, b), s2.items)
    }

    @Test
    fun `delete removes item and remembers it for undo`() {
        val state = reduce(ListState(items = listOf(a, b, c)), ListAction.Delete("b"))
        assertEquals(listOf(a, c), state.items)
        assertEquals(DeletedItem(b, 1), state.pendingUndo)
    }

    @Test
    fun `delete of unknown uid changes nothing`() {
        val start = ListState(items = listOf(a))
        assertSame(start, reduce(start, ListAction.Delete("nope")))
    }

    @Test
    fun `undo puts item back at its old position`() {
        val deleted = reduce(ListState(items = listOf(a, b, c)), ListAction.Delete("b"))
        val restored = reduce(deleted, ListAction.UndoDelete)
        assertEquals(listOf(a, b, c), restored.items)
        assertNull(restored.pendingUndo)
    }

    @Test
    fun `undo without pending deletion changes nothing`() {
        val start = ListState(items = listOf(a))
        assertSame(start, reduce(start, ListAction.UndoDelete))
    }

    @Test
    fun `undo expired makes deletion final`() {
        val deleted = reduce(ListState(items = listOf(a, b)), ListAction.Delete("a"))
        val state = reduce(deleted, ListAction.UndoExpired)
        assertNull(state.pendingUndo)
        assertEquals(listOf(b), state.items)
    }

    @Test
    fun `failure stores message and stops loading, error shown clears it`() {
        val failed = reduce(ListState(isLoading = true), ListAction.Failed("boom"))
        assertEquals("boom", failed.error)
        assertEquals(false, failed.isLoading)
        assertNull(reduce(failed, ListAction.ErrorShown).error)
    }

    @Test
    fun `persisted does not change state`() {
        val start = ListState(items = listOf(a))
        assertSame(start, reduce(start, ListAction.Persisted))
    }
}
