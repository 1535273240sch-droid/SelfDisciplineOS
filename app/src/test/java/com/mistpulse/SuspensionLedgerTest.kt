package com.mistpulse

import com.mistpulse.domain.reconcileSuspensions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Exercise failure and ownership paths with a deterministic in-memory package manager. */
class SuspensionLedgerTest {
    @Test fun neverAdoptPausedPackagesAndReleaseOnlyTheOwnedSet() = runBlocking {
        var recorded = emptySet<String>()
        val paused = mutableSetOf("already.paused")
        val timeline = mutableListOf<String>()
        suspend fun reconcile(target: Set<String>) = reconcileSuspensions(
            recorded, target, { if (it == "missing.app") null else it in paused },
            { pkg, enable ->
                timeline += if (enable) "apply $pkg" else "release $pkg"
                if (enable) paused.add(pkg) else paused.remove(pkg)
            },
        ) {
            recorded = it
            timeline += "save " + it.joinToString()
        }
        reconcile(setOf("already.paused", "missing.app", "test.game"))
        assertEquals(setOf("test.game"), recorded)
        assertEquals(listOf("save test.game", "apply test.game"), timeline)
        reconcile(setOf("test.game"))
        assertEquals(2, timeline.size)
        reconcile(emptySet())
        assertTrue(recorded.isEmpty())
        assertEquals(setOf("already.paused"), paused)
        assertEquals(listOf("release test.game", "save "), timeline.takeLast(2))
    }

    @Test fun failedReleaseCanBeRetriedAndInterruptedApplyIsRecoverable() = runBlocking {
        var recorded = emptySet<String>()
        var suspended = false
        val result = runCatching {
            reconcileSuspensions(recorded, setOf("test.video"), { suspended }, { _, _ ->
                suspended = true
                error("interrupted")
            }) { recorded = it }
        }
        assertTrue(result.isFailure)
        assertEquals(setOf("test.video"), recorded)
        reconcileSuspensions(recorded, emptySet(), { suspended }, { _, _ -> Unit }) { recorded = it }
        assertEquals(setOf("test.video"), recorded)
        reconcileSuspensions(recorded, emptySet(), { suspended }, { _, value -> suspended = value }) { recorded = it }
        assertTrue(recorded.isEmpty())
        assertFalse(suspended)
    }

    @Test fun unsuccessfulPauseDoesNotLeaveAnOwnershipClaim() = runBlocking {
        var recorded = emptySet<String>()
        reconcileSuspensions(recorded, setOf("test.player"), { false }, { _, _ -> Unit }) { recorded = it }
        assertTrue(recorded.isEmpty())
    }
}
