package com.hobbytrack.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Локальная БД — источник истины (FR-9.1). Миграции с первого дня, схема экспортируется в git
 * (room.schemaLocation настроен в app/build.gradle.kts).
 */
@Database(
    entities = [
        ModuleRow::class, EntryRow::class, TaskRow::class, TaskAttemptRow::class,
        ScheduleRow::class, WakeLogRow::class, AlarmActionRow::class, MorningDayRow::class,
        WeightRow::class, TokenBatchRow::class, TokenSpendRow::class, EventRow::class,
        VacationRow::class, SyncStateRow::class, SettingRow::class,
    ],
    version = 1,
    exportSchema = true,
)
@Suppress("TooManyFunctions")
abstract class AppDb : RoomDatabase() {
    // Дополнительные @Dao-интерфейсы расширяют набор запросов тех же таблиц (ExtraDaos.kt)
    abstract fun moduleDao(): ModuleDaoAccess
    abstract fun entryDao(): EntryDaoAccess
    abstract fun taskDao(): TaskDaoAccess
    abstract fun wakeDao(): WakeDaoAccess
    abstract fun morningDao(): MorningDao
    abstract fun tokenDao(): TokenDao
    abstract fun eventDao(): EventDaoAccess
    abstract fun vacationDao(): VacationDaoAccess
    abstract fun settingsDao(): SettingsDao

    companion object {
        @Volatile private var instance: AppDb? = null

        fun get(context: Context): AppDb =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context, AppDb::class.java, "hobbytrack.db")
                    .build()
                    .also { instance = it }
            }
    }
}
