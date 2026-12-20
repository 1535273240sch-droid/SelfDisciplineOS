package com.mistpulse

import android.os.Parcel
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.glance.appwidget.compose
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mistpulse.ui.dialog.QuickEditorActivity
import com.mistpulse.widget.MistPulseCompactWidget
import com.mistpulse.widget.MistPulseLargeWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run on a fresh test profile. A populated installation is never cleared or edited. */
@RunWith(AndroidJUnit4::class)
class InstalledFlowTest {
    @get:Rule val screen = createAndroidComposeRule<QuickEditorActivity>()

    // Launchers receive a parcelled copy, including bitmap references and PendingIntents.
    private fun deliveredCopy(views: RemoteViews): RemoteViews {
        val packet = Parcel.obtain()
        try {
            views.writeToParcel(packet, 0)
            android.util.Log.i("MistPulseTest", "Widget parcel ${packet.dataSize()} bytes")
            packet.setDataPosition(0)
            return RemoteViews.CREATOR.createFromParcel(packet)
        } finally {
            packet.recycle()
        }
    }

    @Test fun createBindAndToggleFromBothRealRemoteViews() {
        val app = screen.activity.mistApp
        screen.waitUntil(120_000) { app.cards.value != null }
        val initial = requireNotNull(app.cards.value)
        assumeTrue(initial.tasks.isEmpty() && initial.goals.isEmpty() && !initial.needsReview && !initial.settings.focusEnabled)
        val day = initial.date
        val goalName = "阅读测试"
        val taskName = "精读文章"
        var goalId: Long? = null
        var taskId: Long? = null
        fun shown(name: String) {
            screen.waitUntil(120_000) {
                screen.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()
            }
        }
        fun press(name: String) {
            shown(name)
            screen.onNodeWithText(name).performScrollTo().performClick()
        }
        try {
            press("设定第一条主线")
            screen.onNodeWithContentDescription("例如，每天阅读").performTextInput(goalName)
            press("添加主线")
            screen.waitUntil(120_000) { app.cards.value?.goals?.any { it.title == goalName } == true }
            goalId = app.cards.value!!.goals.single { it.title == goalName }.id
            press("添加第一件事")
            screen.onNodeWithContentDescription("今天要完成什么？").performTextInput(taskName)
            press("添加事项")
            screen.waitUntil(120_000) { app.cards.value?.tasks?.any { it.title == taskName } == true }
            val task = app.cards.value!!.tasks.single { it.title == taskName }
            taskId = task.id
            assertEquals(goalId, task.monthlyGoalId)
            shown("今日三件事")
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            listOf(MistPulseLargeWidget(), MistPulseCompactWidget()).forEachIndexed { i, widget ->
                val rv = runBlocking {
                    deliveredCopy(widget.compose(app, size = DpSize(320.dp, if (i == 0) 344.dp else 176.dp)))
                }
                val expected = if (i == 0) 1 else 0
                var click = 0L
                instrumentation.runOnMainSync {
                    val host = FrameLayout(screen.activity)
                    val tree = rv.apply(screen.activity, host)
                    host.addView(tree)
                    val views = host.allViews.toList()
                    val texts = views.filterIsInstance<TextView>().map { it.text.toString() }
                    assertTrue("$texts", "$i/3" in texts)
                    if (i == 0 || "距零点" !in texts) assertTrue("$texts", "${i * 5}%" in texts)
                    val label = views.first { it.contentDescription?.toString()?.endsWith(taskName) == true }
                    val target = generateSequence(label as View) { it.parent as? View }.first { it.isClickable }
                    click = SystemClock.elapsedRealtime()
                    assertTrue(target.performClick())
                }
                screen.waitUntil(120_000) { app.cards.value?.completed == expected }
                val result = app.cards.value!!
                assertEquals(expected, result.goals.single().completedUnits)
                assertEquals(expected, result.records.single { it.dateKey == day.toString() }.completedCount)
                android.util.Log.i("MistPulseTest", "Tap to committed state ${SystemClock.elapsedRealtime() - click} ms")
            }
            shown("0/3")
            screen.onNodeWithText("0/3").assertExists()
        } finally {
            runBlocking {
                taskId?.let { app.repository.deleteTask(day, it) }
                goalId?.let { app.repository.deleteGoal(day, it) }
            }
        }
    }
}
