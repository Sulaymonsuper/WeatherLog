package ru.kurbanov.weatherlog.list

import ru.kurbanov.weatherlog.domain.WeatherObservation

/** Удалённое наблюдение и его позиция — чтобы можно было вернуть его на место. */
data class DeletedItem(val item: WeatherObservation, val index: Int)

/**
 * Единственное место, хранящее всю правду о главном экране (списке наблюдений).
 * Иммутабельное: меняется только функцией [reduce].
 */
data class ListState(
    val items: List<WeatherObservation> = emptyList(),
    val isLoading: Boolean = false,
    /** Номер последнего отправленного запроса за данными — защита от гонки ответов. */
    val latestRequestId: Int = 0,
    /** Последнее удаление, которое ещё можно отменить. */
    val pendingUndo: DeletedItem? = null,
    /** Сообщение об ошибке, которое нужно один раз показать пользователю. */
    val error: String? = null,
)
