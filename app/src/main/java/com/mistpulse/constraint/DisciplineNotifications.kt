package com.mistpulse.constraint

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.mistpulse.R
import com.mistpulse.domain.DailySchedule
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.domain.Phase
import com.mistpulse.domain.lockedAt
import com.mistpulse.ui.lockscreen.HardLockActivity
import com.mistpulse.widget.action.OpenEditorAction
import java.time.ZonedDateTime

class DisciplineNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val channel = "daily_discipline"
    private val warning = 20
    private val review = 21
    private val focus = 22

    fun createChannel() {
        manager.createNotificationChannel(NotificationChannel(channel, "每日提醒与复盘", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "睡前未完成提醒、昨日复盘和夜间专注状态"
            setShowBadge(false)
        })
    }

    fun enabled() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE

    fun sync(state: DaySnapshot, now: ZonedDateTime) {
        val phase = DailySchedule(state.settings).phase(now.toLocalTime(), state)
        val locked = state.settings.lockedAt(now)
        val warn = phase == Phase.PRESLEEP_WARNING
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli()
        if (!warn) manager.cancel(warning)
        if (!state.needsReview) manager.cancel(review)
        if (!locked) manager.cancel(focus)
        if (!enabled() || Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return

        if (warn) {
            val notification = notice(warning, OpenEditorAction.intent(context))
                .setContentTitle("今天还有 ${3 - state.completed} 件事未完成")
                .setContentText("轻点查看今日三件事，零点前完成打卡")
                .setOngoing(true).setWhen(midnight).setUsesChronometer(true).setChronometerCountDown(true)
                .setTimeoutAfter((midnight - now.toInstant().toEpochMilli()).coerceAtLeast(1))
                .build()
            manager.notify(warning, notification)
        }
        if (state.needsReview) {
            manager.notify(review, notice(review, OpenEditorAction.intent(context, OpenEditorAction.REVIEW))
                .setContentTitle("回顾昨天的三件事")
                .setContentText("记录原因，选择哪些事项顺延到今天")
                .setAutoCancel(true).build())
        }
        if (locked) {
            manager.notify(focus, notice(focus, Intent(context, HardLockActivity::class.java))
                .setContentTitle("夜间专注中 · ${state.settings.nightLockEndTime} 结束")
                .setContentText("轻点查看倒计时、紧急解锁或停止专注")
                .setOngoing(true).setSilent(true).build())
        }
    }

    private fun notice(id: Int, intent: Intent) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_pulse)
        .setColor(0xFF926AD0.toInt())
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ))
}
