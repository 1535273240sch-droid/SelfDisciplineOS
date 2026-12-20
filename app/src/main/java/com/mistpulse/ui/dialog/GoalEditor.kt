package com.mistpulse.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistpulse.domain.*
import com.mistpulse.mistApp
import com.mistpulse.ui.theme.MistIcons
import com.mistpulse.ui.theme.mist

@Composable
fun GoalList(state: DaySnapshot, back: () -> Unit, edit: (Long) -> Unit) {
    DialogFrame(back) {
        SheetHeader("本月主线", back)
        Footnote("${state.date.monthValue} 月还剩 ${state.remainingDays} 天  ·  最多设置三条主线")
        state.goals.forEach { item ->
            Spacer(Modifier.height(12.dp))
            GlassPane {
                Row(Modifier.fillMaxWidth().clickable { edit(item.id) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Dot(mist.dots[item.accentIndex], 10)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Footnote("已推进 ${item.completedUnits} / ${item.targetUnits} 次")
                    }
                    Text("${item.percent}%", fontSize = 18.sp, color = mist.button, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "编辑主线", tint = mist.secondary)
                }
            }
        }
        if (state.goals.size < SLOTS) {
            Spacer(Modifier.height(22.dp))
            PrimaryButton("添加本月主线") { edit(0) }
        }
    }
}

@Composable
fun GoalEditor(state: DaySnapshot, id: Long, back: () -> Unit, saved: (Long) -> Unit) {
    val goal = state.goals.find { it.id == id }
    val repo = LocalContext.current.mistApp.repository
    val form = rememberFormAction()
    var title by rememberSaveable { mutableStateOf(goal?.title.orEmpty()) }
    var target by rememberSaveable { mutableStateOf((goal?.targetUnits ?: 20).toString()) }
    var accent by rememberSaveable {
        mutableIntStateOf(goal?.accentIndex ?: goalAccents.indices.firstOrNull { color ->
            state.goals.none { it.accentIndex == color }
        } ?: 0)
    }
    var focus by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    DialogFrame(back, focused = focus) {
        SheetHeader(if (id == 0L) "新建本月主线" else "编辑本月主线", back) {
            if (goal != null) RoundAction(MistIcons.DeleteOutline, "删除主线", { deleting = true }, true)
        }
        EditorInput(title, "例如，每天阅读", 14, large = true, onFocus = { focus = it }) { title = it }
        FieldTitle("本月目标次数")
        NumberStepper("目标次数", target, MAX_TARGET, { focus = it }) { target = it }
        FieldTitle("主线标记色")
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            mist.dots.forEachIndexed { i, color ->
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .semantics {
                            contentDescription = listOf("紫雾", "烟蓝", "灰莓")[i]
                            selected = i == accent
                        }
                        .clickable(role = Role.RadioButton) { accent = i }
                        .then(if (i == accent) Modifier.border(1.5.dp, color, CircleShape) else Modifier)
                        .padding(5.dp).background(color, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (i == accent) Icon(Icons.Rounded.Check, null, Modifier.size(19.dp), tint = Color.White)
                }
            }
        }
        form.Message()
        Spacer(Modifier.height(24.dp))
        val valid = title.isNotBlank() && target.toIntOrNull() in 1..MAX_TARGET
        PrimaryButton(if (id == 0L) "添加主线" else "保存更改", valid && !form.busy) {
            var result = id
            form.run({ saved(result) }) {
                result = repo.saveGoal(state.date, id, title, target.toInt(), goalAccents[accent])
            }
        }
    }
    if (deleting && goal != null) Confirmation("删除这条主线？",
        "该主线及累计进度将被删除，关联的每日事项会保留并解除绑定。", "删除", { deleting = false }) {
        deleting = false
        form.run({ saved(0) }) { repo.deleteGoal(state.date, id) }
    }
}
