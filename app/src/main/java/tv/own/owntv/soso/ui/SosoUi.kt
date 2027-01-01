package tv.own.owntv.soso.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import java.util.Date
import kotlinx.coroutines.delay
import tv.own.owntv.R

object SosoColors {
    val Ground = Color(0xFF07090D)
    val Panel = Color(0xFF10141C)
    val Chip = Color(0xFF232A36)
    val Track = Color(0xFF2A313E)
    val Gold = Color(0xFFF2B92C)
    val Wine = Color(0xFF8C1730)
    val Soft = Color(0xFFD5DAE2)
    val Faint = Color(0xFFB9C0CC)
}

@OptIn(ExperimentalTextApi::class)
private fun readex(weight: Int) = Font(
    R.font.readex_pro_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Has Arabic letters drawn to match the Latin ones. */
private val Readex = FontFamily(readex(300), readex(400), readex(500), readex(600), readex(700))

/** One hundredth of the screen's width: every size of these screens is a multiple of it. */
private val LocalUnit = staticCompositionLocalOf { 9.6.dp }

@Composable
fun u(n: Double): Dp = LocalUnit.current * n.toFloat()

@Composable
fun u(n: Int): Dp = LocalUnit.current * n

@Composable
fun sosoText(size: Double, weight: Int = 400, line: Double = 1.3): TextStyle {
    val px = u(size)
    return with(LocalDensity.current) {
        TextStyle(fontFamily = Readex, fontWeight = FontWeight(weight), fontSize = px.toSp(), lineHeight = (px * line.toFloat()).toSp())
    }
}

/** One line of text, cut with an ellipsis. */
@Composable
fun Line(text: String, size: Double, modifier: Modifier = Modifier, weight: Int = 400, color: Color = Color.White, align: TextAlign? = null) {
    Text(text, modifier, color = color, style = sosoText(size, weight), textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Gives [u] its value: every size below is a share of the width this takes. */
@Composable
fun SosoUnits(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalUnit provides maxWidth / 100) { Box(Modifier.fillMaxSize(), content = content) }
    }
}

/** The whole screen, with [corner] beside the time: ground, picture behind, name and time above, a line of help below. */
@Composable
fun SosoScreen(title: String, profile: String, hint: String, modifier: Modifier = Modifier, hintAtStart: Boolean = false, corner: @Composable () -> Unit = {}, behind: @Composable BoxScope.() -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    SosoUnits(modifier.background(SosoColors.Ground)) {
        behind()
        Row(Modifier.padding(start = u(4), end = u(4), top = u(2.4)).fillMaxWidth().height(u(3.6)), verticalAlignment = Alignment.CenterVertically) {
            Brand()
            Spacer(Modifier.width(u(1.6)))
            Line(title, 1.7, Modifier.weight(1f), 500, SosoColors.Soft)
            corner()
            Line(profile, 1.4, Modifier.padding(horizontal = u(1.6)), color = SosoColors.Soft)
            Line(clockText(rememberNow()), 2.3, weight = 500)
        }
        content()
        Line(hint, 1.25, Modifier.align(if (hintAtStart) Alignment.BottomStart else Alignment.BottomCenter).padding(start = u(if (hintAtStart) 4.8 else 0.0), bottom = u(1)), color = SosoColors.Soft)
    }
}

@Composable
private fun Brand() {
    val first = stringResource(R.string.soso_brand_first)
    val second = stringResource(R.string.soso_brand_second)
    Text(
        buildAnnotatedString {
            append(first)
            withStyle(androidx.compose.ui.text.SpanStyle(color = SosoColors.Gold)) { append(second) }
        },
        color = Color.White, style = sosoText(2.3, 700), maxLines = 1,
    )
}

/** A picture that fills the screen, darkened enough to read on. */
@Composable
fun Scene(@DrawableRes picture: Int) {
    Image(painterResource(picture), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to SosoColors.Ground.copy(alpha = 0.8f), 0.45f to SosoColors.Ground.copy(alpha = 0.6f), 0.78f to SosoColors.Ground.copy(alpha = 0.96f))))
}

/** The time, renewed on the minute. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** In the 12 or 24 hour form set on the television. */
@Composable
fun clockText(ms: Long): String = android.text.format.DateFormat.getTimeFormat(LocalContext.current).format(Date(ms))

/** A length such as "1 h 48" or "52 min". */
@Composable
fun clockLength(ms: Long): String {
    val minutes = (ms / 60_000).toInt().coerceAtLeast(1)
    return if (minutes < 60) stringResource(R.string.soso_minutes, minutes) else stringResource(R.string.soso_hours, minutes / 60, minutes % 60)
}
