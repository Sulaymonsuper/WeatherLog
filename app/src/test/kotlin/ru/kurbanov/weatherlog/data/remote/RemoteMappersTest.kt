package ru.kurbanov.weatherlog.data.remote

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.time.Instant

class RemoteMappersTest {

    private val item = WeatherObservation(
        text = "Ливень",
        intensity = Intensity.EXTREME,
        uid = "uid-1",
        color = 0xFF3366CC.toInt(),
        isVerified = true,
        nextCheckAt = Instant.ofEpochSecond(1_800_000_000),
        createdAt = 1_700_000_000,
        changedAt = 1_700_000_500,
    )

    @Test
    fun `round trip through storage object returns an equal observation`() {
        val storage = item.toStorageObject("device") { 42L }
        assertEquals(item, storage.toObservation())
    }

    @Test
    fun `envelope fields are in the storage object and not in the payload`() {
        val storage = item.toStorageObject("device") { 42L }
        assertEquals("uid-1", storage.id)
        assertEquals(1_700_000_000L, storage.createdAt)
        assertEquals(1_700_000_500L, storage.changedAt)
        assertEquals("device", storage.lastUpdatedBy)

        val payload = storage.payload.asJsonObject
        assertFalse(payload.has("uid"))
        assertFalse(payload.has("created_at"))
        assertFalse(payload.has("changed_at"))
        assertEquals("Ливень", payload.get("text").asString)
    }

    @Test
    fun `missing timestamps are replaced with now`() {
        val storage = item.copy(createdAt = 0, changedAt = 0).toStorageObject("device") { 42L }
        assertEquals(42L, storage.createdAt)
        assertEquals(42L, storage.changedAt)
    }

    @Test
    fun `default values are not written to the payload`() {
        val plain = WeatherObservation("Ясно", Intensity.NORMAL, uid = "u")
        val payload = plain.toStorageObject("device") { 1L }.payload.asJsonObject
        assertFalse(payload.has("color"))
        assertFalse(payload.has("intensity"))
        assertTrue(payload.has("text"))
    }

    @Test
    fun `foreign or broken payload gives null`() {
        fun storage(payload: String) =
            StorageObject("id", JsonParser.parseString(payload), 1, 2, "device")

        assertNull(storage("5").toObservation())
        assertNull(storage("null").toObservation())
        assertNull(storage("""{"title":"not ours"}""").toObservation())
    }
}
