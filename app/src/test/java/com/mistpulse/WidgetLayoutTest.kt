package com.mistpulse

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.ui.theme.CoolMist
import com.mistpulse.ui.theme.DuskMist
import com.mistpulse.widget.PulseCard
import com.mistpulse.widget.renderer.FrostedGlassRenderer
import com.mistpulse.widget.theme.MistPulseGlanceTheme
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Inflate the actual Glance RemoteViews on both ends of the supported API range. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [31, 35], qualifiers = "zh-rCN-w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class WidgetLayoutTest {
    private val date = LocalDate.parse("2026-12-20")

    @Test fun progressUsesOpaqueFillAndTranslucentTrack() {
        listOf(CoolMist, DuskMist).forEach { theme ->
            val bar = FrostedGlassRenderer.bar(.5f, theme)
            assertEquals(255, android.graphics.Color.alpha(bar.getPixel(100, 5)))
            assertTrue(android.graphics.Color.alpha(bar.getPixel(300, 5)) in 40..60)
        }
    }

    private fun draw(
        name: String, compact: Boolean = false, dark: Boolean = false, done: Int = 2,
        width: Int = 332, height: Int = if (compact) 176 else 348, empty: Boolean = false, late: Boolean = false,
        warningStart: Boolean = false,
    ) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = context.resources.configuration
        val colors = if (dark) DuskMist else CoolMist
        val day = if (empty) DaySnapshot(date) else sampleDay(date, done)
        val now = when {
            warningStart -> date.atTime(22, 30)
            late -> date.atTime(23, 16)
            else -> date.atTime(15, 16)
        }.atZone(ZoneId.of("Asia/Shanghai"))
        val remote = runBlocking {
            GlanceRemoteViews().compose(context, DpSize(width.dp, height.dp)) {
                MistPulseGlanceTheme(colors, config) { PulseCard(day, colors, compact, now) }
            }.remoteViews
        }
        val parent = FrameLayout(context)
        val card = remote.apply(context, parent)
        parent.addView(card)
        val scale = context.resources.displayMetrics.density
        val w = (width * scale).toInt()
        val h = (height * scale).toInt()
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        val labels = parent.allViews.filterIsInstance<TextView>().toList()
        val texts = labels.map { it.text.toString() }
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        parent.draw(Canvas(bitmap))
        val target = File("build/reports/widgets/api${Build.VERSION.SDK_INT}").apply { mkdirs() }
        File(target, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("$name should contain the live counter, found $texts", "${day.completed}/3" in texts)
        val metrics = labels.filter {
            it.id == R.id.metric || it is Chronometer
        }
        metrics.forEach { label ->
            val line = requireNotNull(label.layout)
            val labelWidth = label.paint.measureText(label.text.toString())
            assertTrue("$name clips ${label.text} ($labelWidth x ${line.height} inside ${label.width} x ${label.height})",
                labelWidth <= label.width + 1 && line.height <= label.height + 1)
        }
        var previousBottom = 0
        day.tasks.forEach { task ->
            val label = labels.first { it.text.toString() == task.title }
            assertTrue("$name task has no space", label.width > 0 && label.height > 0)
            val bounds = Rect()
            label.getDrawingRect(bounds)
            parent.offsetDescendantRectToMyCoords(label, bounds)
            assertTrue("$name clipped ${task.title} at $bounds in ${w}x$h",
                bounds.left >= 0 && bounds.top >= previousBottom && bounds.right <= w && bounds.bottom <= h + 1)
            previousBottom = bounds.bottom
        }
        assertEquals(!compact && !empty, "阅读与笔记" in texts)
        assertEquals(late && done < 3, labels.any { it is Chronometer })
        assertEquals(late && done < 3, "距零点" in texts)
        assertTrue("$name lost its interactive regions", parent.allViews.count { it.isClickable } >= 4)
    }

    @Test fun enlargedFontKeepsCountdownAndCountsReadable() {
        val originalScale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setFontScale(1.6f)
            draw("compact-font", compact = true, width = 224, height = 110, late = true, warningStart = true)
            draw("large-font", width = 224, height = 230, dark = true)
        } finally {
            RuntimeEnvironment.setFontScale(originalScale)
        }
    }

    @Test fun standardAndCompactInflateInBothThemes() {
        draw("large-light")
        draw("large-dark", dark = true)
        draw("compact-light", compact = true)
        draw("compact-dark", compact = true, dark = true)
    }

    @Test fun emptyNarrowWarningAndFullCards() {
        draw("empty-light", empty = true)
        draw("large-narrow", height = 230, width = 224)
        draw("compact-narrow", compact = true, width = 224, height = 110)
        draw("warning-dark", dark = true, late = true)
        draw("compact-warning", compact = true, width = 224, height = 110, late = true)
        draw("full-dark", dark = true, done = 3, late = true)
    }
}
