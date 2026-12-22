package ru.kurbanov.weatherlog.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Проверка миграции на настоящей базе версии 1: создаём её по экспортированной схеме 1.json,
 * кладём данные, мигрируем и сверяем и данные, и итоговую схему со схемой версии 2.
 * Запускается как instrumented-тест (нужны эмулятор или устройство).
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    private fun insertV1(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        uid: String,
        position: Int,
        intensity: String,
        nextCheckAt: Long?,
    ) {
        db.execSQL(
            "INSERT INTO observations " +
                "(uid, position, text, intensity, color, is_verified, next_check_at, created_at, changed_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf(uid, position, "text $uid", intensity, -1, 1, nextCheckAt, 100L, 200L),
        )
    }

    @Test
    fun migrate1To2_convertsIntensityFromTextToNumberAndKeepsEverythingElse() {
        helper.createDatabase(dbName, 1).apply {
            insertV1(this, "a", 0, "MILD", null)
            insertV1(this, "b", 1, "NORMAL", 1_800_000_000L)
            insertV1(this, "c", 2, "EXTREME", null)
            insertV1(this, "d", 3, "something-unknown", null)
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 2, true, Migrations.MIGRATION_1_2)

        db.query("SELECT uid, position, intensity, is_verified, next_check_at, created_at, changed_at FROM observations ORDER BY position")
            .use { cursor ->
                val rows = buildList {
                    while (cursor.moveToNext()) {
                        add(
                            listOf(
                                cursor.getString(0),
                                cursor.getInt(1),
                                cursor.getInt(2),
                                cursor.getInt(3),
                                if (cursor.isNull(4)) null else cursor.getLong(4),
                                cursor.getLong(5),
                                cursor.getLong(6),
                            ),
                        )
                    }
                }
                assertEquals(
                    listOf(
                        listOf("a", 0, 0, 1, null, 100L, 200L),
                        listOf("b", 1, 1, 1, 1_800_000_000L, 100L, 200L),
                        listOf("c", 2, 2, 1, null, 100L, 200L),
                        listOf("d", 3, 1, 1, null, 100L, 200L), // неизвестное значение -> NORMAL
                    ),
                    rows,
                )
            }
    }

    @Test
    fun migrate1To2_worksOnEmptyDatabase() {
        helper.createDatabase(dbName, 1).close()

        val db = helper.runMigrationsAndValidate(dbName, 2, true, Migrations.MIGRATION_1_2)

        db.query("SELECT COUNT(*) FROM observations").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }
}
