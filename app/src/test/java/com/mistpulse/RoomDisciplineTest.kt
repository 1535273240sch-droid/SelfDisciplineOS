package com.mistpulse

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mistpulse.data.local.AppDatabase
import com.mistpulse.data.local.dao.DisciplineDao
import com.mistpulse.data.repository.DisciplineRepository
import com.mistpulse.domain.goalAccents
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class RoomDisciplineTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: DisciplineDao
    private val day = LocalDate.parse("2026-12-31")
    private val next = day.plusDays(1)
    private val key = day.toString()
    private var now = day.atTime(12, 0).atZone(ZoneOffset.UTC)
    private lateinit var repo: DisciplineRepository

    @Before fun initialize() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().addCallback(AppDatabase.invariants).build()
        dao = db.discipline()
        repo = DisciplineRepository(db, clock = { now })
        repo.startDay()
    }

    @After fun finish() = db.close()

    private suspend fun goal(name: String = "阅读") = dao.saveGoal(day, 0, name, 20, goalAccents.first())
    private suspend fun task(slot: Int, goal: Long?, weight: Int = 1) =
        dao.saveTask(day, slot, 0, "事项 $slot", goal, weight)
    private suspend fun total() = dao.goals("2026-12").sumOf { it.completedUnits }

    private suspend fun invalid(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected a rejected transaction")
        } catch (_: IllegalArgumentException) {
            // Input validation takes place inside the transaction.
        }
    }

    @Test fun toggleUndoClampAndPerfectDayAreConsistent() = runBlocking {
        val id = goal()
        val tasks = listOf(task(0, id, 3), task(1, id, 2), task(2, null))
        tasks.forEach { assertTrue(repo.toggle(it)) }
        assertEquals(5, total())
        assertEquals(3, dao.record(key)?.completedCount)
        assertEquals(true, dao.record(key)?.isPerfectDay)
        assertNotNull(dao.task(tasks.first())?.completedAt)
        assertFalse(repo.toggle(tasks.first()))
        assertEquals(2, total())
        assertEquals(false, dao.record(key)?.isPerfectDay)
        assertNull(dao.task(tasks.first())?.completedAt)
        db.openHelper.writableDatabase.execSQL("UPDATE monthly_goals SET completedUnits=1")
        assertFalse(repo.toggle(tasks[1]))
        assertEquals(0, total())
    }

    @Test fun failedRecordUpdateRollsBackBothTaskAndGoal() = runBlocking {
        val id = task(0, goal(), 5)
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_summary BEFORE UPDATE ON daily_records
            BEGIN SELECT RAISE(ABORT, 'deliberate test failure'); END
        """.trimIndent())
        assertTrue(runCatching { repo.toggle(id) }.isFailure)
        assertFalse(dao.task(id)!!.isCompleted)
        assertEquals(0, total())
        assertEquals(0, dao.record(key)?.completedCount)
    }

    @Test fun threeSlotLimitIsEnforcedInDaoAndSql() = runBlocking {
        repeat(3) { goal("主线 $it") }
        invalid { goal("第四条") }
        repeat(3) { task(it, null) }
        invalid { task(3, null) }
        invalid { task(-1, null) }
        invalid { task(0, null) }
        invalid { task(1, null, 0) }
        assertThrows(SQLiteConstraintException::class.java) {
            db.openHelper.writableDatabase.execSQL("UPDATE daily_tasks SET slotIndex=3 WHERE slotIndex=2")
        }
        assertEquals(3, dao.tasks(key).size)
        assertEquals(3, dao.goals("2026-12").size)
    }

    @Test fun changeBindingOfCompletedItemAndDeleteSafely() = runBlocking {
        val first = goal()
        val second = goal("跑步")
        val item = task(0, first, 2)
        repo.toggle(item)
        repo.saveTask(day, 0, item, "夜跑", second, 4)
        assertEquals(listOf(0, 4), dao.goals("2026-12").map { it.completedUnits })
        repo.deleteTask(day, item)
        assertEquals(0, total())
        assertEquals(0, dao.record(key)?.completedCount)
        val new = task(0, first)
        repo.deleteGoal(day, first)
        assertNull(dao.task(new)?.monthlyGoalId)
        repo.toggle(new)
        assertEquals(0, total())
    }

    @Test fun concurrentTogglesDoNotLoseUpdates() = runBlocking {
        val id = task(0, goal(), 3)
        coroutineScope { (0..10).map { async(Dispatchers.Default) { repo.toggle(id) } }.awaitAll() }
        assertEquals(3, total())
        assertEquals(true, dao.task(id)?.isCompleted)
        assertEquals(1, dao.record(key)?.completedCount)
    }

    @Test fun reviewIsAtomicIdempotentAndDoesNotLeakAcrossMonths() = runBlocking {
        val goal = goal()
        val done = task(0, goal)
        val carry = task(1, goal)
        val drop = task(2, null)
        repo.toggle(done)
        now = now.plusDays(1)
        repo.startDay()
        assertTrue(repo.snapshot().needsReview)
        invalid { repo.saveTask(next, 0, 0, "先做", null, 1) }
        invalid { repo.review(next, "", emptyMap()) }
        invalid { repo.review(next, "时间不够", mapOf(carry to true)) }
        assertNull(dao.record(key)?.reviewedAt)
        assertTrue(dao.tasks(next.toString()).isEmpty())
        val choices = mapOf(carry to true, drop to false)
        repeat(2) { repo.review(next, "时间不够", choices) }
        val moved = repo.snapshot().tasks.single()
        assertFalse(repo.snapshot().needsReview)
        assertNull(moved.monthlyGoalId)
        assertEquals(1, moved.rolloverCount)
        assertEquals(1, moved.slotIndex)
        assertEquals("时间不够", dao.record(key)?.unfinishedReason)
        assertEquals(2, dao.record(key)?.rolledSlots)
        assertFalse(repo.toggle(done))
        assertTrue(dao.task(done)!!.isCompleted)
        assertTrue(dao.goals("2026-12").isEmpty())
        invalid { dao.saveTask(next, 0, 0, "旧主线", goal, 1) }
    }

    @Test fun noGoalContributionForBlankSlotsAndNoReviewOnPerfectDay() = runBlocking {
        val linked = goal()
        repeat(3) { index -> repo.toggle(task(index, if (index == 2) null else linked)) }
        assertTrue(repo.snapshot().isPerfect)
        assertEquals(2, total())
        now = now.plusDays(1)
        repo.startDay()
        val fresh = repo.snapshot()
        assertTrue(fresh.tasks.isEmpty())
        assertTrue(fresh.goals.isEmpty())
        assertFalse(fresh.needsReview)
        assertTrue(fresh.perfectOn(day))
        assertFalse(fresh.perfectOn(next))
    }

    @Test fun sameMonthRolloverKeepsWeightAndRejectsOverwritingOccupiedSlots() = runBlocking {
        val yesterday = day.minusDays(1)
        dao.beginDay(yesterday)
        val linked = goal()
        val pending = (0..2).map { dao.saveTask(yesterday, it, 0, "昨天 $it", linked, 4) }
        val current = task(1, null)
        invalid { dao.review(day, "精力不足", pending.associateWith { true }, 10L) }
        assertNull(dao.record(yesterday.toString())?.reviewedAt)
        assertEquals(current, dao.tasks(key).single().id)
        dao.review(day, "精力不足", pending.associateWith { it != pending[0] }, 11L)
        val today = dao.tasks(key)
        assertEquals(listOf(0, 1, 2), today.map { it.slotIndex })
        assertEquals(current, today[1].id)
        assertEquals("昨天 2", today[2].title)
        assertEquals(linked, today[0].monthlyGoalId)
        repo.toggle(today[0].id)
        assertEquals(4, total())
    }

    @Test fun activeFocusBlocksWritesExceptDuringTheTemporaryUnlock() = runBlocking {
        val item = task(0, goal(), 2)
        now = now.withHour(2)
        repo.configure { it.copy(focusEnabled = true, emergencyPinHash = "synthetic") }
        assertFalse(repo.toggle(item))
        invalid { repo.deleteTask(day, item) }
        repo.configure { it.copy(emergencyUnlockUntil = now.plusHours(1).toInstant().toEpochMilli()) }
        assertTrue(repo.toggle(item))
        assertEquals(2, total())
        now = now.plusHours(1)
        assertFalse(repo.toggle(item))
        assertTrue(dao.task(item)!!.isCompleted)
        assertEquals(2, total())
        now = now.withHour(8)
        assertFalse(repo.toggle(item))
        assertFalse(dao.task(item)!!.isCompleted)
        assertEquals(0, total())
    }

    @Test fun timezoneReturnReopensArchivedMonthWithoutLosingCredits() = runBlocking {
        val id = goal()
        val item = task(0, id)
        repo.toggle(item)
        now = now.plusDays(1)
        repo.startDay()
        assertTrue(repo.snapshot().goals.isEmpty())
        now = now.minusDays(1)
        repo.startDay()
        val snapshot = repo.snapshot()
        assertEquals(id, snapshot.goals.single().id)
        assertEquals(1, snapshot.goals.single().completedUnits)
        assertTrue(snapshot.tasks.single().isCompleted)
        assertEquals(1, snapshot.completed)
    }

    @Test fun saltedPinFlowRateLimitAndExpiry() = runBlocking {
        repo.setPin("", "123456")
        repo.configure { it.copy(focusEnabled = true) }
        repeat(5) { assertTrue(runCatching { repo.unlock("111111") }.isFailure) }
        assertTrue(runCatching { repo.unlock("123456") }.isFailure)
        now = now.plusMinutes(1)
        repo.unlock("123456")
        assertEquals(now.plusHours(1).toInstant().toEpochMilli(), repo.preferences().emergencyUnlockUntil)
    }
}
