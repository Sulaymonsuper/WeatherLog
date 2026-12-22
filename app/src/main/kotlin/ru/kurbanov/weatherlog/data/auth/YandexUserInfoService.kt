package ru.kurbanov.weatherlog.data.auth

import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Аккаунт Яндекс ID, подтверждённый токеном. */
data class YandexAccount(
    val id: String?,
    val login: String,
    /** В ответе пришли поля права login:info (имя/логин). */
    val hasLoginInfo: Boolean = false,
    /** В ответе пришёл email — значит, выдано право login:email. */
    val hasEmail: Boolean = false,
) {
    /** Стабильный ключ профиля: id аккаунта, а если его нет — логин. */
    val profileId: String get() = id?.takeIf { it.isNotBlank() } ?: login
}

/**
 * Проверяет OAuth-токен Яндекс ID через `login.yandex.ru/info` и возвращает аккаунт.
 *
 * Нужен, чтобы не показывать «успешный вход» до того, как Яндекс подтвердит токен:
 * иначе при отказе бэкенда пользователь сначала видит успех, а потом 401.
 */
class YandexUserInfoService(private val dispatcher: CoroutineDispatcher) {

    suspend fun fetchAccount(token: String): YandexAccount = withContext(dispatcher) {
        val value = token.trim()
        if (value.isEmpty()) throw IOException("Пустой OAuth-токен Яндекса.")

        val connection = (URL("https://login.yandex.ru/info?format=json").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            requestMethod = "GET"
            setRequestProperty("Authorization", "OAuth $value")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            if (code == 401 || code == 403) {
                throw IOException(
                    "Яндекс не принял токен ($code). Проверьте доступы login:info и login:email " +
                        "в OAuth-приложении и войдите заново.",
                )
            }
            if (code !in 200..299) {
                throw IOException("Яндекс вернул ошибку $code при проверке токена.")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val account = parseYandexAccount(body)
            if (account == null || account.login.isBlank()) {
                throw IOException("Яндекс не вернул логин. Проверьте доступ login:info в OAuth-приложении.")
            }
            account
        } finally {
            connection.disconnect()
        }
    }
}

internal fun parseYandexAccount(json: String): YandexAccount? = try {
    val obj = JsonParser.parseString(json).asJsonObject
    val login = obj.get("login")?.takeIf { !it.isJsonNull }?.asString ?: return null
    val id = obj.get("id")?.takeIf { !it.isJsonNull }?.asString
    val hasLoginInfo = listOf("first_name", "last_name", "display_name", "real_name").any { key ->
        obj.get(key)?.takeIf { !it.isJsonNull }?.asString?.isNotBlank() == true
    }
    val emails = obj.get("emails")
    val hasEmail = obj.get("default_email")?.takeIf { !it.isJsonNull }?.asString?.isNotBlank() == true ||
        (emails != null && emails.isJsonArray && emails.asJsonArray.size() > 0)
    YandexAccount(id = id, login = login, hasLoginInfo = hasLoginInfo, hasEmail = hasEmail)
} catch (e: Exception) {
    null
}
