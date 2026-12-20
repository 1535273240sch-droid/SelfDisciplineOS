package com.mistpulse.ui.settings

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistpulse.constraint.*
import com.mistpulse.data.local.entity.AppSettingsEntity
import com.mistpulse.domain.DailySchedule
import com.mistpulse.domain.lockedAt
import com.mistpulse.mistApp
import com.mistpulse.ui.dialog.*
import com.mistpulse.ui.theme.mist
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Section { MAIN, SCHEDULE, PIN, APPS, ACCESS }
private enum class RootRequest { ENABLE, RESTORE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(settings: AppSettingsEntity, resumeVersion: Int, back: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.mistApp
    val repo = app.repository
    val form = rememberFormAction()
    var section by rememberSaveable { mutableStateOf(Section.MAIN) }
    var enabling by rememberSaveable { mutableStateOf(false) }
    var rootRequest by remember { mutableStateOf<RootRequest?>(null) }
    var focusConsent by remember { mutableStateOf(false) }
    val up: () -> Unit = { section = Section.MAIN; enabling = false }
    BackHandler(section != Section.MAIN, up)
    val exact = remember(resumeVersion) { app.alarms.hasExactAccess() }
    val overlay = remember(resumeVersion) { Settings.canDrawOverlays(ctx) }
    val service = remember(resumeVersion) { ctx.hasFocusService() }
    val notices = remember(resumeVersion) { app.notices.enabled() }
    val selected = settings.suspendedPackagesJson.decodePackages()
    val applied = settings.appliedPackagesJson.decodePackages()
    val root = settings.enableRootHardLock && settings.rootAuthorized && exact
    val now = ZonedDateTime.now()
    val pendingRestore = if (root && settings.lockedAt(now)) applied - selected else applied
    val level = when {
        !settings.focusEnabled -> "未开启"
        settings.emergencyUnlockUntil > now.toInstant().toEpochMilli() -> "临时解锁中"
        selected.isEmpty() -> "仅专注页"
        root && settings.lockedAt(now) && !applied.containsAll(selected) -> "部分应用未暂停"
        root -> "Root 增强"
        service && overlay -> "无障碍与悬浮提醒"
        service -> "无障碍提醒"
        overlay -> "仅悬浮提醒"
        else -> "仅专注页"
    }

    when (section) {
        Section.SCHEDULE -> ScheduleEditor(settings, up)
        Section.PIN -> PinEditor(settings, enabling, up)
        Section.APPS -> PackagePicker(settings, up)
        Section.ACCESS -> AccessSettings(notices, exact, overlay, service, settings.autoOpenAtBoundary, up)
        Section.MAIN -> DialogFrame(back) {
            SheetHeader("设置", back)
            Text("外观", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("SYSTEM" to "跟随系统", "LIGHT" to "浅色", "DARK" to "深色").forEach { (mode, label) ->
                    SelectChip(label, settings.themeMode == mode) { form.run { repo.configure { it.copy(themeMode = mode) } } }
                }
            }
            FieldTitle("日程与权限")
            GlassPane {
                Option("提醒与作息", "${settings.preSleepWarningTime} 提醒  ·  ${settings.nightLockStartTime} 至 ${settings.nightLockEndTime} 专注") {
                    section = Section.SCHEDULE
                }
                Option("系统权限", if (exact && notices) "定时提醒已就绪" else
                    listOfNotNull(if (!notices) "通知未开启" else null, if (!exact) "定时可能延迟" else null).joinToString("  ·  ")) {
                    section = Section.ACCESS
                }
            }
            FieldTitle("夜间专注  ·  $level")
            GlassPane {
                SwitchRow("开启夜间专注", settings.focusEnabled, !form.busy) { enable ->
                    if (enable) focusConsent = true else form.run {
                        repo.configure { it.copy(focusEnabled = false, emergencyUnlockUntil = 0) }
                    }
                }
                Option("紧急口令", if (settings.emergencyPinHash.isEmpty()) "未设置" else "已设置  ·  可临时解锁 1 小时") {
                    section = Section.PIN
                }
                Option("限制娱乐应用", if (selected.isEmpty()) "尚未选择" else "已选 ${selected.size} 个应用") {
                    section = Section.APPS
                }
                if (settings.rootAuthorized) {
                    SwitchRow("Root 增强", settings.enableRootHardLock, !form.busy) { enabled ->
                        form.run { repo.configure { it.copy(enableRootHardLock = enabled) } }
                    }
                } else {
                    Option("Root 检测与授权", "未授权时使用兼容模式") { rootRequest = RootRequest.ENABLE }
                }
                if (settings.emergencyUnlockUntil > now.toInstant().toEpochMilli()) {
                    Option("结束临时解锁", "现在恢复夜间专注") {
                        form.run { repo.configure { it.copy(emergencyUnlockUntil = 0) } }
                    }
                }
            }
            if (settings.rootAuthorized && !exact) {
                Footnote("精确闹钟未授权，暂停应用功能暂不启用。", Modifier.padding(top = 12.dp), error = true)
            }
            if (pendingRestore.isNotEmpty()) {
                Footnote("仍有 ${pendingRestore.size} 个应用等待恢复。请在卸载或撤销授权前完成恢复。", Modifier.padding(top = 12.dp), error = true)
                TextButton(onClick = { rootRequest = RootRequest.RESTORE }) { Text("重新检测并恢复") }
            }
            form.Message()
            Spacer(Modifier.height(15.dp))
            Footnote("数据仅保存在此设备。卸载前请先关闭夜间专注，确认所选应用已恢复。")
        }
    }
    if (focusConsent) Confirmation(
        "开启夜间专注？",
        "专注时段会显示休息页，并按授权限制你选中的娱乐应用。可用 6 位口令临时解锁，或在设置中停止专注。",
        if (settings.emergencyPinHash.isEmpty()) "设置口令" else "开启", { focusConsent = false },
    ) {
        focusConsent = false
        if (settings.emergencyPinHash.isEmpty()) {
            enabling = true
            section = Section.PIN
        } else form.run { repo.configure { it.copy(focusEnabled = true) } }
    }
    val restore = rootRequest == RootRequest.RESTORE
    if (rootRequest != null) Confirmation(
        if (restore) "恢复已暂停的应用？" else "启用 Root 增强？",
        if (restore) "将请求 Root 权限，关闭 Root 增强，并恢复本应用暂停的条目。不会新增任何暂停。"
        else "仅暂停你选中的第三方娱乐应用，专注结束或临时解锁时恢复。若你强行停止、卸载或撤销 Root，系统可能保留暂停状态。请在卸载或撤销授权前先关闭专注。",
        "检测并请求授权", { rootRequest = null },
    ) {
        rootRequest = null
        form.run {
            val granted = app.root.requestAuthorization()
            repo.configure { it.copy(rootAuthorized = granted, enableRootHardLock = granted && !restore) }
            require(granted) { "未获得 Root 权限，可使用兼容模式" }
        }
    }
}

@Composable
private fun Option(title: String, subtitle: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Footnote(subtitle)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = mist.secondary)
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { change(!checked) }
        .padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 15.sp)
        Switch(checked = checked, onCheckedChange = change, enabled = enabled)
    }
}

@Composable
private fun ScheduleEditor(cfg: AppSettingsEntity, back: () -> Unit) {
    val ctx = LocalContext.current
    val repo = ctx.mistApp.repository
    val form = rememberFormAction()
    var warning by rememberSaveable { mutableStateOf(cfg.preSleepWarningTime) }
    var start by rememberSaveable { mutableStateOf(cfg.nightLockStartTime) }
    var end by rememberSaveable { mutableStateOf(cfg.nightLockEndTime) }
    val valid = runCatching { DailySchedule(LocalTime.parse(warning), LocalTime.parse(start), LocalTime.parse(end)) }.isSuccess
    fun choose(value: String, write: (String) -> Unit) {
        val t = LocalTime.parse(value)
        TimePickerDialog(ctx, { _, hour, minute ->
            write(LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("HH:mm")))
        }, t.hour, t.minute, true).show()
    }
    DialogFrame(back) {
        SheetHeader("提醒与作息", back)
        GlassPane {
            Option("睡前提醒", warning) { choose(warning) { warning = it } }
            Option("夜间专注开始", start) { choose(start) { start = it } }
            Option("早晨解除", end) { choose(end) { end = it } }
        }
        Spacer(Modifier.height(14.dp))
        Footnote(if (valid) "每天零点结算昨日记录，作息时间按手机当前时区计算。" else
            "请将提醒设在起床之后、专注开始之前。", error = !valid)
        form.Message()
        Spacer(Modifier.height(20.dp))
        PrimaryButton("保存时间", valid && !form.busy) {
            form.run(back) {
                repo.configure { it.copy(preSleepWarningTime = warning, nightLockStartTime = start, nightLockEndTime = end) }
            }
        }
    }
}

@Composable
private fun PinEditor(cfg: AppSettingsEntity, enable: Boolean, back: () -> Unit) {
    val ctx = LocalContext.current
    val repo = ctx.mistApp.repository
    val form = rememberFormAction()
    var old by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val hasPin = cfg.emergencyPinHash.isNotEmpty()
    val valid = (!hasPin || old.length == 6) && first.length == 6 && first == second
    DisposableEffect(ctx) {
        val window = (ctx as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    DialogFrame(back) {
        SheetHeader(if (hasPin) "更改紧急口令" else "设置紧急口令", back)
        if (hasPin) {
            EditorInput(old, "当前 6 位口令", 6, secret = true) { old = it }
            Spacer(Modifier.height(10.dp))
        }
        EditorInput(first, "输入 6 位数字", 6, secret = true) { first = it }
        Spacer(Modifier.height(10.dp))
        EditorInput(second, "再次输入", 6, secret = true) { second = it }
        Spacer(Modifier.height(15.dp))
        if (second.length == 6 && first != second) {
            Footnote("两次输入的口令不一致", error = true)
        } else Footnote("口令仅用于临时解锁。请勿使用手机锁屏密码或支付密码。")
        form.Message()
        Spacer(Modifier.height(18.dp))
        PrimaryButton(if (enable) "保存并开启专注" else "保存口令", valid && !form.busy) {
            form.run(back) {
                repo.setPin(old, first)
                if (enable) repo.configure { it.copy(focusEnabled = true) }
            }
        }
    }
}

@Composable
private fun PackagePicker(cfg: AppSettingsEntity, back: () -> Unit) {
    val ctx = LocalContext.current
    val form = rememberFormAction()
    val apps by produceState<List<EntertainmentApp>?>(null) {
        value = withContext(Dispatchers.IO) { ctx.entertainmentApps() }
    }
    var chosen by rememberSaveable { mutableStateOf(cfg.suspendedPackagesJson) }
    val selection = chosen.decodePackages()
    DialogFrame(back) {
        SheetHeader("限制娱乐应用", back)
        Footnote("仅列出被系统标记为游戏、视频或音频的第三方应用。系统与基础通信应用不参与限制。")
        Spacer(Modifier.height(14.dp))
        val options = apps
        when {
            options == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            options.isEmpty() -> Footnote("此设备暂无符合条件的娱乐应用。")
            else -> GlassPane {
                options.forEach { app ->
                    val checked = app.packageName in selection
                    Row(Modifier.fillMaxWidth().clickable {
                        chosen = (if (checked) selection - app.packageName else selection + app.packageName).encodePackages()
                    }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(app.name, fontSize = 15.sp)
                            Footnote(app.packageName)
                        }
                        Checkbox(checked, onCheckedChange = null)
                    }
                }
            }
        }
        form.Message()
        Spacer(Modifier.height(20.dp))
        PrimaryButton("保存名单", options != null && !form.busy) {
            form.run(back) {
                val safeSelection = selection.intersect(options.orEmpty().map { it.packageName }.toSet())
                ctx.mistApp.repository.configure { it.copy(suspendedPackagesJson = safeSelection.encodePackages()) }
            }
        }
    }
}

@Composable
private fun AccessSettings(
    notices: Boolean, exact: Boolean, overlay: Boolean, service: Boolean, autoOpen: Boolean, back: () -> Unit,
) {
    val ctx = LocalContext.current
    val form = rememberFormAction()
    val packageUri = Uri.fromParts("package", ctx.packageName, null)
    var explainService by remember { mutableStateOf(false) }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        ctx.mistApp.scope.launch { ctx.mistApp.reconcile(force = true) }
    }
    fun open(intent: Intent) {
        runCatching { ctx.startActivity(intent) }.onFailure {
            Toast.makeText(ctx, "请在系统设置中为 MistPulse 授权", Toast.LENGTH_SHORT).show()
        }
    }
    DialogFrame(back) {
        SheetHeader("系统权限", back)
        GlassPane {
            Option("通知", if (notices) "已开启" else "接收睡前提醒与复盘通知") {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                    !ctx.getSharedPreferences("prompts", 0).getBoolean("notificationAsked", false)) {
                    ctx.getSharedPreferences("prompts", 0).edit().putBoolean("notificationAsked", true).apply()
                    notification.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            Option("闹钟和提醒", if (exact) "已允许精确定时" else "未开启，省电模式下提醒可能延迟") {
                open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri))
            }
            Option("显示在其他应用上层", if (overlay) "已允许悬浮提醒" else "显示复盘与专注入口") {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri))
            }
            SwitchRow("自动打开复盘或专注页", autoOpen, !form.busy && (overlay || autoOpen)) { enabled ->
                form.run { ctx.mistApp.repository.configure { it.copy(autoOpenAtBoundary = enabled) } }
            }
            Footnote("需先授权悬浮窗。开启后仅在亮屏且已解锁时尝试弹出，系统不允许时保留提醒入口。",
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp))
            Option("无障碍服务", if (service) "已开启兼容提醒" else "为未授权 Root 的设备提供专注提醒") {
                explainService = true
            }
        }
        form.Message()
        Spacer(Modifier.height(16.dp))
        Footnote("这些授权均为可选项。关闭后仍可管理主线和使用桌面打卡。")
    }
    if (explainService) Confirmation("关于无障碍服务",
        "仅当夜间专注生效且你打开自选名单中的娱乐应用时，MistPulse 会显示专注页。服务只在本地匹配应用包名，不读取屏幕、消息或键盘内容。你可以随时在系统设置中关闭。", "前往设置",
        { explainService = false }) {
        explainService = false
        open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
}

