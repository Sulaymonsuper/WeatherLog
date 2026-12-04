package ru.kurbanov.weatherlog

import android.app.Application
import ru.kurbanov.weatherlog.di.AppGraph

class WeatherLogApp : Application() {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(filesDir)
    }
}
