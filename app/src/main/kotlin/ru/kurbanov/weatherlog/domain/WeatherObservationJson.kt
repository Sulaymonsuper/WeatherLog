package ru.kurbanov.weatherlog.domain

import android.graphics.Color
import org.json.JSONObject
import java.time.DateTimeException
import java.time.Instant

// Сериализация вынесена из класса: WeatherObservation ничего не знает о JSON.
// Завтра вместо JSON может появиться CSV или база данных — модель не изменится.

private const val KEY_UID = "uid"
private const val KEY_TEXT = "text"
private const val KEY_INTENSITY = "intensity"
private const val KEY_COLOR = "color"
private const val KEY_NEXT_CHECK_AT = "next_check_at"
private const val KEY_IS_VERIFIED = "is_verified"
private const val KEY_CREATED_AT = "created_at"
private const val KEY_CHANGED_AT = "changed_at"

/**
 * JSON-представление наблюдения. В JSON попадают только примитивы и строки:
 * - color — число (ARGB-Int), записывается только если цвет не белый;
 * - intensity — имя элемента enum, записывается только если не NORMAL;
 * - next_check_at — Unix-время в секундах, записывается только если задано;
 * - created_at / changed_at — служебные метки синхронизации, пишутся только если не 0.
 *
 * Отсутствие ключа означает «значение по умолчанию».
 */
val WeatherObservation.json: JSONObject
    get() = JSONObject().apply {
        put(KEY_UID, uid)
        put(KEY_TEXT, text)
        if (intensity != Intensity.NORMAL) put(KEY_INTENSITY, intensity.name)
        if (color != Color.WHITE) put(KEY_COLOR, color)
        nextCheckAt?.let { put(KEY_NEXT_CHECK_AT, it.epochSecond) }
        put(KEY_IS_VERIFIED, isVerified)
        if (createdAt != 0L) put(KEY_CREATED_AT, createdAt)
        if (changedAt != 0L) put(KEY_CHANGED_AT, changedAt)
    }

/**
 * «Статическая» функция разбора: `WeatherObservation.parse(json)`.
 *
 * Возвращает null на битых данных и не бросает исключений:
 * - нет обязательного поля `text` (или оно не строка) — null;
 * - необязательное поле отсутствует — подставляется значение по умолчанию;
 * - поле есть, но имеет неверный тип/значение — null (данные повреждены).
 *
 * Время хранится с точностью до секунды, поэтому круговой тест
 * `parse(item.json) == item` проходит для моментов времени без долей секунды.
 */
fun WeatherObservation.Companion.parse(json: JSONObject): WeatherObservation? {
    val text = json.opt(KEY_TEXT) as? String ?: return null

    val uid = when (val raw = json.opt(KEY_UID)) {
        null -> WeatherObservation(text, Intensity.NORMAL).uid // сгенерированный UUID
        is String -> raw
        else -> return null
    }

    val intensity = when (val raw = json.opt(KEY_INTENSITY)) {
        null -> Intensity.NORMAL
        is String -> Intensity.entries.firstOrNull { it.name == raw } ?: return null
        else -> return null
    }

    val color = when (val raw = json.opt(KEY_COLOR)) {
        null -> Color.WHITE
        is Number -> raw.toInt()
        else -> return null
    }

    val isVerified = when (val raw = json.opt(KEY_IS_VERIFIED)) {
        null -> false
        is Boolean -> raw
        else -> return null
    }

    val nextCheckAt = when (val raw = json.opt(KEY_NEXT_CHECK_AT)) {
        null -> null
        is Number -> try {
            Instant.ofEpochSecond(raw.toLong())
        } catch (e: DateTimeException) {
            return null
        }
        else -> return null
    }

    val createdAt = when (val raw = json.opt(KEY_CREATED_AT)) {
        null -> 0L
        is Number -> raw.toLong()
        else -> return null
    }

    val changedAt = when (val raw = json.opt(KEY_CHANGED_AT)) {
        null -> 0L
        is Number -> raw.toLong()
        else -> return null
    }

    return WeatherObservation(
        text = text,
        intensity = intensity,
        uid = uid,
        color = color,
        isVerified = isVerified,
        nextCheckAt = nextCheckAt,
        createdAt = createdAt,
        changedAt = changedAt,
    )
}
