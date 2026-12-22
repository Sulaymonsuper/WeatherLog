package ru.kurbanov.weatherlog.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Представление наблюдения для хранения в базе — отдельный класс, не модель экранов.
 *
 * История схемы:
 *  - версия 1: [intensity] — TEXT, имя элемента enum ("MILD" / "NORMAL" / "EXTREME");
 *  - версия 2: [intensity] — INTEGER (0 / 1 / 2). Смена типа столбца требует кода миграции
 *    (см. [Migrations.MIGRATION_1_2]) — автомиграция здесь не справится.
 */
@Entity(tableName = "observations")
data class ObservationEntity(
    @PrimaryKey val uid: String, // тот же UUID, что служит id объекта на сервере
    /** Порядок в списке: Room не гарантирует порядок строк без явной сортировки. */
    val position: Int,
    val text: String,
    val intensity: Int,
    val color: Int,
    @ColumnInfo(name = "is_verified") val isVerified: Boolean,
    @ColumnInfo(name = "next_check_at") val nextCheckAt: Long?, // Unix-время, секунды
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "changed_at") val changedAt: Long,
)
