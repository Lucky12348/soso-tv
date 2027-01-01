package tv.own.owntv.soso.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.home.HeroItem
import tv.own.owntv.core.home.HomeFeedReader
import tv.own.owntv.core.home.homeKey
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.settings.SettingsRepository

/** What can be taken up again: half seen films and series, then the channels watched last. */
data class HomeState(val videos: List<HeroItem> = emptyList(), val pictures: Map<String, String> = emptyMap(), val channels: List<ChannelEntity> = emptyList())

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val feed: HomeFeedReader, private val metadata: MetadataRepository, private val settings: SettingsRepository) : ViewModel() {

    private val asked = MutableStateFlow(0)
    private val pictures = MutableStateFlow<Map<String, String>>(emptyMap())

    private val read = combine(settings.activeProfileId, asked) { profile, _ -> profile }.mapLatest { profile ->
        if (profile < 0) return@mapLatest HomeState()
        val found = feed.load(profile)
        HomeState(found.heroItems.filter { it !is HeroItem.LiveHero }.take(MOST), channels = found.recentLive)
    }.onEach { state -> state.videos.forEach(::findPicture) }

    val state: StateFlow<HomeState> = combine(read, pictures) { state, found -> state.copy(pictures = found) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), HomeState())

    /** Reads again what was watched: called each time the home screen comes up. */
    fun refresh() { asked.value++ }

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

    private companion object { const val MOST = 4 }
}
