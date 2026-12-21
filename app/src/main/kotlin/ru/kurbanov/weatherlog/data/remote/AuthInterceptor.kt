package ru.kurbanov.weatherlog.data.remote

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Добавляет готовый заголовок Authorization ко всем запросам.
 * Схему (OAuth для Яндекс ID или Bearer для токена из local.properties) задаёт поставщик.
 */
class AuthInterceptor(
    private val authorizationHeader: () -> String?,
) : Interceptor {

    /** Простой конструктор для Bearer-токена (используется в тестах). */
    constructor(token: String) : this({
        token.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
    })

    override fun intercept(chain: Interceptor.Chain): Response {
        val value = authorizationHeader()
        val request = chain.request().newBuilder().apply {
            if (!value.isNullOrBlank()) header("Authorization", value)
        }.build()
        return chain.proceed(request)
    }
}
