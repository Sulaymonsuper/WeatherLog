package ru.kurbanov.weatherlog.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import ru.kurbanov.weatherlog.BuildConfig
import ru.kurbanov.weatherlog.data.ObservationsRepository
import ru.kurbanov.weatherlog.data.auth.BackendAuthProbe
import ru.kurbanov.weatherlog.data.auth.YandexOAuthService
import ru.kurbanov.weatherlog.data.auth.YandexTokenStore
import ru.kurbanov.weatherlog.data.auth.YandexUserInfoService
import ru.kurbanov.weatherlog.data.weather.LocationProvider
import ru.kurbanov.weatherlog.data.weather.WeatherService
import java.security.MessageDigest

/**
 * ViewModel держит StateFlow состояния и поток событий; сама логика — в [ObservationsStore],
 * который можно тестировать без Android. Работа выполняется в viewModelScope.
 */
class ObservationsViewModel(
    private val repository: ObservationsRepository,
    weatherService: WeatherService,
    locationProvider: LocationProvider,
    private val yandexTokenStore: YandexTokenStore,
    private val yandexUserInfo: YandexUserInfoService,
    private val yandexOAuth: YandexOAuthService,
    private val backendAuthProbe: BackendAuthProbe,
) : ViewModel() {

    private data class SwitchOutcome(
        val backedUpPreviousProfile: Boolean,
        val restoredNewProfile: Boolean,
    )

    private val store = ObservationsStore(repository, weatherService, locationProvider, viewModelScope)
    private val credentialSwitch = Mutex()
    private var pendingYandexVerifier: String? = null

    val state: StateFlow<ListState> = store.state
    val events: Flow<UiEvent> = store.events
    val yandexToken: StateFlow<String?> = yandexTokenStore.token

    fun dispatch(action: ListAction) = store.dispatch(action)

    /**
     * Начинает браузерный OAuth-вход: возвращает ссылку на страницу Яндекса
     * с PKCE-запросом и запоминает code_verifier для обмена кода подтверждения.
     */
    fun startYandexLogin(): String? {
        return try {
            val request = yandexOAuth.createAuthRequest()
            pendingYandexVerifier = request.codeVerifier
            request.url
        } catch (e: Exception) {
            store.publish(UiEvent.ShowMessage("Не удалось подготовить вход через Яндекс: ${e.message ?: "ошибка"}"))
            null
        }
    }

    fun cancelYandexLogin() {
        pendingYandexVerifier = null
    }

    /**
     * Пользователь ввёл код подтверждения из браузера (цифры и латинские буквы).
     * Меняем код на токен через PKCE, затем проверяем токен у Яндекса и переключаем профиль.
     */
    fun loginYandex(code: String) {
        val verifier = pendingYandexVerifier
        if (verifier == null) {
            store.publish(UiEvent.ShowMessage("Сначала нажмите «Войти через Яндекс» и получите код подтверждения."))
            return
        }
        val normalized = code.trim()
        if (normalized.isEmpty()) {
            store.publish(UiEvent.ShowMessage("Введите код подтверждения с сайта Яндекса."))
            return
        }

        viewModelScope.launch {
            credentialSwitch.withLock {
                val value = try {
                    yandexOAuth.exchangeCode(normalized, verifier).trim()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    store.publish(
                        UiEvent.ShowMessage(
                            "Не удалось войти через Яндекс: ${e.message ?: "ошибка обмена кода подтверждения"}",
                        ),
                    )
                    return@withLock
                }
                pendingYandexVerifier = null

                val account = try {
                    yandexUserInfo.fetchAccount(value)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    store.publish(
                        UiEvent.ShowMessage(
                            "Не удалось войти через Яндекс: ${e.message ?: "ошибка проверки токена"}",
                        ),
                    )
                    return@withLock
                }

                if (account.clientId != null && account.clientId != BuildConfig.YANDEX_CLIENT_ID) {
                    store.publish(
                        UiEvent.ShowMessage(
                            "Не удалось войти через Яндекс: токен выписан на Client ID ${account.clientId}, " +
                                "а приложение использует ${BuildConfig.YANDEX_CLIENT_ID}. Нажмите «Войти через Яндекс» заново.",
                        ),
                    )
                    return@withLock
                }

                val newProfileId = account.profileId
                val previousProfileKey = currentProfileKey()
                val backendToken = chooseBackendYandexToken(value)
                val outcome = try {
                    switchCredentials(
                        newToken = backendToken,
                        newProfileId = newProfileId,
                        verifyBackend = true,
                        newProfileKey = keyForYandex(newProfileId),
                        previousProfileKey = previousProfileKey,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val probe = try {
                        backendAuthProbe.probe(backendToken)
                    } catch (probeError: CancellationException) {
                        throw probeError
                    } catch (probeError: Exception) {
                        null
                    }
                    val probeText = probe?.let {
                        " Прямая проверка OAuth=${it.oauthCode ?: "нет ответа"}." +
                            " Client ID токена: ${account.clientId ?: "неизвестен"}." +
                            " id в ответе Яндекса: ${if (account.idIsString) "строка" else "число"}."
                    }.orEmpty()
                    store.publish(
                        UiEvent.ShowMessage(
                            "Не удалось войти через Яндекс: ${e.message ?: "ошибка"}.$probeText",
                        ),
                    )
                    store.dispatch(ListAction.Refresh)
                    return@withLock
                }

                val notes = buildString {
                    if (outcome.restoredNewProfile) append(" Восстановлены неотправленные наблюдения.")
                    if (outcome.backedUpPreviousProfile) append(" Неотправленные наблюдения предыдущего профиля сохранены.")
                }
                store.publish(UiEvent.ShowMessage("Вход через Яндекс выполнен (${account.login}).$notes"))
            }
        }
    }

    /** Выход из Яндекс ID: снова используется Bearer-токен из local.properties. */
    fun logoutYandex() {
        viewModelScope.launch {
            credentialSwitch.withLock {
                val previousProfileKey = currentProfileKey()
                val outcome = try {
                    switchCredentials(
                        newToken = null,
                        newProfileId = null,
                        verifyBackend = false,
                        newProfileKey = BEARER_PROFILE_KEY,
                        previousProfileKey = previousProfileKey,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    store.publish(
                        UiEvent.ShowMessage(
                            "Не удалось выйти из профиля: ${e.message ?: "ошибка"}",
                        ),
                    )
                    store.dispatch(ListAction.Refresh)
                    return@withLock
                }
                val tail = if (outcome.backedUpPreviousProfile) {
                    " Неотправленные наблюдения сохранены и отправятся при следующем входе."
                } else {
                    ""
                }
                store.publish(UiEvent.ShowMessage("Вы вышли из Яндекс-аккаунта.$tail"))
            }
        }
    }

    /**
     * Ключ текущего профиля для резерва. Для Яндекса — стабильный id аккаунта; для
     * старого токена без сохранённого id пробуем спросить Яндекс и запоминаем id.
     */
    private suspend fun currentProfileKey(): String {
        val token = yandexTokenStore.token.value
        if (token.isNullOrBlank()) return BEARER_PROFILE_KEY
        val stored = yandexTokenStore.profileId.value
        if (!stored.isNullOrBlank()) return keyForYandex(stored)
        return try {
            val account = yandexUserInfo.fetchAccount(token)
            yandexTokenStore.save(token, account.profileId)
            keyForYandex(account.profileId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Крайний случай: сеть недоступна и профиль ещё не был сохранён в новом формате.
            "yandex-token:${sha256(token).take(16)}"
        }
    }

    /**
     * Меняет токен и профиль. Очередь старого профиля получает шанс дописаться; если не
     * успела — её кэш и операции уходят в резерв под ключом старого профиля. Выход при этом
     * не блокируется. Резерв нового профиля восстанавливается после успешной проверки токена.
     */
    private suspend fun switchCredentials(
        newToken: String?,
        newProfileId: String?,
        verifyBackend: Boolean,
        newProfileKey: String,
        previousProfileKey: String,
    ): SwitchOutcome {
        val previousToken = yandexTokenStore.token.value
        val previousProfileId = yandexTokenStore.profileId.value
        var backedUp = false
        var restored = false
        var switched = false
        store.beginCredentialSwitch()
        try {
            val flushed = withTimeoutOrNull(PENDING_SYNC_TIMEOUT_MS) {
                repository.awaitPendingSync()
            }
            if (flushed == null) {
                repository.saveLocalBackup(previousProfileKey)
                backedUp = true
            }
            repository.clearLocalData()
            if (newToken == null) yandexTokenStore.clear() else yandexTokenStore.save(newToken, newProfileId)
            if (verifyBackend) repository.checkBackendAuth()
            restored = repository.restoreLocalBackup(newProfileKey)
            store.clearPendingEvents()
            switched = true
        } catch (e: Throwable) {
            if (!switched) {
                if (previousToken == null) yandexTokenStore.clear()
                else yandexTokenStore.save(previousToken, previousProfileId)
                if (backedUp) {
                    try {
                        repository.restoreLocalBackup(previousProfileKey)
                    } catch (restoreError: Exception) {
                        // Ошибку восстановления резерва покажет основная ошибка входа/выхода.
                    }
                }
            }
            throw e
        } finally {
            store.endCredentialSwitch()
        }
        store.dispatch(ListAction.Refresh)
        return SwitchOutcome(backedUpPreviousProfile = backedUp, restoredNewProfile = restored)
    }

    /**
     * Бэкенд курса по документации проверяет Yandex OAuth access token. На всякий случай
     * пробуем ещё JWT из login.yandex.ru/info?format=jwt: если бэкенд ждёт именно его,
     * вход всё равно сработает; иначе остаёмся на access token.
     */
    private suspend fun chooseBackendYandexToken(accessToken: String): String {
        val accessCode = try {
            backendAuthProbe.probe(accessToken).oauthCode
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (accessCode == 200) return accessToken

        val jwt = try {
            yandexUserInfo.fetchJwt(accessToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return accessToken
        }
        val jwtCode = try {
            backendAuthProbe.probe(jwt).oauthCode
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return if (jwtCode == 200) jwt else accessToken
    }

    private fun keyForYandex(profileId: String): String = "yandex:$profileId"

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val PENDING_SYNC_TIMEOUT_MS = 15_000L
        const val BEARER_PROFILE_KEY = "bearer"
    }
}
