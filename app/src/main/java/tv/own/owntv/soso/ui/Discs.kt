package tv.own.owntv.soso.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

/** One stroke of a [Disc]: white, or in the color of the disc when [cut]. Filled when [width] is 0. */
internal class Mark(val path: String, val width: Float = 0f, val cut: Boolean = false, val turn: Float = 0f)

private fun circle(x: Float, y: Float, r: Float) = oval(x, y, r, r)

private fun oval(x: Float, y: Float, rx: Float, ry: Float) = "M${x - rx} ${y}a$rx $ry 0 1 0 ${2 * rx} 0a$rx $ry 0 1 0 ${-2 * rx} 0z"

/** What a category is about: a white shape on a colored disc, on a 48 by 48 grid. */
enum class Disc(val color: Color, internal vararg val marks: Mark) {
    FAVORITES(Color(0xFFF2B72C), Mark("M24 9l4.6 9.6 10.4 1.4-7.6 7.3 1.9 10.4L24 32.6l-9.3 5.1 1.9-10.4L9 20l10.4-1.4z")),
    CINEMA(
        Color(0xFFC4314B),
        Mark("M13 21h22a3 3 0 0 1 3 3v12a3 3 0 0 1-3 3H13a3 3 0 0 1-3-3V24a3 3 0 0 1 3-3z"),
        Mark("M11.5 12.5h25v6.5h-26.5v-5z", turn = -13f),
        Mark("M15 12.5l4 6.5M22 12.5l4 6.5M29 12.5l4 6.5", 2.6f, cut = true, turn = -13f),
    ),
    SPORT(
        Color(0xFF2E9E5B),
        Mark(circle(24f, 24f, 14.5f)),
        Mark("M24 17.5l6.2 4.5-2.4 7.3h-7.6L17.8 22z", cut = true),
        Mark("M24 9.5v8M38 20l-7.8 2M33 36l-5.2-6.7M15 36l5.2-6.7M10 20l7.8 2", 2.2f, cut = true),
    ),
    NEWS(
        Color(0xFF2F7BD9),
        Mark("M24 8a5.5 5.5 0 0 1 5.5 5.5v9a5.5 5.5 0 0 1-11 0v-9A5.5 5.5 0 0 1 24 8z"),
        Mark("M13 23a11 11 0 0 0 22 0M24 34v6M17.5 40h13", 3f),
    ),
    DOCUMENTARY(
        Color(0xFF128C93),
        Mark(circle(24f, 24f, 14.5f)), Mark("M31 17l-4.4 9.6L17 31l4.4-9.6z", cut = true), Mark(circle(24f, 24f, 1.8f)),
    ),
    KIDS(
        Color(0xFFE5793A),
        Mark(oval(24f, 19.5f, 10.5f, 12f)), Mark("M24 31l-3 4h6z"), Mark("M24 35c0 3.5-3 2.5-3 6", 2.2f),
    ),
    MUSIC(
        Color(0xFF8A4FD0),
        Mark("M19 33V13l17-3.5V29", 3.6f), Mark(oval(15.5f, 33.5f, 5f, 4.2f)), Mark(oval(32.5f, 29.5f, 5f, 4.2f)),
    ),
    CULTURE(
        Color(0xFF9A6B3F),
        Mark("M24 9l15 8v2.5H9V17z"), Mark("M13.5 22v11M20.5 22v11M27.5 22v11M34.5 22v11", 3.4f), Mark("M10 36.5h28", 3.6f),
    ),
    ENTERTAINMENT(
        Color(0xFFD9466F),
        Mark("M24 8l3.8 12.2L40 24l-12.2 3.8L24 40l-3.8-12.2L8 24l12.2-3.8z"),
    ),
    GENERAL(
        Color(0xFF5A6FA8),
        Mark("M12.5 15h23a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3h-23a3 3 0 0 1-3-3V18a3 3 0 0 1 3-3z"),
        Mark("M17.5 8.5L24 15l6.5-6.5", 2.8f), Mark("M21 20.5v9l7.5-4.5z", cut = true), Mark("M18 39.5h12", 3f),
    ),
    EVERYTHING(
        Color(0xFF4A5468),
        Mark(square(11f, 11f)), Mark(square(25.5f, 11f)), Mark(square(11f, 25.5f)), Mark(square(25.5f, 25.5f)),
    ),
}

private fun square(x: Float, y: Float) = "M${x + 3} ${y}h5.5a3 3 0 0 1 3 3v5.5a3 3 0 0 1-3 3h-5.5a3 3 0 0 1-3-3v-5.5a3 3 0 0 1 3-3z"

@Composable
fun DiscView(disc: Disc, size: Dp, modifier: Modifier = Modifier) {
    val paths = remember(disc) { disc.marks.map { it to PathParser().parsePathString(it.path).toPath() } }
    Canvas(modifier.size(size)) {
        drawCircle(disc.color)
        scale(this.size.width / 48f, this.size.height / 48f, pivot = Offset.Zero) {
            scale(0.82f, 0.82f, pivot = Offset(24f, 24f)) {
                paths.forEach { (mark, path) ->
                    rotate(mark.turn, Offset(10f, 20f)) {
                        drawPath(
                            path, if (mark.cut) disc.color else Color.White,
                            style = if (mark.width == 0f) Fill else Stroke(mark.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }
            }
        }
    }
}

/** What stands before a name: a round picture, a disc, or a picture that carries a small disc. */
sealed interface RowArt {
    data class Picture(@DrawableRes val id: Int, val badge: Disc? = null) : RowArt
    data class Theme(val disc: Disc) : RowArt
    data class Drawing(val icon: SosoIcon) : RowArt
    /** A name in two short lines, each in its color. */
    data class Words(val lines: List<Pair<String, Color>>, val ground: Color) : RowArt
    /** Shown whole, whatever its outline. */
    data class Face(@DrawableRes val id: Int) : RowArt
}

@Composable
fun RowArtView(art: RowArt, modifier: Modifier = Modifier, size: Double = 3.9) {
    Box(modifier.size(u(size))) {
        when (art) {
            is RowArt.Theme -> DiscView(art.disc, u(size))
            is RowArt.Drawing -> Box(Modifier.size(u(size)).background(SosoColors.Chip, CircleShape), contentAlignment = Alignment.Center) { SosoIconView(art.icon, u(size * 0.55)) }
            is RowArt.Words -> Column(Modifier.size(u(size)).background(art.ground, CircleShape), Arrangement.Center, Alignment.CenterHorizontally) {
                art.lines.forEach { (word, color) -> Line(word, size * if (word.length > 4) 0.155 else 0.22, weight = 700, color = color) }
            }
            is RowArt.Face -> Image(painterResource(art.id), null, Modifier.size(u(size)))
            is RowArt.Picture -> {
                Image(painterResource(art.id), null, Modifier.size(u(size)).clip(CircleShape), contentScale = ContentScale.Crop)
                art.badge?.let {
                    Box(Modifier.align(Alignment.BottomEnd).offset(x = u(size * 0.17), y = u(size * 0.11)).background(SosoColors.Ground, CircleShape).padding(u(size * 0.05))) {
                        DiscView(it, u(size * 0.5))
                    }
                }
            }
        }
    }
}
