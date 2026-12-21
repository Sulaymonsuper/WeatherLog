package ru.kurbanov.weatherlog.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import ru.kurbanov.weatherlog.data.ObservationsRepository
import ru.kurbanov.weatherlog.data.auth.YandexTokenStore
import ru.kurbanov.weatherlog.data.weather.LocationProvider
import ru.kurbanov.weatherlog.data.weather.WeatherService

/**
 * ViewModel держит StateFlow состояния и поток событий; сама логика — в [ObservationsStore],
 * который можно тестировать без Android. Работа выполняется в viewModelScope.
 */
class ObservationsViewModel(
    repository: ObservationsRepository,
    weatherService: WeatherService,
    locationProvider: LocationProvider,
    private val yandexTokenStore: YandexTokenStore,
) : ViewModel() {

    private val store = ObservationsStore(repository, weatherService, locationProvider, viewModelScope)

    val state: StateFlow<ListState> = store.state
    val events: Flow<UiEvent> = store.events
    val yandexToken: StateFlow<String?> = yandexTokenStore.token

    fun dispatch(action: ListAction) = store.dispatch(action)

    /** Токен получен через Yandex ID SDK; подставляем его в запросы и запускаем синхронизацию. */
    fun loginYandex(token: String) {
        yandexTokenStore.save(token)
        store.dispatch(ListAction.Refresh)
    }

    /** Выход из Яндекс ID: снова используется Bearer-токен из local.properties. */
    fun logoutYandex() {
        yandexTokenStore.clear()
        store.dispatch(ListAction.Refresh)
    }
}
