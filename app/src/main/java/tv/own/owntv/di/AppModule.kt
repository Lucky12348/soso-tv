package tv.own.owntv.di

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
import tv.own.owntv.soso.update.AutoUpdate
import tv.own.owntv.soso.vod.BroadcastDates
import tv.own.owntv.soso.vod.VodViewModel

/**
 * ViewModels are bound with constructor references or named arguments: a list of `get()` that only has to
 * count right would silently swap two dependencies of the same type.
 */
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
    viewModelOf(::VodViewModel)
    viewModelOf(::SosoSettingsViewModel)
    viewModelOf(::SourceViewModel)
    viewModelOf(::PhoneViewModel)
    viewModelOf(::ProfilesViewModel)
    // Who gave their code, for as long as the activity lives and not one restart longer.
    viewModelOf(::ProfileGateSessionViewModel)
    singleOf(::LiveEpgReader)
    singleOf(::GuideReader)
    singleOf(::HomeFeedReader)
    // Picture-in-picture when leaving the app: one instance shared by the activity and the shell.
    singleOf(::PictureInPicture)
    // Work that must outlive the screen that started it.
    single<kotlinx.coroutines.CoroutineScope> {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    }
    viewModelOf(::LiveViewModel)
    viewModelOf(::MovieViewModel)
    viewModelOf(::SeriesViewModel)
}
