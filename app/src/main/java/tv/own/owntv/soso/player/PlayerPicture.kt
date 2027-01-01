package tv.own.owntv.soso.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.player.MpvVideoSurface
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.SubtitleOverlay

/** The picture of whichever engine plays, with the subtitles the app draws itself. [alone] leaves the television's own rate as it is, in a small window. */
@Composable
fun PlayerPicture(onExo: Boolean, preview: LivePreviewEngine, player: OwnTVPlayer, alone: Boolean, modifier: Modifier = Modifier, settings: SettingsRepository = koinInject()) {
    val films by settings.autoFrameRateFilms.collectAsStateWithLifecycle(false)
    val live by settings.autoFrameRateLive.collectAsStateWithLifecycle(false)
    val resolution by settings.afrMatchResolution.collectAsStateWithLifecycle(false)
    val pause by settings.afrPauseSecs.collectAsStateWithLifecycle(0)
    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (onExo) {
            ExoPreviewSurface(preview, Modifier.fillMaxSize(), keepAwake = true, autoFrameRate = live && !alone)
        } else {
            MpvVideoSurface(
                player, Modifier.fillMaxSize(),
                autoFrameRateFilms = films && !alone, autoFrameRateLive = live && !alone,
                afrMatchResolution = resolution, afrHoldSecs = pause,
            )
            if (!alone) SubtitleOverlay(player, Modifier.fillMaxSize(), sizeScale = 1f)
        }
    }
}
