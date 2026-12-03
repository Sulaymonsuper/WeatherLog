package ru.kurbanov.weatherlog

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import org.slf4j.LoggerFactory
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import ru.kurbanov.weatherlog.ui.edit.EditObservationScreen
import ru.kurbanov.weatherlog.ui.theme.WeatherLogTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val log = LoggerFactory.getLogger(MainActivity::class.java)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Заставка описана темой Theme.WeatherLog.Starting; вызов — до super.onCreate.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        log.info("onCreate")

        // Пока нет навигации и ViewModel (ДЗ 04–05), экран редактирования открывается
        // прямо отсюда: берём первое сохранённое наблюдение или создаём новое.
        // Файл читается в главном потоке — это известное ограничение до модуля про корутины.
        val storage = FileStorage(File(filesDir, "observations.json"))
        storage.load()
        val observation = storage.items.firstOrNull()
            ?: WeatherObservation(text = "", intensity = Intensity.NORMAL)

        setContent {
            WeatherLogTheme {
                EditObservationScreen(
                    observation = observation,
                    onSave = { edited ->
                        storage.add(edited)
                        val saved = storage.save()
                        log.info("onSave: uid={}, saved={}", edited.uid, saved)
                        Toast.makeText(
                            this,
                            if (saved) "Сохранено" else "Не удалось сохранить",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    onClose = { finish() },
                )
            }
        }
    }
}
