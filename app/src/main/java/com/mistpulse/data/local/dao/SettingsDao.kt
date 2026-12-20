package com.mistpulse.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.domain.DailySchedule
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1")
    abstract suspend fun read(): AppSettingsEntity?

    @Query("SELECT * FROM app_settings WHERE id = 1")
    abstract fun observe(): Flow<AppSettingsEntity?>

    @Upsert
    protected abstract suspend fun write(row: AppSettingsEntity)

    @Transaction
    open suspend fun change(edit: (AppSettingsEntity) -> AppSettingsEntity): AppSettingsEntity {
        val previous = read()
        val next = edit(previous ?: AppSettingsEntity())
        require(next.id == 1 && next.themeMode in setOf("SYSTEM", "LIGHT", "DARK"))
        require(!next.focusEnabled || next.emergencyPinHash.isNotEmpty()) { "请先设置紧急口令" }
        DailySchedule(next)
        if (next != previous) write(next)
        return next
    }
}
