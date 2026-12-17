package ru.kurbanov.weatherlog.list

import ru.kurbanov.weatherlog.data.weather.CurrentWeather
import ru.kurbanov.weatherlog.domain.WeatherObservation

/** Удалённое наблюдение и его позиция — чтобы можно было вернуть его на место. */
data class DeletedItem(val item: WeatherObservation, val index: Int)

/**
 * Единственное место, хранящее всю правду о главном экране (списке наблюдений).
 * Иммутабельное: меняется только функцией [reduce]. Ошибок здесь нет: они одноразовые
 * и доставляются через поток событий, а не через состояние.
 */
data class ListState(
    val items: List<WeatherObservation> = emptyList(),
    val isLoading: Boolean = false,
    /** Номер последнего запроса обновления — ответ на более старый запрос игнорируется. */
    val latestRequestId: Int = 0,
    /** Последнее удаление, которое ещё можно отменить. */
    val pendingUndo: DeletedItem? = null,
    /** Идёт запрос текущей погоды (кнопка «Погода»). */
    val isLoadingWeather: Boolean = false,
    /**
     * Погода по IP, полученная для города по умолчанию (Москва). Ждём ответа на
     * запрос геолокации: если разрешение дадут — перезапросим по координатам,
     * если откажут — сохраним это значение.
     */
    val pendingWeather: CurrentWeather? = null,
)
