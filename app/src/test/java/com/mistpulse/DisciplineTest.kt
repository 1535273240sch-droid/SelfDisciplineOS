package com.mistpulse

import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.data.local.entity.DailyRecordEntity
import com.mistpulse.data.local.entity.DailyTaskEntity
import com.mistpulse.data.local.entity.MonthlyGoalEntity
import com.mistpulse.domain.DailySchedule
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.domain.Phase
import com.mistpulse.domain.PinCodec
import com.mistpulse.domain.displayPercent
import com.mistpulse.domain.lockedAt
import com.mistpulse.domain.planRollover
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DisciplineTest {
    @Test fun onlyFinishedGoalsCanDisplayOneHundredPercent() {
        assertEquals(0, 0f.displayPercent())
        assertEquals(67, (2f / 3).displayPercent())
        assertEquals(99, (9998f / 9999).displayPercent())
        assertEquals(100, 1.1f.displayPercent())
    }

    private val date = LocalDate.of(2026, 12, 20)
    private val tasks = (0..2).map { DailyTaskEntity(it + 1L, date.toString(), it, "任务 $it", 7) }
    private val active = DaySnapshot(date, tasks = tasks)
    private val schedule = DailySchedule(AppSettingsEntity())

    @Test fun phaseTransitionsAtLocalBoundaries() {
        fun phase(time: String, state: DaySnapshot = active) = schedule.phase(LocalTime.parse(time), state)
        assertEquals(Phase.NIGHT_LOCK_AND_REVIEW, phase("00:00"))
        assertEquals(Phase.NIGHT_LOCK_AND_REVIEW, phase("07:59:59"))
        assertEquals(Phase.MORNING_READY, phase("08:00", DaySnapshot(date)))
        assertEquals(Phase.ACTIVE_EXECUTION, phase("08:00"))
        assertEquals(Phase.ACTIVE_EXECUTION, phase("22:29:59"))
        assertEquals(Phase.PRESLEEP_WARNING, phase("22:30"))
        assertEquals(Phase.PRESLEEP_WARNING, phase("23:59:59"))
        val full = active.copy(tasks = tasks.map { it.copy(isCompleted = true) })
        assertEquals(Phase.ACTIVE_EXECUTION, phase("23:57", full))
        assertTrue(full.perfectOn(date))
        assertFalse(full.perfectOn(date.minusDays(1)))
    }

    @Test fun nightMayStartBeforeMidnightWithoutChangingCalendarSettlement() {
        val custom = DailySchedule(LocalTime.of(21, 0), LocalTime.of(23, 20), LocalTime.of(6, 30))
        assertTrue(custom.isNight(LocalTime.of(0, 1)))
        assertTrue(custom.isNight(LocalTime.of(23, 20)))
        assertFalse(custom.isNight(LocalTime.of(6, 30)))
        val now = date.atTime(23, 50).atZone(ZoneId.of("Asia/Shanghai"))
        assertEquals(date.plusDays(1).atStartOfDay(now.zone), custom.nextEvents(now).first())
        assertThrows(IllegalArgumentException::class.java) {
            DailySchedule(LocalTime.of(7, 59), LocalTime.MIDNIGHT, LocalTime.of(8, 0))
        }
    }

    @Test fun nextAlarmFollowsCivilTimeAcrossDaylightSaving() {
        val before = ZonedDateTime.parse("2026-03-08T00:00:00-05:00[America/New_York]")
        val next = schedule.nextOccurrence(LocalTime.MIDNIGHT, before)
        assertEquals(23 * 3600L, next.toEpochSecond() - before.toEpochSecond())
        assertEquals(3, schedule.nextEvents(before).size)
    }

    @Test fun emergencyExemptionExpiresAtExactlyOneHour() {
        val now = date.atTime(1, 0).atZone(ZoneId.of("Asia/Shanghai"))
        val enabled = AppSettingsEntity(focusEnabled = true, emergencyPinHash = "configured")
        assertFalse(AppSettingsEntity().lockedAt(now))
        assertTrue(enabled.lockedAt(now))
        val temp = enabled.copy(emergencyUnlockUntil = now.plusHours(1).toInstant().toEpochMilli())
        assertFalse(temp.lockedAt(now.plusMinutes(59)))
        assertTrue(temp.lockedAt(now.plusHours(1)))
        assertFalse(temp.lockedAt(now.plusHours(7)))
    }

    @Test fun rolloverKeepsAvailableSlotsAndUnbindsOnNewMonth() {
        val next = date.plusDays(1)
        val moved = planRollover(next, listOf(tasks[0].copy(dateKey = next.toString())), tasks.take(2))
        assertEquals(listOf(2, 1), moved.map { it.slotIndex })
        assertTrue(moved.all { it.id == 0L && it.monthlyGoalId == 7L && it.rolloverCount == 1 })
        val lastDay = LocalDate.of(2026, 12, 31)
        val january = planRollover(lastDay.plusDays(1), emptyList(), listOf(tasks[0].copy(dateKey = lastDay.toString())))
        assertNull(january.single().monthlyGoalId)
        assertThrows(IllegalArgumentException::class.java) {
            planRollover(next, listOf(tasks[0]), tasks)
        }
    }

    @Test fun noSyntheticReviewOnFirstInstallAndNoOverflowCreditBetweenGoals() {
        assertFalse(active.needsReview)
        val previous = DailyRecordEntity(date.minusDays(1).toString())
        assertTrue(active.copy(records = listOf(previous)).needsReview)
        assertFalse(active.copy(records = listOf(previous.copy(reviewedAt = 1))).needsReview)
        val goals = listOf(
            MonthlyGoalEntity(1, "2026-12", "阅读", 10, 18),
            MonthlyGoalEntity(2, "2026-12", "写作", 10, 0),
        )
        assertEquals(0.5f, active.copy(goals = goals).totalFraction)
        assertEquals(11, active.remainingDays)
        assertEquals("DEC", active.monthTag)
    }

    @Test fun pinIsSaltedAndValidated() {
        assertThrows(IllegalArgumentException::class.java) { PinCodec.encode("12345") }
        val encoded = PinCodec.encode("026015")
        assertNotEquals(encoded, PinCodec.encode("026015"))
        assertTrue(PinCodec.matches("026015", encoded))
        assertFalse(PinCodec.matches("026014", encoded))
        assertFalse(PinCodec.matches("026015", "corrupt"))
    }
}
