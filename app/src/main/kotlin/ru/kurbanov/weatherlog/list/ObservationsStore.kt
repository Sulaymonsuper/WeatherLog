package ru.kurbanov.weatherlog.list

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import ru.kurbanov.weatherlog.data.ObservationsRepository
import ru.kurbanov.weatherlog.data.weather.CurrentWeather
import ru.kurbanov.weatherlog.data.weather.LocationProvider
import ru.kurbanov.weatherlog.data.weather.WeatherService
import ru.kurbanov.weatherlog.data.weather.isLikelyDefaultLocation

/**
 * Контур однонаправленного потока для главного экрана:
 *
 *   представление --Action--> [dispatch] --reduce--> State --> представление
 *                                 |                    ^
 *                                 |                    +-- ItemsChanged <-- Flow репозитория
 *                                 +--> репозиторий --новое Action--> [dispatch]
 *
 * Побочные эффекты (поход в репозиторий) запускаются здесь, их результат возвращается
 * новым действием. Одноразовые события (ошибки, запрос «Отменить» и запрос геолокации)
 * уходят в [events]. Проблемы фоновой синхронизации репозитория тоже становятся событиями.
 */
class ObservationsStore(
    private val repository: ObservationsRepository,
    private val weatherService: WeatherService,
    private val locationProvider: LocationProvider,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ListState())
    val state: StateFlow<ListState> = _state.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events: Flow<UiEvent> = _events.receiveAsFlow()

    /** Пока идёт смена OAuth-профиля, старые ошибки синхронизации не показываем. */
    @Volatile
    private var ignoringSyncMessages = false

    init {
        scope.launch {
            repository.observeObservations().collect { dispatch(ListAction.ItemsChanged(it)) }
        }
        // Проблемы фоновой синхронизации (нет связи, неверный токен) — тоже одноразовые события.
        scope.launch {
            repository.syncMessages.collect { message ->
                if (!ignoringSyncMessages) dispatch(ListAction.Failed(message))
            }
        }
        dispatch(ListAction.Refresh)
    }

    /**
     * Перед сменой учётных данных отбрасываем ещё не показанные события предыдущего профиля
     * и на время очистки очереди перестаём принимать его ошибки синхронизации.
     */
    fun beginCredentialSwitch() {
        ignoringSyncMessages = true
        clearPendingEvents()
    }

    fun endCredentialSwitch() {
        ignoringSyncMessages = false
    }

    /** Убирает одноразовые события, которые ещё не успели дойти до UI. */
    fun clearPendingEvents() {
        while (_events.tryReceive().isSuccess) Unit
    }

    /** Показать одноразовое сообщение из ViewModel (результат смены OAuth-профиля). */
    fun publish(event: UiEvent) {
        _events.trySend(event)
    }

    fun dispatch(action: ListAction) {
        // CAS-цикл: reduce и perform относятся к одному и тому же переходу состояния,
        // даже если dispatch вызван одновременно из UI и из корутин эффектов.
        while (true) {
            val previous = _state.value
            val next = reduce(previous, action)
            if (_state.compareAndSet(previous, next)) {
                perform(action, previous, next)
                return
            }
        }
    }

    // Без ветки else — как и в reduce: новое действие нельзя забыть обработать.
    private fun perform(action: ListAction, previous: ListState, current: ListState) {
        when (action) {
            ListAction.Refresh -> {
                val requestId = current.latestRequestId
                launchEffect(requestId) {
                    repository.refreshFromBackend()
                    ListAction.RefreshFinished(requestId)
                }
            }
            ListAction.FetchWeather -> {
                if (!previous.isLoadingWeather) {
                    if (locationProvider.hasLocationPermission()) {
                        launchLocationWeatherEffect()
                    } else {
                        launchIpWeatherEffect()
                    }
                }
            }
            is ListAction.LocationPermissionResult -> {
                if (action.granted) {
                    launchLocationWeatherEffect()
                } else {
                    // Пользователь не дал геолокацию — сохраняем погоду, полученную по IP.
                    previous.pendingWeather?.let { launchSaveWeatherEffect(it) }
                }
            }
            is ListAction.WeatherFetched -> {
                if (!action.locationResolved && action.weather.isLikelyDefaultLocation()) {
                    // Яндекс отдал Москву по умолчанию — просим геолокацию и повторим запрос.
                    _events.trySend(UiEvent.RequestLocationPermission)
                } else {
                    launchSaveWeatherEffect(action.weather)
                }
            }
            is ListAction.WeatherFailed -> _events.trySend(UiEvent.ShowMessage(action.message))
            is ListAction.Save -> launchEffect {
                repository.save(action.item)
                ListAction.Persisted
            }
            is ListAction.Delete -> {
                if (previous.items.any { it.uid == action.uid }) {
                    // Одноразовое событие: снекбар «Отменить» не переживает уход с экрана
                    // и не показывается заново при возврате.
                    _events.trySend(UiEvent.ShowUndo)
                    launchEffect {
                        repository.delete(action.uid)
                        ListAction.Persisted
                    }
                }
            }
            ListAction.UndoDelete -> previous.pendingUndo?.let { deleted ->
                launchEffect {
                    repository.restore(deleted.item, deleted.index)
                    ListAction.Persisted
                }
            }
            is ListAction.Failed -> {
                // Ошибка устаревшего обновления не показывается: актуален ответ нового запроса.
                val isStaleRefresh = action.requestId != null && action.requestId < current.latestRequestId
                if (!isStaleRefresh) _events.trySend(UiEvent.ShowMessage(action.message))
            }
            ListAction.UndoExpired,
            is ListAction.ItemsChanged,
            is ListAction.RefreshFinished,
            ListAction.Persisted,
            -> Unit
        }
    }

    private fun launchEffect(requestId: Int? = null, effect: suspend () -> ListAction) {
        scope.launch {
            val result = try {
                effect()
            } catch (e: CancellationException) {
                throw e // отмена корутины — не ошибка, не глотаем
            } catch (e: Exception) {
                ListAction.Failed(e.message ?: "Неизвестная ошибка", requestId)
            }
            dispatch(result)
        }
    }

    private fun launchIpWeatherEffect() {
        scope.launch {
            val result = try {
                ListAction.WeatherFetched(
                    weather = weatherService.fetchCurrentWeather(coordinates = null),
                    locationResolved = false,
                )
            } catch (e: CancellationException) {
                throw e // отмена корутины — не ошибка, не глотаем
            } catch (e: Exception) {
                ListAction.WeatherFailed(e.message ?: "Не удалось получить погоду")
            }
            dispatch(result)
        }
    }

    private fun launchLocationWeatherEffect() {
        scope.launch {
            val result = try {
                val coordinates = locationProvider.getCoordinates()
                ListAction.WeatherFetched(
                    weather = weatherService.fetchCurrentWeather(coordinates),
                    locationResolved = true,
                )
            } catch (e: CancellationException) {
                throw e // отмена корутины — не ошибка, не глотаем
            } catch (e: Exception) {
                ListAction.WeatherFailed(e.message ?: "Не удалось получить погоду")
            }
            dispatch(result)
        }
    }

    private fun launchSaveWeatherEffect(weather: CurrentWeather) {
        launchEffect {
            repository.save(weather.toObservation())
            _events.trySend(UiEvent.ShowMessage("Добавлено наблюдение: ${weather.summary}"))
            ListAction.Persisted
        }
    }
}
