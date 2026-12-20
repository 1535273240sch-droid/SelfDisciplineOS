package com.mistpulse

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.res.Configuration
import android.os.Bundle
import android.os.Looper
import android.util.SizeF
import android.view.View
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.glance.appwidget.compose
import com.mistpulse.domain.goalAccents
import com.mistpulse.ui.dialog.QuickEditorActivity
import com.mistpulse.ui.theme.colorsFor
import com.mistpulse.widget.CompactWidgetReceiver
import com.mistpulse.widget.LargeWidgetReceiver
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
import org.robolectric.shadows.ShadowLog

/** Attach both providers to one AppWidgetManager and inspect what the publisher sent to the host. */
@RunWith(RobolectricTestRunner::class)
@Config(application = MistPulseApp::class, sdk = [35], qualifiers = "zh-rCN-w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetHostTest {
    @get:Rule val screen = createAndroidComposeRule<QuickEditorActivity>()
    private val app get() = screen.activity.mistApp
    private val manager by lazy { AppWidgetManager.getInstance(app) }

    private fun waitFor(condition: () -> Boolean) {
        screen.waitUntil(90_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
    }

    private fun bind(id: Int, receiver: Class<*>, height: Int) {
        val info = AppWidgetProviderInfo().apply {
            provider = ComponentName(app, receiver)
            minWidth = 500
            minHeight = height * 2
        }
        shadowOf(manager).addBoundWidget(id, info)
        manager.updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 332)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 332)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(332f, height.toFloat())))
        })
        assertArrayEquals(intArrayOf(id), manager.getAppWidgetIds(info.provider))
    }

    private fun text(id: Int) = shadowOf(manager).getViewFor(id)?.allViews
        ?.filterIsInstance<TextView>()?.map { it.text.toString() }?.toList().orEmpty()

    private fun tap(id: Int, title: String) {
        val view = requireNotNull(shadowOf(manager).getViewFor(id))
        val image = view.allViews.first { it.contentDescription?.toString()?.endsWith(title) == true }
        val button = generateSequence(image) { it.parent as? View }.first { it.isClickable }
        assertTrue(button.performClick())
    }

    @Test fun publishedFramesStayInSyncAfterTappingDifferentSlotsOnBothWidgets() {
        waitFor { app.cards.value != null }
        val day = requireNotNull(app.cards.value).date
        val host = app
        val seeded = host.scope.async {
            val repo = host.repository
            val goal = repo.saveGoal(day, 0L, "本月阅读", 10, goalAccents.first())
            repo.saveTask(day, 0, 0L, "读开头", goal, 1)
            repo.saveTask(day, 1, 0L, "写摘录", goal, 3)
            repo.saveTask(day, 2, 0L, "听录音", null, 1)
        }
        waitFor { seeded.isCompleted }
        runBlocking { seeded.await() }
        // The launcher has already composed both widgets by the time a user can tap a ring.
        // Resolve the test runtime's native graphics classes before timing the real publisher.
        val previews = host.scope.async {
            MistPulseLargeWidget().compose(host, size = DpSize(332.dp, 348.dp))
            MistPulseCompactWidget().compose(host, size = DpSize(332.dp, 176.dp))
        }
        waitFor { previews.isCompleted }
        runBlocking { previews.await() }
        bind(31, LargeWidgetReceiver::class.java, 348)
        bind(32, CompactWidgetReceiver::class.java, 176)
        val refresh = host.scope.async { host.reconcile(force = true) }
        waitFor { refresh.isCompleted }
        runBlocking { refresh.await() }
        if (text(31).isEmpty() || text(32).isEmpty()) {
            val causes = ShadowLog.getLogs().filter {
                it.tag == "MistPulse" || it.tag == "AppWidgetSession"
            }.joinToString("\n") { it.msg + " " + it.throwable?.stackTraceToString().orEmpty() }
            fail("Incomplete widget publication. Large=${text(31)} compact=${text(32)}\n$causes")
        }
        fun expect(count: Int, units: Int) {
            waitFor {
                "$count/3" in text(31) && "$count/3" in text(32) &&
                    "${units * 10}%" in text(31)
            }
            val state = requireNotNull(host.cards.value)
            assertEquals(units, state.goals.single().completedUnits)
            assertEquals(count, state.completed)
            assertEquals(count == 3, state.perfectOn(day))
        }
        expect(0, 0)
        tap(31, "写摘录")
        expect(1, 3)
        tap(32, "听录音")
        expect(2, 3)
        tap(32, "读开头")
        expect(3, 4)
        tap(31, "写摘录")
        expect(2, 1)
        // Exercise an OS-only change. Neither goal progress nor task state should change.
        val previous = Configuration(host.deviceConfiguration.value)
        val target = Configuration(previous).apply {
            val visible = uiMode and Configuration.UI_MODE_NIGHT_MASK
            val next = if (visible == Configuration.UI_MODE_NIGHT_YES)
                Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or next
        }
        fun applyDisplay(config: Configuration) {
            screen.runOnIdle { host.onConfigurationChanged(config) }
            val expected = config.colorsFor("SYSTEM").secondary.toArgb()
            waitFor {
                shadowOf(manager).getViewFor(31)?.allViews?.filterIsInstance<TextView>()?.any {
                    it.text.toString() == "10%" && it.currentTextColor == expected
                } == true
            }
            expect(2, 1)
        }
        applyDisplay(target)
        applyDisplay(previous)
    }
}
