package tv.own.owntv.soso.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.dao.HistoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.home.HeroItem
import tv.own.owntv.core.home.HomeFeedReader
import tv.own.owntv.core.home.homeKey
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

/** What can be taken up again: half seen films and series, and the channels watched last. [times] says when, by channel. */
data class HomeState(
    val videos: List<HeroItem> = emptyList(),
    val pictures: Map<String, String> = emptyMap(),
    val channels: List<ChannelEntity> = emptyList(),
    val times: Map<Long, Long> = emptyMap(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val feed: HomeFeedReader,
    private val metadata: MetadataRepository,
    private val settings: SettingsRepository,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val progressDao: ProgressDao,
    private val historyDao: HistoryDao,
    private val launcher: LauncherIntegrationRepository,
) : ViewModel() {

    private val asked = MutableStateFlow(0)
    private val pictures = MutableStateFlow<Map<String, String>>(emptyMap())

    private val read = combine(settings.activeProfileId, asked) { profile, _ -> profile }.mapLatest { profile ->
        if (profile < 0) return@mapLatest HomeState()
        val found = feed.load(profile)
        val films = found.continueMovies.take(MOST).mapNotNull { item -> movieDao.getById(item.sourceItemId)?.let { HeroItem.MovieHero(it, item) } }
        val episodes = found.continueSeries.take(MOST).mapNotNull { item ->
            val episode = seriesDao.getEpisodeById(item.targetItemId) ?: return@mapNotNull null
            seriesDao.getSeriesById(episode.seriesId)?.let { HeroItem.SeriesHero(it, episode, item) }
        }
        HomeState(
            (films + episodes).sortedByDescending { it.lastEngagementAt }.take(MOST), channels = found.recentLive,
            times = historyDao.watchedTimes(profile, MediaType.LIVE).associate { it.itemId to it.at },
        )
    }.onEach { state -> state.videos.forEach(::findPicture) }

    val state: StateFlow<HomeState> = combine(read, pictures) { state, found -> state.copy(pictures = found) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), HomeState())

    /** Reads again what was watched: called each time the home screen comes up. */
    fun refresh() { asked.value++ }

    /** Takes [item] out of what can be taken up again. */
    fun forget(item: HeroItem) = forget { profile ->
        when (item) {
            is HeroItem.MovieHero -> {
                progressDao.clear(profile, MediaType.MOVIE, item.movie.id)
                historyDao.remove(profile, MediaType.MOVIE, item.movie.id)
            }
            is HeroItem.SeriesHero -> {
                progressDao.clearSeriesEpisodes(profile, item.series.id)
                historyDao.removeSeriesEpisodes(profile, item.series.id)
            }
            is HeroItem.LiveHero -> historyDao.remove(profile, MediaType.LIVE, item.channel.id)
        }
    }

    fun forget(channels: List<Long>) = forget { profile -> channels.forEach { historyDao.remove(profile, MediaType.LIVE, it) } }

    private fun forget(what: suspend (Long) -> Unit) {
        viewModelScope.launch {
            val profile = settings.activeProfileId.first()
            what(profile)
            refresh()
            runCatching { launcher.refreshProfile(profile) }
        }
    }

    /** The posters of sources are upright and often small: a wide picture is looked for. */
    private fun findPicture(item: HeroItem) {
        if (item.homeKey in pictures.value) return
        viewModelScope.launch(Dispatchers.IO) {
            val path = runCatching {
                when (item) {
                    is HeroItem.MovieHero -> metadata.resolveMovie(item.movie)?.backdropPath
                    is HeroItem.SeriesHero -> metadata.resolveSeries(item.series)?.backdropPath
                    is HeroItem.LiveHero -> null
                }
            }.getOrNull()
            MetadataImages.backdrop(path, size = "w780")?.let { url -> pictures.update { it + (item.homeKey to url) } }
        }
    }

    private companion object { const val MOST = 10 }
}
