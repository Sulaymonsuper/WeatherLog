package ru.kurbanov.weatherlog.data.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Хранит OAuth-токен Яндекс ID и идентификатор аккаунта в приватных SharedPreferences.
 * LoginSDK сам токены не сохраняет, поэтому это делает приложение.
 */
class YandexTokenStore(context: Context) {

    private val preferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _token = MutableStateFlow(preferences.getString(KEY_TOKEN, null))
    val token: StateFlow<String?> = _token.asStateFlow()

    private val _profileId = MutableStateFlow(preferences.getString(KEY_PROFILE_ID, null))
    val profileId: StateFlow<String?> = _profileId.asStateFlow()

    fun save(token: String, profileId: String?) {
        val editor = preferences.edit().putString(KEY_TOKEN, token)
        if (profileId.isNullOrBlank()) editor.remove(KEY_PROFILE_ID) else editor.putString(KEY_PROFILE_ID, profileId)
        editor.apply()
        _token.value = token
        _profileId.value = profileId?.takeIf { it.isNotBlank() }
    }

    fun clear() {
        preferences.edit().remove(KEY_TOKEN).remove(KEY_PROFILE_ID).apply()
        _token.value = null
        _profileId.value = null
    }

    private companion object {
        const val PREFS_NAME = "yandex_auth"
        const val KEY_TOKEN = "oauth_token"
        const val KEY_PROFILE_ID = "profile_id"
    }
}
