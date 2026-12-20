package com.mistpulse.widget

import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mistpulse.R
import com.mistpulse.domain.*
import com.mistpulse.ui.theme.MistColors
import com.mistpulse.widget.action.OpenEditorAction
import com.mistpulse.widget.action.ToggleTaskAction
import com.mistpulse.widget.renderer.FrostedGlassRenderer as Glass
import com.mistpulse.widget.renderer.FrostedGlassRenderer.Mark
import com.mistpulse.widget.renderer.FrostedGlassRenderer.Surface
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private val horizontal = GlanceModifier.fillMaxWidth()

@Composable
internal fun PulseCard(
    snapshot: DaySnapshot, c: MistColors, compact: Boolean, now: ZonedDateTime = ZonedDateTime.now(),
) {
    val context = LocalContext.current
    val size = LocalSize.current
    val w = size.width.value.takeIf { it > 0 } ?: 320f
    val h = size.height.value.takeIf { it > 0 } ?: if (compact) 176f else 344f
    val locked = snapshot.settings.lockedAt(now)
    val warn = DailySchedule(snapshot.settings).phase(now.toLocalTime(), snapshot) == Phase.PRESLEEP_WARNING
    val style = when {
        warn -> Surface.WARNING
        snapshot.isPerfect -> Surface.PERFECT
        else -> Surface.CARD
    }
    val padX = if (w < 265) 9f else 14f
    val padY = if (compact) ((h - 148f) / 2f).coerceIn(4f, 14f) else if (h < 300f) 8f else 14f
    val bodyWidth = w - 2 * padX
    val bodyHeight = h - 2 * padY
    val monthHeight = if (compact) 0f else (bodyHeight * .382f).toInt().toFloat()
    val heading = if (compact) 24f else (h * .115f).coerceIn(27f, 44f)
    val footer = if (compact) 0f else (h * .074f).coerceIn(18f, 28f)
    val gap = if (compact) (h * .029f).coerceIn(2f, 6f) else (h * .018f).coerceIn(3f, 8f)
    val rowHeight = ((bodyHeight - monthHeight - heading - footer - 2 * gap) / 3f).coerceAtLeast(19f)
    val bg = Glass.glass(w, h, c, style)
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(26.dp)
            .background(ImageProvider(bg)).clickable(OpenEditorAction.open(context))
            .padding(horizontal = padX.dp, vertical = padY.dp),
    ) {
        if (!compact) MonthPanel(snapshot, c, bodyWidth, monthHeight)
        Row(
            horizontal.height(heading.dp).padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (compact && !warn && !locked && !snapshot.needsReview) {
                Label(snapshot.monthTag, c.secondary, 11)
                Spacer(GlanceModifier.width(8.dp))
                Image(
                    ImageProvider(Glass.bar(snapshot.totalFraction, c)), "本月总进度",
                    GlanceModifier.defaultWeight().height(3.dp).clickable(OpenEditorAction.open(context, OpenEditorAction.GOALS)),
                    contentScale = ContentScale.FillBounds,
                )
                Spacer(GlanceModifier.width(8.dp))
                Metric("${snapshot.totalFraction.displayPercent()}%", c.secondary, 11, 38f)
                Spacer(GlanceModifier.width(8.dp))
            } else {
                Label(if (warn && w < 250f) "今日" else "TODAY", if (warn) c.warning else c.secondary, 13)
                Spacer(GlanceModifier.defaultWeight())
                when {
                    snapshot.needsReview -> Label("待复盘  ›", c.warning, 12)
                    locked -> Label("夜间专注", c.accent, 12)
                    warn -> {
                        Label("距零点", c.warning, 11)
                        Countdown(c, now)
                    }
                    snapshot.isPerfect -> Label("今日已满格", c.accent, 12)
                    snapshot.tasks.isEmpty() && w > 260f -> Label("设定今日三件事", c.secondary, 11)
                }
                Spacer(GlanceModifier.width(8.dp))
            }
            Metric("${snapshot.completed}/3", if (warn) c.warning else if (snapshot.isPerfect) c.accent else c.text,
                if (compact) 18 else 22, if (compact) 35f else 44f,
                maxDp = minOf(heading * .825f, if (compact) 20f else 26f))
        }
        repeat(SLOTS) { index ->
            if (index > 0) Spacer(GlanceModifier.height(gap.dp))
            TaskCapsule(snapshot, index, c, bodyWidth, rowHeight, locked || snapshot.needsReview)
        }
        if (!compact) WeekFooter(snapshot, c, footer)
    }
}

@Composable
private fun MonthPanel(state: DaySnapshot, c: MistColors, width: Float, height: Float) {
    val context = LocalContext.current
    val header = (height * .26f).coerceIn(18f, 32f)
    val side = if (width < 245f) 8.dp else 12.dp
    Column(
        horizontal.height(height.dp).cornerRadius(17.dp)
            .background(ImageProvider(Glass.glass(width, height, c, Surface.INNER, 17f)))
            .clickable(OpenEditorAction.open(context, OpenEditorAction.GOALS)).padding(horizontal = side),
    ) {
        Row(horizontal.height(header.dp), verticalAlignment = Alignment.CenterVertically) {
            Symbol(Mark.STAR, c, 14f)
            Spacer(GlanceModifier.width(5.dp))
            Metric("${state.monthTag} · 剩余 ${state.remainingDays} 天", c.secondary, 11, 128f, true)
            Spacer(GlanceModifier.defaultWeight())
            if (state.goals.isNotEmpty()) Label(if (width < 238) "主线 ›" else "本月主线  ›", c.secondary, 11)
        }
        if (state.goals.isEmpty()) {
            Row(
                horizontal.defaultWeight(), verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Symbol(Mark.ADD, c, 19f)
                Spacer(GlanceModifier.width(3.dp))
                Label("添加本月主线", c.button, 13)
            }
        } else {
            val band = (height - header - 5f) / state.goals.size
            state.goals.forEach { goal ->
                val accent = c.dots[goal.accentIndex]
                Row(horizontal.height(band.dp), verticalAlignment = Alignment.CenterVertically) {
                    Symbol(Mark.DOT, c, 7f, accent)
                    Spacer(GlanceModifier.width(7.dp))
                    Label(goal.title, c.text, 12, GlanceModifier.defaultWeight(),
                        maxScale = (band / 17f).coerceIn(1f, 1.5f))
                    Spacer(GlanceModifier.width(6.dp))
                    Image(
                        ImageProvider(Glass.bar(goal.fraction, c, accent)), "${goal.completedUnits} / ${goal.targetUnits}",
                        GlanceModifier.width((width * .33f).dp).height(3.dp), contentScale = ContentScale.FillBounds,
                    )
                    Metric("${goal.percent}%", c.secondary, 11, 41f)
                }
            }
        }
    }
}

@Composable
private fun TaskCapsule(
    state: DaySnapshot, slot: Int, c: MistColors, width: Float, height: Float, blocked: Boolean,
) {
    val context = LocalContext.current
    val task = state.task(slot)
    val linked = state.goals.find { it.id == task?.monthlyGoalId }
    val checked = task?.isCompleted == true
    val type = if (checked) Surface.DONE else Surface.INNER
    val edit = OpenEditorAction.open(context, OpenEditorAction.TASK, slot)
    val mark = when {
        task == null -> Mark.ADD
        checked -> Mark.CHECK
        else -> Mark.CIRCLE
    }
    Row(
        horizontal.height(height.dp).cornerRadius(14.dp)
            .background(ImageProvider(Glass.glass(width, height, c, type, 14f)))
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            GlanceModifier.width(44.dp).fillMaxHeight().clickable(
                if (task == null || blocked) edit else ToggleTaskAction.toggle(task.id),
            ), contentAlignment = Alignment.Center,
        ) {
            Symbol(mark, c, (height - 5).coerceIn(15f, 22f),
                if (task == null) c.secondary else c.accent, when {
                    task == null -> "添加事项 ${slot + 1}"
                    checked -> "取消完成 ${task.title}"
                    else -> "完成 ${task.title}"
                },
            )
        }
        Row(
            GlanceModifier.defaultWeight().fillMaxHeight().clickable(edit),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val textSize = if (height < 26) 12 else 14
            Label(
                task?.title ?: "添加第${"一二三"[slot]}件事",
                when { checked -> c.muted; task == null -> c.secondary; else -> c.text },
                textSize, GlanceModifier.defaultWeight(), checked,
                maxScale = (height / (textSize * 1.42f)).coerceIn(1f, 1.6f),
            )
            if (linked != null && task != null) {
                if (task.contributionWeight > 1 && width > 224) {
                    Label("+${task.contributionWeight}", c.secondary, 11)
                    Spacer(GlanceModifier.width(6.dp))
                }
                Symbol(Mark.DOT, c, 8f, c.dots[linked.accentIndex], linked.title)
            }
        }
    }
}

@Composable
private fun WeekFooter(state: DaySnapshot, c: MistColors, height: Float) {
    Row(horizontal.height(height.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("近 7 天", c.secondary, 11)
        Spacer(GlanceModifier.width(10.dp))
        Row(GlanceModifier.defaultWeight().padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(7) { index ->
                val day = state.date.minusDays(6L - index)
                val hit = state.perfectOn(day)
                Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                    Symbol(
                        if (!hit && index == 6) Mark.CIRCLE else Mark.DOT, c,
                        if (index == 6) 9f else 7f,
                        if (hit || index == 6) c.accent else c.secondary.copy(alpha = .26f),
                        "$day ${if (hit) "满格" else "未满格"}",
                    )
                }
            }
        }
        Symbol(if (state.isPerfect) Mark.STAR else Mark.MOON, c, 13f)
        Spacer(GlanceModifier.width(4.dp))
        Label("MistPulse", c.secondary, 11)
    }
}

@Composable
private fun Label(
    value: String, color: Color, size: Int, modifier: GlanceModifier = GlanceModifier, strike: Boolean = false,
    maxScale: Float = 1.15f,
) {
    // A launcher cannot scroll a RemoteViews header. Respect enlarged fonts up to the space
    // available in each band. Task rows have more room and keep their full accessible labels.
    val scale = LocalConfiguration.current.fontScale.coerceAtLeast(1f)
    val scaledSize = size * minOf(1f, maxScale / scale)
    Text(
        value, modifier, maxLines = 1, style = TextStyle(
            color = ColorProvider(color), fontSize = scaledSize.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Start, textDecoration = if (strike) TextDecoration.LineThrough else null,
        ),
    )
}

@Composable
private fun Symbol(type: Mark, c: MistColors, size: Float, tint: Color = c.accent, description: String? = null) {
    val pixels = (size * LocalContext.current.resources.displayMetrics.density).roundToInt().coerceIn(4, 128)
    Image(ImageProvider(Glass.mark(type, c, tint, pixels)), description, GlanceModifier.size(size.dp))
}

// First resolve sp using Android's non-linear font scaling, then limit only fixed-width
// counters. Without this, at 160% a narrow launcher could display "2/" or "1:30:0".
@Composable
private fun boundedTextSize(sp: Int, maxDp: Float): Float {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    return remember(context, config, sp, maxDp) {
        val metrics = context.resources.displayMetrics
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
            .coerceAtMost(maxDp * metrics.density)
    }
}

// Glance 1.1 does not expose fontFeatureSettings. A native TextView preserves tabular figures.
@Composable
private fun Metric(
    value: String, color: Color, sp: Int, width: Float, start: Boolean = false, maxDp: Float = 13f,
) {
    val context = LocalContext.current
    val textSize = boundedTextSize(sp, maxDp)
    val view = RemoteViews(context.packageName, R.layout.widget_metric).apply {
        setTextViewText(R.id.metric, value)
        setTextColor(R.id.metric, color.toArgb())
        setTextViewTextSize(R.id.metric, TypedValue.COMPLEX_UNIT_PX, textSize)
        if (start) setFloat(R.id.metric, "setLetterSpacing", .6f / sp)
        setInt(R.id.metric, "setGravity", Gravity.CENTER_VERTICAL or if (start) Gravity.START else Gravity.END)
    }
    AndroidRemoteViews(view, GlanceModifier.width(width.dp).fillMaxHeight())
}

@Composable
private fun Countdown(c: MistColors, now: ZonedDateTime) {
    val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
    val base = SystemClock.elapsedRealtime() + now.until(midnight, ChronoUnit.MILLIS)
    val context = LocalContext.current
    val textSize = boundedTextSize(12, 14f)
    val view = RemoteViews(context.packageName, R.layout.widget_countdown).apply {
        setTextViewTextSize(R.id.countdown, TypedValue.COMPLEX_UNIT_PX, textSize)
        setChronometerCountDown(R.id.countdown, true)
        setChronometer(R.id.countdown, base, null, true)
        setTextColor(R.id.countdown, c.warning.toArgb())
    }
    AndroidRemoteViews(view, GlanceModifier.width(59.dp).fillMaxHeight())
}
