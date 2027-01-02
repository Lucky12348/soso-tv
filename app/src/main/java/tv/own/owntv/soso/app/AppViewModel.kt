package tv.own.owntv.soso.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.epg.EpgMigration
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.launcher.LauncherLaunch
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.AutoRefresh
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.home.HomePlace
import tv.own.owntv.soso.live.LiveGroup
import tv.own.owntv.soso.matches.MatchesPlace
import tv.own.owntv.soso.search.SearchPlace
import tv.own.owntv.soso.settings.SettingsPlace
import tv.own.owntv.soso.source.Upkeep

enum class Screen { HOME, DIRECT, FILMS, SERIES, MATCHES, SEARCH, SETTINGS }

/** What fills the screen over the pages. */
enum class OnPlayer { NOTHING, CHANNEL, FILM, EPISODE }

/** Where the viewer is. It outlives the activity, which Android may build again under a film that plays. */
class AppViewModel(
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val epgMigration: EpgMigration,
    private val autoRefresh: AutoRefresh,
    private val launcher: LauncherIntegrationRepository,
    sourceDao: SourceDao,
    private val upkeep: Upkeep,
    connectivity: ConnectivityObserver,
    soso: SosoSettings,
) : ViewModel() {

    var screen by mutableStateOf(Screen.HOME)
    var player by mutableStateOf(OnPlayer.NOTHING)
        private set

    /** The page that Back leads to from the page of a title, when it was not opened from its own list. */
    var titleFrom by mutableStateOf<Screen?>(null)

    /** The channels that the up and down keys go through. */
    var channels by mutableStateOf<List<LiveGroup>>(emptyList())

    val home = HomePlace()
    val search = SearchPlace()
    val matches = MatchesPlace()
    val settingsPlace = SettingsPlace()

    /** Something to say for a few seconds, over whatever is shown. */
    var message by mutableStateOf<Int?>(null)

    /** The newer version already asked about since the app was opened. */
    var updateAsked by mutableStateOf<String?>(null)

    /** Stops what plays and leaves the player. Set by the shell while it is up. */
    var leavePlayback: (() -> Unit)? = null

    fun play(what: OnPlayer) { player = what }

    /** As after the app was opened: another viewer starts from the home page. */
    fun restart() {
        screen = Screen.HOME
        player = OnPlayer.NOTHING
        titleFrom = null
        channels = emptyList()
        search.clear()
        home.reset()
        matches.reset()
        settingsPlace.reset()
    }

    /** Null until it is read, below 0 before the first profile. */
    val activeProfile: StateFlow<Long?> = settings.activeProfileId.map<Long, Long?> { it }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val profile: StateFlow<ProfileEntity?> = settings.activeProfileId.flatMapLatest { id -> if (id < 0) flowOf(null) else profileDao.observeById(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val online: StateFlow<Boolean> = connectivity.isOnline.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), connectivity.isOnlineNow())

    init {
        // What is known of a title comes from the source: nothing is asked elsewhere.
        viewModelScope.launch { if (settings.metadataMode.first() != MetadataMode.PROVIDER) settings.setMetadataMode(MetadataMode.PROVIDER) }
        // The library only follows the size chosen for the subtitles once it is told to.
        viewModelScope.launch { if (!settings.subtitleStyleEnabled.first()) settings.setSubtitleStyleEnabled(true) }
        viewModelScope.launch { if (soso.firstSound()) settings.setLivePreviewAudio(true) }
        viewModelScope.launch {
            runCatching { epgMigration.run() }
            activeProfileSources(settings, sourceDao).map { active -> active.sources.filter { it.lastSyncAt != null } }
                .distinctUntilChangedBy { list -> list.map { Triple(it.id, it.url, it.username to it.password) } }
                .collect { list -> list.forEach { runCatching { upkeep.settle(it) } } }
        }
        viewModelScope.launch {
            settings.activeProfileId.distinctUntilChanged().collect { id ->
                if (id >= 0 && settings.androidTvHomeEnabled.first()) runCatching { launcher.refreshProfile(id, allowBrowsableRequest = true) }
            }
        }
    }

    fun refreshLists(atStart: Boolean) {
        viewModelScope.launch { runCatching { upkeep.quiet() }; autoRefresh.check(atStart) }
    }

    /** What a card on the home page of the television opens. */
    suspend fun resolve(link: LauncherDeepLink): LauncherLaunch? = activeProfile.value?.takeIf { it >= 0 }?.let { launcher.resolveLaunch(it, link) }
}
