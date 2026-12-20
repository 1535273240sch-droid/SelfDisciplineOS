package com.mistpulse.widget.action

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.appwidget.action.actionStartActivity
import com.mistpulse.ui.dialog.QuickEditorActivity

/** A direct PendingIntent avoids the activity trampoline restriction on Android 12+. */
object OpenEditorAction {
    const val HOME = "home"
    const val GOALS = "goals"
    const val TASK = "task"
    const val REVIEW = "review"
    const val SETTINGS = "settings"

    fun intent(context: Context, page: String = HOME, slot: Int = -1) =
        Intent(context, QuickEditorActivity::class.java).apply {
            data = Uri.Builder().scheme("mistpulse").authority(page).appendPath(slot.toString()).build()
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

    fun open(context: Context, page: String = HOME, slot: Int = -1) = actionStartActivity(intent(context, page, slot))
}
