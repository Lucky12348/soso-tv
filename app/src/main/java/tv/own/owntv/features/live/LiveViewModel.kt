@file:OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)

package tv.own.owntv.features.live

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.filter
import androidx.paging.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.backup.UserDataWriter
import tv.own.owntv.core.categorylock.visibleOnceRead
import tv.own.owntv.core.categorylock.whileSealed
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.FavoriteDao
import tv.own.owntv.core.database.dao.HistoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.FavoriteEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.database.entity.WatchHistoryEntity
import tv.own.owntv.core.download.DownloadWatchGuard
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.live.CatchupContinue
import tv.own.owntv.core.live.CatchupProgrammeStart
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.live.LiveArchiveUrls
import tv.own.owntv.core.live.LiveEpgReader
import tv.own.owntv.core.live.LiveTimeshift
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.player.ForceMpvStore
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.player.catchupPinKey
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SeekSteps
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SourceOverrides
import tv.own.owntv.core.stalker.StreamUrlResolver
import tv.own.owntv.player.EnginePair
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.player.LiveTuneController
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlaybackEngines
import tv.own.owntv.player.ZapTiming
import tv.own.owntv.soso.source.GuideKeeper

/** What plays on the channels: the small picture beside the list, the full screen, going back in time, and what is on. */
class LiveViewModel(
    private val appContext: Context,
    private val channelDao: ChannelDao,
    private val categoryDao: CategoryDao,
    private val favoriteDao: FavoriteDao,
    private val historyDao: HistoryDao,
    private val userDataWriter: UserDataWriter,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val xtreamClient: XtreamClient,
    private val customize: CustomizationStore,
    private val launcherIntegrationRepository: LauncherIntegrationRepository,
    private val epgReader: LiveEpgReader,
    private val guide: GuideKeeper,
    val player: OwnTVPlayer,
    val previewEngine: LivePreviewEngine,
    private val forceMpvStore: ForceMpvStore,
    private val streamUrlResolver: StreamUrlResolver,
    private val downloadWatchGuard: DownloadWatchGuard,
    private val engines: PlaybackEngines,
) : ViewModel() {

    private val livePreviewAudio: StateFlow<Boolean> = settings.livePreviewAudio
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // At hand for every channel one goes past, without asking the database.
    private var sourceById: Map<Long, SourceEntity> = emptyMap()

    private data class Ctx(val profileId: Long, val sourceIds: List<Long>)

    private val ctx: StateFlow<Ctx> = activeProfileSources(settings, sourceDao)
        .map { aps ->
            sourceById = aps.sources.associateBy { it.id }
            Ctx(aps.profileId, aps.liveSourceIds)
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, Ctx(-1L, emptyList()))

    private val _previewChannel = MutableStateFlow<ChannelEntity?>(null)
    val previewChannel: StateFlow<ChannelEntity?> = _previewChannel.asStateFlow()

    private val archiveUrls = LiveArchiveUrls(sourceDao, xtreamClient, streamUrlResolver, settings)

    /** Changes when the guide itself did, so that [nowNext] is read again for the same channel. */
    private val epgRefresh = MutableStateFlow(0)

    // Going back in time goes through the archive of the source, which plays like a film, or through what this
    // device saved of the channel. LiveTimeshift keeps the count; opening what it asks for is done here.
    private val timeshift = LiveTimeshift(
        scope = viewModelScope,
        playback = object : LiveTimeshift.Playback {
            override val positionMs: Long get() = player.position.value
            override val hasError: Boolean get() = player.error.value != null
            override val hasActiveStream: Boolean get() = player.hasActiveStream
        },
        loadArchive = ::loadArchiveStream,
        onLiveEdge = { goToLive() },
        local = object : LiveTimeshift.Local {
            override fun windowSec(ch: ChannelEntity): Int? = live.localRewind.windowSec(ch)
            override fun depthSec(): Int = live.localRewind.depthSec()
            override fun watchingWallMs(): Long? = live.localRewind.watchingWallMs()
            override fun liveEdgeWallMs(): Long? = live.localRewind.liveEdgeWallMs()
            override fun seek(wallMs: Long?) = live.localRewind.seek(wallMs)
        },
    )

    /** The time of the picture on screen, or null when it is now. */
    val watchingWallMs: StateFlow<Long?> = timeshift.watchingWallMs

    /** Programmes change on the minute. */
    private val minuteTick = flow {
        while (true) {
            emit(System.currentTimeMillis() / 60_000L)
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }

    /** What is on and what follows on the channel chosen, once one stops moving. */
    val nowNext: StateFlow<EpgNowNext?> = combine(_previewChannel, epgRefresh, minuteTick) { ch, tick, minute -> Triple(ch, tick, minute) }
        .debounce(350)
        .distinctUntilChanged { a, b -> a.first?.id == b.first?.id && a.second == b.second && a.third == b.third }
        .mapLatest { (ch, _, _) -> ch?.let { epgReader.nowNext(it, custom.value, epgOffset.value) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The same at the time of the picture on screen, when it is not now. */
    val archiveNowNext: StateFlow<EpgNowNext?> = combine(
        _previewChannel,
        watchingWallMs.map { ms -> ms?.let { it / 60_000L } }.distinctUntilChanged(),
        epgRefresh,
    ) { ch, minute, _ -> ch to minute }
        .mapLatest { (ch, minute) ->
            if (ch == null || minute == null) null
            else epgReader.nowNextAt(ch, minute * 60_000L, custom.value, epgOffset.value)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** What this profile hides and renames. */
    private val custom: StateFlow<SectionCustomizations> = ctx
        .flatMapLatest { c -> customize.visibleOnceRead(c.profileId, MediaType.LIVE) }
        .filterNotNull()
        .stateIn(viewModelScope, SharingStarted.Eagerly, SectionCustomizations())

    /** How far the guide is shifted, in minutes. The first value is the stored one, not a change. */
    private val epgOffset: StateFlow<Int> = settings.epgOffsetMinutes
        .withIndex()
        .onEach { if (it.index > 0) { epgReader.clearCache(); epgRefresh.value++; clearNowPlaying() } }
        .map { it.value }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** The categories whose channels never show a picture beside the list. */
    private val hiddenCategoryIds: StateFlow<Set<Long>> = ctx
        .flatMapLatest { c ->
            if (c.profileId < 0) {
                flowOf(emptySet())
            } else {
                combine(categoryDao.observe(c.sourceIds, MediaType.LIVE), custom, profileDao.observeById(c.profileId)) { cats, cust, profile ->
                    AdultCategoryClassifier.hiddenCategoryIds(cats, cust.hiddenCategories, profile?.isKids == true)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val sealedCategoryIds: Flow<Set<Long>> = custom.map { it.sealedCategoryIds }.distinctUntilChanged()

    /** Takes [channel] out of every list, until it is put back from the settings. */
    fun hideChannel(channel: ChannelEntity) {
        if (_previewChannel.value?.id == channel.id) stopPreview()
        viewModelScope.launch {
            val pid = currentProfileId() ?: return@launch
            customize.setItemHidden(pid, MediaType.LIVE, CustomizeKeys.channel(channel), channel.name, true)
        }
    }

    val favoriteIds: StateFlow<Set<Long>> = ctx
        .flatMapLatest { favoriteDao.observeFavoriteIds(it.profileId, MediaType.LIVE) }
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun onChannelFocused(channel: ChannelEntity) {
        _previewArmed.value = true
        _previewChannel.value = channel
    }

    // No picture beside the list until somebody has chosen a channel: the last one is only pointed at on opening.
    private val _previewArmed = MutableStateFlow(false)
    val previewArmed: StateFlow<Boolean> = _previewArmed.asStateFlow()

    /** Opens the channels, on one player or the other, and goes from one to the other when a channel needs it. */
    private val live = LiveTuneController(
        scope = viewModelScope,
        engines = EnginePair(previewEngine, player),
        host = LiveTuneController.CoreHost(
            context = appContext,
            settings = settings,
            sourceDao = sourceDao,
            resolver = streamUrlResolver,
            forceMpvStore = forceMpvStore,
            sourceLookup = { id -> sourceById[id] },
            backToLiveEdge = { clearTimeshift() },
            downloadHolds = downloadWatchGuard::holdsOnlyStream,
        ),
    )

    init {
        engines.liveTuner = live
        // A guide that has just been read answers for channels that had nothing until then.
        viewModelScope.launch { guide.read.collect { epgReader.clearCache(); epgRefresh.value++; clearNowPlaying() } }
    }

    override fun onCleared() {
        if (engines.liveTuner === live) engines.liveTuner = null
    }

    /** The source allows one screen, and it is taken: the page says so rather than leave the picture dead. */
    val previewBlockedSingleSession: StateFlow<Boolean> = live.previewBlockedSingleSession

    /** The small picture beside the list. Never written in the history. */
    fun playPreview(channel: ChannelEntity) {
        if (channel.categoryId != null && channel.categoryId in hiddenCategoryIds.value) return
        live.preview(channel, muted = !livePreviewAudio.value)
    }

    /** What the channel has to be asked with, and the page it says it comes from. */
    private fun headersFor(channel: ChannelEntity): String? =
        SourceOverrides.headersWithReferer(channel.httpHeaders, sourceById[channel.sourceId])

    /** What CH+/CH- go through: the list the channel was picked from. */
    private var zapAmong: List<ChannelEntity> = emptyList()

    /** Full screen on ExoPlayer, and not on mpv. */
    val liveOnExo: StateFlow<Boolean> = live.liveOnExo

    init {
        // Its category has just been locked.
        viewModelScope.launch { _previewChannel.whileSealed(sealedCategoryIds) { it.categoryId }.collect { if (_previewChannel.value?.id == it.id) stopPreview() } }
        viewModelScope.launch {
            livePreviewAudio.collect { on ->
                if (!liveOnExo.value && previewEngine.currentUrl != null) previewEngine.setMuted(!on)
            }
        }
        viewModelScope.launch { player.archiveStalled.collect { liveAfterStall() } }
        // On a small television box, the picture beside the list stays small too.
        if (PlayerBudget.of(appContext).lowSpec) {
            viewModelScope.launch {
                liveOnExo.collect { fullScreen -> previewEngine.setMaxVideoHeight(if (fullScreen) null else PREVIEW_MAX_HEIGHT) }
            }
        }
    }

    /** Back to the list: the channel goes on beside it. */
    fun onFullscreenExited() {
        live.detach()
        clearTimeshift()
    }

    /** Something else than a channel takes the screen: a film, an episode, an archive. */
    fun clearLiveOnExo() {
        live.cancelTune()
        live.releaseForArchive()
    }

    /**
     * Plays [channel], picked out of [channels], which CH+/CH- go through from then on. Written in the
     * history straight away: a pick is deliberate, unlike the channels one zaps past.
     */
    fun watch(channel: ChannelEntity, channels: List<ChannelEntity>) {
        zapAmong = channels
        // A key pressed while this one opens waits for the remote to rest, like the second of two changes.
        lastZapPressMs = SystemClock.elapsedRealtime()
        ensurePlaying(channel, picked = true)
    }

    /** The channels that CH+/CH- go through from now on, without touching what plays. */
    fun zapWithin(channels: List<ChannelEntity>) {
        zapAmong = channels
    }

    /** The neighbouring channel ([delta] = +1 down / -1 up), round and round. */
    fun zap(delta: Int) {
        val at = zapAmong.indexOfFirst { it.id == _previewChannel.value?.id }
        if (at < 0 || zapAmong.size < 2) return
        zapTo(zapAmong[(at + delta).mod(zapAmong.size)])
    }

    /** When the channel was last changed with the remote. */
    private var lastZapPressMs: Long? = null

    /**
     * The channel shows at once; its stream waits for the remote to rest. A source takes ten streams opened in a
     * row for abuse, and refuses everything for a few minutes. A single press does not wait.
     */
    private fun zapTo(channel: ChannelEntity) {
        _previewChannel.value = channel
        val now = SystemClock.elapsedRealtime()
        val wait = zapTuneDelayMs(lastZapPressMs, now)
        lastZapPressMs = now
        ZapTiming.shared.markPress(now)
        pendingZapTuneJob?.cancel()
        pendingZapTuneJob = null
        if (wait <= 0L) return startTune(channel)
        // The one still opening would come back in the place of this one, and keep a slow box busy for nothing.
        live.cancelTune()
        pendingZapTuneJob = viewModelScope.launch {
            delay(wait)
            pendingZapTuneJob = null // or startTune would cancel the very job it runs in
            startTune(channel)
        }
    }

    private var pendingZapTuneJob: Job? = null

    private fun ensurePlaying(channel: ChannelEntity, picked: Boolean = false) {
        ZapTiming.shared.clear()
        startTune(channel, picked)
    }

    private fun startTune(channel: ChannelEntity, picked: Boolean = false) {
        // A channel picked replaces the one the remote was still waiting on.
        pendingZapTuneJob?.cancel()
        pendingZapTuneJob = null
        // The one already playing beside the list fills the screen on the same player from the first image.
        live.expectPromotion(channel)
        live.launch { playChannel(channel, picked) }
    }

    private suspend fun playChannel(channel: ChannelEntity, picked: Boolean) {
        val pid = currentProfileId() ?: return
        if (!AdultCategoryClassifier.allows(pid, channel.categoryId, profileDao, categoryDao) || customize.sealsCategory(pid, channel.categoryId)) return
        _previewChannel.value = channel
        clearTimeshift()
        recordLiveHistory(channel, immediate = picked)
        live.start(channel, sourceById[channel.sourceId] ?: sourceDao.getById(channel.sourceId))
    }

    fun previousChannel() {
        val previous = live.previousChannel.value ?: return
        viewModelScope.launch {
            val channel = withContext(Dispatchers.IO) { channelDao.getById(previous.id) } ?: return@launch
            if (channel.sourceId !in ctx.value.sourceIds) return@launch
            ensurePlaying(custom.value.itemNames[CustomizeKeys.channel(channel)]?.let { channel.copy(name = it) } ?: channel)
        }
    }

    private var historyJob: Job? = null

    /** Written after a few seconds, so that the channels one only went past are left out. At once when [immediate]. */
    private fun recordLiveHistory(channel: ChannelEntity, immediate: Boolean = false) {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            if (!immediate) delay(HISTORY_DEBOUNCE_MS)
            val pid = currentProfileId() ?: return@launch
            if (!settings.savesHistory(pid, MediaType.LIVE)) return@launch
            runCatching { historyDao.record(WatchHistoryEntity(profileId = pid, mediaType = MediaType.LIVE, itemId = channel.id)) }
                .onFailure { Log.w(TAG, "the channel ${channel.id} is not in the history", it) }
            runCatching { launcherIntegrationRepository.refreshRecentLive(pid) }
        }
    }

    /** The source gives no address for what was asked from the archive: said rather than left without an answer. */
    private val _catchupUnavailable = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val catchupUnavailable: SharedFlow<Unit> = _catchupUnavailable.asSharedFlow()

    /** What was shown a moment ago no longer comes: back to now, rather than a picture that stands still. */
    private fun liveAfterStall() {
        if (timeshift.offsetSec.value == null) return
        if (CatchupContinue.liveAfterStall(null, timeshift.watchingWallMs.value, System.currentTimeMillis())) goToLive()
    }

    /** How far behind the picture is, in seconds. Null when it is not. */
    val timeshiftOffsetSec: StateFlow<Int?> = timeshift.offsetSec

    /** The source keeps what this channel showed, or this device does. */
    val canRewindLive: StateFlow<Boolean> =
        combine(_previewChannel, live.localTimeshift) { ch, copy -> ch?.catchup == true || (ch != null && copy != null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val rewindStepSec: StateFlow<Int> = settings.liveRewindStepSec
        .stateIn(viewModelScope, SharingStarted.Eagerly, SeekSteps.DEFAULT_LIVE_REWIND_STEP_SEC)

    fun rewindLive() = scrubLive(rewindStepSec.value)
    fun forwardLive() = scrubLive(-rewindStepSec.value)

    private fun catchupWindowOf(ch: ChannelEntity): Int = if (!timeshift.canRewind(ch)) 0 else timeshift.windowSec(ch)

    /** When what is on began, if one can still go back to it. Looked up now: [nowNext] may still be that of the channel before. */
    suspend fun currentProgrammeStart(): CatchupProgrammeStart? {
        val ch = _previewChannel.value ?: return null
        return CatchupProgrammeStart.lookUp(epgReader, ch, custom.value, epgOffset.value, catchupWindowOf(ch))
    }

    fun jumpBackTo(offsetSec: Int) {
        val ch = _previewChannel.value ?: return
        if (!timeshift.canRewind(ch)) return
        timeshift.beginAt(ch, offsetSec)
    }

    private fun scrubLive(deltaSec: Int) {
        val ch = _previewChannel.value ?: return
        timeshift.scrub(ch, deltaSec)
    }

    private fun clearTimeshift() { timeshift.clear() }

    fun goToLive() {
        clearTimeshift()
        _previewChannel.value?.let { ensurePlaying(it) }
    }

    /** Plays what [ch] showed at [startMs]. The time it really starts at, or null when the source has nothing there. */
    private suspend fun loadArchiveStream(ch: ChannelEntity, startMs: Long, offsetSec: Int): Long? {
        val (archive, sourceUa) = withContext(Dispatchers.IO) {
            val source = sourceDao.getById(ch.sourceId) ?: return@withContext null
            val tz = settings.resolveCatchupTimeZone(source)
            archiveUrls.forTimeshift(ch, source, startMs, offsetSec, tz)?.let { it to source.userAgent }
        } ?: run {
            _catchupUnavailable.tryEmit(Unit)
            return null
        }
        if (timeshift.offsetSec.value == null) return null // back to now in the meantime
        _previewChannel.value = ch
        clearLiveOnExo()
        player.play(
            url = archive.url,
            title = ch.name,
            logoUrl = ch.displayLogoUrl,
            isArchive = true,
            userAgent = sourceUa,
            httpHeaders = headersFor(ch),
            rewindStartMs = archive.startMs,
            contentKey = catchupPinKey(ch),
            reconnectProvider = archive.reconnect,
        )
        return archive.startMs
    }

    fun toggleFavorite(channel: ChannelEntity) {
        viewModelScope.launch {
            val pid = currentProfileId() ?: return@launch
            if (favoriteIds.value.contains(channel.id)) {
                userDataWriter.removeFavorite(pid, MediaType.LIVE, channel.id)
            } else {
                favoriteDao.add(FavoriteEntity(profileId = pid, mediaType = MediaType.LIVE, itemId = channel.id))
            }
        }
    }

    fun stopPreview() {
        live.stop()
        _previewChannel.value = null
    }

    /** What is on now, by channel, and when it was looked up. Without a programme, the guide had none to give. */
    private class OnNow(val programme: XtEpgEntry?, val askedMs: Long)

    private val onNow = MutableStateFlow<Map<Long, OnNow>>(emptyMap())

    /** Channel id to the programme on now. Channels without one have no entry. */
    val nowProgrammes: StateFlow<Map<Long, XtEpgEntry>> = onNow
        .map { all -> buildMap { all.forEach { (id, now) -> now.programme?.let { put(id, it) } } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** [nowProgrammes], titles alone. */
    val nowPlaying: StateFlow<Map<Long, String>> = nowProgrammes
        .map { all -> all.mapValues { it.value.title } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private fun clearNowPlaying() { onNow.value = emptyMap() }

    /**
     * Looks up what is on for [loaded], reading only what is missing: a programme that has ended, or a channel
     * that had none a while ago. Only the stored guide is read: a list never asks the source, channel by channel.
     */
    fun ensureNowPlaying(loaded: List<ChannelEntity>) {
        val known = onNow.value
        val nowMs = System.currentTimeMillis()
        val missing = loaded.filter { ch -> known[ch.id].let { it == null || if (it.programme == null) nowMs - it.askedMs > ASK_AGAIN_MS else it.programme.stopMs <= nowMs } }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val found = runCatching { epgReader.nowProgrammesFor(missing, custom.value, epgOffset.value) }.getOrDefault(emptyMap())
            onNow.update { before -> (if (before.size > MAX_NOW_PLAYING) emptyMap() else before) + missing.associate { it.id to OnNow(found[it.id], nowMs) } }
        }
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }

    private companion object {
        const val HISTORY_DEBOUNCE_MS = 5_000L
        /** The preview pane's video ceiling on a 2 GB TV. */
        const val PREVIEW_MAX_HEIGHT = 720
        const val TAG = "SosoTV"
        /** What is on is kept for this many channels: more than any list, and it cannot grow with the source. */
        const val MAX_NOW_PLAYING = 2_000

        /** A channel without a programme is looked up again after this long. */
        const val ASK_AGAIN_MS = 5 * 60_000L
    }
}
