package tv.own.owntv.soso.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.Bouquet
import tv.own.owntv.soso.sort.ChannelGroup
import tv.own.owntv.soso.sort.ChannelSorter
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.sort.DirectRow
import tv.own.owntv.soso.sort.DirectTree
import tv.own.owntv.soso.sort.LiveCategory

typealias LiveGroup = ChannelGroup<ChannelEntity>
typealias LiveVersion = ChannelGroup.Version<ChannelEntity>

/** A choice on a page of Direct, with the number of channels behind it. */
data class DirectChoice(val row: DirectRow, val count: Int)

/** Everything one page of Direct shows. [loading] is true until the first read of the channels ends. */
data class DirectState(
    val page: DirectPage = DirectPage.First,
    val loading: Boolean = true,
    val choices: List<DirectChoice> = emptyList(),
    val channels: List<LiveGroup> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class DirectViewModel(
    private val categoryDao: CategoryDao,
    private val channelDao: ChannelDao,
    private val sourceDao: SourceDao,
    private val profileDao: ProfileDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
    private val soso: SosoSettings,
) : ViewModel() {

    private class Library(val tree: DirectTree, val channels: Map<Long, List<ChannelEntity>>, val favorites: List<ChannelEntity>) {
        private val counts = HashMap<Pair<List<Long>, Boolean>, Int>()

        /** Reading thousands of names takes time on a television: done once for each list. */
        fun count(categories: List<Long>, merge: Boolean): Int = counts.getOrPut(categories to merge) {
            ChannelSorter.group(categories.flatMap { channels[it].orEmpty() }, merge) { it.name }.size
        }
    }

    private val _stack = MutableStateFlow(listOf<DirectPage>(DirectPage.First))

    /** The pages opened so far, the current one last. */
    val stack: StateFlow<List<DirectPage>> = _stack.asStateFlow()

    /** The line each page was left on. */
    private val lines = mutableMapOf<DirectPage, Int>()

    val versions: StateFlow<Map<String, Long>> = soso.versions

    private val library: Flow<Library> = activeProfileSources(settings, sourceDao).flatMapLatest { active ->
        val ids = active.liveSourceIds
        if (ids.isEmpty()) return@flatMapLatest flowOf(Library(DirectTree(emptyList(), emptySet(), false), emptyMap(), emptyList()))
        val kids = profileDao.getById(active.profileId)?.isKids == true
        val hidden = customize.observeVisible(active.profileId, MediaType.LIVE)
        val categories = categoryDao.observe(ids, MediaType.LIVE)
        val tree = combine(categories, hidden, soso.languages) { list, custom, languages -> treeOf(list, custom, languages, kids) }
            .distinctUntilChanged { old, new -> old.categories == new.categories && old.categoryIds == new.categoryIds }
        // The counts say when channels change; while a playlist is being read they change all the time.
        val stored = combine(tree, channelDao.observeCountsByCategory(ids)) { t, _ -> t }.paced().map { t ->
            t to t.categoryIds.associateWith { channelDao.snapshotByCategoryManual(it, active.profileId, "", false, MAX_CHANNELS) }
        }
        // Hiding a channel or adding a favorite does not read the channels again.
        combine(stored, hidden, channelDao.favoritesListAlpha(active.profileId)) { (t, channels), custom, favorites ->
            fun shown(channel: ChannelEntity) = CustomizeKeys.channel(channel) !in custom.hiddenItems
            Library(t, channels.mapValues { (_, list) -> list.filter(::shown) }, favorites.filter { shown(it) && it.sourceId in ids })
        }
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<DirectState> = combine(library, _stack, soso.merge) { lib, stack, merge ->
        val page = stack.last()
        if (page is DirectPage.Channels) {
            DirectState(page, loading = false, channels = groups(lib, page.from, merge))
        } else {
            val choices = lib.tree.rows(page).map { row -> DirectChoice(row, count(lib, row, merge)) }
                // A list that holds only empty event slots today is no use to anyone.
                .filter { it.count > 0 || it.row.opens == DirectPage.Channels(Bouquet.Favorites) }
            DirectState(page, loading = false, choices = choices)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), DirectState())

    fun open(page: DirectPage, fromLine: Int) {
        lines[_stack.value.last()] = fromLine
        lines.remove(page)
        _stack.value += page
    }

    /** False when the first page is already showing. */
    fun back(): Boolean {
        if (_stack.value.size == 1) return false
        lines.remove(_stack.value.last())
        _stack.value = _stack.value.dropLast(1)
        return true
    }

    fun rememberLine(page: DirectPage, line: Int) { lines[page] = line }

    fun lineOf(page: DirectPage): Int = lines[page] ?: 0

    fun chooseVersion(group: LiveGroup, version: LiveVersion?) =
        soso.chooseVersion(group.id, version?.item?.id)

    private fun treeOf(categories: List<CategoryEntity>, custom: SectionCustomizations, languages: Set<String>, kids: Boolean): DirectTree {
        val hidden = AdultCategoryClassifier.hiddenCategoryIds(categories, custom.hiddenCategories, kids)
        return DirectTree(categories.filter { it.id !in hidden }.map { LiveCategory(it.id, it.name) }, languages, kids)
    }

    private fun groups(lib: Library, bouquet: Bouquet, merge: Boolean): List<LiveGroup> {
        val channels = if (bouquet == Bouquet.Favorites) lib.favorites else lib.tree.categoriesOf(bouquet).flatMap { lib.channels[it].orEmpty() }
        return ChannelSorter.group(channels, merge) { it.name }
    }

    private fun count(lib: Library, row: DirectRow, merge: Boolean): Int =
        if (row.opens == DirectPage.Channels(Bouquet.Favorites)) ChannelSorter.group(lib.favorites, merge) { it.name }.size
        else lib.count(row.categories, merge)

    /** The first value at once, then at most one every two seconds. */
    private fun <T> Flow<T>.paced(): Flow<T> = flow { conflate().collect { emit(it); delay(2_000) } }

    private companion object {
        /** More than any provider puts in one category. */
        const val MAX_CHANNELS = 5_000
    }
}

/** The version to play: the one chosen by hand while it still exists, or the best. */
fun LiveGroup.pick(versions: Map<String, Long>): LiveVersion =
    versions[id]?.let { chosen -> this.versions.firstOrNull { it.item.id == chosen } } ?: this.versions.first()
