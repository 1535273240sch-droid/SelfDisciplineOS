package com.mistpulse.constraint

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import com.mistpulse.domain.lockedAt
import com.mistpulse.mistApp
import com.mistpulse.ui.lockscreen.HardLockActivity
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun Context.hasFocusService() = getSystemService(AccessibilityManager::class.java)
    .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
    .any { it.resolveInfo.serviceInfo.name == FocusAccessibilityService::class.java.name }

/**
 * Only window changes for opted-in packages are delivered. No node traversal, gestures,
 * key events, text retrieval, or interference with the system's own controls.
 */
class FocusAccessibilityService : AccessibilityService() {
    private var observation: Job? = null
    private var permitted = emptySet<String>()
    private var lastShown = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        observation?.cancel()
        observation = mistApp.scope.launch(Dispatchers.Main.immediate) {
            mistApp.repository.preferenceFlow.collectLatest { config ->
                val selected = config?.suspendedPackagesJson?.decodePackages().orEmpty()
                permitted = if (config?.focusEnabled == true && selected.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        selected.intersect(entertainmentApps().map { it.packageName }.toSet())
                    }
                } else emptySet()
                val info = serviceInfo ?: return@collectLatest
                info.packageNames = permitted.ifEmpty { setOf(packageName) }.toTypedArray()
                serviceInfo = info
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (event.packageName?.toString() !in permitted) return
        val settings = mistApp.cards.value?.settings ?: return
        if (!settings.lockedAt(ZonedDateTime.now())) return
        if (getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastShown < 1500L) return
        lastShown = now
        runCatching { startActivity(HardLockActivity.intent(this)) }
    }

    override fun onInterrupt() = Unit
    override fun onDestroy() {
        observation?.cancel()
        super.onDestroy()
    }
}
