package com.mistpulse

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.ui.dialog.Dashboard
import com.mistpulse.ui.theme.MistTheme
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardRenderTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()
    private val date = LocalDate.parse("2026-12-20")

    private fun capture(name: String) {
        val activity = screen.activity
        screen.runOnIdle { activity.renderScreen(name) }
    }

    @Test fun editorUsesThreeSlotsAndDisplaysNewCountInBothThemes() {
        var mode by mutableStateOf("LIGHT")
        screen.setContent {
            var state by remember { mutableStateOf(sampleDay(date, 2)) }
            Box(Modifier.fillMaxSize().background(Color(0xFF717384))) {
                MistTheme(mode) {
                    Dashboard(
                        state, date.atTime(14, 35).atZone(ZoneId.of("Asia/Shanghai")), true,
                        close = {}, settings = {}, widgets = {}, goals = {}, editGoal = {}, editTask = {},
                        toggle = { id ->
                            state = state.copy(tasks = state.tasks.map { t ->
                                if (t.id == id) t.copy(isCompleted = !t.isCompleted) else t
                            })
                        },
                    )
                }
            }
        }
        screen.onNodeWithText("2/3").assertIsDisplayed()
        capture("editor-light")
        screen.runOnIdle { mode = "DARK" }
        screen.onNodeWithText("精听一段英文播客").assertIsDisplayed()
        capture("editor-dark")
        screen.onNodeWithContentDescription("完成 精听一段英文播客").performClick()
        screen.onNodeWithText("3/3").assertIsDisplayed()
        screen.onNodeWithText("今日满格").assertIsDisplayed()
        screen.onNodeWithContentDescription("取消完成 精听一段英文播客").performClick()
        screen.onNodeWithText("2/3").assertIsDisplayed()
    }

    @Test fun emptyDashboardOffersConfigurationAndWidgetPinning() {
        var opened = ""
        screen.setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFF717384))) {
                MistTheme("LIGHT") {
                    Dashboard(
                        DaySnapshot(date), date.atTime(14, 35).atZone(ZoneId.of("Asia/Shanghai")), false,
                        close = {}, settings = {}, widgets = { opened = "widgets" }, goals = {},
                        editGoal = { opened = "goal$it" }, editTask = { opened = "task$it" }, toggle = {},
                    )
                }
            }
        }
        capture("first-launch")
        screen.onNodeWithText("设定第一条主线").performClick()
        assertEquals("goal0", opened)
        listOf("一", "二", "三").forEachIndexed { index, label ->
            screen.onNodeWithText("添加第${label}件事").performClick()
            assertEquals("task$index", opened)
        }
        screen.onNodeWithText("添加到桌面").performClick()
        assertEquals("widgets", opened)
    }
}
