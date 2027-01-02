package tv.own.owntv.soso.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import java.util.Locale
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.TrackOption
import tv.own.owntv.soso.subtitles.EpisodeSubtitles
import tv.own.owntv.soso.subtitles.texts
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.PillButton
import tv.own.owntv.soso.ui.SheetLine
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoUnits
import tv.own.owntv.soso.ui.clockText
import tv.own.owntv.soso.ui.follow
import tv.own.owntv.soso.ui.rememberNow
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

/** A line of a menu. [on] is null for what is done rather than chosen. [long] is a sentence, which may take two lines. [header] is written above it, [tag] at its end. [side] is what left (-1) and right (1) do on it. */
class MenuLine(val name: String, val on: Boolean?, val header: String? = null, val tag: String? = null, val side: ((Int) -> Unit)? = null, val long: Boolean = false, val run: () -> Unit)

/** What the bar tells about what plays. [part] is how far it is, null when unknown. */
class BarText(
    val title: String,
    val badge: String? = null,
    val line: String? = null,
    val after: String? = null,
    val start: String? = null,
    val end: String? = null,
    val part: Float? = null,
)

/** The bar at the bottom of the picture. [pill] is the chosen button, null when it is the timeline. Without [pills] it only tells. */
@Composable
fun PlayerBar(text: BarText, pills: List<BarPill>, pill: Int?, modifier: Modifier = Modifier, onTimeline: Boolean = false, logo: @Composable (() -> Unit)? = null) {
    SosoUnits(modifier) {
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to SosoColors.Ground.copy(alpha = 0.82f), 1f to SosoColors.Ground.copy(alpha = 0.96f)))
                .padding(start = u(4), end = u(4), top = u(7), bottom = u(2.6)),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(u(1.6)), verticalAlignment = Alignment.CenterVertically) {
                logo?.let { Box(Modifier.width(u(9.6)).height(u(5.8)).clip(RoundedCornerShape(u(0.7)))) { it() } }
                Column(Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.CenterVertically) {
                        Line(text.title, 2.5, Modifier.weight(1f, fill = false), 600)
                        text.badge?.let { Line(it, 1.4, color = SosoColors.Gold, weight = 500) }
                    }
                    text.line?.let { Line(it, 1.6, color = SosoColors.Soft) }
                }
                Line(clockText(rememberNow()), 2.1, weight = 500)
            }
            text.part?.let { part ->
                Row(Modifier.padding(top = u(1.3)).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.CenterVertically) {
                    text.start?.let { Line(it, 1.4, color = if (onTimeline) SosoColors.Gold else SosoColors.Soft) }
                    Box(Modifier.weight(1f).height(u(1.8)), contentAlignment = Alignment.CenterStart) {
                        val thick = u(if (onTimeline) 0.8 else 0.5)
                        Box(Modifier.fillMaxWidth().height(thick).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
                            Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(SosoColors.Gold))
                        }
                        if (onTimeline) {
                            Box(Modifier.fillMaxWidth(part.coerceIn(0.01f, 1f)), contentAlignment = Alignment.CenterEnd) { Box(Modifier.size(u(1.8)).background(Color.White, CircleShape)) }
                        }
                    }
                    text.end?.let { Line(it, 1.4, color = SosoColors.Soft) }
                }
            }
            text.after?.let { Line(it, 1.35, Modifier.padding(top = u(0.5)), color = SosoColors.Faint) }
            if (pills.isNotEmpty()) {
                Row(Modifier.padding(top = u(1.3)), horizontalArrangement = Arrangement.spacedBy(u(0.9))) {
                    pills.forEachIndexed { i, p -> PillButton(p.name, i == pill, on = p.on, size = 1.45, icon = p.icon, onTap = p.run) }
                }
            }
        }
    }
}

/** A list that comes in from a side of the picture. */
@Composable
fun PlayerSheet(atEnd: Boolean, width: Double, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    SosoUnits(modifier) {
        val shade = SosoColors.Ground
        Column(
            Modifier.align(if (atEnd) Alignment.TopEnd else Alignment.TopStart).width(u(width)).fillMaxHeight()
                .background(
                    if (atEnd) Brush.horizontalGradient(0f to Color.Transparent, 0.14f to shade.copy(alpha = 0.9f), 1f to shade.copy(alpha = 0.97f))
                    else Brush.horizontalGradient(0f to shade.copy(alpha = 0.97f), 0.86f to shade.copy(alpha = 0.9f), 1f to Color.Transparent),
                )
                .padding(start = u(if (atEnd) 7.0 else 3.0), end = u(if (atEnd) 3.0 else 7.0), top = u(3), bottom = u(2)),
            content = content,
        )
    }
}

@Composable
fun PlayerMenu(title: String, lines: List<MenuLine>, at: Int, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(at) { list.follow(at) }
    PlayerSheet(atEnd = true, width = 40.0, modifier) {
        Line(title, 2.1, Modifier.padding(start = u(0.8), bottom = u(1.2)), 600)
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(u(0.3))) {
            itemsIndexed(lines) { i, line ->
                Column {
                    line.header?.let { Line(it, 1.35, Modifier.padding(start = u(0.8), top = u(if (i == 0) 0.0 else 1.4), bottom = u(0.5)), 600, SosoColors.Gold) }
                    SheetLine(i == at, height = if (line.long) 5.8 else 4.0, onTap = line.run) {
                        line.on?.let { on ->
                            Box(Modifier.size(u(1.6)).border(u(0.18), if (on) SosoColors.Gold else SosoColors.Faint, CircleShape), contentAlignment = Alignment.Center) {
                                if (on) Box(Modifier.size(u(0.8)).background(SosoColors.Gold, CircleShape))
                            }
                        }
                        Text(line.name, Modifier.weight(1f), Color.White, style = sosoText(1.6, 500, line = 1.3), maxLines = if (line.long) 2 else 1, overflow = TextOverflow.Ellipsis)
                        line.tag?.let { Line(it, 1.25, Modifier.padding(start = u(1)), 400, SosoColors.Soft) }
                    }
                }
            }
        }
    }
}

/** In the middle of the picture, when there is nothing to see. */
@Composable
fun PlayerNotice(title: String, text: String?, pills: List<BarPill>, pill: Int, modifier: Modifier = Modifier) {
    SosoUnits(modifier) {
        Column(
            Modifier.align(Alignment.Center).clip(RoundedCornerShape(u(1.6))).background(SosoColors.Panel.copy(alpha = 0.95f)).padding(u(3)).widthIn(max = u(54)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Line(title, 2.2, weight = 600)
            text?.let { Text(it, Modifier.padding(top = u(0.8)), SosoColors.Soft, style = sosoText(1.5, line = 1.45), textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            Row(Modifier.padding(top = u(2)), horizontalArrangement = Arrangement.spacedBy(u(0.9))) {
                pills.forEachIndexed { i, p -> PillButton(p.name, i == pill, size = 1.5, icon = p.icon, onTap = p.run) }
            }
        }
    }
}

/** A ring that turns, for a wait. */
@Composable
fun Turning(modifier: Modifier = Modifier, text: String? = null) {
    SosoUnits(modifier) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u(1.4))) {
            val turn by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(1_000, easing = LinearEasing)))
            Canvas(Modifier.size(u(5))) {
                val line = Stroke(size.width * 0.09f, cap = StrokeCap.Round)
                drawArc(Color.White.copy(alpha = 0.25f), 0f, 360f, false, style = line)
                drawArc(SosoColors.Gold, turn, 90f, false, style = line)
            }
            text?.let { Line(it, 1.5, color = SosoColors.Soft) }
        }
    }
}

/** A small card in the corner: what comes next, or a part that can be skipped. */
@Composable
fun CornerCard(title: String?, text: String?, pills: List<BarPill>, pill: Int, modifier: Modifier = Modifier) {
    SosoUnits(modifier) {
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = u(4), bottom = u(5)).widthIn(max = u(40))
                .then(if (title != null) Modifier.clip(RoundedCornerShape(u(1.2))).background(SosoColors.Panel.copy(alpha = 0.94f)).padding(u(1.8)) else Modifier),
        ) {
            title?.let { Line(it, 1.35, color = SosoColors.Gold, weight = 600) }
            text?.let { Line(it, 1.8, Modifier.padding(top = u(0.3), bottom = u(1.2)), 600) }
            Row(horizontalArrangement = Arrangement.spacedBy(u(0.9))) {
                pills.forEachIndexed { i, p -> PillButton(p.name, i == pill, size = 1.45, icon = p.icon, onTap = p.run) }
            }
        }
    }
}

/** The sounds and subtitles on offer, as the lines of a menu. */
@Composable
fun trackLines(engine: PlaybackEngine, onDone: () -> Unit, onSubtitles: (none: Boolean) -> Unit = {}): List<MenuLine> {
    val audio = engine.audioTracks()
    val texts = engine.texts()
    val sound = stringResource(R.string.soso_player_sound)
    val subtitles = stringResource(R.string.soso_player_subtitles)
    val none = stringResource(R.string.soso_player_subtitles_none)
    val soundNames = trackNames(audio, sound)
    val textNames = trackNames(texts, subtitles)
    return audio.mapIndexed { i, t -> MenuLine(soundNames[i], t.selected, sound.takeIf { i == 0 }) { engine.selectAudio(t.mpvId); onDone() } } +
        (if (texts.isEmpty()) emptyList() else listOf(MenuLine(none, texts.none { it.selected }, subtitles) { engine.disableSubtitles(); onSubtitles(true); onDone() })) +
        texts.mapIndexed { i, t -> MenuLine(textNames[i], t.selected, tag = stringResource(R.string.soso_subtitles_online).takeIf { EpisodeSubtitles.isOnline(t) }) { engine.selectSubtitle(t.mpvId); onSubtitles(false); onDone() } }
}

/** The language when it is told, followed by what the source wrote when two would read the same. */
private fun trackNames(tracks: List<TrackOption>, kind: String): List<String> {
    val languages = tracks.map { languageName(if (EpisodeSubtitles.isOnline(it)) EpisodeSubtitles.languageOf(it) else it.lang) }
    return tracks.mapIndexed { i, t ->
        val written = if (EpisodeSubtitles.isOnline(t)) null else t.label.trim().ifEmpty { null }
        val language = languages[i]
        when {
            language == null -> written ?: "$kind ${i + 1}"
            languages.count { it == language } == 1 -> language
            else -> "$language · ${written?.takeIf { !it.equals(language, true) } ?: (i + 1)}"
        }
    }
}

fun languageName(code: String?): String? {
    val tag = code?.trim()?.ifEmpty { null }?.takeIf { it != "und" } ?: return null
    val name = Locale.forLanguageTag(tag).getDisplayLanguage(Locale.getDefault())
    return name.takeIf { it.isNotBlank() && !it.equals(tag, true) }?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

/** "1:02:33", or "4:05" under an hour. */
fun clockOf(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
}

/** True once [waiting] has lasted long enough to be worth showing. */
@Composable
fun lasting(waiting: Boolean, ms: Long = 900): Boolean {
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) { long = false; if (waiting) { delay(ms); long = true } }
    return long && waiting
}
