package ru.kurbanov.weatherlog.data.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import ru.kurbanov.weatherlog.domain.Intensity
import java.io.IOException

class YandexWeatherParserTest {

    private fun page(answer: String, place: String = "Москва"): String = """
        <html><body>
        <script type="application/ld+json">
        {"@context":"https://schema.org","@type":"FAQPage","mainEntity":[
          {"@type":"Question","name":"Какая погода в $place?","acceptedAnswer":{"@type":"Answer","text":"$answer"}}
        ]}
        </script>
        <script type="application/ld+json">
        {"@context":"https://schema.org","@graph":[
          {"@type":"WebPage","name":"Погода в $place","spatialCoverage":{"@type":"Place","name":"$place"}}
        ]}
        </script>
        </body></html>
    """.trimIndent()

    @Test
    fun `parses temperature rain condition and place`() {
        val html = page("Сейчас в Москве небольшой дождь, температура воздуха +7°, ощущается как +5°.")

        val weather = parseYandexWeather(html)

        assertEquals(7, weather.temperatureC)
        assertEquals("Небольшой дождь", weather.condition)
        assertEquals(Intensity.MILD, weather.intensity)
        assertEquals("Москва", weather.place)
    }

    @Test
    fun `parses negative temperature and non breaking spaces`() {
        val html = page("Сейчас в\u00A0Москве пасмурно, температура воздуха \u22129°, ощущается как \u221214°.")

        val weather = parseYandexWeather(html)

        assertEquals(-9, weather.temperatureC)
        assertEquals("Пасмурно", weather.condition)
        assertEquals(Intensity.NORMAL, weather.intensity)
    }

    @Test
    fun `parses alternate answer format`() {
        val html = page("Сейчас в Москве температура воздуха \u22125°. Ощущается как \u22128°, небольшой снег.")

        val weather = parseYandexWeather(html)

        assertEquals(-5, weather.temperatureC)
        assertEquals("Небольшой снег", weather.condition)
        assertEquals(Intensity.MILD, weather.intensity)
    }

    @Test
    fun `maps severe conditions to extreme`() {
        listOf("Сильный снег", "Гроза", "Град", "Ливень", "Метель").forEach { condition ->
            assertEquals(condition, Intensity.EXTREME, describeCondition(condition))
        }
    }

    @Test
    fun `maps calm and cloudy conditions`() {
        assertEquals(Intensity.MILD, describeCondition("Ясно"))
        assertEquals(Intensity.MILD, describeCondition("Малооблачно"))
        assertEquals(Intensity.NORMAL, describeCondition("Пасмурно"))
        assertEquals(Intensity.NORMAL, describeCondition("Дождь со снегом"))
    }

    @Test
    fun `missing place gives null`() {
        val html = """
            <script type="application/ld+json">
            {"@context":"https://schema.org","@type":"FAQPage","mainEntity":[
              {"@type":"Question","name":"Какая погода?","acceptedAnswer":{"@type":"Answer","text":"Сейчас в Москве ясно, температура воздуха +1°."}}
            ]}
            </script>
        """.trimIndent()

        val weather = parseYandexWeather(html)

        assertEquals("Ясно", weather.condition)
        assertNull(weather.place)
    }

    @Test
    fun `page without weather data throws`() {
        assertThrows(IOException::class.java) {
            parseYandexWeather("<html><body>captcha</body></html>")
        }
    }

    @Test
    fun `builds observation text for positive and negative temperature`() {
        val warm = CurrentWeather(7, "Небольшой дождь", Intensity.MILD, "Москва").toObservation()
        assertEquals("Погода: +7°C, небольшой дождь, Москва", warm.text)
        assertEquals(Intensity.MILD, warm.intensity)

        val cold = CurrentWeather(-3, "Снег", Intensity.NORMAL).toObservation()
        assertEquals("Погода: -3°C, снег", cold.text)
    }
}
