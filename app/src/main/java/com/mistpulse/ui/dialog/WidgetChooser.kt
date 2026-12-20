package com.mistpulse.ui.dialog

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.compose
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.widget.CompactWidgetReceiver
import com.mistpulse.widget.LargeWidgetReceiver
import com.mistpulse.widget.MistPulseCompactWidget
import com.mistpulse.widget.MistPulseLargeWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetChooser(state: DaySnapshot, back: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { AppWidgetManager.getInstance(context) }
    var compact by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(!manager.isRequestPinAppWidgetSupported) }
    DialogFrame(back) {
        SheetHeader("桌面小组件", back)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("双层卡  4 × 4", !compact) { compact = false }
            SelectChip("执行卡  4 × 2", compact) { compact = true }
        }
        Spacer(Modifier.height(18.dp))
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(if (compact) 176.dp else 340.dp),
            contentAlignment = Alignment.Center,
        ) {
            val dimensions = DpSize(maxWidth, maxHeight)
            var remote by remember(compact, dimensions) { mutableStateOf<RemoteViews?>(null) }
            var failed by remember(compact, dimensions) { mutableStateOf(false) }
            LaunchedEffect(state, compact, dimensions) {
                val widget = if (compact) MistPulseCompactWidget() else MistPulseLargeWidget()
                failed = false
                try {
                    remote = withTimeoutOrNull(15_000) { widget.compose(context, size = dimensions) }
                    failed = remote == null
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
            val preview = remote
            when {
                failed -> Footnote("此设备暂时无法预览，可以直接添加到桌面。")
                preview == null -> CircularProgressIndicator()
                else -> key(preview) {
                    AndroidView(
                        factory = { ctx ->
                            object : FrameLayout(ctx) {
                                override fun onInterceptTouchEvent(event: android.view.MotionEvent?) = true
                            }.apply {
                                runCatching { addView(preview.apply(ctx, this)) }.onFailure {
                                    post { failed = true }
                                }
                                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Spacer(Modifier.height(15.dp))
        Footnote(if (manual) "长按桌面空白处，打开“小组件”，找到 MistPulse 后拖到桌面。"
            else "在桌面轻点左侧圆环即可打卡，轻点事项文字可以编辑。")
        Spacer(Modifier.height(18.dp))
        PrimaryButton(if (manual) "知道了" else "添加到桌面") {
            if (manual) back() else {
                val receiver = if (compact) CompactWidgetReceiver::class.java else LargeWidgetReceiver::class.java
                val requested = runCatching {
                    manager.requestPinAppWidget(ComponentName(context, receiver), null, null)
                }.getOrDefault(false)
                if (requested) back() else manual = true
            }
        }
    }
}
