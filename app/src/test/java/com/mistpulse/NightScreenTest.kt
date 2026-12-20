package com.mistpulse

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.ui.lockscreen.NightScreen
import com.mistpulse.ui.theme.MistTheme
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NightScreenTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    @Test fun pinningRequiresConfirmationAndEmergencyEntryChecksSixDigits() {
        val now = ZonedDateTime.parse("2026-12-20T01:45:00+08:00[Asia/Shanghai]")
        val settings = AppSettingsEntity(focusEnabled = true, emergencyPinHash = "synthetic")
        var pinned by mutableStateOf(false)
        var submitted = ""
        var done = false
        screen.setContent {
            MistTheme("DARK") {
                NightScreen(
                    settings, now, { done = true }, pinned,
                    pin = { pinned = true }, unpin = { pinned = false }, unlock = { submitted = it },
                )
            }
        }
        screen.onNodeWithText("06:15:00").assertIsDisplayed()
        screen.onNodeWithContentDescription("打开闹钟").assertIsDisplayed()
        screen.onNodeWithContentDescription("打开拨号").assertIsDisplayed()
        screen.onNodeWithContentDescription("打开短信").assertIsDisplayed()
        val activity = screen.activity
        screen.runOnIdle { activity.renderScreen("focus-night") }
        screen.onNodeWithText("固定专注页").performClick()
        screen.onNodeWithText("固定专注页？").assertExists()
        assertFalse(pinned)
        screen.onNodeWithText("取消").performClick()
        assertFalse(pinned)
        screen.onNodeWithText("固定专注页").performClick()
        screen.onNodeWithText("继续").performClick()
        screen.onNodeWithText("取消固定").performClick()
        assertFalse(pinned)
        screen.onNodeWithText("紧急解锁").performClick()
        val field = screen.onNodeWithContentDescription("6 位紧急口令")
        field.performTextInput("0123")
        screen.onNodeWithText("临时解锁 1 小时").assertIsNotEnabled()
        field.performTextInput("45")
        screen.onNodeWithText("临时解锁 1 小时").performClick()
        screen.waitUntil(10_000) { done }
        assertEquals("012345", submitted)
    }
}
