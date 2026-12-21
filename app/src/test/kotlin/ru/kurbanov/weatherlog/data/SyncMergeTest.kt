package ru.kurbanov.weatherlog.data

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation

class SyncMergeTest {

    private fun obs(uid: String, text: String = "text $uid") =
        WeatherObservation(text, Intensity.NORMAL, uid = uid)

    private val a = obs("a")
    private val b = obs("b")
    private val c = obs("c")

    @Test
    fun `unchanged items are replaced by the server version`() {
        val server = a.copy(text = "from server")
        assertEquals(listOf(server), mergeSyncResult(current = listOf(a), sent = listOf(a), result = listOf(server)))
    }

    @Test
    fun `item removed by the server disappears locally`() {
        assertEquals(listOf(b), mergeSyncResult(current = listOf(a, b), sent = listOf(a, b), result = listOf(b)))
    }

    @Test
    fun `item edited during the request keeps the local version`() {
        val edited = a.copy(text = "edited meanwhile")
        val server = a.copy(text = "from server")
        assertEquals(listOf(edited), mergeSyncResult(current = listOf(edited), sent = listOf(a), result = listOf(server)))
    }

    @Test
    fun `item created during the request is kept`() {
        assertEquals(listOf(a, b), mergeSyncResult(current = listOf(a, b), sent = listOf(a), result = listOf(a)))
    }

    @Test
    fun `item deleted during the request stays deleted`() {
        assertEquals(listOf(b), mergeSyncResult(current = listOf(b), sent = listOf(a, b), result = listOf(a, b)))
    }

    @Test
    fun `items that exist only on the server are appended`() {
        assertEquals(listOf(a, c), mergeSyncResult(current = listOf(a), sent = listOf(a), result = listOf(a, c)))
    }
}
