package tv.own.owntv.soso.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource

/** What the app is doing, and how far it is. [part] is null when nobody can tell: the bar then goes back and forth. */
@Composable
fun WaitingCard(@DrawableRes face: Int, title: String, detail: String, part: Float?, modifier: Modifier = Modifier) {
    val time = rememberInfiniteTransition()
    val hop by time.animateFloat(0f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse))
    val turn by time.animateFloat(0f, 1f, infiniteRepeatable(tween(1_100), RepeatMode.Reverse))
    val done by animateFloatAsState(part ?: 0f, tween(300))
    Column(
        modifier.width(u(40)).border(u(0.9), SosoColors.Ground, RoundedCornerShape(u(2.3))).padding(u(0.9)).background(SosoColors.Panel, RoundedCornerShape(u(1.4))).padding(horizontal = u(2.4), vertical = u(2)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painterResource(face), null,
            Modifier.size(u(7)).graphicsLayer {
                translationY = -hop * size.height * 0.12f
                rotationZ = (turn - 0.5f) * 10f
            },
        )
        Line(title, 2.1, Modifier.padding(top = u(1)), 600)
        Line(detail, 1.4, Modifier.padding(top = u(0.2), bottom = u(1.2)), color = SosoColors.Soft)
        Box(Modifier.fillMaxWidth().height(u(0.7)).clip(CircleShape).background(SosoColors.Track)) {
            Box(
                Modifier.fillMaxWidth(if (part == null) 0.3f else done.coerceIn(0.02f, 1f)).fillMaxHeight()
                    .graphicsLayer { if (part == null) translationX = turn * size.width * 2.33f }
                    .background(SosoColors.Gold, CircleShape),
            )
        }
    }
}

/** Where a light passes over what is not there yet, from 0 to 1. */
@Composable
private fun rememberLight(): State<Float> = rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1_600, easing = LinearEasing)))

private fun Modifier.lit(light: State<Float>, place: Float): Modifier = drawBehind {
    drawRect(SosoColors.Panel)
    // The light crosses the page, not each shape on its own.
    val x = (light.value * 1.6f - 0.3f - place) * size.width * 9
    drawRect(Brush.linearGradient(listOf(Color.Transparent, SosoColors.Track, Color.Transparent), Offset(x - size.width, 0f), Offset(x + size.width, size.height * 0.4f)))
}

/** Posters that are still to come. */
@Composable
fun PosterShadows(modifier: Modifier = Modifier, lines: Int = 2, columns: Int = 8) {
    val light = rememberLight()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(u(2.4))) {
        repeat(lines) {
            Row(horizontalArrangement = Arrangement.spacedBy(u(1.6))) {
                repeat(columns) { c ->
                    Column(verticalArrangement = Arrangement.spacedBy(u(0.8))) {
                        Box(Modifier.width(u(10.6)).height(u(15.2)).clip(RoundedCornerShape(u(0.8))).lit(light, c / columns.toFloat()))
                        Box(Modifier.width(u(7.6)).height(u(1)).clip(CircleShape).lit(light, c / columns.toFloat()))
                    }
                }
            }
        }
    }
}

/** Lines of a list that are still to come. */
@Composable
fun LineShadows(modifier: Modifier = Modifier, lines: Int = 8) {
    val light = rememberLight()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(u(0.9))) {
        repeat(lines) { i ->
            Row(Modifier.padding(start = u(0.8)).height(u(4.5)), horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(u(3.9)).clip(CircleShape).lit(light, i / 16f))
                Box(Modifier.width(u(if (i % 3 == 1) 14 else 20)).height(u(1.4)).clip(CircleShape).lit(light, i / 16f))
            }
        }
    }
}
