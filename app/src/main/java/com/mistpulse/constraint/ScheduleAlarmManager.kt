package com.mistpulse.constraint

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.domain.DailySchedule
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class ScheduleAlarmManager(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    fun hasExactAccess() = alarms.canScheduleExactAlarms()

    private fun pending(index: Int, offerPrompt: Boolean) = PendingIntent.getBroadcast(
        context, 6100 + index,
        Intent(context, DailyBoundaryReceiver::class.java).setAction(BOUNDARY)
            .putExtra(OFFER_PROMPT, offerPrompt),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun schedule(settings: AppSettingsEntity, now: ZonedDateTime) {
        // Never add 24 hours: tomorrow's local midnight may be 23 or 25 hours away.
        val schedule = DailySchedule(settings)
        val warning = schedule.nextOccurrence(schedule.warning, now).toInstant().toEpochMilli()
        val events = schedule.nextEvents(now)
            .map { it.toInstant().toEpochMilli() }.toMutableSet()
        if (settings.emergencyUnlockUntil > now.toInstant().toEpochMilli()) events += settings.emergencyUnlockUntil
        repeat(5) { index ->
            val instant = events.elementAtOrNull(index)
            // The presleep warning is a notification, never a request to open an activity.
            val intent = pending(index, instant != null && instant != warning)
            if (instant == null) {
                alarms.cancel(intent)
            } else {
                if (hasExactAccess()) {
                    try {
                        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, instant, intent)
                        return@repeat
                    } catch (_: SecurityException) {
                        // Access may be revoked between canScheduleExactAlarms() and this call.
                    }
                }
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, instant, intent)
            }
        }
    }

    fun installSafetyNet() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "boundary-reconciliation", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BoundaryWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    companion object {
        const val BOUNDARY = "com.mistpulse.action.RECONCILE"
        const val OFFER_PROMPT = "offerPrompt"
    }
}
