package ru.kurbanov.weatherlog.data.weather

import org.json.JSONException
import org.json.JSONObject
import ru.kurbanov.weatherlog.domain.Intensity
import java.io.IOException

private val JSON_LD_SCRIPT = Regex(
    pattern = """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
    option = RegexOption.DOT_MATCHES_ALL,
)
private val CURRENT_WEATHER = Regex(
    """Сейчас в .+? ([^,]+?), температура воздуха ([+-]?\d+)°""",
)
private val CURRENT_WEATHER_ALT = Regex(
    """Сейчас в .+? температура воздуха ([+-]?\d+)°\.\s*Ощущается как [+-]?\d+°,\s*([^.]+)\.""",
)

/**
 * Разбирает страницу Яндекс.Погоды. Яндекс отдаёт данные для поисковиков в JSON-LD
 * (schema.org FAQ): в ответе «Какая погода в …?» есть описание явления и температура,
 * а в блоке WebPage — название города. HTML большой, но структура JSON-LD стабильнее
 * случайных CSS-классов.
 */
internal fun parseYandexWeather(html: String): CurrentWeather {
    var condition: String? = null
    var temperature: Int? = null
    var place: String? = null
    var foundJsonLd = false

    for (match in JSON_LD_SCRIPT.findAll(html)) {
        foundJsonLd = true
        val json = try {
            JSONObject(match.groupValues[1].trim())
        } catch (e: JSONException) {
            continue
        }

        place = parsePlace(json) ?: place

        if (json.optString("@type") != "FAQPage") continue
        val entities = json.optJSONArray("mainEntity") ?: continue
        for (i in 0 until entities.length()) {
            val entity = entities.optJSONObject(i) ?: continue
            val rawAnswer = entity.optJSONObject("acceptedAnswer")?.optString("text") ?: continue
            val answer = normalizeText(rawAnswer)

            val primary = CURRENT_WEATHER.find(answer)
            if (primary != null) {
                condition = primary.groupValues[1].trim().replaceFirstChar { it.uppercase() }
                temperature = primary.groupValues[2].toIntOrNull()
            } else {
                val alternate = CURRENT_WEATHER_ALT.find(answer)
                if (alternate != null) {
                    temperature = alternate.groupValues[1].toIntOrNull()
                    condition = alternate.groupValues[2].trim().replaceFirstChar { it.uppercase() }
                }
            }
            if (condition != null && temperature != null) break
        }
    }

    if (!foundJsonLd) throw IOException("Яндекс.Погода вернула неожиданную страницу")
    val resolvedCondition = condition
        ?: throw IOException("Не удалось найти описание погоды на Яндекс.Погоде")
    val resolvedTemperature = temperature
        ?: throw IOException("Не удалось найти температуру на Яндекс.Погоде")

    return CurrentWeather(
        temperatureC = resolvedTemperature,
        condition = resolvedCondition,
        intensity = describeCondition(resolvedCondition),
        place = place,
    )
}

private fun parsePlace(json: JSONObject): String? {
    val graph = json.optJSONArray("@graph") ?: return null
    for (i in 0 until graph.length()) {
        val node = graph.optJSONObject(i) ?: continue
        if (node.optString("@type") == "WebPage") {
            return node.optJSONObject("spatialCoverage")
                ?.optString("name")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }
    }
    return null
}

private fun normalizeText(raw: String): String = raw
    .replace('\u00A0', ' ')
    .replace('\u202F', ' ')
    .replace('\u2009', ' ')
    .replace("\u2060", "")
    .replace('\u2212', '-')
    .replace('\u2013', '-')

/**
 * Интенсивность по описанию Яндекса: «сильный…», ливень, гроза, град, метель — сильная;
 * «небольшой…», слабый, морось, ясно, малооблачно — слабая; остальное — обычная.
 */
internal fun describeCondition(condition: String): Intensity {
    val value = condition.lowercase()
    return when {
        value.contains("небольш") || value.contains("слаб") || value.contains("морос") ||
            value.contains("ясно") || value.contains("малооблачно") -> Intensity.MILD

        value.contains("град") || value.contains("гроз") || value.contains("ливень") ||
            value.contains("метель") || value.contains("сильн") || value.contains("шторм") ||
            value.contains("ураган") || value.contains("шквал") -> Intensity.EXTREME

        else -> Intensity.NORMAL
    }
}
