package ru.kurbanov.weatherlog.list

import ru.kurbanov.weatherlog.data.weather.isLikelyDefaultLocation

/**
 * Исполнитель действий: по состоянию и действию вычисляет новое состояние.
 *
 * Чистая функция — без побочных эффектов, без Android, хранилища и корутин, поэтому она
 * тестируется обычным unit-тестом. Единственный источник данных — Flow репозитория: список
 * приходит действием [ListAction.ItemsChanged], команды список сами не меняют.
 *
 * В `when` нет ветки `else`: новое действие нельзя забыть обработать.
 */
fun reduce(state: ListState, action: ListAction): ListState = when (action) {
    ListAction.Refresh ->
        state.copy(isLoading = true, latestRequestId = state.latestRequestId + 1)

    ListAction.FetchWeather ->
        if (state.isLoadingWeather) {
            state
        } else {
            state.copy(isLoadingWeather = true, pendingWeather = null)
        }

    is ListAction.LocationPermissionResult ->
        if (action.granted) {
            state.copy(isLoadingWeather = true)
        } else {
            state.copy(isLoadingWeather = false, pendingWeather = null)
        }

    is ListAction.Save -> state

    is ListAction.Delete -> {
        val index = state.items.indexOfFirst { it.uid == action.uid }
        if (index < 0) state else state.copy(pendingUndo = DeletedItem(state.items[index], index))
    }

    ListAction.UndoDelete, ListAction.UndoExpired -> state.copy(pendingUndo = null)

    is ListAction.ItemsChanged -> state.copy(items = action.items)

    // Защита от гонки: окончание более старого обновления не гасит индикатор нового.
    is ListAction.RefreshFinished ->
        if (action.requestId < state.latestRequestId) state else state.copy(isLoading = false)

    ListAction.Persisted -> state

    is ListAction.WeatherFetched ->
        if (!action.locationResolved && action.weather.isLikelyDefaultLocation()) {
            state.copy(isLoadingWeather = false, pendingWeather = action.weather)
        } else {
            state.copy(isLoadingWeather = false, pendingWeather = null)
        }

    is ListAction.WeatherFailed ->
        state.copy(isLoadingWeather = false, pendingWeather = null)

    // Ошибка команды (requestId == null) не трогает индикатор обновления; ошибка
    // устаревшего обновления не должна гасить индикатор более нового запроса.
    is ListAction.Failed ->
        if (action.requestId != null && action.requestId >= state.latestRequestId) {
            state.copy(isLoading = false)
        } else {
            state
        }
}
