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
abstract class AppDb : RoomDatabase() {
    abstract fun moduleDao(): ModuleDao
    abstract fun entryDao(): EntryDao
    abstract fun taskDao(): TaskDao
    abstract fun wakeDao(): WakeDao
    abstract fun morningDao(): MorningDao
    abstract fun tokenDao(): TokenDao
    abstract fun eventDao(): EventDao
    abstract fun vacationDao(): VacationDao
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
