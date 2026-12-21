package ru.kurbanov.weatherlog.data.auth

/**
 * Выбирает значение заголовка Authorization для бэкенда курса:
 * - есть OAuth-токен Яндекс ID → `OAuth <token>` (без Bearer);
 * - иначе → `Bearer <backend.token>` из local.properties.
 */
class AuthorizationProvider(
    private val yandexToken: () -> String?,
    private val backendToken: String,
) {
    fun header(): String? {
        yandexToken()?.takeIf { it.isNotBlank() }?.let { return "OAuth $it" }
        return backendToken.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
    }
}
