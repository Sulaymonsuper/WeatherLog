package ru.kurbanov.weatherlog

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import org.slf4j.LoggerFactory
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {

    private val log = LoggerFactory.getLogger(MainActivity::class.java)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Заставка описана темой Theme.WeatherLog.Starting; вызов — до super.onCreate.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        log.info("onCreate")

        val count = runStorageExperiment()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Hello Android\nНаблюдений в дневнике: $count")
                    }
                }
            }
        }
    }

    /**
     * Временное место для проверки: файл в context.filesDir, чтение и запись
     * в главном потоке (в модуле про многопоточность это переедет на корутины).
     */
    private fun runStorageExperiment(): Int {
        val storage = FileStorage(File(filesDir, "observations.json"))
        storage.load()

        if (storage.items.isEmpty()) {
            val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
            storage.add(
                WeatherObservation(
                    text = "Лёгкий дождь, +7°C, ветер 3 м/с",
                    intensity = Intensity.MILD,
                    color = Color.rgb(100, 181, 246),
                    nextCheckAt = now.plusSeconds(3600),
                ),
            )
            storage.add(
                WeatherObservation(
                    text = "Гроза, порывы ветра до 20 м/с",
                    intensity = Intensity.EXTREME,
                    color = Color.rgb(255, 138, 101),
                ),
            )
        } else {
            // Иммутабельность на практике: меняем не поле, а кладём copy() вместо старого.
            val first = storage.items.first()
            storage.add(first.copy(isVerified = !first.isVerified))
        }

        storage.save()
        storage.load()
        log.info("experiment finished, {} items in storage", storage.items.size)
        return storage.items.size
    }
}
