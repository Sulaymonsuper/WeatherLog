package ru.kurbanov.weatherlog.list

import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Исполнитель действий: по состоянию и действию вычисляет новое состояние.
 *
 * Чистая функция — без побочных эффектов, без Android и без хранилища, поэтому она
 * тестируется обычным unit-тестом. Работа с хранилищем (побочные эффекты) происходит
 * в [ObservationsStore] и сервисе.
 *
 * В `when` нет ветки `else`: при добавлении нового действия компилятор укажет,
 * где оно не обработано.
 */
fun reduce(state: ListState, action: ListAction): ListState = when (action) {
    ListAction.Refresh ->
        state.copy(isLoading = true, latestRequestId = state.latestRequestId + 1)

    is ListAction.Save ->
        state.copy(items = state.items.upserted(action.item))

    is ListAction.Delete -> {
        val index = state.items.indexOfFirst { it.uid == action.uid }
        if (index < 0) {
            state
        } else {
            state.copy(
                items = state.items.filterIndexed { i, _ -> i != index },
                pendingUndo = DeletedItem(state.items[index], index),
            )
        }
    }

    ListAction.UndoDelete -> {
        val deleted = state.pendingUndo
        if (deleted == null) {
            state
        } else {
            state.copy(items = state.items.inserted(deleted.item, deleted.index), pendingUndo = null)
        }
    }

    ListAction.UndoExpired -> state.copy(pendingUndo = null)

    ListAction.ErrorShown -> state.copy(error = null)

    // Защита от гонки: ответ на более старый запрос, чем последний отправленный, игнорируется.
    is ListAction.Loaded ->
        if (action.requestId < state.latestRequestId) {
            state
        } else {
            state.copy(items = action.items, isLoading = false)
        }

    ListAction.Persisted -> state

    is ListAction.Failed -> state.copy(error = action.message, isLoading = false)
}

private fun List<WeatherObservation>.upserted(item: WeatherObservation): List<WeatherObservation> {
    val index = indexOfFirst { it.uid == item.uid }
    return if (index >= 0) {
        toMutableList().also { it[index] = item }
    } else {
        this + item
    }
}

private fun List<WeatherObservation>.inserted(item: WeatherObservation, index: Int): List<WeatherObservation> =
    toMutableList().also { it.add(index.coerceIn(0, it.size), item) }
