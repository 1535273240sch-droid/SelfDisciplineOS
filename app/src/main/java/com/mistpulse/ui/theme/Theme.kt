package com.mistpulse.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

@Immutable
data class MistColors(
    val dark: Boolean,
    val start: Color, val mid: Color, val end: Color,
    val inner: Color, val checked: Color,
    val rimLight: Color, val rimShade: Color,
    val accent: Color, val accentEnd: Color,
    val text: Color, val secondary: Color, val muted: Color, val warning: Color,
    val dots: List<Color>,
) {
    val gradient get() = Brush.linearGradient(listOf(start, mid, end))
    val rim get() = Brush.linearGradient(listOf(rimLight, rimShade))
    val primaryBrush get() = Brush.linearGradient(listOf(accent, accentEnd))
    val onAccent get() = if (dark) Color(0xFF20182F) else Color(0xFFF8F6FF)
    val button get() = if (dark) Color(0xFFB9A6EA) else Color(0xFF7057A8)
    val stroke get() = secondary.copy(alpha = if (dark) .28f else .18f)
    val scheme by lazy {
        if (dark) darkColorScheme(
            primary = button, onPrimary = onAccent, primaryContainer = end, onPrimaryContainer = text,
            secondary = accentEnd, background = start, surface = mid, surfaceContainerHigh = end,
            onSurface = text, onBackground = text, onSurfaceVariant = secondary, error = warning,
        ) else lightColorScheme(
            primary = button, onPrimary = onAccent, primaryContainer = end, onPrimaryContainer = text,
            secondary = accent, background = start, surface = mid, surfaceContainerHigh = mid,
            onSurface = text, onBackground = text, onSurfaceVariant = secondary, error = warning,
        )
    }
}

val CoolMist = MistColors(
    false, Color(0xFFDCE1E9), Color(0xFFE6E6F0), Color(0xFFD7CFE6),
    Color(0xFFF3F5F8).copy(alpha = .62f), Color(0xFFECE9F5).copy(alpha = .45f),
    Color.White.copy(alpha = .68f), Color(0xFF7A63B8).copy(alpha = .22f),
    Color(0xFF7A63B8), Color(0xFFA592D9), Color(0xFF1E212B), Color(0xFF63697A),
    Color(0xFF8F95A6), Color(0xFFC84B78),
    listOf(Color(0xFF7A63B8), Color(0xFF5F78A8), Color(0xFF9A6CA6)),
)

val DuskMist = MistColors(
    true, Color(0xFF1B1D24), Color(0xFF232130), Color(0xFF2E2540),
    Color.White.copy(alpha = .07f), Color(0xFF9E86E0).copy(alpha = .1f),
    Color.White.copy(alpha = .16f), Color(0xFFB59EF0).copy(alpha = .28f),
    Color(0xFF9E86E0), Color(0xFFC5B4F2), Color(0xFFEFF1F6), Color(0xFF9498AC),
    Color(0xFF63677A), Color(0xFFE85D88),
    listOf(Color(0xFFA68EE6), Color(0xFF7DA0DC), Color(0xFFC68ED6)),
)

fun mistColors(mode: String, systemDark: Boolean) =
    if (mode == "DARK" || mode == "SYSTEM" && systemDark) DuskMist else CoolMist

fun Configuration.colorsFor(mode: String) = mistColors(
    mode, uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
)

fun Context.colorsFor(mode: String) = resources.configuration.colorsFor(mode)

private val LocalMist = staticCompositionLocalOf { CoolMist }
val mist: MistColors @Composable get() = LocalMist.current

@Composable
fun MistTheme(mode: String, content: @Composable () -> Unit) {
    val colors = mistColors(mode, isSystemInDarkTheme())
    MaterialTheme(colorScheme = colors.scheme) {
        CompositionLocalProvider(
            LocalMist provides colors,
            LocalContentColor provides colors.text,
            LocalTextStyle provides LocalTextStyle.current.copy(
                color = Color.Unspecified, fontFeatureSettings = "tnum", fontFamily = FontFamily.SansSerif,
                letterSpacing = 0.sp,
            ),
            content = content,
        )
    }
}
