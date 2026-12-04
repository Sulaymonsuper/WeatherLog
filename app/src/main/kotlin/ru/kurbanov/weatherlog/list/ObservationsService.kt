package ru.kurbanov.weatherlog.list

import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Сервис хранилища: читает и пишет данные и возвращает результат работы новым
 * действием, которое store отправляет обратно в систему. Ни представление, ни
 * [reduce] с хранилищем не работают.
 */
interface ObservationsService {
    /** Результат — [ListAction.Loaded] (с тем же [requestId]) или [ListAction.Failed]. */
    suspend fun load(requestId: Int): ListAction

    suspend fun save(item: WeatherObservation): ListAction

    suspend fun delete(uid: String): ListAction

    suspend fun restore(item: WeatherObservation, index: Int): ListAction
}
