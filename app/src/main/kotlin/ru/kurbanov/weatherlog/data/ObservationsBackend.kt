package ru.kurbanov.weatherlog.data

import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.IOException

/**
 * Сетевой слой. Ошибки связи — [IOException] (ошибки ответа сервера — её наследник
 * [ru.kurbanov.weatherlog.data.remote.RemoteException]).
 */
interface ObservationsBackend {

    /**
     * Полная синхронизация по принципу «верим серверу»: отправляет [local], возвращает
     * итоговый набор, который вернул сервер.
     */
    suspend fun sync(local: List<WeatherObservation>): List<WeatherObservation>

    /** Создаёт или обновляет одно наблюдение. */
    suspend fun upsert(item: WeatherObservation)

    /** Удаляет наблюдение; если его уже нет на сервере — не ошибка. */
    suspend fun delete(uid: String)

    /** Сбрасывает сохранённую ревизию сервера (например, при смене учётных данных). */
    fun resetRevision() = Unit

    /** Проверяет, что текущий токен принимается сервером (GET /objects). */
    suspend fun checkAuth() = Unit
}
