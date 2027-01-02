@file:OptIn(ExperimentalCoroutinesApi::class)

package tv.own.owntv.features.movies

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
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
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.FavoriteDao
import tv.own.owntv.core.database.dao.HistoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.FavoriteEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.WatchHistoryEntity
import tv.own.owntv.core.jellyfin.JellyfinProgress
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.metadata.ProviderMovieDetails
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.player.enginePinKey
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SourceOverrides
import tv.own.owntv.core.stalker.ReconnectUrlProvider
import tv.own.owntv.core.stalker.StreamUrlResolver
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.SkipSegmentController
import tv.own.owntv.soso.sort.VodSorter

/** Plays the films, and remembers where each one was left. */
class MovieViewModel(
    private val movieDao: MovieDao,
    private val categoryDao: CategoryDao,
    private val favoriteDao: FavoriteDao,
    private val historyDao: HistoryDao,
    private val userDataWriter: UserDataWriter,
    private val progressDao: ProgressDao,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
    private val player: OwnTVPlayer,
    private val launcherIntegrationRepository: LauncherIntegrationRepository,
    private val streamUrlResolver: StreamUrlResolver,
    private val subtitleController: SubtitleController,
    private val skip: SkipSegmentController,
    private val jellyfinProgress: JellyfinProgress,
    private val providerDetails: ProviderMovieDetails,
) : ViewModel() {

    private val profile: StateFlow<Long> = activeProfileSources(settings, sourceDao).map { it.profileId }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, -1L)

    private val sealedCategoryIds: Flow<Set<Long>> = profile.flatMapLatest { customize.visibleOnceRead(it, MediaType.MOVIE) }
        .filterNotNull().map { it.sealedCategoryIds }.distinctUntilChanged()

    private val _selectedMovie = MutableStateFlow<MovieEntity?>(null)
    val selectedMovie: StateFlow<MovieEntity?> = _selectedMovie.asStateFlow()

    private val _playingMovie = MutableStateFlow<MovieEntity?>(null)
    val playingMovie: StateFlow<MovieEntity?> = _playingMovie.asStateFlow()

    /** The film on screen, and who started it: where it is left is written for them, even if the profile changes meanwhile. */
    private data class PlayingRef(val movie: MovieEntity, val profileId: Long, val contentKey: String?)

    private var playingRef: PlayingRef? = null

    init {
        viewModelScope.clearWhenSealed(_selectedMovie, sealedCategoryIds) { it.categoryId }
        // In case the app is ended without warning. Otherwise a pause and leaving the player save too.
        viewModelScope.launch {
            while (isActive) {
                delay(10_000)
                saveProgressNow()
            }
        }
        viewModelScope.launch {
            var wasPlaying = false
            player.isPlaying.collect { playing ->
                if (wasPlaying && !playing) saveProgressNow()
                wasPlaying = playing
            }
        }
    }

    val favoriteIds: StateFlow<Set<Long>> = profile
        .flatMapLatest { favoriteDao.observeFavoriteIds(it, MediaType.MOVIE) }
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** The films begun or finished, by id. */
    val movieProgress: StateFlow<Map<Long, PlaybackProgressEntity>> = profile
        .flatMapLatest { id -> if (id < 0) flowOf(emptyList()) else progressDao.observeMovieProgress(id) }
        .map { list -> list.associateBy { it.itemId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * The page of [movie] is open. Some Xtream panels keep the plot and the wide picture out of their lists:
     * they are asked for then, and come in a second copy of the film.
     */
    fun onOpened(movie: MovieEntity) {
        _selectedMovie.value = movie
        opening?.cancel()
        opening = viewModelScope.launch {
            val whole = providerDetails.complete(movie)
            if (whole != movie) _selectedMovie.compareAndSet(movie, whole)
            jellyfinProgress.refreshTitle(MediaType.MOVIE, movie.id)
        }
    }

    private var opening: Job? = null

    private val _openFailed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** A film whose playable link could not be made (a Stalker portal that would not answer). */
    val openFailed: SharedFlow<Unit> = _openFailed

    /** Where the film plays from: some sources make the link at the last moment. Null when they do not, and it has been said. */
    private suspend fun resolvedUrlOrNull(movie: MovieEntity): String? {
        if (isJellyfinCatalogItem(movie.streamUrl)) return null
        val source = sourceDao.getById(movie.sourceId)
        if (!streamUrlResolver.needsResolve(source)) return movie.streamUrl
        return try {
            streamUrlResolver.resolve(source!!, movie.streamUrl, vod = true, movieId = movie.remoteId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "stalker resolve failed movieId=${movie.id}", e)
            _openFailed.tryEmit(Unit)
            null
        }
    }

    fun play(movie: MovieEntity, startPositionMs: Long = 0) {
        viewModelScope.launch {
            val pid = currentProfileId()
            if (pid != null && (!AdultCategoryClassifier.allows(pid, movie.categoryId, profileDao, categoryDao) || customize.sealsCategory(pid, movie.categoryId))) return@launch
            val jellyfin = isJellyfinCatalogItem(movie.streamUrl)
            val source = sourceDao.getById(movie.sourceId)
            val sourceUa = source?.userAgent
            val playUrl = if (jellyfin) movie.streamUrl else resolvedUrlOrNull(movie) ?: return@launch
            val pinKey = enginePinKey(movie.sourceId, "MOVIE", movie.remoteId)
            val name = VodSorter.parse(movie.name)
            player.play(
                playUrl,
                title = name.title,
                year = (name.year ?: movie.year)?.toString(),
                isLive = false,
                startPositionMs = startPositionMs,
                userAgent = sourceUa,
                httpHeaders = SourceOverrides.headersWithReferer(movie.httpHeaders, source),
                vodEngineOverride = SourceOverrides.vodEngineOf(source),
                drmConfig = movie.drmConfig,
                manifestType = movie.manifestType,
                contentKey = pinKey,
                jellyfinSourceId = source?.id?.takeIf { jellyfin },
                // Such a link does not last the length of a film.
                reconnectProvider = if (streamUrlResolver.needsResolve(source)) {
                    ReconnectUrlProvider {
                        runCatching { streamUrlResolver.resolve(source!!, movie.streamUrl, vod = true, movieId = movie.remoteId) }
                            .onFailure { Log.w(TAG, "stalker VOD reconnect resolve failed movieId=${movie.id}", it) }
                            .getOrNull()
                    }
                } else null,
            )
            _playingMovie.value = movie
            playingRef = pid?.let { PlayingRef(movie, it, pinKey) }
            if (pid != null) subtitleController.setMovie(pid, movie, null)
            if (pid != null && settings.savesHistory(pid, MediaType.MOVIE)) {
                runCatching { historyDao.record(WatchHistoryEntity(profileId = pid, mediaType = MediaType.MOVIE, itemId = movie.id)) }
                    .onFailure { Log.w(TAG, "the film ${movie.id} is not in the history", it) }
            }
        }
    }

    /** False when the film is no longer on the source. */
    suspend fun playById(movieId: Long, startPositionMs: Long): Boolean {
        play(movieDao.getById(movieId) ?: return false, startPositionMs)
        return true
    }

    fun toggleFavorite(movie: MovieEntity) {
        viewModelScope.launch {
            val pid = currentProfileId() ?: return@launch
            if (favoriteIds.value.contains(movie.id)) userDataWriter.removeFavorite(pid, MediaType.MOVIE, movie.id)
            else favoriteDao.add(FavoriteEntity(profileId = pid, mediaType = MediaType.MOVIE, itemId = movie.id))
        }
    }

    /** The last twentieth is the credits. */
    fun isMovieCompleted(p: PlaybackProgressEntity): Boolean =
        p.durationMs > 0 && p.positionMs >= (p.durationMs * 0.95f).toLong()

    /** By the name the source gives the film. Its address will do when there is none, and may have changed otherwise. */
    private fun playerIsOn(ref: PlayingRef): Boolean =
        if (ref.contentKey != null) player.currentMediaContentKey == ref.contentKey
        else player.currentMediaUrl != null && player.currentMediaUrl == ref.movie.streamUrl

    fun saveProgressNow() {
        val ref = playingRef ?: return
        val m = ref.movie
        if (player.isLiveContent || !playerIsOn(ref)) return
        val dur = player.duration.value
        val pos = skip.savedPosition(player.position.value, dur)
        if (pos > 0 && dur > 0) {
            viewModelScope.launch {
                val pid = currentProfileId() ?: return@launch
                if (pid != ref.profileId) return@launch
                runCatching { progressDao.save(PlaybackProgressEntity(profileId = pid, mediaType = MediaType.MOVIE, itemId = m.id, positionMs = pos, durationMs = dur)) }
                    .onFailure { Log.w(TAG, "the position in the film ${m.id} is not saved", it) }
                launcherIntegrationRepository.publishMovieProgress(pid, m.id, pos, dur)
            }
        }
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }

    private companion object {
        const val TAG = "SosoTV"
    }
}
