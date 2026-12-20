package com.mistpulse.widget.theme

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.remember
import androidx.glance.GlanceTheme
import androidx.glance.material3.ColorProviders
import com.mistpulse.ui.theme.MistColors

@Composable
fun MistPulseGlanceTheme(colors: MistColors, config: Configuration, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalConfiguration provides config) {
        GlanceTheme(colors = remember(colors) { ColorProviders(colors.scheme) }, content = content)
    }
}
