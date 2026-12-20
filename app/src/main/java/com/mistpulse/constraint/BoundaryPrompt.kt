package com.mistpulse.constraint

import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.domain.lockedAt
import com.mistpulse.ui.lockscreen.HardLockActivity
import com.mistpulse.ui.theme.colorsFor
import com.mistpulse.widget.action.OpenEditorAction
import java.time.ZonedDateTime

/** Short, dismissible prompt, only when the owner granted display-over-apps access. */
class BoundaryPrompt(private val context: Context) {
    private val overlayContext: Context? by lazy {
        runCatching {
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            display?.let { context.createWindowContext(it, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null) }
        }.getOrNull()
    }
    @Volatile private var current: View? = null
    val showing get() = current != null
    private var activeScreens = 0
    private val handler = Handler(Looper.getMainLooper())

    fun screenResumed() {
        activeScreens++
        dismiss()
    }

    fun screenPaused() {
        activeScreens = (activeScreens - 1).coerceAtLeast(0)
    }

    fun dismiss() {
        current?.let { view -> runCatching { view.context.getSystemService(WindowManager::class.java).removeView(view) } }
        current = null
        handler.removeCallbacksAndMessages(null)
    }

    fun present(state: DaySnapshot, now: ZonedDateTime) {
        dismiss()
        if (activeScreens != 0 || !Settings.canDrawOverlays(context) ||
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !context.getSystemService(PowerManager::class.java).isInteractive) return
        val locked = state.settings.lockedAt(now)
        if (!locked && !state.needsReview) return
        val open = if (state.needsReview) OpenEditorAction.intent(context, OpenEditorAction.REVIEW)
            else HardLockActivity.intent(context)
        // Android may decline a background launch without throwing. The short prompt stays
        // available until the screen actually resumes, and is never shown on the keyguard.
        if (state.settings.autoOpenAtBoundary) runCatching { context.startActivity(open) }
        val visual = overlayContext ?: return
        val windows = visual.getSystemService(WindowManager::class.java)
        val colors = visual.colorsFor(state.settings.themeMode)
        val scale = visual.resources.displayMetrics.density
        fun dp(value: Int) = (value * scale).toInt()
        val card = LinearLayout(visual).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(colors.start.toArgb(), colors.end.toArgb())).apply { cornerRadius = dp(24).toFloat() }
            elevation = dp(7).toFloat()
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        fun option(label: String, action: () -> Unit) = TextView(visual).apply {
            text = label
            setTextColor(colors.text.toArgb())
            textSize = 15f
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setOnClickListener { action() }
        }
        card.addView(option(if (state.needsReview) "MistPulse  ·  复盘昨日" else "MistPulse  ·  夜间专注") {
            runCatching { context.startActivity(open) }
            dismiss()
        })
        card.addView(option("关闭", ::dismiss))
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(48) }
        runCatching {
            windows.addView(card, params)
            current = card
            handler.postDelayed(::dismiss, 15_000)
        }
    }
}
