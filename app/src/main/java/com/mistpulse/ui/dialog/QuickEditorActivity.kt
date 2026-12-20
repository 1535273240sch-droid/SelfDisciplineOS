package com.mistpulse.ui.dialog

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.doOnAttach
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistpulse.constraint.decodePackages
import com.mistpulse.domain.DailySchedule
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.domain.Phase
import com.mistpulse.domain.lockedAt
import com.mistpulse.mistApp
import com.mistpulse.ui.lockscreen.HardLockActivity
import com.mistpulse.ui.settings.SettingsScreen
import com.mistpulse.ui.theme.MistTheme
import com.mistpulse.widget.CompactWidgetReceiver
import com.mistpulse.widget.LargeWidgetReceiver
import com.mistpulse.widget.action.OpenEditorAction
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class QuickEditorActivity : ComponentActivity() {
    private var launchVersion by mutableIntStateOf(0)
    private var resumeVersion by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(.4f)
        setContent {
            val card by mistApp.cards.collectAsStateWithLifecycle()
            val today = card
            if (today != null) {
                MistTheme(today.settings.themeMode) {
                    key(today.date, launchVersion) {
                        EditorContent(today, intent, resumeVersion, ::finish)
                    }
                }
            } else {
                val failed by mistApp.loadFailed.collectAsStateWithLifecycle()
                var showProgress by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(300); showProgress = true }
                if (showProgress || failed) MistTheme("SYSTEM") {
                    DialogFrame(::finish) {
                        Text(if (failed) "暂时无法读取本机记录" else "正在读取今天的计划…", fontSize = 18.sp)
                        if (failed) {
                            Spacer(Modifier.height(12.dp))
                            Footnote("请检查设备的可用空间，然后重试。已有数据不会被自动清除。")
                            Spacer(Modifier.height(18.dp))
                            PrimaryButton("重新加载", onClick = mistApp::reload)
                        }
                    }
                }
            }
        }
        // PhoneWindow forwards background blur directly to its DecorView. It may still
        // be null before setContent on a cold launch, even when the SDK supports blur.
        window.decorView.doOnAttach { applyWindowBlur() }
    }

    private fun applyWindowBlur() {
        try {
            if (!windowManager.isCrossWindowBlurEnabled) return
            window.setBackgroundBlurRadius(70)
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = 36 }
            window.setDimAmount(.22f)
        } catch (error: RuntimeException) {
            // Some vendor window managers advertise blur but reject it on translucent windows.
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.setDimAmount(.4f)
            Log.w("MistPulse", "Using a dimmed backdrop because window blur is unavailable", error)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchVersion++
    }

    override fun onResume() {
        super.onResume()
        resumeVersion++
        mistApp.prompt.screenResumed()
        mistApp.scope.launch { mistApp.reconcile() }
    }

    override fun onPause() {
        mistApp.prompt.screenPaused()
        super.onPause()
    }
}

private enum class Page { DASHBOARD, TASK, GOALS, GOAL, WIDGETS, SETTINGS }

@Composable
private fun EditorContent(state: DaySnapshot, intent: Intent, resumeVersion: Int, close: () -> Unit) {
    val context = LocalContext.current
    val app = context.mistApp
    val scope = rememberCoroutineScope()
    val initial = when (intent.data?.authority) {
        OpenEditorAction.TASK -> Page.TASK
        OpenEditorAction.GOALS -> Page.GOALS
        OpenEditorAction.SETTINGS -> Page.SETTINGS
        else -> Page.DASHBOARD
    }
    var page by rememberSaveable { mutableStateOf(initial) }
    var slot by rememberSaveable { mutableIntStateOf(intent.data?.lastPathSegment?.toIntOrNull()?.coerceIn(0, 2) ?: 0) }
    var goalId by rememberSaveable { mutableLongStateOf(0L) }
    var goalParent by rememberSaveable { mutableStateOf(Page.DASHBOARD) }

    val time by produceState(ZonedDateTime.now(), resumeVersion, state.settings, state.completed) {
        val schedule = DailySchedule(state.settings)
        while (true) {
            val current = ZonedDateTime.now()
            value = current
            if (current.toLocalDate() != state.date) app.scope.launch { app.reconcile() }
            val warning = schedule.phase(current.toLocalTime(), state) == Phase.PRESLEEP_WARNING
            val tick = if (warning) 1000L else 30_000L
            delay(tick - System.currentTimeMillis() % tick)
        }
    }
    val hasWidgets = remember(resumeVersion) {
        val manager = AppWidgetManager.getInstance(context)
        listOf(LargeWidgetReceiver::class.java, CompactWidgetReceiver::class.java).any {
            manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty()
        }
    }
    val back: () -> Unit = {
        when {
            page == initial || page == Page.DASHBOARD -> close()
            page == Page.GOAL -> page = goalParent
            else -> page = Page.DASHBOARD
        }
    }
    val goLock: () -> Unit = {
        context.startActivity(HardLockActivity.intent(context))
        close()
    }
    val locked = state.settings.lockedAt(time)
    val review = state.needsReview && page != Page.SETTINGS
    BackHandler { if (review) close() else back() }

    when {
        review -> MidnightReviewDialog(
            state, close, if (locked) goLock else null,
            // A failed system restore should not require completing a review first.
            manage = if (!locked && state.settings.appliedPackagesJson.decodePackages().isNotEmpty()) {
                { page = Page.SETTINGS }
            } else null,
        ) {
            if (locked) goLock() else page = Page.DASHBOARD
        }
        locked && page != Page.SETTINGS -> LaunchedEffect(Unit) { goLock() }
        else -> key(page) {
            when (page) {
                Page.DASHBOARD -> Dashboard(
                    state, time, hasWidgets, close, settings = { page = Page.SETTINGS },
                    widgets = { page = Page.WIDGETS }, goals = { page = Page.GOALS },
                    editGoal = { goalId = it; goalParent = Page.DASHBOARD; page = Page.GOAL },
                    editTask = { slot = it; page = Page.TASK },
                    toggle = { id ->
                        scope.launch {
                            runCatching { app.repository.toggle(id) }.onFailure {
                                Toast.makeText(context, "暂时无法更新，请重试", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                )
                Page.GOALS -> GoalList(state, back) {
                    goalId = it
                    goalParent = Page.GOALS
                    page = Page.GOAL
                }
                Page.GOAL -> GoalEditor(state, goalId, back) { back() }
                Page.TASK -> NewTaskAuroraSheet(state, slot, back, back)
                Page.WIDGETS -> WidgetChooser(state, back)
                Page.SETTINGS -> SettingsScreen(state.settings, resumeVersion, back)
            }
        }
    }
}
