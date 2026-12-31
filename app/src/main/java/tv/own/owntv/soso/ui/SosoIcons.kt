package tv.own.owntv.soso.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp

/** Line drawings on a 24 by 24 grid. */
enum class SosoIcon(internal val path: String) {
    TV("M4 7h16v11H4zM8 3l4 4 4-4M9 21h6"),
    FILM("M3 9h18v11H3zM3 9l1-4 17-2v3L3 9M8 5l2 3M14 4l2 3"),
    SERIES("M7 3h14v11H7zM3 8v11h14M12 6v5l4-2.5z"),
    SEARCH("M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13M15.5 15.5L21 21"),
    PEOPLE("M9 4a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7M2.5 20c0-4 3-6 6.5-6s6.5 2 6.5 6M16 4.5a3.2 3.2 0 0 1 0 6.2M18 14.5c2.3 .8 3.5 2.7 3.5 5.5"),
    SETTINGS("M4 7h9M17 7h3M4 17h3M11 17h9M15 5v4M9 15v4"),
    STAR("M12 2.5l2.9 6.2 6.8 .8-5 4.6 1.3 6.7-6-3.3-6 3.3 1.3-6.7-5-4.6 6.8-.8z"),
    BALL("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 8l3.8 2.8-1.4 4.4H9.6l-1.4-4.4zM12 3v5M20.6 9.5l-4.8 1.3M17 19.5l-2.6-4.3M7 19.5l2.6-4.3M3.4 9.5l4.8 1.3"),
    MOON("M20 14A8.5 8.5 0 1 1 10 4a7 7 0 0 0 10 10M17 4v4M15 6h4"),
    NOTE("M9 18V5l11-2v13M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0M20 16a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0"),
    BALLOON("M12 3a6 7 0 0 1 6 7c0 3-3 6-6 6s-6-3-6-6a6 7 0 0 1 6-7M12 16l-1.5 2h3zM12 18c0 2-2 1.5-2 4"),
    GLOBE("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M3 12h18M12 3c5 5 5 13 0 18M12 3c-5 5-5 13 0 18"),
    STACK("M12 3l9 5-9 5-9-5zM3 12.5l9 5 9-5M3 17l9 5 9-5"),
    PHONE("M8 2.5h8a1.5 1.5 0 0 1 1.5 1.5v16a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 20V4A1.5 1.5 0 0 1 8 2.5M10.5 18.5h3"),
    HIDDEN("M2.5 12c2.5-4 5.7-6 9.5-6s7 2 9.5 6c-2.5 4-5.7 6-9.5 6s-7-2-9.5-6M12 9.2a2.8 2.8 0 1 0 0 5.6 2.8 2.8 0 0 0 0-5.6M4 20L20 4"),
    UPDATE("M12 3v12M7 10.5l5 5 5-5M4 20h16"),
    NEWS("M4 5h13v14H4zM17 9h3v8a2 2 0 0 1-3 2M7 9h7M7 12h7M7 15h4"),
}

@Composable
fun SosoIconView(icon: SosoIcon, size: Dp, modifier: Modifier = Modifier, color: Color = Color.White, filled: Boolean = false) {
    val path = remember(icon) { PathParser().parsePathString(icon.path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, this.size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, color, style = if (filled) Fill else Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
