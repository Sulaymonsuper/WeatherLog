package ru.kurbanov.weatherlog.data

import ru.kurbanov.weatherlog.domain.WeatherObservation

/** Заменяет наблюдение с тем же uid на месте или добавляет в конец. */
internal fun List<WeatherObservation>.upserted(item: WeatherObservation): List<WeatherObservation> {
    val index = indexOfFirst { it.uid == item.uid }
    return if (index >= 0) toMutableList().also { it[index] = item } else this + item
}

/**
 * Вставляет наблюдение на позицию [index] (с приведением к границам списка).
 * Если запись с таким uid уже есть (например, удаление в кэше не удалось), список
 * не меняется — дубликат с тем же key сломал бы LazyColumn.
 */
internal fun List<WeatherObservation>.inserted(item: WeatherObservation, index: Int): List<WeatherObservation> {
    if (any { it.uid == item.uid }) return this
    return toMutableList().also { it.add(index.coerceIn(0, it.size), item) }
}
