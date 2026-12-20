package com.mistpulse.ui.dialog

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mistpulse.domain.*
import com.mistpulse.mistApp
import com.mistpulse.ui.theme.MistIcons
import com.mistpulse.ui.theme.mist
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
class FormAction(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun run(success: () -> Unit = {}, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
                success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e is IllegalArgumentException || e is IllegalStateException)
                    e.message ?: "请检查输入" else "操作未完成，请稍后重试"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun rememberFormAction(): FormAction {
    val scope = rememberCoroutineScope()
    return remember(scope) { FormAction(scope) }
}

@Composable
fun FormAction.Message() {
    error?.let { Footnote(it, error = true, modifier = Modifier.padding(top = 12.dp)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewTaskAuroraSheet(state: DaySnapshot, slot: Int, back: () -> Unit, saved: () -> Unit) {
    val repo = LocalContext.current.mistApp.repository
    val task = state.task(slot)
    val form = rememberFormAction()
    var title by rememberSaveable { mutableStateOf(task?.title.orEmpty()) }
    var goal by rememberSaveable {
        mutableLongStateOf(if (task != null) task.monthlyGoalId ?: 0L else state.goals.firstOrNull()?.id ?: 0L)
    }
    var weight by rememberSaveable { mutableStateOf((task?.contributionWeight ?: 1).toString()) }
    var focus by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var addingGoal by rememberSaveable { mutableStateOf(false) }
    if (addingGoal) {
        BackHandler { addingGoal = false }
        GoalEditor(state, 0, { addingGoal = false }) {
            goal = it
            addingGoal = false
        }
        return
    }
    val valid = title.isNotBlank() && (goal == 0L || weight.toIntOrNull() in 1..MAX_WEIGHT)
    DialogFrame(back, aurora = task == null, focused = focus) {
        SheetHeader(if (task == null) "新建第${"一二三"[slot]}件事" else "编辑今日事项", back) {
            if (task != null) RoundAction(MistIcons.DeleteOutline, "删除事项", { deleting = true }, true)
        }
        EditorInput(title, "今天要完成什么？", 18, large = true, onFocus = { focus = it }) { title = it }
        FieldTitle("关联本月主线")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.goals.forEach { item ->
                SelectChip(item.title, goal == item.id, mist.dots[item.accentIndex]) { goal = item.id }
            }
            SelectChip("仅限今天", goal == 0L) { goal = 0 }
            if (state.goals.size < SLOTS) SelectChip("＋ 新建主线", false) { addingGoal = true }
        }
        if (goal != 0L) {
            FieldTitle("完成后推进")
            NumberStepper("推进次数", weight, MAX_WEIGHT, { focus = it }) { weight = it }
        }
        Spacer(Modifier.height(12.dp))
        Footnote(when {
            goal == 0L -> "临时事项也计入今日三件事。"
            task?.isCompleted == true -> "这件事已完成，保存后会重新计算主线进度。"
            else -> "勾选后自动累计，取消勾选时会扣回相同次数。"
        })
        form.Message()
        Spacer(Modifier.height(22.dp))
        PrimaryButton(if (task == null) "添加事项" else "保存更改", valid && !form.busy) {
            form.run(saved) {
                repo.saveTask(state.date, slot, task?.id ?: 0, title, goal.takeIf { it > 0 },
                    if (goal == 0L) 1 else weight.toInt())
            }
        }
    }
    if (deleting && task != null) Confirmation("删除这件事？", "删除后会同时扣回它已贡献的进度。",
        "删除", { deleting = false }) {
        deleting = false
        form.run(saved) { repo.deleteTask(state.date, task.id) }
    }
}
