package com.mistpulse.domain

import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.data.local.entity.DailyRecordEntity
import com.mistpulse.data.local.entity.DailyTaskEntity
import com.mistpulse.data.local.entity.MonthlyGoalEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

const val SLOTS = 3
val goalAccents = listOf("#7A63B8", "#5F78A8", "#9A6CA6")
const val MAX_TARGET = 9999
const val MAX_WEIGHT = 99

data class DaySnapshot(
    val date: LocalDate,
    val goals: List<MonthlyGoalEntity> = emptyList(),
    val tasks: List<DailyTaskEntity> = emptyList(),
    val records: List<DailyRecordEntity> = emptyList(),
    val unfinished: List<DailyTaskEntity> = emptyList(),
    val settings: AppSettingsEntity = AppSettingsEntity(),
) {
    val completed get() = tasks.count { it.isCompleted }
    val isPerfect get() = completed == SLOTS
    val monthTag: String get() = date.format(monthFormat).uppercase(Locale.US)
    val remainingDays get() = date.lengthOfMonth() - date.dayOfMonth
    val yesterday get() = date.minusDays(1)
    val needsReview: Boolean get() = records.any {
        it.dateKey == yesterday.toString() && !it.isPerfectDay && it.reviewedAt == null
    }
    val totalFraction: Float get() {
        val target = goals.sumOf { it.targetUnits }
        return if (target == 0) 0f else goals.sumOf {
            it.completedUnits.coerceAtMost(it.targetUnits)
        }.toFloat() / target
    }

    fun task(slot: Int) = tasks.find { it.slotIndex == slot }
    fun perfectOn(day: LocalDate): Boolean =
        if (day == date) isPerfect else records.any { it.dateKey == day.toString() && it.isPerfectDay }

    companion object {
        private val monthFormat = DateTimeFormatter.ofPattern("MMM", Locale.US)
    }
}

val MonthlyGoalEntity.fraction get() = (completedUnits.toFloat() / targetUnits.coerceAtLeast(1)).coerceIn(0f, 1f)
fun Float.displayPercent() = if (this >= 1f) 100 else (this * 100).roundToInt().coerceIn(0, 99)
val MonthlyGoalEntity.percent get() = fraction.displayPercent()
val MonthlyGoalEntity.accentIndex get() = goalAccents.indexOf(accentHex).coerceAtLeast(0)

enum class Phase { MORNING_READY, ACTIVE_EXECUTION, PRESLEEP_WARNING, NIGHT_LOCK_AND_REVIEW }

data class DailySchedule(
    val warning: LocalTime,
    val start: LocalTime,
    val end: LocalTime,
) {
    constructor(settings: AppSettingsEntity) : this(
        LocalTime.parse(settings.preSleepWarningTime),
        LocalTime.parse(settings.nightLockStartTime),
        LocalTime.parse(settings.nightLockEndTime),
    )

    init {
        require(end < warning && (start < end || warning < start)) {
            "请将提醒设在起床之后、入睡之前"
        }
    }

    fun isNight(time: LocalTime): Boolean =
        if (start < end) time >= start && time < end else time >= start || time < end

    fun phase(time: LocalTime, snapshot: DaySnapshot): Phase = when {
        isNight(time) -> Phase.NIGHT_LOCK_AND_REVIEW
        time >= warning && !snapshot.isPerfect -> Phase.PRESLEEP_WARNING
        snapshot.tasks.isEmpty() || snapshot.needsReview -> Phase.MORNING_READY
        else -> Phase.ACTIVE_EXECUTION
    }

    fun nextOccurrence(time: LocalTime, now: ZonedDateTime): ZonedDateTime {
        val local = now.toLocalDate()
        val occurrence = local.atTime(time).atZone(now.zone)
        return if (occurrence > now) occurrence else local.plusDays(1).atTime(time).atZone(now.zone)
    }

    fun nextEvents(now: ZonedDateTime) = setOf(warning, start, end, LocalTime.MIDNIGHT)
        .map { nextOccurrence(it, now) }.sorted()
}

fun AppSettingsEntity.lockedAt(now: ZonedDateTime) =
    focusEnabled && emergencyPinHash.isNotEmpty() &&
        emergencyUnlockUntil <= now.toInstant().toEpochMilli() && DailySchedule(this).isNight(now.toLocalTime())

fun LocalDate.monthKey() = YearMonth.from(this).toString()

/** Preserve a slot where possible, and never overwrite a task already entered for today. */
fun planRollover(
    today: LocalDate,
    existing: List<DailyTaskEntity>,
    selected: List<DailyTaskEntity>,
): List<DailyTaskEntity> {
    val available = (0 until SLOTS).filter { i -> existing.none { it.slotIndex == i } }.toMutableList()
    require(selected.size <= available.size) { "今日空位不足，请减少顺延的事项" }
    val reserved = selected.map { it.slotIndex }.intersect(available.toSet())
    return selected.sortedBy { it.slotIndex }.map { previous ->
        require(!previous.isCompleted && previous.dateKey == today.minusDays(1).toString())
        val slot = previous.slotIndex.takeIf { it in available } ?: available.first { it !in reserved }
        available.remove(slot)
        previous.copy(
            id = 0, dateKey = today.toString(), slotIndex = slot,
            monthlyGoalId = previous.monthlyGoalId.takeIf { previous.dateKey.startsWith(today.monthKey()) },
            isCompleted = false, completedAt = null, rolloverCount = previous.rolloverCount + 1,
        )
    }
}
