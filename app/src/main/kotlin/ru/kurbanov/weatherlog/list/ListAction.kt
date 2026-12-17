package ru.kurbanov.weatherlog.list

import ru.kurbanov.weatherlog.data.weather.CurrentWeather
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Все способы изменить главный экран: действия пользователя и ответы слоя данных.
 * Любое изменение состояния — только через действие.
 */
sealed interface ListAction {

    // ----- действия пользователя -----

    /** Обновить данные с бэкенда. */
    data object Refresh : ListAction

    /**
     * Запросить текущую погоду и добавить её наблюдением. Если геолокация уже разрешена,
     * запрос идёт по координатам, иначе сначала по IP.
     */
    data object FetchWeather : ListAction

    data class Save(val item: WeatherObservation) : ListAction

    data class Delete(val uid: String) : ListAction

    /** «Отменить» в снекбаре после удаления. */
    data object UndoDelete : ListAction

    /** Снекбар с «Отменить» закрылся сам — удаление окончательное. */
    data object UndoExpired : ListAction

    // ----- ответы слоя данных -----

    /** Репозиторий прислал новую версию списка (Flow). */
    data class ItemsChanged(val items: List<WeatherObservation>) : ListAction

    data class RefreshFinished(val requestId: Int) : ListAction

    /**
     * Погода получена. [locationResolved] = true, если запрос уже учитывал координаты
     * или геолокацию уже пробовали; при false и городе по умолчанию спросим гео.
     */
    data class WeatherFetched(
        val weather: CurrentWeather,
        val locationResolved: Boolean,
    ) : ListAction

    /** Пользователь ответил на запрос разрешения геолокации. */
    data class LocationPermissionResult(val granted: Boolean) : ListAction

    /** Не удалось получить погоду (нет интернета, сервер недоступен и т.п.). */
    data class WeatherFailed(val message: String) : ListAction

    /** Команда (сохранить, удалить, вернуть) выполнена. */
    data object Persisted : ListAction

    /**
     * Ошибка слоя данных. [requestId] заполняется только для неудачного обновления,
     * чтобы устаревший ответ не погасил индикатор более нового запроса.
     */
    data class Failed(val message: String, val requestId: Int? = null) : ListAction
}
