package ru.kurbanov.weatherlog.domain

import android.graphics.Color
import java.time.Instant
import java.util.UUID

/**
 * Одно наблюдение за погодой в дневнике (аналог TodoItem).
 *
 * Иммутабельный: «подтвердить» наблюдение — значит получить новый экземпляр
 * через `copy(isVerified = true)` и положить его в хранилище вместо старого.
 *
 * Соответствие полям ToDo List:
 * - [text]        — текст дела            → описание наблюдения;
 * - [intensity]   — важность              → интенсивность явления;
 * - [uid]         — uid                   → uid;
 * - [color]       — цвет заметки          → цветовая метка записи;
 * - [nextCheckAt] — deadline (nullable)   → когда нужно повторить замер;
 * - [isVerified]  — isDone                → наблюдение сверено/подтверждено.
 */
data class WeatherObservation(
    // обязательные
    val text: String,
    val intensity: Intensity,
    // обязательные, но с разумным значением по умолчанию
    val uid: String = UUID.randomUUID().toString(),
    /** Цвет в формате ARGB-Int, как в android.graphics.Color. По умолчанию белый. */
    val color: Int = Color.WHITE,
    val isVerified: Boolean = false,
    // по-настоящему необязательное
    val nextCheckAt: Instant? = null,
    // служебные поля синхронизации (Unix-время, секунды; 0 — ещё не проставлено)
    val createdAt: Long = 0L,
    val changedAt: Long = 0L,
) {
    // Пустой companion нужен, чтобы расширение parse() вызывалось как
    // WeatherObservation.parse(json) — «статически», по имени типа.
    // О формате JSON класс при этом ничего не знает.
    companion object
}
