package tv.own.owntv.di

import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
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
import tv.own.owntv.soso.phone.PhoneViewModel
import tv.own.owntv.soso.settings.SosoSettingsViewModel
import tv.own.owntv.soso.source.SourceViewModel
import tv.own.owntv.soso.source.Upkeep
import tv.own.owntv.soso.vod.VodViewModel

/**
 * ViewModels are bound with constructor references or named arguments: a list of `get()` that only has to
 * count right would silently swap two dependencies of the same type.
 */
val appModule = module {
    single { SosoSettings(get()) }
    singleOf(::Upkeep)
    viewModelOf(::AppViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::DirectViewModel)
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
    // Takes a Context first; Koin resolves it from androidContext().
    //
    // Spelled out rather than `viewModelOf(::LiveViewModel)`: that reflective helper is generated for
    // up to 22 constructor parameters and this class now has 25. The failure is a "none of the
    // following candidates is applicable" at the call above, which says nothing about arity — hence
    // this note. Every argument is resolved by type, so the order here does not matter.
    viewModel {
        LiveViewModel(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    }
    // 23 constructor parameters, like SeriesViewModel below.
    viewModel {
        MovieViewModel(
            movieDao = get(), catalogPriority = get(), categoryDao = get(), favoriteDao = get(),
            historyDao = get(), userDataWriter = get(), progressDao = get(), profileDao = get(),
            sourceDao = get(), settings = get(), customize = get(), player = get(),
            downloadManager = get(), launcherIntegrationRepository = get(), contentOrderDao = get(),
            customCategoryDao = get(), metadata = get(), externalPlayerLauncher = get(),
            streamUrlResolver = get(), subtitleController = get(), skip = get(),
            jellyfinProgress = get(), providerDetails = get(),
        )
    }
    // 23 constructor parameters — one past the highest arity Koin's `*Of` DSL generates; named
    // arguments for the same reason as the binding below.
    viewModel {
        SeriesViewModel(
            seriesDao = get(), catalogPriority = get(), categoryDao = get(), favoriteDao = get(),
            historyDao = get(), userDataWriter = get(), progressDao = get(), profileDao = get(),
            sourceDao = get(), seriesRepository = get(), settings = get(), customize = get(),
            player = get(), downloadManager = get(), launcherIntegrationRepository = get(),
            contentOrderDao = get(), customCategoryDao = get(), seriesSortOrderDao = get(),
            metadata = get(), externalPlayerLauncher = get(), streamUrlResolver = get(),
            subtitleController = get(), skip = get(),
        )
    }
}
