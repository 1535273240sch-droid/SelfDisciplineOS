package com.mistpulse

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import com.mistpulse.constraint.BoundaryPrompt
import com.mistpulse.constraint.DisciplineNotifications
import com.mistpulse.constraint.RootLockController
import com.mistpulse.constraint.ScheduleAlarmManager
import com.mistpulse.data.local.AppDatabase
import com.mistpulse.data.repository.Change
import com.mistpulse.data.repository.DisciplineRepository
import com.mistpulse.domain.DailySchedule
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.domain.Phase
import com.mistpulse.domain.lockedAt
import com.mistpulse.widget.WidgetPublisher
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

val Context.mistApp get() = applicationContext as MistPulseApp

class MistPulseApp : Application() {
    private val database = lazy { AppDatabase.open(this) }
    private val db by database
    private val widgets by lazy { WidgetPublisher(this) }
    private val mutableCards = MutableStateFlow<DaySnapshot?>(null)
    // Glance does not run in an AndroidComposeView. Publish a new configuration copy
    // whenever Android mutates its shared instance, even when no database row changed.
    private val mutableConfiguration by lazy { MutableStateFlow(Configuration(resources.configuration)) }
    val deviceConfiguration by lazy { mutableConfiguration.asStateFlow() }
    private val startupIssue = MutableStateFlow(false)
    val loadFailed = startupIssue.asStateFlow()
    private val updates = Mutex()
    private var phase: Phase? = null
    private var previouslyLocked = false
    private var notificationsEnabled = false
    val cards = mutableCards.asStateFlow()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
        if (mutableCards.value == null) startupIssue.value = true
        Log.e("MistPulse", "Unable to reconcile application state", error)
    })
    val alarms by lazy { ScheduleAlarmManager(this) }
    val notices by lazy { DisciplineNotifications(this) }
    val prompt by lazy { BoundaryPrompt(this) }
    val root by lazy { RootLockController(this, db.settings()) }
    val repository by lazy {
        DisciplineRepository(db) { change ->
            // An editor can be closed immediately after the commit. Finish publishing in that case.
            withContext(NonCancellable + Dispatchers.IO) {
                reconcile(contentOnly = change == Change.CONTENT, force = true)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        runCatching { notices.createChannel() }.onFailure {
            Log.w("MistPulse", "Cannot create notification channel", it)
        }
        scope.launch {
            runCatching { alarms.installSafetyNet() }.onFailure {
                Log.w("MistPulse", "Background reconciliation unavailable", it)
            }
            reconcile()
        }
    }

    // Android reclaims the process on devices. Test hosts can terminate an Application in place.
    override fun onTerminate() {
        scope.cancel()
        if (database.isInitialized()) db.close()
        super.onTerminate()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        mutableConfiguration.value = Configuration(newConfig)
        scope.launch { reconcile(contentOnly = true, force = true) }
    }

    fun reload() {
        startupIssue.value = false
        scope.launch { reconcile(force = true) }
    }

    suspend fun reconcile(prompt: Boolean = false, contentOnly: Boolean = false, force: Boolean = false) {
        updates.withLock {
            val now = ZonedDateTime.now()
            val old = cards.value
            val boundary = old?.date != now.toLocalDate()
            if (boundary) repository.startDay()
            var next = repository.snapshot(now.toLocalDate())
            // Make local data usable immediately. A slow permission or shell check must not
            // leave the user looking at an empty, translucent window.
            mutableCards.value = next
            startupIssue.value = false
            if (boundary || !contentOnly) {
                val exact = runCatching {
                    alarms.schedule(next.settings, now)
                    alarms.hasExactAccess()
                }.getOrElse {
                    Log.w("MistPulse", "Alarm scheduling unavailable", it)
                    false
                }
                try {
                    if (next.settings.rootAuthorized) {
                        root.reconcile(now, exact)
                        next = next.copy(settings = repository.preferences())
                        mutableCards.value = next
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MistPulse", "Root unavailable, retaining recovery state", e)
                }
            }
            val nextPhase = DailySchedule(next.settings).phase(now.toLocalTime(), next)
            val locked = next.settings.lockedAt(now)
            val reminderChanged = boundary || nextPhase != phase || locked != previouslyLocked ||
                old?.needsReview != next.needsReview
            val refresh = force || old != next || reminderChanged || prompt
            val activeReminder = locked || next.needsReview || nextPhase == Phase.PRESLEEP_WARNING
            // Ordinary daytime taps do not need multiple notification-manager round trips.
            val canNotify = if (!contentOnly || reminderChanged || activeReminder) {
                runCatching { notices.enabled() }.getOrDefault(false)
            } else notificationsEnabled
            if (reminderChanged || notificationsEnabled != canNotify || activeReminder && refresh) {
                runCatching { notices.sync(next, now) }.onFailure {
                    Log.w("MistPulse", "Notification state unavailable", it)
                }
            }
            notificationsEnabled = canNotify
            phase = nextPhase
            previouslyLocked = locked
            val hasPrompt = locked || next.needsReview
            if (prompt && hasPrompt || !hasPrompt && this@MistPulseApp.prompt.showing) {
                withContext(Dispatchers.Main.immediate) {
                    if (hasPrompt) this@MistPulseApp.prompt.present(next, now) else this@MistPulseApp.prompt.dismiss()
                }
            }
            if (refresh) {
                try {
                    // Retry at the next reconciliation if a host rejected both update paths.
                    if (!widgets.refresh()) phase = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MistPulse", "Unable to publish status", e)
                    phase = null
                }
            }
        }
    }
}
