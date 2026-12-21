package ru.kurbanov.weatherlog

import android.app.Application
import android.provider.Settings
import ru.kurbanov.weatherlog.di.AppGraph

class WeatherLogApp : Application() {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // Идентификатор устройства для поля last_updated_by.
        val androidId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        graph = AppGraph(this, deviceId = "android-$androidId")
    }
}
