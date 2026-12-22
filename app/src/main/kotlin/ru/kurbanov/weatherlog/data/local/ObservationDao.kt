package ru.kurbanov.weatherlog.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * DAO: suspend-методы для разовых запросов и Flow для наблюдаемого списка
 * (Room сам присылает новую версию после каждого изменения таблицы).
 */
@Dao
abstract class ObservationDao {

    @Query("SELECT * FROM observations ORDER BY position")
    abstract fun observeAll(): Flow<List<ObservationEntity>>

    @Query("SELECT * FROM observations ORDER BY position")
    abstract suspend fun getAll(): List<ObservationEntity>

    @Query("SELECT * FROM observations WHERE uid = :uid")
    abstract suspend fun get(uid: String): ObservationEntity?

    @Query("SELECT position FROM observations WHERE uid = :uid")
    abstract suspend fun getPosition(uid: String): Int?

    @Query("SELECT MAX(position) FROM observations")
    abstract suspend fun maxPosition(): Int?

    /** Сохранение дела: создаёт или обновляет строку. */
    @Upsert
    abstract suspend fun upsert(entity: ObservationEntity)

    /** Сохранение списка дел. */
    @Upsert
    abstract suspend fun upsertAll(entities: List<ObservationEntity>)

    /** Изменение конкретного дела; возвращает число обновлённых строк (0 — такого дела нет). */
    @Update
    abstract suspend fun update(entity: ObservationEntity): Int

    @Query("DELETE FROM observations WHERE uid = :uid")
    abstract suspend fun delete(uid: String)

    @Query("DELETE FROM observations")
    abstract suspend fun deleteAll()

    /** Полная замена содержимого одной транзакцией: подписчики Flow увидят только итог. */
    @Transaction
    open suspend fun replaceAll(entities: List<ObservationEntity>) {
        deleteAll()
        upsertAll(entities)
    }
}
