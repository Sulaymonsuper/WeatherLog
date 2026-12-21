package ru.kurbanov.weatherlog.data

import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Применяет итог синхронизации к текущему списку («верим серверу»), не теряя правки,
 * сделанные пока шёл сетевой запрос.
 *
 * @param current то, что в кэше сейчас;
 * @param sent то, что мы отправили в начале синхронизации;
 * @param result то, что вернул сервер.
 *
 * - наблюдение не менялось с момента отправки → берём серверную версию (если сервер его
 *   удалил — удаляем и у себя);
 * - наблюдение создано или изменено во время запроса → остаётся наше (его отправит
 *   следующая операция очереди);
 * - наблюдение удалено во время запроса → остаётся удалённым;
 * - наблюдения, которые пришли только с сервера, добавляются в конец.
 */
internal fun mergeSyncResult(
    current: List<WeatherObservation>,
    sent: List<WeatherObservation>,
    result: List<WeatherObservation>,
): List<WeatherObservation> {
    val sentById = sent.associateBy { it.uid }
    val resultById = result.associateBy { it.uid }
    val currentIds = current.mapTo(HashSet()) { it.uid }

    val kept = current.mapNotNull { item ->
        val sentVersion = sentById[item.uid]
        when {
            sentVersion == null -> item // создано во время синхронизации
            item != sentVersion -> item // изменено во время синхронизации
            else -> resultById[item.uid] // верим серверу; null — сервер удалил
        }
    }
    val fromServer = result.filter { it.uid !in currentIds && it.uid !in sentById }
    return kept + fromServer
}
