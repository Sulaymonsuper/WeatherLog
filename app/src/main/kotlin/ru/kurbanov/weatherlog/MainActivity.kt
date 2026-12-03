package ru.kurbanov.weatherlog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import org.slf4j.LoggerFactory
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.navigation.WeatherLogNavHost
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

        // Файл читается в главном потоке — известное ограничение до модуля про корутины.
        // Список держит ObservationsHolder (временное решение до ДЗ 05).
        val holder = ObservationsHolder(FileStorage(File(filesDir, "observations.json")))

        setContent {
            WeatherLogTheme {
                WeatherLogNavHost(holder = holder)
            }
        }
    }
}
