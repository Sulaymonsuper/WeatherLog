package ru.kurbanov.weatherlog.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.list.FileObservationsService
import ru.kurbanov.weatherlog.list.ObservationsService
import ru.kurbanov.weatherlog.list.ObservationsStore
import java.io.File

/**
 * Контейнер зависимостей: единственное место, которое создаёт хранилище, сервис и store
 * и связывает их друг с другом. Ни один компонент не создаёт свои зависимости сам и не
 * имеет конструкторов с параметрами по умолчанию вида `= SomethingImpl()`.
 *
 * @param filesDir постоянный каталог приложения (`context.filesDir`).
 */
class AppGraph(private val filesDir: File) {

    private val storage: FileStorage by lazy {
        FileStorage(File(filesDir, "observations.json"))
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val observationsService: ObservationsService by lazy {
        FileObservationsService(storage, Dispatchers.IO)
    }

    val observationsStore: ObservationsStore by lazy {
        ObservationsStore(observationsService, appScope)
    }
}
