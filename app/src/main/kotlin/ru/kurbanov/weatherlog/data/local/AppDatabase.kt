package ru.kurbanov.weatherlog.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * База приложения. Таблица, однажды созданная на телефоне пользователя, меняется только
 * миграцией: версию поднимаем вместе с [Migrations]. Схема экспортируется в app/schemas.
 */
@Database(
    entities = [ObservationEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun observationDao(): ObservationDao
}
