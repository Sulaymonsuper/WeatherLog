package ru.kurbanov.weatherlog.data.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Хранит OAuth-токен Яндекс ID в приватных SharedPreferences приложения.
 * LoginSDK сам токены не сохраняет, поэтому это делает приложение.
 */
class YandexTokenStore(context: Context) {

    private val preferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _token = MutableStateFlow(preferences.getString(KEY_TOKEN, null))
    val token: StateFlow<String?> = _token.asStateFlow()

    fun save(token: String) {
        preferences.edit().putString(KEY_TOKEN, token).apply()
        _token.value = token
    }

    fun clear() {
        preferences.edit().remove(KEY_TOKEN).apply()
        _token.value = null
    }

    private companion object {
        const val PREFS_NAME = "yandex_auth"
        const val KEY_TOKEN = "oauth_token"
    }
}
