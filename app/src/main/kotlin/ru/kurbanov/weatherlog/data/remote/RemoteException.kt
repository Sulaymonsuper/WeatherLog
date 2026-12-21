package ru.kurbanov.weatherlog.data.remote

import java.io.IOException

/**
 * Ошибка ответа бэкенда. Наследник [IOException], чтобы код, который ловит ошибки связи,
 * ловил и её.
 *
 * @param retriable есть ли смысл повторять запрос (5xx, 408, 429, 401) или нет (прочие 4xx).
 * @param unsynchronized сервер ответил `400 unsynchronizedData`: ревизия клиента устарела.
 */
class RemoteException(
    message: String,
    val retriable: Boolean,
    val unsynchronized: Boolean = false,
    val code: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause)
