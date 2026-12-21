package ru.kurbanov.weatherlog.domain

import android.graphics.Color
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class WeatherObservationJsonTest {

    private val full = WeatherObservation(
        text = "Ливень с грозой",
        intensity = Intensity.EXTREME,
        uid = "fixed-uid",
        color = 0xFF3366CC.toInt(),
        isVerified = true,
        nextCheckAt = Instant.ofEpochSecond(1_800_000_000),
        createdAt = 1_700_000_000,
        changedAt = 1_700_000_500,
    )

    @Test
    fun `round trip returns equal object`() {
        assertEquals(full, WeatherObservation.parse(full.json))
    }

    @Test
    fun `round trip for minimal object`() {
        val item = WeatherObservation("Ясно", Intensity.NORMAL, uid = "u1")
        assertEquals(item, WeatherObservation.parse(item.json))
    }

    @Test
    fun `white color and normal intensity are not written`() {
        val json = WeatherObservation("Ясно", Intensity.NORMAL).json
        assertFalse(json.has("color"))
        assertFalse(json.has("intensity"))
        assertFalse(json.has("next_check_at"))
        assertFalse(json.has("created_at"))
        assertFalse(json.has("changed_at"))
    }

    @Test
    fun `missing optional fields get defaults`() {
        val item = WeatherObservation.parse(JSONObject("""{"text":"Туман"}"""))
        assertNotNull(item)
        assertEquals(Intensity.NORMAL, item!!.intensity)
        assertEquals(Color.WHITE, item.color)
        assertNull(item.nextCheckAt)
        assertFalse(item.isVerified)
        assertNotEquals("", item.uid)
    }

    @Test
    fun `missing text returns null`() {
        assertNull(WeatherObservation.parse(JSONObject("""{"uid":"x"}""")))
    }

    @Test
    fun `broken fields return null instead of throwing`() {
        listOf(
            """{"text":5}""",
            """{"text":"a","intensity":"HUGE"}""",
            """{"text":"a","intensity":3}""",
            """{"text":"a","color":"red"}""",
            """{"text":"a","next_check_at":"soon"}""",
            """{"text":"a","next_check_at":9223372036854775807}""",
            """{"text":"a","is_verified":"yes"}""",
            """{"text":"a","created_at":"yesterday"}""",
            """{"text":"a","changed_at":true}""",
        ).forEach { raw ->
            assertNull(raw, WeatherObservation.parse(JSONObject(raw)))
        }
    }
}
