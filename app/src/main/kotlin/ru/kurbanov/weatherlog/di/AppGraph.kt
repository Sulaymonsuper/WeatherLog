package ru.kurbanov.weatherlog.di

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import ru.kurbanov.weatherlog.BuildConfig
import ru.kurbanov.weatherlog.data.DefaultObservationsRepository
import ru.kurbanov.weatherlog.data.FileObservationsCache
import ru.kurbanov.weatherlog.data.FilePendingOperationsStore
import ru.kurbanov.weatherlog.data.ObservationsBackend
import ru.kurbanov.weatherlog.data.ObservationsCache
import ru.kurbanov.weatherlog.data.ObservationsRepository
import ru.kurbanov.weatherlog.data.SyncQueue
import ru.kurbanov.weatherlog.data.auth.AuthorizationProvider
import ru.kurbanov.weatherlog.data.auth.YandexTokenStore
import ru.kurbanov.weatherlog.data.remote.AuthInterceptor
import ru.kurbanov.weatherlog.data.remote.ObservationsApi
import ru.kurbanov.weatherlog.data.remote.RemoteObservationsBackend
import ru.kurbanov.weatherlog.data.weather.AndroidLocationProvider
import ru.kurbanov.weatherlog.data.weather.LocationProvider
import ru.kurbanov.weatherlog.data.weather.WeatherService
import ru.kurbanov.weatherlog.data.weather.YandexWeatherService
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.list.ObservationsViewModel
import java.io.File

/**
 * Контейнер зависимостей: единственное место, которое создаёт хранилище, кэш, сеть,
 * очередь, погоду, геолокацию, репозиторий и фабрику ViewModel и связывает их. Ни один
 * компонент не создаёт свои зависимости сам и не имеет конструкторов с параметрами по
 * умолчанию вида `= SomethingImpl()`.
 *
 * @param context контекст приложения: из него берутся `filesDir` и системная геолокация;
 * @param deviceId идентификатор устройства для поля `last_updated_by`.
 */
class AppGraph(
    private val context: Context,
    private val deviceId: String,
) {
    private val filesDir: File get() = context.filesDir

    // Очередь синхронизации должна жить дольше любого экрана, поэтому у неё свой scope.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }

    private val storage: FileStorage by lazy {
        FileStorage(File(filesDir, "observations.json"))
    }

    private val cache: ObservationsCache by lazy {
        FileObservationsCache(storage, Dispatchers.IO)
    }

    private val yandexTokenStore: YandexTokenStore by lazy {
        YandexTokenStore(context)
    }

    // OAuth-токен Яндекс ID, если пользователь вошёл; иначе Bearer backend.token.
    private val authorizationProvider: AuthorizationProvider by lazy {
        AuthorizationProvider(
            yandexToken = { yandexTokenStore.token.value },
            backendToken = BuildConfig.BACKEND_TOKEN,
        )
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(authorizationProvider::header))
            // BASIC: метод, адрес и код ответа; заголовки (с токеном) в лог не попадают.
            .addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
            .build()
    }

    private val api: ObservationsApi by lazy {
        Retrofit.Builder()
            .baseUrl(BuildConfig.BACKEND_URL)
            .client(httpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ObservationsApi::class.java)
    }

    private val backend: ObservationsBackend by lazy {
        RemoteObservationsBackend(api, deviceId, nowSeconds)
    }

    private val syncQueue: SyncQueue by lazy {
        SyncQueue(
            store = FilePendingOperationsStore(File(filesDir, "pending_operations.json"), Dispatchers.IO),
            scope = appScope,
            retryDelaysMs = listOf(2_000L, 5_000L, 15_000L, 30_000L, 60_000L),
        )
    }

    val repository: ObservationsRepository by lazy {
        DefaultObservationsRepository(cache, backend, syncQueue, nowSeconds)
    }

    // Яндекс.Погода: город определяется Яндексом по IP или по координатам с устройства.
    val weatherService: WeatherService by lazy {
        YandexWeatherService(Dispatchers.IO)
    }

    val locationProvider: LocationProvider by lazy {
        AndroidLocationProvider(context, Dispatchers.IO)
    }

    val viewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            ObservationsViewModel(repository, weatherService, locationProvider, yandexTokenStore)
        }
    }
}
