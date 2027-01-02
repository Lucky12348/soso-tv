package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle

/** The subtitles of mpv, when the picture goes straight to the screen and mpv cannot write on it. */
@Composable
fun SubtitleOverlay(player: OwnTVPlayer, modifier: Modifier = Modifier) {
    val text by player.subText.collectAsStateWithLifecycle()
    val size by koinInject<SettingsRepository>().subtitleScaleMpv.collectAsStateWithLifecycle(SubtitleStyle.SCALE_DEFAULT)
    val line = text ?: return
    Box(modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 56.dp), contentAlignment = Alignment.BottomCenter) {
        Text(
            text = line,
            textAlign = TextAlign.Center,
            style = TextStyle(
                color = Color.White,
                fontSize = (24 * size).sp,
                lineHeight = (30 * size).sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                shadow = Shadow(Color.Black, Offset(0f, 2f), blurRadius = 6f),
                textDirection = if (isRtlSubtitle(line)) TextDirection.Rtl else TextDirection.Ltr,
            ),
            modifier = Modifier.widthIn(max = 1100.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}

/** Whether a line reads from right to left: it has more Arabic or Hebrew letters than Latin ones. */
internal fun isRtlSubtitle(text: String): Boolean {
    var rtl = 0
    var ltr = 0
    for (c in text) when (Character.getDirectionality(c)) {
        Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtl++
        Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltr++
    }
    return rtl > ltr
}
