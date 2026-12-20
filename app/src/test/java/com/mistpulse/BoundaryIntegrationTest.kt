package com.mistpulse

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import androidx.test.core.app.ApplicationProvider
import com.mistpulse.constraint.DisciplineNotifications
import com.mistpulse.constraint.ScheduleAlarmManager
import com.mistpulse.constraint.decodePackages
import com.mistpulse.constraint.encodePackages
import com.mistpulse.constraint.entertainmentApps
import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.data.local.entity.DailyTaskEntity
import com.mistpulse.domain.DaySnapshot
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BoundaryIntegrationTest {
    private val clock = ZonedDateTime.parse("2026-12-20T22:30:00+08:00[Asia/Shanghai]")
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun exactAndFallbackAlarmsReplaceTheSamePendingIntents() {
        val shadow = shadowOf(context.getSystemService(AlarmManager::class.java))
        val schedule = ScheduleAlarmManager(context)
        val config = AppSettingsEntity()
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        schedule.schedule(config, clock)
        assertEquals(3, shadow.scheduledAlarms.size)
        assertTrue(shadow.scheduledAlarms.all { it.isAllowWhileIdle && it.windowLengthMs != 0L })
        shadow.scheduledAlarms.forEach { alarm ->
            @Suppress("DEPRECATION") // Robolectric exposes the PendingIntent only via this field.
            val payload = shadowOf(requireNotNull(alarm.operation)).savedIntent
            val isWarning = alarm.triggerAtMs == clock.plusDays(1).toInstant().toEpochMilli()
            assertEquals(!isWarning, payload.getBooleanExtra(ScheduleAlarmManager.OFFER_PROMPT, false))
        }
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val expiry = clock.plusHours(1).toInstant().toEpochMilli()
        schedule.schedule(config.copy(emergencyUnlockUntil = expiry), clock)
        assertEquals(4, shadow.scheduledAlarms.size)
        assertTrue(shadow.scheduledAlarms.all { it.isAllowWhileIdle && it.windowLengthMs == 0L })
        assertTrue(shadow.scheduledAlarms.any { it.triggerAtMs == expiry })
        schedule.schedule(config, clock.plusDays(1))
        assertEquals(3, shadow.scheduledAlarms.size)
        assertTrue(shadow.scheduledAlarms.none { it.triggerAtMs == expiry })
    }

    @Test fun anOngoingWarningCancelsAtThreeAndReturnsOnUndo() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = DisciplineNotifications(context)
        notifier.createChannel()
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        manager.setNotificationsEnabled(true)
        val date = clock.toLocalDate()
        val tasks = (0..2).map {
            DailyTaskEntity(it + 1L, date.toString(), it, "测试 $it", null, isCompleted = true)
        }
        val pending = DaySnapshot(date, tasks = tasks.take(2))
        notifier.sync(pending, clock.minusSeconds(1))
        assertEquals(0, manager.allNotifications.size)
        notifier.sync(pending, clock)
        assertEquals(1, manager.allNotifications.size)
        assertNotEquals(0, manager.allNotifications.single().flags and Notification.FLAG_ONGOING_EVENT)
        notifier.sync(pending.copy(tasks = tasks), clock.plusMinutes(12))
        assertTrue(manager.allNotifications.isEmpty())
        notifier.sync(pending, clock.plusMinutes(15))
        assertEquals(1, manager.allNotifications.size)
        notifier.sync(DaySnapshot(date.plusDays(1)), clock.plusHours(2))
        assertTrue(manager.allNotifications.isEmpty())
    }

    @Test fun invalidPackageNamesAreNeverPassedToTheController() {
        val selected = setOf("org.example.my_game", "game.example.two")
        assertEquals(selected, selected.encodePackages().decodePackages())
        assertTrue("invalid json".decodePackages().isEmpty())
        assertTrue("""["", "has spaces", "no-dot", "org.demo\n", "org.demo;"]""".decodePackages().isEmpty())
    }

    @Test fun onlyThirdPartyEntertainmentWithNoEssentialRoleCanBeSelected() {
        val pm = shadowOf(context.packageManager)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        fun declare(name: String, category: Int, role: Intent? = null, system: Boolean = false) {
            val component = ComponentName(name, "$name.Start")
            val activity = pm.addActivityIfNotPresent(component)
            activity.exported = true
            activity.applicationInfo.apply {
                nonLocalizedLabel = name
                this.category = category
                if (system) flags = flags or ApplicationInfo.FLAG_SYSTEM
            }
            fun register(intent: Intent) {
                val filter = IntentFilter(requireNotNull(intent.action)).apply {
                    intent.categories?.forEach { addCategory(it) }
                    intent.scheme?.let { addDataScheme(it) }
                }
                pm.addIntentFilterForActivity(component, filter)
            }
            register(launcher)
            if (role != null) register(role)
        }
        declare("test.player", ApplicationInfo.CATEGORY_VIDEO)
        declare("test.game", ApplicationInfo.CATEGORY_GAME)
        declare("test.radio", ApplicationInfo.CATEGORY_AUDIO)
        declare("test.productivity", ApplicationInfo.CATEGORY_PRODUCTIVITY)
        declare(context.packageName, ApplicationInfo.CATEGORY_VIDEO)
        declare("test.system", ApplicationInfo.CATEGORY_AUDIO, system = true)
        // Even a third-party media app is protected if it also handles a core function.
        declare("test.alarm", ApplicationInfo.CATEGORY_AUDIO, Intent(AlarmClock.ACTION_SHOW_ALARMS))
        declare("test.telephone", ApplicationInfo.CATEGORY_AUDIO, Intent(Intent.ACTION_DIAL, Uri.parse("tel:")))
        declare("test.messages", ApplicationInfo.CATEGORY_VIDEO, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
        declare("test.home", ApplicationInfo.CATEGORY_GAME, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        assertEquals(listOf("test.game", "test.player", "test.radio"),
            context.entertainmentApps().map { it.packageName })
    }

    @Test fun mergedManifestIsOfflineAndHasBackupDisabled() {
        val info = context.packageManager.getPackageInfo(context.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        val permissions = info.requestedPermissions.orEmpty().toSet()
        assertFalse(Manifest.permission.INTERNET in permissions)
        assertTrue(Manifest.permission.SCHEDULE_EXACT_ALARM in permissions)
        assertTrue(Manifest.permission.RECEIVE_BOOT_COMPLETED in permissions)
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }
}
