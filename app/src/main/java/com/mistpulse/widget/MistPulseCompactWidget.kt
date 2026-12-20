package com.mistpulse.widget

import androidx.glance.appwidget.GlanceAppWidgetReceiver

class MistPulseCompactWidget : MistWidget(true)

class CompactWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = MistPulseCompactWidget()
}
