package ru.kurbanov.weatherlog.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.time.Instant

class EntityMappersTest {

    private val item = WeatherObservation(
        text = "Ливень",
        intensity = Intensity.EXTREME,
        uid = "uid-1",
        color = 0xFF3366CC.toInt(),
        isVerified = true,
        nextCheckAt = Instant.ofEpochSecond(1_800_000_000),
        createdAt = 10,
        changedAt = 20,
    )

    @Test
    fun `round trip through entity returns an equal observation`() {
        assertEquals(item, item.toEntity(position = 3).toDomain())
    }

    @Test
    fun `entity keeps position and uses numbers for intensity`() {
        val entity = item.toEntity(position = 3)
        assertEquals(3, entity.position)
        assertEquals(2, entity.intensity)
        assertEquals(0, item.copy(intensity = Intensity.MILD).toEntity(0).intensity)
        assertEquals(1, item.copy(intensity = Intensity.NORMAL).toEntity(0).intensity)
    }

    @Test
    fun `missing deadline stays null`() {
        val entity = item.copy(nextCheckAt = null).toEntity(0)
        assertNull(entity.nextCheckAt)
        assertNull(entity.toDomain().nextCheckAt)
    }

    @Test
    fun `unknown intensity number is read as normal`() {
        assertEquals(Intensity.NORMAL, intensityFromDb(42))
    }
}
