package tv.own.owntv.soso.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.ChannelSorter
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality

/** What the settings page shows. [source] is null when the profile has none. */
data class Choices(
    val languages: Set<String> = emptySet(),
    val merge: Boolean = true,
    val shelves: Set<Shelf> = Shelf.Usual,
    val quality: TopQuality = TopQuality.AUTO,
    val source: String? = null,
    val hidden: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SosoSettingsViewModel(
    private val soso: SosoSettings,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
    sourceDao: SourceDao,
) : ViewModel() {

    private val source = activeProfileSources(settings, sourceDao).map { it.sources.firstOrNull()?.name }

    private val hidden = settings.activeProfileId.flatMapLatest { id -> customize.observe(id, MediaType.LIVE) }.map { custom ->
        // Hiding a channel hides each of its versions.
        custom.hiddenItems.values.map { ChannelSorter.parse(it)?.key ?: it }.distinct().size
    }

    val choices: StateFlow<Choices> = combine(
        combine(soso.languages, soso.merge, soso.shelves, soso.quality) { languages, merge, shelves, quality -> Choices(languages, merge, shelves, quality) },
        source,
        hidden,
    ) { chosen, name, count -> chosen.copy(source = name, hidden = count) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Choices(soso.languages.value, soso.merge.value, soso.shelves.value, soso.quality.value))

    fun toggleLanguage(code: String) = soso.toggleLanguage(code)

    fun toggleMerge() = soso.toggleMerge()

    fun toggleShelf(shelf: Shelf) = soso.toggleShelf(shelf)

    fun nextQuality() = soso.nextQuality()

    fun showHidden() {
        viewModelScope.launch {
            val profile = settings.activeProfileId.first()
            val items = customize.observe(profile, MediaType.LIVE).first().hiddenItems
            if (items.isNotEmpty()) customize.setItemsHidden(profile, MediaType.LIVE, items, hidden = false)
        }
    }
}
