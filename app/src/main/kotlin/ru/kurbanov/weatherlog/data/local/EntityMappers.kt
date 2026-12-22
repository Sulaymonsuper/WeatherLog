package ru.kurbanov.weatherlog.data.local

import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.time.Instant

// Числа в базе — часть контракта с уже сохранёнными данными, поэтому заданы явно,
// а не через ordinal: перестановка элементов enum не должна менять смысл строк в базе.
private const val INTENSITY_MILD = 0
private const val INTENSITY_NORMAL = 1
private const val INTENSITY_EXTREME = 2

internal fun Intensity.toDb(): Int = when (this) {
    Intensity.MILD -> INTENSITY_MILD
    Intensity.NORMAL -> INTENSITY_NORMAL
    Intensity.EXTREME -> INTENSITY_EXTREME
}

/** Неизвестное число читается как обычная интенсивность: повреждённая строка не должна ронять список. */
internal fun intensityFromDb(value: Int): Intensity = when (value) {
    INTENSITY_MILD -> Intensity.MILD
    INTENSITY_EXTREME -> Intensity.EXTREME
    else -> Intensity.NORMAL
}

fun WeatherObservation.toEntity(position: Int): ObservationEntity = ObservationEntity(
    uid = uid,
    position = position,
    text = text,
    intensity = intensity.toDb(),
    color = color,
    isVerified = isVerified,
    nextCheckAt = nextCheckAt?.epochSecond,
    createdAt = createdAt,
    changedAt = changedAt,
)

fun ObservationEntity.toDomain(): WeatherObservation = WeatherObservation(
    text = text,
    intensity = intensityFromDb(intensity),
    uid = uid,
    color = color,
    isVerified = isVerified,
    nextCheckAt = nextCheckAt?.let { Instant.ofEpochSecond(it) },
    createdAt = createdAt,
    changedAt = changedAt,
)
