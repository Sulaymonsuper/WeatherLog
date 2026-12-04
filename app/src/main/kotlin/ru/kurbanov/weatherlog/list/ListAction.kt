package ru.kurbanov.weatherlog.list

import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Все способы изменить главный экран: действия пользователя и ответы сервиса.
 * Любое изменение состояния — только через действие.
 */
sealed interface ListAction {

    // ----- действия пользователя -----

    /** Перечитать список из хранилища. */
    data object Refresh : ListAction

    /** Создать новое наблюдение или заменить существующее с тем же uid. */
    data class Save(val item: WeatherObservation) : ListAction

    data class Delete(val uid: String) : ListAction

    /** «Отменить» в снекбаре после удаления. */
    data object UndoDelete : ListAction

    /** Снекбар с «Отменить» закрылся сам — удаление окончательное. */
    data object UndoExpired : ListAction

    /** Сообщение об ошибке показано пользователю. */
    data object ErrorShown : ListAction

    // ----- ответы сервиса (результат работы с хранилищем) -----

    data class Loaded(val requestId: Int, val items: List<WeatherObservation>) : ListAction

    /** Запись в хранилище прошла успешно. */
    data object Persisted : ListAction

    data class Failed(val message: String) : ListAction
}
