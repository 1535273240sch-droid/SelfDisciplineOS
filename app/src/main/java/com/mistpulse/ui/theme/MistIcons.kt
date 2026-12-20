package com.mistpulse.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The few specialty line icons we need, without bundling thousands of unused glyphs. */
object MistIcons {
    private fun outline(name: String, data: String, width: Float = 1.85f) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            ).build()

    val Widgets = outline("Widgets",
        "M4 3H9Q10 3 10 4V9Q10 10 9 10H4Q3 10 3 9V4Q3 3 4 3Z " +
            "M15 3H20Q21 3 21 4V9Q21 10 20 10H15Q14 10 14 9V4Q14 3 15 3Z " +
            "M4 14H9Q10 14 10 15V20Q10 21 9 21H4Q3 21 3 20V15Q3 14 4 14Z M14 17.5H21M17.5 14V21")
    val Remove = outline("Remove", "M5 12H19", 2.2f)
    val Alarm = outline("Alarm", "M4 13A8 8 0 1 0 20 13A8 8 0 1 0 4 13M12 8V13L15.2 15M3 6L7 2M17 2L21 6M6 19L4 21M18 19L20 21")
    val Message = outline("Message", "M5 4H19Q21 4 21 6V15Q21 17 19 17H10L4 21V17Q3 17 3 15V6Q3 4 5 4ZM7 9H17M7 13H13")
    val NightsStay = outline("NightsStay", "M11 3A9 9 0 1 0 21 14A7.5 7.5 0 0 1 11 3ZM18 3V9M15 6H21")
    val DeleteOutline = outline("Delete", "M4 6H20M9 6V3H15V6M6 6L7 20Q7 21 8 21H16Q17 21 17 20L18 6M10 10L10.4 17M14 10L13.6 17")
}
