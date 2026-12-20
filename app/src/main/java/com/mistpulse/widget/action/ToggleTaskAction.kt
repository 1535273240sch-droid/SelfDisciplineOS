package com.mistpulse.widget.action

import android.content.Context
import android.os.Trace
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import com.mistpulse.mistApp

class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[taskKey] ?: return
        // Async sections span the IO and main-thread work without recording task names.
        val cookie = System.identityHashCode(this)
        val trace = Trace.isEnabled()
        if (trace) Trace.beginAsyncSection("MistPulse.toggleAndPublish", cookie)
        try {
            context.mistApp.repository.toggle(id)
        } finally {
            if (trace) Trace.endAsyncSection("MistPulse.toggleAndPublish", cookie)
        }
    }

    companion object {
        private val taskKey = ActionParameters.Key<Long>("daily-task-id")
        fun toggle(id: Long) = actionRunCallback<ToggleTaskAction>(actionParametersOf(taskKey to id))
    }
}
