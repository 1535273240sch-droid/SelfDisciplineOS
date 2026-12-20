package com.mistpulse

import android.appwidget.AppWidgetManager
import android.os.Looper
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.allViews
import com.mistpulse.data.local.AppDatabase
import com.mistpulse.domain.PinCodec
import com.mistpulse.ui.dialog.QuickEditorActivity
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowPhoneWindow
import org.robolectric.shadows.ShadowWindowManagerImpl

/** Exercise the installed activity, Compose navigation and a real on-disk Room database together. */
@RunWith(RobolectricTestRunner::class)
@Config(application = MistPulseApp::class, sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorFlowTest {
    @get:Rule val screen = createAndroidComposeRule<QuickEditorActivity>()

    @Implements(className = "android.view.WindowManagerImpl", isInAndroidSdk = false)
    class BlurCapableManager : ShadowWindowManagerImpl() {
        @Implementation protected fun isCrossWindowBlurEnabled() = true
    }

    @Implements(className = "com.android.internal.policy.PhoneWindow", isInAndroidSdk = false)
    class RejectingWindow : ShadowPhoneWindow() {
        var requestedRadius = 0
        var wasAttached = false

        @Implementation protected fun setBackgroundBlurRadius(radius: Int) {
            if (radius == 0) return
            requestedRadius = radius
            wasAttached = realWindow.peekDecorView()?.isAttachedToWindow == true
            throw UnsupportedOperationException("Simulated window refusing background blur")
        }
    }

    @Test
    @Config(sdk = [31, 35], shadows = [BlurCapableManager::class, RejectingWindow::class])
    fun coldLaunchWaitsForDecorAndStillAllowsEditingWhenBlurFails() {
        shown("设定第一条主线")
        screen.runOnIdle {
            val window = screen.activity.window
            val observed = Shadow.extract<RejectingWindow>(window)
            assertTrue("The blur effect was not exercised", observed.requestedRadius > 0)
            assertTrue("Blur requested before the window was attached", observed.wasAttached)
            assertEquals(0, window.attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            assertEquals(.4f, window.attributes.dimAmount, .001f)
        }
        press("设定第一条主线")
        shown("添加主线")
    }

    private fun capture(name: String) {
        val activity = screen.activity
        screen.runOnIdle { activity.renderScreen(name) }
    }

    private fun shown(text: String) {
        screen.waitUntil(90_000) { screen.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun press(text: String) {
        shown(text)
        screen.onNodeWithText(text).performScrollTo().performClick()
    }

    @Test fun realEditorCommitsWeightsRebindsAndReviewsYesterday() {
        val app = screen.activity.mistApp
        shown("设定第一条主线")
        val day = requireNotNull(app.cards.value).date
        press("设定第一条主线")
        screen.onNodeWithText("添加主线").assertIsNotEnabled()
        screen.onNodeWithContentDescription("例如，每天阅读").performTextInput("阅读与笔记")
        screen.onNodeWithContentDescription("烟蓝").performClick()
        screen.onNodeWithContentDescription("目标次数").performTextReplacement("20")
        capture("new-goal")
        press("添加主线")
        screen.waitUntil(90_000) { app.cards.value?.goals?.singleOrNull()?.title == "阅读与笔记" }
        shown("添加第一件事")
        val id = requireNotNull(app.cards.value).goals.single().id
        press("添加第一件事")
        screen.onNodeWithText("阅读与笔记").assertIsSelected()
        screen.onNodeWithContentDescription("增加推进次数").performClick()
        screen.onNodeWithContentDescription("今天要完成什么？").performTextInput("整理两篇读书笔记")
        capture("new-task")
        press("添加事项")
        shown("今日三件事")
        val task = requireNotNull(app.cards.value).tasks.single()
        assertEquals(id, task.monthlyGoalId)
        assertEquals(2, task.contributionWeight)
        screen.onNodeWithContentDescription("完成 整理两篇读书笔记").performClick()
        shown("1/3")
        assertEquals(2, app.cards.value!!.goals.single().completedUnits)
        press("整理两篇读书笔记")
        press("仅限今天")
        press("保存更改")
        shown("今日三件事")
        assertEquals(0, app.cards.value!!.goals.single().completedUnits)
        assertNull(app.cards.value!!.tasks.single().monthlyGoalId)
        assertEquals(1, app.cards.value!!.completed)
        screen.onNodeWithContentDescription("设置").performClick()
        press("深色")
        screen.waitUntil(90_000) { app.cards.value!!.settings.themeMode == "DARK" }
        capture("settings")
        screen.onNodeWithContentDescription("返回").performClick()
        shown("今日三件事")
        // Simulate an unfinished previous day without changing the system clock.
        val yesterday = day.minusDays(1)
        val db = AppDatabase.open(app)
        try {
            runBlocking {
                val dao = db.discipline()
                dao.beginDay(yesterday)
                dao.saveTask(yesterday, 0, 0, "复习昨日单词", null, 1)
                dao.saveTask(yesterday, 2, 0, "整理资料", null, 1)
                dao.beginDay(day)
            }
            val reload = app.scope.async { app.reconcile(force = true) }
            screen.waitUntil(90_000) {
                shadowOf(Looper.getMainLooper()).idle()
                reload.isCompleted
            }
            runBlocking { reload.await() }
            shown("昨日复盘")
            screen.onNodeWithText("完成复盘").assertIsNotEnabled()
            press("精力不足")
            screen.onAllNodesWithText("顺延")[0].performScrollTo().performClick()
            screen.onNodeWithText("完成复盘").assertIsNotEnabled()
            screen.onAllNodesWithText("放弃")[1].performScrollTo().performClick()
            capture("review")
            press("完成复盘")
            shown("今日三件事")
            val result = app.cards.value!!
            assertFalse(result.needsReview)
            assertEquals(2, result.tasks.size)
            assertEquals("整理两篇读书笔记", result.task(0)?.title)
            assertEquals("复习昨日单词", result.task(1)?.title)
            assertEquals(1, result.task(1)?.rolloverCount)
            assertNull(result.task(2))
            val saved = runBlocking { db.discipline().record(yesterday.toString()) }
            assertEquals("精力不足", saved?.unfinishedReason)
            assertEquals(1, saved?.rolledSlots)
        } finally {
            db.close()
        }
    }

    @Test fun recoveryIsAccessibleDuringReviewWithoutRequestingRoot() {
        val app = screen.activity.mistApp
        shown("设定第一条主线")
        val day = requireNotNull(app.cards.value).date
        val db = AppDatabase.open(app)
        try {
            runBlocking {
                db.discipline().beginDay(day.minusDays(1))
                db.discipline().beginDay(day)
                db.settings().change {
                    it.copy(rootAuthorized = false, appliedPackagesJson = """["org.example.media"]""")
                }
            }
            val ready = app.scope.async { app.reconcile(force = true) }
            screen.waitUntil(90_000) {
                shadowOf(Looper.getMainLooper()).idle()
                ready.isCompleted
            }
            runBlocking { ready.await() }
            shown("昨日复盘")
            press("管理待恢复的应用")
            shown("重新检测并恢复")
            assertFalse(app.cards.value!!.settings.rootAuthorized)
            screen.onNodeWithContentDescription("返回").performClick()
            shown("昨日复盘")
            assertTrue(app.cards.value!!.needsReview)
        } finally {
            db.close()
        }
    }

    @Test fun enablingFocusNeedsAConfirmedPrivatePinAndNeverRequestsRootImplicitly() {
        val app = screen.activity.mistApp
        shown("设定第一条主线")
        val start = requireNotNull(app.cards.value).settings
        assertFalse(start.focusEnabled)
        assertFalse(start.rootAuthorized)
        assertTrue(start.emergencyPinHash.isEmpty())
        screen.onNodeWithContentDescription("设置").performClick()
        press("开启夜间专注")
        screen.onNodeWithText("开启夜间专注？").assertExists()
        screen.onNodeWithText("取消").performClick()
        assertFalse(app.cards.value!!.settings.focusEnabled)
        press("开启夜间专注")
        screen.onNodeWithText("设置口令").performClick()
        shown("设置紧急口令")
        val secure = WindowManager.LayoutParams.FLAG_SECURE
        assertNotEquals(0, screen.activity.window.attributes.flags and secure)
        val sample = "014758"
        screen.onNodeWithContentDescription("输入 6 位数字").performTextInput(sample)
        val confirm = screen.onNodeWithContentDescription("再次输入")
        confirm.performTextInput("014759")
        screen.onNodeWithText("保存并开启专注").assertIsNotEnabled()
        screen.onNodeWithText("两次输入的口令不一致").assertExists()
        confirm.performTextReplacement(sample)
        press("保存并开启专注")
        screen.waitUntil(90_000) { app.cards.value!!.settings.focusEnabled }
        shown("开启夜间专注")
        val saved = app.cards.value!!.settings
        assertNotEquals(sample, saved.emergencyPinHash)
        assertTrue(PinCodec.matches(sample, saved.emergencyPinHash))
        assertEquals(0, screen.activity.window.attributes.flags and secure)
        assertFalse(saved.rootAuthorized)
        assertEquals("[]", saved.appliedPackagesJson)
        press("Root 检测与授权")
        screen.onNodeWithText("启用 Root 增强？").assertExists()
        screen.onNodeWithText("取消").performClick()
        assertFalse(app.cards.value!!.settings.rootAuthorized)
        press("开启夜间专注")
        screen.waitUntil(90_000) { !app.cards.value!!.settings.focusEnabled }
    }

    @Config(sdk = [31, 35])
    @Test fun widgetChooserRendersBothVariantsAndExplainsManualPinning() {
        val activity = screen.activity
        shown("设定第一条主线")
        shadowOf(AppWidgetManager.getInstance(activity)).setRequestPinAppWidgetSupported(false)
        press("添加到桌面")
        shown("桌面小组件")
        val decor = activity.window.decorView
        fun preview(large: Boolean) {
            screen.waitUntil(90_000) {
                shadowOf(Looper.getMainLooper()).idle()
                val texts = decor.allViews.filterIsInstance<TextView>().map { it.text.toString() }.toList()
                "0/3" in texts && ("添加本月主线" in texts) == large
            }
        }
        preview(true)
        screen.onNodeWithText("双层卡  4 × 4").assertIsSelected()
        press("执行卡  4 × 2")
        screen.onNodeWithText("执行卡  4 × 2").assertIsSelected()
        preview(false)
        press("知道了")
        shown("设定第一条主线")
    }
}
