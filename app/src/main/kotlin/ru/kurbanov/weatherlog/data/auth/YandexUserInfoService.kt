package ru.kurbanov.weatherlog.data.auth

import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Аккаунт Яндекс ID, подтверждённый токеном. */
data class YandexAccount(
    val id: String?,
    val login: String,
    /** OAuth-приложение, для которого Яндекс выписал токен. */
    val clientId: String? = null,
    /** Пришёл ли id в JSON строкой (а не числом). */
    val idIsString: Boolean = true,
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

        val body = requestInfo(value, format = "json")
        val account = parseYandexAccount(body)
        if (account == null || account.login.isBlank()) {
            throw IOException("Яндекс не вернул логин. Проверьте доступ login:info в OAuth-приложении.")
        }
        account
    }

    /**
     * Запасной вариант: подписанный Яндексом JWT для этого OAuth-токена.
     * Некоторые бэкенды ожидают в Authorization именно его, а не access token.
     */
    suspend fun fetchJwt(token: String): String = withContext(dispatcher) {
        val value = token.trim()
        if (value.isEmpty()) throw IOException("Пустой OAuth-токен Яндекса.")
        val body = requestInfo(value, format = "jwt").trim()
        if (!body.startsWith("eyJ")) throw IOException("Яндекс вернул не JWT.")
        body
    }

    private fun requestInfo(token: String, format: String): String {
        val connection = (URL("https://login.yandex.ru/info?format=$format").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            requestMethod = "GET"
            setRequestProperty("Authorization", "OAuth $token")
            setRequestProperty("Accept", "application/json, text/plain, */*")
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
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

internal fun parseYandexAccount(json: String): YandexAccount? = try {
    val obj = JsonParser.parseString(json).asJsonObject
    val login = obj.get("login")?.takeIf { !it.isJsonNull }?.asString ?: return null
    val idElement = obj.get("id")
    val id = idElement?.takeIf { !it.isJsonNull }?.asString
    val idIsString = (idElement as? JsonPrimitive)?.isString ?: true
    val clientId = obj.get("client_id")?.takeIf { !it.isJsonNull }?.asString
    YandexAccount(id = id, login = login, clientId = clientId, idIsString = idIsString)
} catch (e: Exception) {
    null
}
