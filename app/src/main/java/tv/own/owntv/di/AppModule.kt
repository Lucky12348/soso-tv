package tv.own.owntv.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import tv.own.owntv.core.home.HomeFeedReader
import tv.own.owntv.core.live.GuideReader
import tv.own.owntv.core.live.LiveEpgReader
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.pip.PictureInPicture
import tv.own.owntv.features.profiles.ProfileGateSessionViewModel
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.app.AppViewModel
import tv.own.owntv.soso.home.HomeViewModel
import tv.own.owntv.soso.live.DirectViewModel
import tv.own.owntv.soso.matches.FollowedCompetitions
import tv.own.owntv.soso.matches.MatchChannels
import tv.own.owntv.soso.matches.MatchesViewModel
import tv.own.owntv.soso.matches.ReminderViewModel
import tv.own.owntv.soso.phone.PhoneViewModel
import tv.own.owntv.soso.settings.SosoSettingsViewModel
import tv.own.owntv.soso.source.GuideKeeper
import tv.own.owntv.soso.source.SourceConnect
import tv.own.owntv.soso.source.SourceViewModel
import tv.own.owntv.soso.source.Subscriptions
import tv.own.owntv.soso.source.Upkeep
import tv.own.owntv.soso.subtitles.EpisodeSubtitles
import tv.own.owntv.soso.subtitles.SubDl
import tv.own.owntv.soso.update.AutoUpdate
import tv.own.owntv.soso.vod.BroadcastDates
import tv.own.owntv.soso.vod.VodViewModel

val appModule = module {
    single { SosoSettings(get()) }
    singleOf(::GuideKeeper)
    singleOf(::Upkeep)
    singleOf(::SourceConnect)
    singleOf(::Subscriptions)
    singleOf(::AutoUpdate)
    singleOf(::FollowedCompetitions)
    singleOf(::MatchChannels)
    viewModelOf(::MatchesViewModel)
    viewModelOf(::ReminderViewModel)
    viewModelOf(::AppViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::DirectViewModel)
    singleOf(::BroadcastDates)
    singleOf(::SubDl)
    singleOf(::EpisodeSubtitles)
    viewModelOf(::VodViewModel)
    viewModelOf(::SosoSettingsViewModel)
    viewModelOf(::SourceViewModel)
    viewModelOf(::PhoneViewModel)
    viewModelOf(::ProfilesViewModel)
    viewModelOf(::ProfileGateSessionViewModel)
    singleOf(::LiveEpgReader)
    singleOf(::GuideReader)
    singleOf(::HomeFeedReader)
    singleOf(::PictureInPicture)
    // Work that must outlive the screen that started it.
    single<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    viewModelOf(::LiveViewModel)
    viewModelOf(::MovieViewModel)
    viewModelOf(::SeriesViewModel)
}
