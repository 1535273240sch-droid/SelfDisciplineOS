package com.mistpulse.data.repository

import androidx.room.withTransaction
import com.mistpulse.data.local.AppDatabase
import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.domain.PinCodec
import com.mistpulse.domain.lockedAt
import com.mistpulse.domain.monthKey
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Change { CONTENT, SETTINGS, UNLOCK }

class DisciplineRepository(
    private val db: AppDatabase,
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now() },
    private val onCommit: suspend (Change) -> Unit = {},
) {
    private val dao = db.discipline()
    private val settings = db.settings()
    private val pinCheck = Mutex()

    suspend fun startDay() = db.withTransaction {
        dao.beginDay(clock().toLocalDate())
        if (settings.read() == null) settings.change { it }
    }

    suspend fun preferences() = settings.read() ?: AppSettingsEntity()
    val preferenceFlow = settings.observe()

    /** Read the whole card in one SQLite snapshot. Independent Flows can mix old and new counts. */
    suspend fun snapshot(date: LocalDate = clock().toLocalDate()): DaySnapshot = db.withTransaction {
        val previous = date.minusDays(1).toString()
        val records = dao.records(date.minusDays(6).toString(), date.toString())
        DaySnapshot(
            date = date,
            goals = dao.goals(date.monthKey()),
            tasks = dao.tasks(date.toString()),
            records = records,
            unfinished = if (records.any { it.dateKey == previous && it.reviewedAt == null && !it.isPerfectDay })
                dao.tasks(previous).filterNot { it.isCompleted } else emptyList(),
            settings = preferences(),
        )
    }

    fun observe(date: LocalDate): Flow<DaySnapshot> =
        db.invalidationTracker.createFlow("monthly_goals", "daily_tasks", "daily_records", "app_settings")
            .map { snapshot(date) }.distinctUntilChanged()

    private suspend fun reviewPending(date: LocalDate): Boolean {
        val previous = dao.record(date.minusDays(1).toString()) ?: return false
        return !previous.isPerfectDay && previous.reviewedAt == null
    }

    private suspend fun <T> edit(day: LocalDate, block: suspend () -> T): T {
        val result = db.withTransaction {
            val now = clock()
            require(day == now.toLocalDate()) { "日期已更新，请重新打开" }
            require(!preferences().lockedAt(now)) { "夜间专注中，请先临时解锁" }
            require(!reviewPending(day)) { "请先完成昨日复盘" }
            block()
        }
        onCommit(Change.CONTENT)
        return result
    }

    suspend fun toggle(id: Long): Boolean {
        val checked = db.withTransaction {
            val now = clock()
            val day = now.toLocalDate()
            if (preferences().lockedAt(now) || reviewPending(day)) return@withTransaction false
            dao.toggleTaskAndSyncGoal(id, day, now.toInstant().toEpochMilli())
        }
        onCommit(Change.CONTENT)
        return checked
    }

    suspend fun saveGoal(day: LocalDate, id: Long, title: String, target: Int, color: String) = edit(day) {
        dao.saveGoal(day, id, title, target, color)
    }

    suspend fun deleteGoal(day: LocalDate, id: Long) = edit(day) {
        dao.deleteGoal(id, day.monthKey())
    }

    suspend fun saveTask(day: LocalDate, slot: Int, id: Long, title: String, goalId: Long?, weight: Int) = edit(day) {
        dao.saveTask(day, slot, id, title, goalId, weight)
    }

    suspend fun deleteTask(day: LocalDate, id: Long) = edit(day) { dao.deleteTask(day, id) }

    suspend fun review(day: LocalDate, reason: String, choices: Map<Long, Boolean>) {
        db.withTransaction {
            val now = clock()
            require(day == now.toLocalDate()) { "日期已更新，请重新打开" }
            dao.review(day, reason, choices, now.toInstant().toEpochMilli())
        }
        onCommit(Change.CONTENT)
    }

    suspend fun configure(edit: (AppSettingsEntity) -> AppSettingsEntity) {
        settings.change(edit)
        onCommit(Change.SETTINGS)
    }

    suspend fun setPin(current: String, newPin: String) = pinCheck.withLock {
        val old = preferences()
        if (old.emergencyPinHash.isNotEmpty()) verifyPin(current, old)
        val hash = withContext(Dispatchers.Default) { PinCodec.encode(newPin) }
        configure {
            require(it.emergencyPinHash == old.emergencyPinHash) { "口令已变更，请重试" }
            it.copy(emergencyPinHash = hash, failedAttempts = 0, retryAfter = 0)
        }
    }

    suspend fun unlock(pin: String) = pinCheck.withLock {
        val old = preferences()
        verifyPin(pin, old)
        settings.change {
            require(it.emergencyPinHash == old.emergencyPinHash) { "口令已变更，请重试" }
            it.copy(
                emergencyUnlockUntil = clock().toInstant().plusSeconds(3600).toEpochMilli(),
                failedAttempts = 0, retryAfter = 0,
            )
        }
        onCommit(Change.UNLOCK)
    }

    private suspend fun verifyPin(pin: String, old: AppSettingsEntity) {
        val now = clock().toInstant().toEpochMilli()
        require(now >= old.retryAfter) { "尝试次数过多，请稍后再试" }
        val match = withContext(Dispatchers.Default) { PinCodec.matches(pin, old.emergencyPinHash) }
        if (!match) {
            val result = settings.change {
                val attempts = it.failedAttempts + 1
                it.copy(
                    failedAttempts = if (attempts >= 5) 0 else attempts,
                    retryAfter = if (attempts >= 5) now + 60_000 else it.retryAfter,
                )
            }
            // Immediately refresh the retry countdown in the open focus screen.
            onCommit(Change.CONTENT)
            error(if (result.retryAfter > now) "请在 1 分钟后重试" else "口令错误，请重试")
        }
    }
}
