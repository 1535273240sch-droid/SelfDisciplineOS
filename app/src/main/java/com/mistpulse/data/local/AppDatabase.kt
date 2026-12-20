package com.mistpulse.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mistpulse.data.local.dao.DisciplineDao
import com.mistpulse.data.local.dao.SettingsDao
import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.data.local.entity.DailyRecordEntity
import com.mistpulse.data.local.entity.DailyTaskEntity
import com.mistpulse.data.local.entity.MonthlyGoalEntity

@Database(
    entities = [MonthlyGoalEntity::class, DailyTaskEntity::class, DailyRecordEntity::class, AppSettingsEntity::class],
    version = 1, exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun discipline(): DisciplineDao
    abstract fun settings(): SettingsDao

    companion object {
        // A unique index alone would still permit an accidental fourth slot numbered 3.
        val invariants = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                val checks = mapOf(
                    "daily_tasks" to "NEW.slotIndex NOT BETWEEN 0 AND 2 OR NEW.contributionWeight NOT BETWEEN 1 AND 99",
                    "monthly_goals" to "NEW.sortOrder NOT BETWEEN 0 AND 2 OR NEW.targetUnits < 1 OR NEW.completedUnits < 0",
                    "daily_records" to "NEW.completedCount NOT BETWEEN 0 AND 3 OR NEW.isPerfectDay != (NEW.completedCount = 3)",
                    "app_settings" to "NEW.id != 1",
                )
                checks.forEach { (table, invalid) ->
                    listOf("INSERT", "UPDATE").forEach { operation ->
                        db.execSQL("""
                            CREATE TRIGGER IF NOT EXISTS check_${table}_$operation BEFORE $operation ON $table
                            WHEN $invalid BEGIN SELECT RAISE(ABORT, 'invalid $table row'); END
                        """.trimIndent())
                    }
                }
            }
        }

        fun open(context: Context) =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "mist_pulse.db")
                .addCallback(invariants).build()
    }
}
