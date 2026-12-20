package com.mistpulse

import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.glance.appwidget.compose
import com.mistpulse.domain.goalAccents
import com.mistpulse.ui.dialog.QuickEditorActivity
import com.mistpulse.widget.MistPulseCompactWidget
import com.mistpulse.widget.MistPulseLargeWidget
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Test the real widget class and its broadcast PendingIntent, not just the composable layout. */
@RunWith(RobolectricTestRunner::class)
@Config(application = MistPulseApp::class, sdk = [35], qualifiers = "zh-rCN-w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetActionTest {
    @get:Rule val screen = createAndroidComposeRule<QuickEditorActivity>()

    private fun <T> runInApp(operation: suspend MistPulseApp.() -> T): T {
        val app = screen.activity.mistApp
        val result = app.scope.async { app.operation() }
        screen.waitUntil(90_000) {
            shadowOf(Looper.getMainLooper()).idle()
            result.isCompleted
        }
        return runBlocking { result.await() }
    }

    @Test fun tapLeftRingOnLargeAndUndoFromCompact() {
        val app = screen.activity.mistApp
        screen.waitUntil(90_000) { app.cards.value != null }
        val day = app.cards.value!!.date
        val task = "晨间阅读"
        runInApp {
            val goal = repository.saveGoal(day, 0, "读书", 8, goalAccents[0])
            repository.saveTask(day, 0, 0, task, goal, 2)
        }
        val large = MistPulseLargeWidget()
        val compact = MistPulseCompactWidget()
        listOf(large, compact, large).forEachIndexed { index, widget ->
            val before = index % 2
            val remote = runInApp {
                widget.compose(this, size = DpSize(332.dp, if (index == 1) 176.dp else 348.dp))
            }
            val parent = FrameLayout(app)
            val view = remote.apply(app, parent)
            parent.addView(view)
            val texts = parent.allViews.filterIsInstance<TextView>().map { it.text.toString() }.toList()
            assertTrue("$texts", "$before/3" in texts)
            // The compact warning header intentionally replaces the total with a countdown.
            if (index != 1 || "距零点" !in texts) assertTrue("$texts", "${25 * before}%" in texts)
            assertTrue("$texts", task in texts)
            if (index == 2) return@forEachIndexed
            val label = parent.allViews.first { it.contentDescription?.toString()?.endsWith(task) == true }
            val region = generateSequence(label) { it.parent as? View }.first { it.isClickable }
            assertTrue(region.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val after = 1 - before
            screen.waitUntil(45_000) {
                shadowOf(Looper.getMainLooper()).idle()
                app.cards.value?.completed == after
            }
            val next = app.cards.value!!
            assertEquals(2 * after, next.goals.single().completedUnits)
            assertEquals(after, next.records.single { it.dateKey == day.toString() }.completedCount)
        }
    }
}
