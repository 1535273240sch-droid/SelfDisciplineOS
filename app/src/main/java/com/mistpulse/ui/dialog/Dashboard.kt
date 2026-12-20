package com.mistpulse.ui.dialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistpulse.R
import com.mistpulse.domain.*
import com.mistpulse.ui.theme.MistIcons
import com.mistpulse.ui.theme.mist
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

@Composable
fun Dashboard(
    state: DaySnapshot, now: ZonedDateTime, hasWidgets: Boolean,
    close: () -> Unit, settings: () -> Unit, widgets: () -> Unit,
    goals: () -> Unit, editGoal: (Long) -> Unit, editTask: (Int) -> Unit, toggle: (Long) -> Unit,
) {
    val c = mist
    val haptic = LocalHapticFeedback.current
    val warning = DailySchedule(state.settings).phase(now.toLocalTime(), state) == Phase.PRESLEEP_WARNING
    DialogFrame(close, warning = warning) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val small = maxWidth < 178.dp + 100.dp * LocalDensity.current.fontScale
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!small) Image(painterResource(R.drawable.ic_foreground), null, Modifier.size(44.dp).offset(x = (-7).dp))
                Column(Modifier.weight(1f).offset(x = if (small) 0.dp else (-5).dp)) {
                    Text("MistPulse", fontSize = if (small) 17.sp else 20.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = (-.45).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val pattern = if (small) "M月d日" else "M月d日 · E"
                    Text(state.date.format(DateTimeFormatter.ofPattern(pattern, Locale.CHINA)),
                        color = c.secondary, fontSize = 12.sp, maxLines = 1)
                }
                RoundAction(MistIcons.Widgets, "桌面小组件", widgets)
                Spacer(Modifier.width(6.dp))
                RoundAction(Icons.Rounded.Settings, "设置", settings)
                Spacer(Modifier.width(6.dp))
                CloseAction(close)
            }
        }
        Spacer(Modifier.height(18.dp))
        GlassPane {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = goals).padding(horizontal = 15.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("本月主线", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.weight(1f))
                Text("${state.monthTag} · 剩余 ${state.remainingDays} 天", color = c.secondary,
                    fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = .6.sp)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "管理主线", Modifier.size(18.dp), tint = c.secondary)
            }
            state.goals.forEach { goal ->
                val dot = c.dots[goal.accentIndex]
                Column(Modifier.fillMaxWidth().clickable { editGoal(goal.id) }
                    .padding(start = 16.dp, end = 16.dp, bottom = 13.dp, top = 2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(dot)
                        Spacer(Modifier.width(8.dp))
                        Text(goal.title, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${goal.completedUnits} / ${goal.targetUnits}", color = c.secondary, fontSize = 12.sp)
                        Spacer(Modifier.width(12.dp))
                        Text("${goal.percent}%", color = dot, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).background(c.stroke, CircleShape)) {
                        if (goal.fraction > 0f) Box(Modifier.fillMaxWidth(goal.fraction).fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(dot, c.accentEnd)), CircleShape))
                    }
                }
            }
            if (state.goals.size < SLOTS) {
                Row(
                    Modifier.fillMaxWidth().clickable { editGoal(0) }.padding(horizontal = 13.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(20.dp), tint = c.button)
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.goals.isEmpty()) "设定第一条主线" else "添加主线", fontSize = 14.sp,
                        fontWeight = FontWeight.Medium, color = c.button)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (state.tasks.isEmpty()) "设定今日三件事" else "今日三件事", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.weight(1f))
            Text(if (state.isPerfect) "今日满格" else "TODAY", color = if (state.isPerfect) c.button else c.secondary,
                fontSize = 12.sp, letterSpacing = .7.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(9.dp))
            Text("${state.completed}/3", fontWeight = FontWeight.SemiBold, fontSize = 23.sp,
                color = if (warning) c.warning else if (state.isPerfect) c.button else c.text)
        }
        if (warning) {
            val seconds = now.until(now.toLocalDate().plusDays(1).atStartOfDay(now.zone), ChronoUnit.SECONDS)
            Text("距零点还有 %02d:%02d:%02d".format(Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60),
                Modifier.padding(top = 6.dp), fontSize = 13.sp, color = c.warning)
        }
        repeat(SLOTS) { index ->
            val task = state.task(index)
            val link = state.goals.find { it.id == task?.monthlyGoalId }
            val done = task?.isCompleted == true
            Spacer(Modifier.height(9.dp))
            GlassPane(checked = done, radius = 16) {
                Row(Modifier.fillMaxWidth().heightIn(min = 51.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (task == null) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 51.dp).clickable { editTask(index) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(22.dp), tint = c.accent)
                            }
                            Text("添加第${"一二三"[index]}件事", color = c.secondary, fontSize = 14.sp)
                        }
                    } else {
                        CheckRing(done, if (done) "取消完成 ${task.title}" else "完成 ${task.title}") {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            toggle(task.id)
                        }
                        Row(
                            Modifier.weight(1f).heightIn(min = 51.dp).clickable { editTask(index) }.padding(end = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(task.title, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (done) c.muted else c.text,
                                textDecoration = if (done) TextDecoration.LineThrough else null)
                            if (link != null) {
                                Spacer(Modifier.width(8.dp))
                                if (task.contributionWeight > 1) {
                                    Text("+${task.contributionWeight}", color = c.secondary, fontSize = 12.sp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Dot(c.dots[link.accentIndex])
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 3.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("近 7 天", color = c.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            repeat(7) { i ->
                val day = state.date.minusDays(6L - i)
                val hit = state.perfectOn(day)
                val today = day == state.date
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.semantics { contentDescription = "$day ${if (hit) "满格" else "未满格"}" }) {
                    Text(if (today) "今" else "一二三四五六日"[day.dayOfWeek.value - 1].toString(),
                        fontSize = 11.sp, color = if (today) c.button else c.secondary)
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.size(9.dp).then(when {
                        hit -> Modifier.background(c.primaryBrush, CircleShape)
                        today -> Modifier.border(1.5.dp, c.accent, CircleShape)
                        else -> Modifier.background(c.secondary.copy(alpha = .22f), CircleShape)
                    }))
                }
            }
        }
        if (!hasWidgets) {
            Spacer(Modifier.height(22.dp))
            PrimaryButton("添加到桌面", onClick = widgets)
        }
    }
}
