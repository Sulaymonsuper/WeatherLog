package ru.kurbanov.weatherlog.ui

import ru.kurbanov.weatherlog.domain.Intensity
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal val Intensity.label: String
    get() = when (this) {
        Intensity.MILD -> "Слабая"
        Intensity.NORMAL -> "Обычная"
        Intensity.EXTREME -> "Сильная"
    }

/** Дата хранится как полночь выбранного дня по UTC, поэтому и показывается в UTC. */
internal fun formatDate(epochSecond: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withZone(ZoneOffset.UTC)
        .format(Instant.ofEpochSecond(epochSecond))
