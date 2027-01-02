package tv.own.owntv.soso.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.AppLanguage
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.features.autostart.AutoStart
import tv.own.owntv.features.autostart.AutoStartOptions
import tv.own.owntv.features.autostart.AutoStartStore
import tv.own.owntv.features.pip.PictureInPicture
import tv.own.owntv.player.ZoomMode
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.matches.Competition
import tv.own.owntv.soso.matches.FollowedCompetitions
import tv.own.owntv.soso.sort.ChannelSorter
import tv.own.owntv.soso.sort.Pin
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.source.Subscription
import tv.own.owntv.soso.source.Subscriptions
import tv.own.owntv.soso.subtitles.EpisodeSubtitles

/** What the settings page shows. [source] is null when the profile has none. */
data class Choices(
    val merge: Boolean = true,
    val sound: Boolean = true,
    val shelves: Set<Shelf> = Shelf.Usual,
    val pins: List<Pin> = emptyList(),
    val quality: TopQuality = TopQuality.AUTO,
    val source: String? = null,
    val hidden: Int = 0,
    val picture: PictureChoices = PictureChoices(),
)

/** The competitions followed, and how many minutes before a match its reminder comes. */
data class MatchChoices(val followed: Set<Competition>, val lead: Int)

/** What is known of the account of the source, and what the app does without being asked. */
data class AccountChoices(val subscription: Subscription?, val warnsEnd: Boolean, val autoUpdate: Boolean)

/** How films and channels are shown and heard. A language is "" when the source decides. */
data class PictureChoices(
    val audio: String = "",
    val subtitles: List<String> = emptyList(),
    val subtitleKey: Boolean = false,
    val subtitleSize: Float = 1f,
    val zoom: ZoomMode = ZoomMode.FIT,
    val rate: Boolean = false,
    val next: Boolean = true,
    val sharp: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SosoSettingsViewModel(
    private val soso: SosoSettings,
    private val customize: CustomizationStore,
    private val context: Context,
    private val settings: SettingsRepository,
    sourceDao: SourceDao,
    private val small: PictureInPicture,
    private val followed: FollowedCompetitions,
    subscriptions: Subscriptions,
    private val episodeSubtitles: EpisodeSubtitles,
) : ViewModel() {

    private val source = activeProfileSources(settings, sourceDao).map { it.sources.firstOrNull()?.name }

    private val hidden = settings.activeProfileId.flatMapLatest { id -> customize.observe(id, MediaType.LIVE) }.map { custom ->
        // Hiding a channel hides each of its versions.
        custom.hiddenItems.values.map { ChannelSorter.parse(it)?.key ?: it }.distinct().size
    }

    private val picture = combine(
        combine(settings.preferredAudioLang, combine(episodeSubtitles.order, soso.subtitleKey, ::Pair), settings.subtitleScaleMpv) { audio, subtitles, size -> Triple(audio, subtitles, size) },
        settings.defaultZoom,
        settings.autoFrameRateFilms,
        settings.autoPlayNext,
        soso.sharp,
    ) { (audio, subtitles, size), zoom, rate, next, sharp ->
        PictureChoices(audio, subtitles.first, subtitles.second.isNotEmpty(), size, ZoomMode.entries.firstOrNull { it.name == zoom } ?: ZoomMode.FIT, rate, next, sharp)
    }

    /** Opens the app when the television starts or wakes up. */
    private val _opens = MutableStateFlow(AutoStartStore(context).read().onWake)
    val opens: StateFlow<Boolean> = _opens.asStateFlow()

    val choices: StateFlow<Choices> = combine(
        combine(soso.merge, settings.livePreviewAudio, soso.shelves, soso.pins, soso.quality) { merge, sound, shelves, pins, quality -> Choices(merge, sound, shelves, pins, quality) },
        source,
        hidden,
        picture,
    ) { chosen, name, count, picture -> chosen.copy(source = name, hidden = count, picture = picture) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Choices(soso.merge.value, true, soso.shelves.value, soso.pins.value, soso.quality.value))

    val matches: StateFlow<MatchChoices?> = combine(followed.all, followed.lead) { all, lead -> MatchChoices(all.toSet(), lead) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val account: StateFlow<AccountChoices> = combine(subscriptions.current, soso.warnsEnd, soso.autoUpdate) { subscription, warns, auto -> AccountChoices(subscription, warns, auto) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountChoices(subscriptions.current.value, soso.warnsEnd.value, soso.autoUpdate.value))

    fun toggleWarnsEnd() = soso.toggleWarnsEnd()

    fun toggleAutoUpdate() = soso.toggleAutoUpdate()

    val language: AppLanguage = AppLanguage.chosen(context)

    /** Gives the new choice, when the app does not have to open again for it. */
    fun nextLanguage(): AppLanguage = after(AppLanguage.entries, AppLanguage.chosen(context)).also { AppLanguage.choose(context, it) }

    fun toggleCompetition(competition: Competition) { viewModelScope.launch { followed.toggle(competition) } }

    fun nextLead() { viewModelScope.launch { followed.setLead(after(SportsConfig.REMINDER_LEAD_CHOICES, matches.value?.lead ?: return@launch)) } }

    fun toggleSound() = set { setLivePreviewAudio(!choices.value.sound) }

    /** Shows or hides what was added. */
    fun turn(pin: Pin) = soso.turn(pin)

    fun togglePin(pin: Pin) = soso.togglePin(pin)

    fun toggleMerge() = soso.toggleMerge()

    fun toggleShelf(shelf: Shelf) = soso.toggleShelf(shelf)

    fun nextQuality() = soso.nextQuality()

    fun nextAudio() = set { setPreferredAudioLang(after(AUDIO, choices.value.picture.audio)) }

    fun nextSubtitles() = set {
        val order = after(SUBTITLES, choices.value.picture.subtitles.joinToString(","))
        soso.setSubtitles("profile.${activeProfileId.first()}", order)
        // The films and the channels take the first one, when they have it.
        setPreferredSubLang(order.substringBefore(','))
    }

    fun nextSubtitleSize() = set {
        val size = after(SIZES, SIZES.minBy { abs(it - choices.value.picture.subtitleSize) })
        setSubtitleScaleMpv(size)
        setSubtitleScaleExo(size)
    }

    fun nextZoom() = set { setDefaultZoom(after(ZOOMS, choices.value.picture.zoom).name) }

    fun toggleRate() = set {
        val on = !choices.value.picture.rate
        setAutoFrameRateFilms(on)
        setAutoFrameRateLive(on)
    }

    fun toggleSharp() = soso.toggleSharp()

    fun toggleNext() = set { setAutoPlayNext(!choices.value.picture.next) }

    /** Android may first ask for the right to open over other apps. */
    fun toggleOpens() {
        val store = AutoStartStore(context)
        val on = !_opens.value
        AutoStart.update(context, store.read(), AutoStartOptions(onBoot = on, onWake = on))
        _opens.value = on
    }

    /** Goes on in a small picture when one leaves the app. Null where the television cannot do it. */
    val keepsPlaying: StateFlow<Boolean>? = small.enabled.takeIf { small.supported }

    fun toggleKeepsPlaying() = small.setEnabled(!small.enabled.value)

    private fun set(change: suspend SettingsRepository.() -> Unit) { viewModelScope.launch { settings.change() } }

    private fun <T> after(all: List<T>, now: T): T = all[(all.indexOf(now) + 1) % all.size]

    fun showHidden() {
        viewModelScope.launch {
            val profile = settings.activeProfileId.first()
            val items = customize.observe(profile, MediaType.LIVE).first().hiddenItems
            if (items.isNotEmpty()) customize.setItemsHidden(profile, MediaType.LIVE, items, hidden = false)
        }
    }

    companion object {
        private val AUDIO = listOf("", "fr", "ar", "en")
        private val SUBTITLES = listOf("fr,ar", "ar,fr", "fr", "ar", "en", "")
        val SIZES = listOf(0.8f, 1f, 1.3f, 1.6f)
        private val ZOOMS = listOf(ZoomMode.FIT, ZoomMode.FILL, ZoomMode.STRETCH)
    }
}
