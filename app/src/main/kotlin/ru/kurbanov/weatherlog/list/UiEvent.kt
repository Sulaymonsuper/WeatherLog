package ru.kurbanov.weatherlog.list

/** Одноразовые события для экрана (снекбар). Не часть состояния: после поворота не повторяются. */
sealed interface UiEvent {
    data class ShowMessage(val text: String) : UiEvent

    /** Наблюдение удалено — показать снекбар с кнопкой «Отменить». */
    data object ShowUndo : UiEvent

    /** Погода по IP дала город по умолчанию — запросить разрешение на геолокацию. */
    data object RequestLocationPermission : UiEvent
}
