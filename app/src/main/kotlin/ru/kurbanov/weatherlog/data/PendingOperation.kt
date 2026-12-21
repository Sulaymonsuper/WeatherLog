package ru.kurbanov.weatherlog.data

/**
 * Операция, которую нужно выполнить на сервере. Для [Upsert] хранится только uid:
 * актуальное содержимое берётся из кэша в момент выполнения.
 */
sealed interface PendingOperation {
    data class Upsert(val uid: String) : PendingOperation
    data class Delete(val uid: String) : PendingOperation
    data object Sync : PendingOperation
}
