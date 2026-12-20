package com.mistpulse.constraint

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mistpulse.mistApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class DailyBoundaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.mistApp
        app.scope.launch {
            try {
                withTimeout(8_000) {
                    val timedEvent = intent.action == ScheduleAlarmManager.BOUNDARY
                    app.reconcile(
                        prompt = timedEvent && intent.getBooleanExtra(ScheduleAlarmManager.OFFER_PROMPT, false),
                        // Time and zone changes can move midnight without changing the date or phase.
                        force = !timedEvent,
                    )
                }
            } catch (e: Exception) {
                Log.w("MistPulse", "Deferring boundary work", e)
                WorkManager.getInstance(app).enqueue(OneTimeWorkRequestBuilder<BoundaryWorker>().build())
            } finally {
                pending.finish()
            }
        }
    }
}

class BoundaryWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        applicationContext.mistApp.reconcile()
        Result.success()
    } catch (e: Exception) {
        Log.w("MistPulse", "Boundary reconciliation failed", e)
        Result.retry()
    }
}
