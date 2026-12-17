package ru.kurbanov.weatherlog.di

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import ru.kurbanov.weatherlog.data.DefaultObservationsRepository
import ru.kurbanov.weatherlog.data.FileObservationsCache
import ru.kurbanov.weatherlog.data.ObservationsBackend
import ru.kurbanov.weatherlog.data.ObservationsCache
import ru.kurbanov.weatherlog.data.ObservationsRepository
import ru.kurbanov.weatherlog.data.StubObservationsBackend
import ru.kurbanov.weatherlog.data.weather.AndroidLocationProvider
import ru.kurbanov.weatherlog.data.weather.LocationProvider
import ru.kurbanov.weatherlog.data.weather.WeatherService
import ru.kurbanov.weatherlog.data.weather.YandexWeatherService
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.list.ObservationsViewModel
import java.io.File
import kotlin.random.Random

/**
 * Контейнер зависимостей: единственное место, которое создаёт хранилище, кэш, сеть,
 * репозиторий и фабрику ViewModel и связывает их. Ни один компонент не создаёт свои
 * зависимости сам и не имеет конструкторов с параметрами по умолчанию вида
 * `= SomethingImpl()`.
 *
 * @param context контекст приложения: из него берутся `filesDir` и системная геолокация.
 */
class AppGraph(private val context: Context) {

    private val filesDir: File get() = context.filesDir

    private val storage: FileStorage by lazy {
        FileStorage(File(filesDir, "observations.json"))
    }

    private val cache: ObservationsCache by lazy {
        FileObservationsCache(storage, Dispatchers.IO)
    }

    // Заглушка: имитирует задержку сети и в ~30% случаев падает при отправке.
    private val backend: ObservationsBackend by lazy {
        StubObservationsBackend(delayMs = 700, shouldFail = { Random.nextInt(100) < 30 })
    }

    val repository: ObservationsRepository by lazy {
        DefaultObservationsRepository(cache, backend)
    }

    // Яндекс.Погода: город определяется Яндексом по IP или по координатам с устройства.
    val weatherService: WeatherService by lazy {
        YandexWeatherService(Dispatchers.IO)
    }

    val locationProvider: LocationProvider by lazy {
        AndroidLocationProvider(context, Dispatchers.IO)
    }

    val viewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer { ObservationsViewModel(repository, weatherService, locationProvider) }
    }
}
