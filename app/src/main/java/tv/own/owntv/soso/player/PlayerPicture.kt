package tv.own.owntv.soso.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.player.MpvPlaybackEngine
import tv.own.owntv.player.MpvVideoSurface
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.StreamHdrMode
import tv.own.owntv.player.StreamInfoValue
import tv.own.owntv.player.SubtitleOverlay
import tv.own.owntv.soso.SosoSettings

/** The picture of whichever engine plays, with the subtitles the app draws itself. [alone] leaves the television's own rate as it is, in a small window. */
@Composable
fun PlayerPicture(onExo: Boolean, preview: LivePreviewEngine, player: OwnTVPlayer, alone: Boolean, modifier: Modifier = Modifier, settings: SettingsRepository = koinInject(), soso: SosoSettings = koinInject()) {
    val films by settings.autoFrameRateFilms.collectAsStateWithLifecycle(false)
    val live by settings.autoFrameRateLive.collectAsStateWithLifecycle(false)
    val resolution by settings.afrMatchResolution.collectAsStateWithLifecycle(false)
    val pause by settings.afrPauseSecs.collectAsStateWithLifecycle(0)
    val sharp = rememberSharp(onExo, preview, player, soso)
    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (onExo) {
            ExoPreviewSurface(preview, Modifier.fillMaxSize(), keepAwake = true, autoFrameRate = live && !alone, sharp = sharp)
        } else {
            MpvVideoSurface(
                player, Modifier.fillMaxSize(),
                autoFrameRateFilms = films && !alone, autoFrameRateLive = live && !alone,
                afrMatchResolution = resolution, afrHoldSecs = pause, sharp = sharp,
            )
            if (!alone) SubtitleOverlay(player, Modifier.fillMaxSize(), sizeScale = 1f)
        }
    }
}

/** True from the moment this television was not fast enough, until the app is opened again. */
private var tooSlow by mutableStateOf(false)

/** What to call when the picture can no longer be made clearer, or null to leave it alone: above Full HD, it has no need of it. */
@Composable
private fun rememberSharp(onExo: Boolean, preview: LivePreviewEngine, player: OwnTVPlayer, soso: SosoSettings): (() -> Unit)? {
    val wanted by soso.sharp.collectAsStateWithLifecycle()
    val size by (if (onExo) preview.videoSize else player.videoSize).collectAsStateWithLifecycle()
    var hdr by remember(onExo, size) { mutableStateOf(false) }
    LaunchedEffect(wanted, onExo, size) {
        if (!wanted || size == null) return@LaunchedEffect
        delay(1_200)
        val engine: PlaybackEngine = if (onExo) preview else MpvPlaybackEngine(player)
        hdr = engine.streamInfo().any { row -> (row.value as? StreamInfoValue.Hdr)?.let { it.mode != StreamHdrMode.SDR } == true }
    }
    val giveUp = remember { { tooSlow = true } }
    return giveUp.takeIf { wanted && !tooSlow && !hdr && (size?.second ?: 0) <= 1_088 }
}
