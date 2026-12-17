package ru.kurbanov.weatherlog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import org.slf4j.LoggerFactory
import ru.kurbanov.weatherlog.navigation.WeatherLogNavHost
import ru.kurbanov.weatherlog.ui.theme.WeatherLogTheme

class MainActivity : ComponentActivity() {

    private val log = LoggerFactory.getLogger(MainActivity::class.java)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Заставка описана темой Theme.WeatherLog.Starting; вызов — до super.onCreate.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        log.info("onCreate")

        // Все зависимости собирает контейнер; activity ничего не создаёт сама.
        val graph = (application as WeatherLogApp).graph

        setContent {
            WeatherLogTheme {
                WeatherLogNavHost(viewModelFactory = graph.viewModelFactory)
            }
        }
    }
}
