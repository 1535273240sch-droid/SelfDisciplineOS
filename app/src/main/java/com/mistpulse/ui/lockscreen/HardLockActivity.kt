package com.mistpulse.ui.lockscreen

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.domain.DailySchedule
import com.mistpulse.domain.lockedAt
import com.mistpulse.mistApp
import com.mistpulse.ui.dialog.*
import com.mistpulse.ui.theme.MistTheme
import com.mistpulse.ui.theme.MistIcons
import com.mistpulse.ui.theme.mist
import com.mistpulse.widget.action.OpenEditorAction
import java.time.Duration
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** An immersive focus screen. It does not replace the Android keyguard or disable system navigation. */
class HardLockActivity : ComponentActivity() {
    companion object {
        fun intent(context: Context) = Intent(context, HardLockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    private var requestedPinning = false
    private val activityManager by lazy { getSystemService(ActivityManager::class.java) }
    private val pinnedHere get() = requestedPinning &&
        activityManager.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_PINNED

    // Only request ordinary, user-confirmed screen pinning. Never enter managed-device kiosk mode.
    private fun requestPinning() {
        if (activityManager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE ||
            getSystemService(DevicePolicyManager::class.java)?.isLockTaskPermitted(packageName) == true) {
            Toast.makeText(this, "设备策略不允许使用普通屏幕固定", Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            requestedPinning = true
            startLockTask()
        }.onFailure {
            requestedPinning = false
            Toast.makeText(this, "此设备暂不支持屏幕固定", Toast.LENGTH_LONG).show()
        }
    }

    private fun releasePinning() {
        if (pinnedHere) runCatching { stopLockTask() }
        if (!pinnedHere) requestedPinning = false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("requestedPinning", requestedPinning)
        super.onSaveInstanceState(outState)
    }

    override fun finish() {
        releasePinning()
        super.finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedPinning = savedInstanceState?.getBoolean("requestedPinning") == true
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            val card by mistApp.cards.collectAsStateWithLifecycle()
            val cfg = card?.settings ?: return@setContent
            val now by produceState(ZonedDateTime.now()) {
                while (true) {
                    value = ZonedDateTime.now()
                    delay(1000 - System.currentTimeMillis() % 1000)
                }
            }
            if (!cfg.lockedAt(now)) {
                LaunchedEffect(Unit) {
                    mistApp.scope.launch { mistApp.reconcile() }
                    finish()
                }
            } else MistTheme(cfg.themeMode) {
                NightScreen(
                    config = cfg, now = now, done = ::finish, pinned = pinnedHere,
                    pin = ::requestPinning, unpin = ::releasePinning,
                    unlock = { mistApp.repository.unlock(it) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        mistApp.prompt.screenResumed()
        mistApp.scope.launch { mistApp.reconcile() }
    }

    override fun onPause() {
        mistApp.prompt.screenPaused()
        super.onPause()
    }
}

@Composable
internal fun NightScreen(
    config: AppSettingsEntity, now: ZonedDateTime, done: () -> Unit,
    pinned: Boolean, pin: () -> Unit, unpin: () -> Unit, unlock: suspend (String) -> Unit,
) {
    val context = LocalContext.current
    val c = mist
    val schedule = DailySchedule(config)
    val end = schedule.nextOccurrence(schedule.end, now)
    val start = schedule.nextOccurrence(schedule.start, now).minusDays(1)
    val remaining = Duration.between(now, end).seconds.coerceAtLeast(0)
    val span = Duration.between(start, end).seconds.coerceAtLeast(1)
    val time = "%02d:%02d:%02d".format(Locale.ROOT, remaining / 3600, remaining / 60 % 60, remaining % 60)
    val form = rememberFormAction()
    var entering by remember { mutableStateOf(false) }
    var showPinningDialog by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf("") }
    val wait = ((config.retryAfter - now.toInstant().toEpochMilli() + 999) / 1000).coerceAtLeast(0L)
    fun launch(intent: Intent) {
        unpin()
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "未找到可用应用", Toast.LENGTH_SHORT).show()
        }
    }
    BackHandler(entering) { entering = false; digits = "" }
    if (showPinningDialog) Confirmation(
        "固定专注页？",
        "请按 Android 的提示确认。固定期间会限制切换应用，可点「取消固定」或用系统手势退出。打开闹钟、电话、短信前会先取消固定。",
        "继续", { showPinningDialog = false },
    ) {
        showPinningDialog = false
        pin()
    }

    Box(
        Modifier.fillMaxSize().background(c.gradient)
            .background(Brush.radialGradient(listOf(c.accentEnd.copy(alpha = .13f), androidx.compose.ui.graphics.Color.Transparent)))
            .safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("MistPulse", color = c.secondary, fontSize = 14.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(32.dp))
            if (!entering) {
                Box(Modifier.size(248.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val inset = 8.dp.toPx()
                        val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(c.stroke, size.minDimension / 2 - inset, style = stroke)
                        drawArc(
                            c.primaryBrush, -90f, 360 * (remaining.toFloat() / span).coerceIn(0f, 1f), false,
                            Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2), style = stroke,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(MistIcons.NightsStay, null, Modifier.size(30.dp), tint = c.accent)
                        Spacer(Modifier.height(13.dp))
                        Text(time, fontSize = 36.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(5.dp))
                        Text("${config.nightLockEndTime} 结束", color = c.secondary, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(26.dp))
                Text("夜间专注", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Footnote("闹钟与基本通信仍可使用")
                Spacer(Modifier.height(26.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    RoundAction(MistIcons.Alarm, "打开闹钟", { launch(Intent(AlarmClock.ACTION_SHOW_ALARMS)) })
                    RoundAction(Icons.Rounded.Call, "打开拨号", { launch(Intent(Intent.ACTION_DIAL)) })
                    RoundAction(MistIcons.Message, "打开短信", {
                        launch(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
                    })
                }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { if (pinned) unpin() else showPinningDialog = true }) {
                    Text(if (pinned) "取消固定" else "固定专注页", color = c.secondary)
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { entering = true }) { Text("紧急解锁") }
                    TextButton(onClick = { launch(OpenEditorAction.intent(context, OpenEditorAction.SETTINGS)) }) {
                        Text("管理专注", color = c.secondary)
                    }
                }
            } else {
                Text("紧急解锁", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Footnote("验证后临时解除限制 60 分钟，到期时按当前时段恢复。")
                Spacer(Modifier.height(20.dp))
                EditorInput(digits, "6 位紧急口令", 6, secret = true) { digits = it }
                if (wait > 0) Footnote("$wait 秒后可重试", error = true) else form.Message()
                Spacer(Modifier.height(16.dp))
                PrimaryButton("临时解锁 1 小时", !form.busy && digits.length == 6 && wait == 0L) {
                    val input = digits
                    digits = ""
                    form.run(done) { unlock(input) }
                }
                TextButton(onClick = { entering = false; digits = "" }) { Text("返回") }
            }
        }
    }
}
