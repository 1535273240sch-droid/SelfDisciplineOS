package com.mistpulse.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.mistpulse.data.local.entity.DailyRecordEntity
import com.mistpulse.data.local.entity.DailyTaskEntity
import com.mistpulse.data.local.entity.MonthlyGoalEntity
import com.mistpulse.domain.MAX_TARGET
import com.mistpulse.domain.MAX_WEIGHT
import com.mistpulse.domain.SLOTS
import com.mistpulse.domain.goalAccents
import com.mistpulse.domain.monthKey
import com.mistpulse.domain.planRollover
import java.time.LocalDate

@Dao
abstract class DisciplineDao {
    @Query("SELECT * FROM monthly_goals WHERE yearMonth = :month AND isArchived = 0 ORDER BY sortOrder")
    abstract suspend fun goals(month: String): List<MonthlyGoalEntity>

    @Query("SELECT * FROM daily_tasks WHERE dateKey = :day ORDER BY slotIndex")
    abstract suspend fun tasks(day: String): List<DailyTaskEntity>

    @Query("SELECT * FROM daily_records WHERE dateKey BETWEEN :first AND :last ORDER BY dateKey")
    abstract suspend fun records(first: String, last: String): List<DailyRecordEntity>

    @Query("SELECT * FROM daily_records WHERE dateKey = :day")
    abstract suspend fun record(day: String): DailyRecordEntity?

    @Query("SELECT * FROM daily_tasks WHERE id = :id")
    abstract suspend fun task(id: Long): DailyTaskEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun createDay(record: DailyRecordEntity)

    @Upsert
    protected abstract suspend fun putRecord(record: DailyRecordEntity)

    @Query("UPDATE monthly_goals SET isArchived = (yearMonth != :month) WHERE isArchived != (yearMonth != :month)")
    protected abstract suspend fun archiveExcept(month: String)

    @Transaction
    open suspend fun beginDay(day: LocalDate) {
        // Re-opening a day after a timezone change must not destroy its progress.
        archiveExcept(day.monthKey())
        if (record(day.toString()) == null) createDay(DailyRecordEntity(day.toString()))
    }

    @Insert
    protected abstract suspend fun insertGoal(goal: MonthlyGoalEntity): Long

    @Update
    protected abstract suspend fun updateGoal(goal: MonthlyGoalEntity)

    @Query("DELETE FROM monthly_goals WHERE id = :id AND yearMonth = :month")
    abstract suspend fun deleteGoal(id: Long, month: String): Int

    @Transaction
    open suspend fun saveGoal(
        day: LocalDate, id: Long, title: String, target: Int, accent: String,
    ): Long {
        val name = title.trim()
        require(name.isNotBlank() && name.length <= 14) { "主线名称需要 1 至 14 个字" }
        require(target in 1..MAX_TARGET && accent in goalAccents) { "请检查目标次数和颜色" }
        val month = day.monthKey()
        val current = goals(month)
        if (id != 0L) {
            val original = requireNotNull(current.find { it.id == id }) { "本月主线已变更，请重新打开" }
            updateGoal(original.copy(title = name, targetUnits = target, accentHex = accent))
            return id
        }
        val order = requireNotNull((0 until SLOTS).firstOrNull { index ->
            current.none { it.sortOrder == index }
        }) { "每月最多设置三条主线" }
        return insertGoal(MonthlyGoalEntity(
            yearMonth = month, title = name, targetUnits = target, accentHex = accent, sortOrder = order,
        ))
    }

    @Insert
    protected abstract suspend fun insertTask(task: DailyTaskEntity): Long

    @Update
    protected abstract suspend fun updateTask(task: DailyTaskEntity)

    @Query("DELETE FROM daily_tasks WHERE id = :id")
    protected abstract suspend fun removeTask(id: Long)

    @Query("UPDATE monthly_goals SET completedUnits = MAX(0, completedUnits + :delta) WHERE id = :goalId")
    protected abstract suspend fun adjustProgress(goalId: Long, delta: Int)

    @Query("SELECT COUNT(*) FROM daily_tasks WHERE dateKey = :day AND isCompleted = 1")
    protected abstract suspend fun completed(day: String): Int

    private suspend fun syncRecord(day: String) {
        val count = completed(day)
        val previous = record(day) ?: DailyRecordEntity(day)
        putRecord(previous.copy(completedCount = count, isPerfectDay = count == SLOTS))
    }

    private suspend fun account(task: DailyTaskEntity, direction: Int) {
        if (task.isCompleted && task.monthlyGoalId != null) {
            adjustProgress(task.monthlyGoalId, direction * task.contributionWeight)
        }
    }

    @Transaction
    open suspend fun saveTask(
        day: LocalDate, slot: Int, expectedId: Long, title: String, goalId: Long?, weight: Int,
    ): Long {
        val name = title.trim()
        require(slot in 0 until SLOTS) { "每天只有三个位置" }
        require(name.isNotBlank() && name.length <= 18) { "事项名称需要 1 至 18 个字" }
        require(weight in 1..MAX_WEIGHT) { "推进次数需要在 1 至 99 之间" }
        require(goalId == null || goals(day.monthKey()).any { it.id == goalId }) { "所选主线已失效" }
        val key = day.toString()
        val old = tasks(key).find { it.slotIndex == slot }
        require((old?.id ?: 0L) == expectedId) { "此位置已变更，请重新打开" }
        if (old == null) {
            val id = insertTask(DailyTaskEntity(
                dateKey = key, slotIndex = slot, title = name, monthlyGoalId = goalId,
                contributionWeight = weight,
            ))
            syncRecord(key)
            return id
        }
        // A completed task can change its weight or binding without being checked again.
        val edited = old.copy(title = name, monthlyGoalId = goalId, contributionWeight = weight)
        account(old, -1)
        updateTask(edited)
        account(edited, 1)
        return old.id
    }

    @Transaction
    open suspend fun deleteTask(day: LocalDate, id: Long) {
        val old = task(id) ?: return
        require(old.dateKey == day.toString()) { "只能删除今天的事项" }
        account(old, -1)
        removeTask(id)
        syncRecord(old.dateKey)
    }

    @Transaction
    open suspend fun toggleTaskAndSyncGoal(
        taskId: Long, day: LocalDate, nowMillis: Long,
    ): Boolean {
        val old = task(taskId) ?: return false
        // An old launcher PendingIntent must never mutate a day that has already closed.
        if (old.dateKey != day.toString()) return false
        val next = old.copy(isCompleted = !old.isCompleted, completedAt = nowMillis.takeUnless { old.isCompleted })
        updateTask(next)
        if (next.isCompleted) account(next, 1) else account(old, -1)
        syncRecord(old.dateKey)
        return next.isCompleted
    }

    @Transaction
    open suspend fun review(
        today: LocalDate, reason: String, choices: Map<Long, Boolean>, nowMillis: Long,
    ) {
        val yesterday = today.minusDays(1).toString()
        val summary = requireNotNull(record(yesterday)) { "没有待复盘记录" }
        if (summary.isPerfectDay || summary.reviewedAt != null) return
        require(reason.isNotBlank() && reason.length <= 100) { "请选择或填写未完成原因" }
        val unfinished = tasks(yesterday).filterNot { it.isCompleted }
        require(choices.keys == unfinished.map { it.id }.toSet()) { "请为每件事选择顺延或放弃" }
        val selected = unfinished.filter { choices[it.id] == true }
        val planned = planRollover(today, tasks(today.toString()), selected)
        planned.forEach { insertTask(it) }
        putRecord(summary.copy(
            unfinishedReason = reason.trim(), reviewedAt = nowMillis,
            rolledSlots = selected.fold(0) { mask, task -> mask or (1 shl task.slotIndex) },
        ))
        syncRecord(today.toString())
    }
}
