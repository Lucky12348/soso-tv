package tv.own.owntv.di

import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import tv.own.owntv.core.player.PlaybackVisibilityWatch
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.features.pip.AppHandOff
import tv.own.owntv.features.pip.PictureInPicture
import tv.own.owntv.player.LiveEnginePool
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlaybackEngines
import tv.own.owntv.player.PlaybackSession
import tv.own.owntv.player.PlayerDiagnostics
import tv.own.owntv.player.ScreenOff
import tv.own.owntv.player.SkipSegmentController
import tv.own.owntv.player.SleepTimer
import tv.own.owntv.player.livePreviewEngine
import tv.own.owntv.player.ownTVPlayer

/** The two players, mpv for films and ExoPlayer for the channels, and what goes with them. */
val playerModule = module {
    single { PlayerDiagnostics() }
    single { ownTVPlayer() }
    single { livePreviewEngine() }
    // The pool stays empty: it is for several channels at once, which the library offers and this app does not.
    single { PlaybackEngines(player = get(), livePreview = get(), pool = LiveEnginePool { livePreviewEngine() }) }
    single { PlaybackVisibilityWatch(androidContext()) }
    single {
        val engines = get<PlaybackEngines>()
        AppHandOff(
            holdWindow = get<PictureInPicture>()::holdWindow,
            stopPlayback = engines::onAppBackgrounded,
            restorePlayback = engines::onAppForegrounded,
        )
    }
    single { PlaybackSession(androidContext()) }
    single { ScreenOff(androidContext()) }
    single { SleepTimer(active = get<PlaybackSession>().active, screenOff = get(), itemEnd = get<OwnTVPlayer>()) }
    single { SubtitleController(get(), get(), get(), get()) }
    single { SkipSegmentController(get(), get(), get(), get()) }
}
