package ru.kurbanov.weatherlog

import android.app.Application
import android.provider.Settings
import androidx.room.Room
import ru.kurbanov.weatherlog.data.local.AppDatabase
import ru.kurbanov.weatherlog.data.local.Migrations
import ru.kurbanov.weatherlog.di.AppGraph

class WeatherLogApp : Application() {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // Идентификатор устройства для поля last_updated_by.
        val androidId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        // Миграции подключаем явно; fallbackToDestructiveMigration не используем:
        // при ошибке миграции лучше упасть, чем молча стереть данные пользователя.
        val database = Room.databaseBuilder(this, AppDatabase::class.java, "weatherlog.db")
            .addMigrations(*Migrations.ALL)
            .build()
        graph = AppGraph(this, deviceId = "android-$androidId", database = database)
    }
}
