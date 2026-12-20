package com.mistpulse.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "monthly_goals", indices = [Index(value = ["yearMonth", "sortOrder"], unique = true)])
data class MonthlyGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val yearMonth: String,
    val title: String,
    val targetUnits: Int,
    val completedUnits: Int = 0,
    val accentHex: String = "#7A63B8",
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "daily_tasks",
    foreignKeys = [ForeignKey(
        entity = MonthlyGoalEntity::class,
        parentColumns = ["id"], childColumns = ["monthlyGoalId"], onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index(value = ["dateKey", "slotIndex"], unique = true), Index("monthlyGoalId")],
)
data class DailyTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateKey: String,
    val slotIndex: Int,
    val title: String,
    val monthlyGoalId: Long?,
    val contributionWeight: Int = 1,
    val isCompleted: Boolean = false,
    val completedAt: Long? = null,
    val rolloverCount: Int = 0,
)

@Entity(tableName = "daily_records")
data class DailyRecordEntity(
    @PrimaryKey val dateKey: String,
    val completedCount: Int = 0,
    val isPerfectDay: Boolean = false,
    val unfinishedReason: String? = null,
    val reviewedAt: Long? = null,
    val rolledSlots: Int = 0,
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val themeMode: String = "SYSTEM",
    val preSleepWarningTime: String = "22:30",
    val nightLockStartTime: String = "00:00",
    val nightLockEndTime: String = "08:00",
    val enableRootHardLock: Boolean = true,
    val emergencyPinHash: String = "",
    val emergencyUnlockUntil: Long = 0L,
    val suspendedPackagesJson: String = "[]",
    // Selecting Root as a preference does not grant permission to limit apps.
    val focusEnabled: Boolean = false,
    val autoOpenAtBoundary: Boolean = false,
    val rootAuthorized: Boolean = false,
    val appliedPackagesJson: String = "[]",
    val failedAttempts: Int = 0,
    val retryAfter: Long = 0,
)
