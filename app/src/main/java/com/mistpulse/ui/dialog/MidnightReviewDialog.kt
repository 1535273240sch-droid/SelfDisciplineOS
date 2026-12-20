package com.mistpulse.ui.dialog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.domain.SLOTS
import com.mistpulse.mistApp
import com.mistpulse.ui.theme.mist

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MidnightReviewDialog(
    state: DaySnapshot, close: () -> Unit, emergency: (() -> Unit)?, manage: (() -> Unit)?, saved: () -> Unit,
) {
    val repo = LocalContext.current.mistApp.repository
    val form = rememberFormAction()
    val date = state.yesterday
    val count = state.records.find { it.dateKey == date.toString() }?.completedCount ?: 0
    var reason by rememberSaveable(date) { mutableStateOf("") }
    var custom by rememberSaveable(date) { mutableStateOf("") }
    // -1 undecided, 0 drop, 1 carry. An empty slot never produces a fictitious task.
    var choices by rememberSaveable(date) { mutableStateOf(IntArray(SLOTS) { -1 }) }
    val finalReason = if (reason == "其他") custom.trim() else reason
    val room = SLOTS - state.tasks.size
    val overflow = choices.count { it == 1 } > room
    val valid = !overflow && finalReason.isNotBlank() && state.unfinished.all { choices[it.slotIndex] >= 0 }

    DialogFrame(close) {
        Text("${date.monthValue} 月 ${date.dayOfMonth} 日  ·  完成 $count/3", color = mist.button, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Text("昨日复盘", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        FieldTitle("什么影响了昨天的计划？")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("时间不够", "精力不足", "临时有事", "目标太大", "忘记打卡", "其他").forEach { label ->
                SelectChip(label, reason == label) { reason = label }
            }
        }
        if (reason == "其他") {
            Spacer(Modifier.height(10.dp))
            EditorInput(custom, "写下原因", 100) { custom = it }
        }
        if (state.unfinished.isNotEmpty()) {
            FieldTitle("为每件未完成的事做个决定")
            if (date.month != state.date.month) {
                Footnote("已进入新月份，顺延后可重新绑定本月主线。")
            }
        } else {
            Footnote("昨天没有填满三个位置，记录原因后即可开始今天。", modifier = Modifier.padding(top = 18.dp))
        }
        state.unfinished.forEach { task ->
            Spacer(Modifier.height(9.dp))
            GlassPane {
                Column(Modifier.padding(14.dp)) {
                    Text(task.title, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                    if (task.rolloverCount > 2) {
                        Footnote("已顺延 ${task.rolloverCount} 次，建议拆成更小的步骤或放弃。", error = true)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("顺延" to 1, "放弃" to 0).forEach { (label, option) ->
                            SelectChip(label, choices[task.slotIndex] == option) {
                                choices = choices.copyOf().also { it[task.slotIndex] = option }
                            }
                        }
                    }
                }
            }
        }
        if (overflow) Footnote("今天还剩 $room 个空位，请减少顺延事项。", error = true)
        form.Message()
        Spacer(Modifier.height(20.dp))
        PrimaryButton("完成复盘", valid && !form.busy) {
            val decisions = state.unfinished.associate { it.id to (choices[it.slotIndex] == 1) }
            form.run(saved) { repo.review(state.date, finalReason, decisions) }
        }
        if (emergency != null) TextButton(onClick = emergency) { Text("紧急解锁") }
        if (manage != null) TextButton(onClick = manage) { Text("管理待恢复的应用") }
    }
}
