package tv.own.owntv.soso.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

/** A tap, for those who use the app with a finger or a mouse. */
@Composable
fun Modifier.tap(onTap: () -> Unit): Modifier {
    val latest by rememberUpdatedState(onTap)
    return pointerInput(Unit) { detectTapGestures { latest() } }
}

/** The gold frame of what is chosen. */
@Composable
fun Modifier.chosenFrame(on: Boolean, shape: Shape, width: Double = 0.35): Modifier = if (on) border(u(width), SosoColors.Gold, shape) else this

/** A round button. [on] is the choice in force, [chosen] the one the remote is on. */
@Composable
fun PillButton(name: String, chosen: Boolean, modifier: Modifier = Modifier, on: Boolean = false, size: Double = 1.5, icon: SosoIcon? = null, onTap: () -> Unit) {
    val ink = if (chosen) SosoColors.Ground else Color.White
    Row(
        modifier.height(u(size * 2.5)).clip(CircleShape)
            .background(if (chosen) SosoColors.Gold else if (on) Color.White.copy(alpha = 0.3f) else SosoColors.Chip.copy(alpha = 0.92f))
            .tap(onTap).padding(horizontal = u(size * 1.15)),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(u(0.7)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { SosoIconView(it, u(size * 1.25), color = ink) }
        Line(name, size, weight = 600, color = ink)
    }
}

/** How far something has been watched. */
@Composable
fun ProgressLine(part: Float, modifier: Modifier = Modifier, height: Double = 0.4) {
    Box(modifier.fillMaxWidth().height(u(height)).background(Color.White.copy(alpha = 0.2f))) {
        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).height(u(height)).background(SosoColors.Gold))
    }
}

/** An upright picture with its title below it. */
@Composable
fun PosterCard(title: String, sub: String, picture: String?, chosen: Boolean, modifier: Modifier = Modifier, progress: Float? = null, onTap: () -> Unit) {
    Column(modifier.width(u(POSTER_WIDTH)).tap(onTap)) {
        PictureCard(picture, chosen, Modifier.fillMaxWidth().height(u(16.2)), progress)
        Line(title, 1.3, Modifier.padding(start = u(0.5), top = u(0.5)), 600)
        Line(sub, 1.1, Modifier.padding(start = u(0.5)), color = SosoColors.Faint)
    }
}

const val POSTER_WIDTH = 11.6

/** A wide picture with its title on it. */
@Composable
fun WideCard(title: String, sub: String, picture: String?, chosen: Boolean, modifier: Modifier = Modifier, progress: Float? = null, onTap: () -> Unit) {
    PictureCard(picture, chosen, modifier.width(u(WIDE_WIDTH)).height(u(12.6)).tap(onTap), progress) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 0.9f to SosoColors.Ground.copy(alpha = 0.92f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = u(1.1), vertical = u(1.1))) {
            Line(title, 1.55, weight = 600)
            Line(sub, 1.2, color = SosoColors.Soft)
        }
    }
}

const val WIDE_WIDTH = 22.2

@Composable
fun PictureCard(picture: String?, chosen: Boolean, modifier: Modifier = Modifier, progress: Float? = null, icon: SosoIcon = SosoIcon.FILM, over: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.chosenFrame(chosen, RoundedCornerShape(u(1.2))).padding(u(0.5)).clip(RoundedCornerShape(u(0.8))).background(SosoColors.Panel)) {
        // Seen while the picture loads, or when there is none.
        SosoIconView(icon, u(3.4), Modifier.align(Alignment.Center).offset(y = u(-1)), SosoColors.Track)
        if (picture != null) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        over()
        progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
    }
}

/** Something to say in place of a list. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = SosoColors.Soft, style = sosoText(1.7, line = 1.5), overflow = TextOverflow.Ellipsis)
}
