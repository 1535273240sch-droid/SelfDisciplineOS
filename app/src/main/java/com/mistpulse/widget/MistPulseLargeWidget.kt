package com.mistpulse.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.mistpulse.domain.DaySnapshot
import com.mistpulse.mistApp
import com.mistpulse.ui.theme.colorsFor
import com.mistpulse.widget.theme.MistPulseGlanceTheme

abstract class MistWidget(private val compact: Boolean) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = null

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.mistApp
        val initial = app.cards.value ?: app.repository.snapshot()
        provideContent {
            val state by app.cards.collectAsState()
            val snapshot: DaySnapshot = state ?: initial
            val config by app.deviceConfiguration.collectAsState()
            val colors = config.colorsFor(snapshot.settings.themeMode)
            MistPulseGlanceTheme(colors, config) { PulseCard(snapshot, colors, compact) }
        }
    }
}

class MistPulseLargeWidget : MistWidget(false)

class LargeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = MistPulseLargeWidget()
}
