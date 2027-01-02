@file:OptIn(ExperimentalCoroutinesApi::class)

package tv.own.owntv.features.series

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.filter
import androidx.paging.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import tv.own.owntv.core.backup.UserDataWriter
import tv.own.owntv.core.categorylock.clearWhenSealed
import tv.own.owntv.core.categorylock.visibleOnceRead
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.FavoriteDao
import tv.own.owntv.core.database.dao.HistoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.FavoriteEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.WatchHistoryEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.player.enginePinKey
import tv.own.owntv.core.repository.EpisodeLoad
import tv.own.owntv.core.repository.SeriesRepository
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SourceOverrides
import tv.own.owntv.core.stalker.StreamUrlResolver
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlaylistItem
import tv.own.owntv.player.SkipSegmentController
import tv.own.owntv.soso.sort.VodSorter
import tv.own.owntv.soso.sort.episodeTitle
import tv.own.owntv.soso.subtitles.EpisodeSubtitles
import tv.own.owntv.soso.subtitles.SpokenEpisode

/** Plays the episodes one after another, and remembers where each one was left. */
class SeriesViewModel(
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val favoriteDao: FavoriteDao,
    private val historyDao: HistoryDao,
    private val userDataWriter: UserDataWriter,
    private val progressDao: ProgressDao,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val seriesRepository: SeriesRepository,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
    private val player: OwnTVPlayer,
    private val launcherIntegrationRepository: LauncherIntegrationRepository,
    private val streamUrlResolver: StreamUrlResolver,
    private val subtitleController: SubtitleController,
    private val skip: SkipSegmentController,
    private val subtitles: EpisodeSubtitles,
) : ViewModel() {

    private val profile: StateFlow<Long> = activeProfileSources(settings, sourceDao).map { it.profileId }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, -1L)

    private val sealedCategoryIds: Flow<Set<Long>> = profile.flatMapLatest { customize.visibleOnceRead(it, MediaType.SERIES) }
        .filterNotNull().map { it.sealedCategoryIds }.distinctUntilChanged()

    private val _openedSeries = MutableStateFlow<SeriesEntity?>(null)
    val openedSeries: StateFlow<SeriesEntity?> = _openedSeries.asStateFlow()

    /** The season the listing open is, and the listings that hold the others. */
    private val open = MutableStateFlow<Pair<Int?, List<SeriesPart>>>(null to emptyList())

    private val _playingSeries = MutableStateFlow<SeriesEntity?>(null)
    val playingSeries: StateFlow<SeriesEntity?> = _playingSeries.asStateFlow()

    private val _selectedSeason = MutableStateFlow(1)
    val selectedSeason: StateFlow<Int> = _selectedSeason.asStateFlow()

    private val _episodesLoading = MutableStateFlow(false)
    val episodesLoading: StateFlow<Boolean> = _episodesLoading.asStateFlow()

    /** The episode on screen, and who started it: where it is left is written for them, even if the profile changes meanwhile. */
    private data class PlayingEpisodeRef(val episode: EpisodeEntity, val profileId: Long, val contentKey: String?)

    private var playingEpisodeRef: PlayingEpisodeRef? = null

    init {
        viewModelScope.clearWhenSealed(_openedSeries, sealedCategoryIds) { it.categoryId }
        // In case the app is ended without warning. Otherwise a pause and leaving the player save too.
        viewModelScope.launch {
            while (isActive) {
                delay(10_000)
                saveEpisodeProgressNow()
            }
        }
        viewModelScope.launch {
            var wasPlaying = false
            player.isPlaying.collect { playing ->
                if (wasPlaying && !playing) saveEpisodeProgressNow()
                wasPlaying = playing
            }
        }
        // The player goes from one episode to the next by itself, up to the end of the season.
        viewModelScope.launch {
            player.queueEnded.collect { continueToNextSeason() }
        }
        viewModelScope.launch {
            player.queueItemChanged.collect { index ->
                val q = playingQueue ?: return@collect
                val ep = q.episodes.getOrNull(index) ?: return@collect
                playingEpisodeRef = PlayingEpisodeRef(
                    ep, q.profileId, enginePinKey(q.show.sourceId, "EPISODE", ep.remoteId),
                )
                subtitleController.setEpisode(q.profileId, q.show, ep, null)
                subtitles.plays(spoken(q.show, ep))
            }
        }
    }

    /** What the player was given: it only says the number of the episode it is on. */
    private data class PlayingQueue(
        val show: SeriesEntity,
        val episodes: List<EpisodeEntity>,
        val profileId: Long,
    )

    private var playingQueue: PlayingQueue? = null

    /**
     * A season's last episode finished with auto-play on: the first episode of the next season follows, if
     * there is one. The next season is the next in watching order: a gap in the numbering does not end the
     * show, and the specials follow the finale rather than leading into season 1.
     */
    private fun continueToNextSeason() {
        val finished = playingEpisodeRef?.takeIf(::playerIsOn)?.episode ?: return
        val all = episodes.value
        if (all.none { it.id == finished.id }) return
        val season = EpisodeOrder.seasonAfter(all.map { it.seasonNumber }, finished.seasonNumber) ?: return
        all.filter { it.seasonNumber == season }.minByOrNull { it.episodeNumber }?.let(::playEpisode)
    }

    /** By the name the source gives the episode. Its address will do when there is none, and may have changed otherwise. */
    private fun playerIsOn(ref: PlayingEpisodeRef): Boolean =
        if (ref.contentKey != null) player.currentMediaContentKey == ref.contentKey
        else player.currentMediaUrl != null && player.currentMediaUrl == ref.episode.streamUrl

    fun saveEpisodeProgressNow() {
        val ref = playingEpisodeRef ?: return
        val ep = ref.episode
        if (player.isLiveContent || !playerIsOn(ref)) return
        val dur = player.duration.value
        val pos = skip.savedPosition(player.position.value, dur)
        if (pos > 0 && dur > 0) {
            viewModelScope.launch {
                val pid = currentProfileId() ?: return@launch
                if (pid != ref.profileId) return@launch
                runCatching { progressDao.save(PlaybackProgressEntity(profileId = pid, mediaType = MediaType.EPISODE, itemId = ep.id, positionMs = pos, durationMs = dur)) }
                    .onFailure { Log.w(TAG, "the position in the episode ${ep.id} is not saved", it) }
                launcherIntegrationRepository.publishEpisodeProgress(pid, ep.id, pos, dur)
            }
        }
    }

    val favoriteIds: StateFlow<Set<Long>> = profile
        .flatMapLatest { favoriteDao.observeFavoriteIds(it, MediaType.SERIES) }
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val episodes: StateFlow<List<EpisodeEntity>> = combine(_openedSeries, open, ::Pair)
        .flatMapLatest { (s, more) ->
            if (s == null) flowOf(emptyList())
            else combine((listOf(SeriesPart(s, more.first)) + more.second).map { part -> seriesDao.episodesBySeries(part.show.id).map { numbered(it, part.number) } }) { joined(it.toList()) }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The episodes begun or finished in the series open, by id. */
    val episodeProgress: StateFlow<Map<Long, PlaybackProgressEntity>> =
        combine(profile, _openedSeries, open, ::Triple)
            .flatMapLatest { (id, s, more) ->
                if (id < 0 || s == null) flowOf(emptyList())
                else combine((listOf(s.id) + more.second.map { it.show.id }).map { progressDao.observeSeriesEpisodeProgress(id, it) }) { it.toList().flatten() }
            }
            .map { list -> list.associateBy { it.itemId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val completedEpisodeIds: StateFlow<Set<Long>> = episodeProgress
        .map { prog -> prog.values.filter { isEpisodeCompleted(it) }.map { it.itemId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** The episode to go on with: the last one begun, the one after it when it was finished, or the first. Null once all is seen. */
    val nextUpEpisodeId: StateFlow<Long?> = combine(episodes, episodeProgress) { eps, prog ->
        if (eps.isEmpty()) null
        else {
            val ordered = eps.sortedWith(EpisodeOrder.episodes)
            val lastWatched = prog.values.maxByOrNull { it.updatedAt }
            when {
                lastWatched == null -> ordered.first().id
                isEpisodeCompleted(lastWatched) -> {
                    val idx = ordered.indexOfFirst { it.id == lastWatched.itemId }
                    if (idx in 0 until ordered.size - 1) ordered[idx + 1].id else null
                }
                else -> ordered.firstOrNull { it.id == lastWatched.itemId }?.id
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The last twentieth is the credits. */
    private fun isEpisodeCompleted(p: PlaybackProgressEntity): Boolean =
        p.durationMs > 0 && p.positionMs >= (p.durationMs * 0.95f).toLong()

    fun selectSeason(season: Int) { _selectedSeason.value = season }

    private var opening: Job? = null

    /** Opens the page of [s], on the season one was watching. Another one opened meanwhile takes its place. */
    /** [number] is the season that the name of [s] says, and [parts] the listings of the others. */
    fun openSeries(s: SeriesEntity, number: Int? = null, parts: List<SeriesPart> = emptyList()) {
        open.value = number to parts
        _openedSeries.value = s
        _selectedSeason.value = 1
        opening?.cancel()
        opening = viewModelScope.launch {
            _episodesLoading.value = true
            for (show in listOf(s) + parts.map { it.show }) {
                val answer = seriesRepository.loadEpisodes(show)
                if (answer is EpisodeLoad.Failed) Log.w(TAG, "episodes of ${show.id} not read: ${answer.reason}")
            }
            val last = progressDao.lastWatchedEpisodeId(profile.value, s.id)
            seriesDao.episodesBySeries(s.id).first().firstOrNull { it.id == last }?.let { _selectedSeason.value = number ?: it.seasonNumber }
            _episodesLoading.value = false
        }
    }

    /** From a card of the home page. False when the episode is no longer on the source. */
    suspend fun playById(seriesId: Long, episodeId: Long, startPositionMs: Long): Boolean {
        val episode = seriesDao.getEpisodeById(episodeId) ?: return false
        val show = seriesDao.getSeriesById(seriesId)?.takeIf { it.id == episode.seriesId } ?: return false
        val pid = currentProfileId() ?: return false
        if (!allowed(pid, show)) return false
        seriesRepository.loadEpisodes(show)
        open.value = null to emptyList()
        _openedSeries.value = show
        val stored = seriesDao.episodesBySeries(show.id).first()
        val queue = numbered(stored, VodSorter.parse(show.name, series = true).part).sortedWith(EpisodeOrder.episodes)
        // Read again just now: the episode may have been numbered anew.
        playQueue(show, queue, queue.firstOrNull { it.id == episode.id }
            ?: stored.firstOrNull { it.seasonNumber == episode.seasonNumber && it.episodeNumber == episode.episodeNumber }?.let { same -> queue.first { it.id == same.id } } ?: return false, startPositionMs)
        return true
    }

    private suspend fun allowed(profile: Long, show: SeriesEntity) =
        AdultCategoryClassifier.allows(profile, show.categoryId, profileDao, categoryDao) && !customize.sealsCategory(profile, show.categoryId)

    fun closeSeries() {
        _openedSeries.value = null
    }

    fun playEpisode(episode: EpisodeEntity, startPositionMs: Long = 0) {
        val opened = _openedSeries.value ?: return
        val show = open.value.second.firstOrNull { it.show.id == episode.seriesId }?.show ?: opened
        val seasonEpisodes = episodes.value
            .filter { it.seasonNumber == episode.seasonNumber }
            .sortedBy { it.episodeNumber }
        playQueue(show, seasonEpisodes, episode, startPositionMs)
    }

    private fun playQueue(show: SeriesEntity, queue: List<EpisodeEntity>, episode: EpisodeEntity, startPositionMs: Long = 0) {
        val jellyfin = isJellyfinCatalogItem(episode.streamUrl)
        _playingSeries.value = show
        viewModelScope.launch {
            val pid = currentProfileId()
            if (pid != null && !allowed(pid, show)) return@launch
            val startIndex = queue.indexOfFirst { it.id == episode.id }.coerceAtLeast(0)
            val source = sourceDao.getById(show.sourceId)
            val sourceUa = source?.userAgent
            // Some sources make the link of an episode at the last moment, and it does not last.
            val needsResolve = streamUrlResolver.needsResolve(source)
            playingEpisodeRef = pid?.let {
                PlayingEpisodeRef(
                    episode, it, enginePinKey(show.sourceId, "EPISODE", episode.remoteId),
                )
            }
            val showKey = enginePinKey(show.sourceId, "SERIES", show.remoteId)
            player.playEpisodes(
                items = queue.map { ep ->
                    PlaylistItem(
                        url = ep.streamUrl,
                        meta = MediaMeta(
                            title = (episodeTitle(ep.name) ?: ep.name).takeIf { it.isNotBlank() },
                            subtitle = VodSorter.parse(show.name, series = true).title,
                            seasonNumber = ep.seasonNumber,
                            episodeNumber = ep.episodeNumber,
                            contentKey = enginePinKey(show.sourceId, "EPISODE", ep.remoteId),
                            // The language chosen for one episode is kept for the others.
                            trackKey = showKey,
                        ),
                        resolveUrl = if (needsResolve && source != null) {
                            { streamUrlResolver.resolve(source, ep.streamUrl, vod = true, episode = ep.episodeNumber) }
                        } else null,
                        httpHeaders = SourceOverrides.headersWithReferer(ep.httpHeaders, source),
                        drmConfig = ep.drmConfig,
                        manifestType = ep.manifestType,
                        jellyfinSourceId = source?.id?.takeIf { jellyfin },
                    )
                },
                startIndex = startIndex,
                startPositionMs = startPositionMs,
                userAgent = sourceUa,
                vodEngineOverride = SourceOverrides.vodEngineOf(source),
            )
            if (pid != null) {
                subtitleController.setEpisode(pid, show, episode, null)
                subtitles.plays(spoken(show, episode))
                playingQueue = PlayingQueue(show, queue, pid)
            }
            if (pid != null && settings.savesHistory(pid, MediaType.EPISODE)) {
                for ((type, id) in listOf(MediaType.EPISODE to episode.id, MediaType.SERIES to episode.seriesId)) {
                    runCatching { historyDao.record(WatchHistoryEntity(profileId = pid, mediaType = type, itemId = id)) }
                        .onFailure { Log.w(TAG, "the episode ${episode.id} is not in the history", it) }
                }
            }
        }
    }

    /** The page gives the series its clean name: the one of the source, which says the language, is read again. */
    private suspend fun spoken(show: SeriesEntity, episode: EpisodeEntity): SpokenEpisode {
        val name = VodSorter.parse(seriesDao.getSeriesById(show.id)?.name ?: show.name, series = true)
        return SpokenEpisode(name.title, episode.seasonNumber, episode.episodeNumber, name.languages, name.subtitled, name.year ?: show.year, name.dubbed)
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }

    fun toggleFavorite(s: SeriesEntity) {
        viewModelScope.launch {
            val pid = currentProfileId() ?: return@launch
            if (favoriteIds.value.contains(s.id)) userDataWriter.removeFavorite(pid, MediaType.SERIES, s.id)
            else favoriteDao.add(FavoriteEntity(profileId = pid, mediaType = MediaType.SERIES, itemId = s.id))
        }
    }

    private companion object {
        const val TAG = "SosoTV"
    }
}
