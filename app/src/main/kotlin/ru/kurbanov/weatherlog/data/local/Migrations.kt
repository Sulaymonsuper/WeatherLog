package ru.kurbanov.weatherlog.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object Migrations {

    /**
     * 1 → 2: интенсивность из TEXT ("MILD" / "NORMAL" / "EXTREME") в INTEGER (0 / 1 / 2).
     *
     * SQLite не умеет менять тип столбца, поэтому таблица пересоздаётся: создаём новую,
     * переносим данные с преобразованием значений, удаляем старую и переименовываем новую.
     * Неизвестное значение превращается в 1 (NORMAL), как и при чтении в приложении.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE observations_new (
                    uid TEXT NOT NULL,
                    position INTEGER NOT NULL,
                    text TEXT NOT NULL,
                    intensity INTEGER NOT NULL,
                    color INTEGER NOT NULL,
                    is_verified INTEGER NOT NULL,
                    next_check_at INTEGER,
                    created_at INTEGER NOT NULL,
                    changed_at INTEGER NOT NULL,
                    PRIMARY KEY(uid)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO observations_new
                    (uid, position, text, intensity, color, is_verified, next_check_at, created_at, changed_at)
                SELECT
                    uid, position, text,
                    CASE intensity WHEN 'MILD' THEN 0 WHEN 'EXTREME' THEN 2 ELSE 1 END,
                    color, is_verified, next_check_at, created_at, changed_at
                FROM observations
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE observations")
            db.execSQL("ALTER TABLE observations_new RENAME TO observations")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
