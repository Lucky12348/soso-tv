package tv.own.owntv.soso.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.useReaderConnection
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.OwnTVDatabase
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
import tv.own.owntv.soso.sort.Finder
import tv.own.owntv.soso.sort.LiveCategory
import tv.own.owntv.soso.sort.Pack
import tv.own.owntv.soso.sort.Pin
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.sort.upTo

typealias LiveGroup = ChannelGroup<ChannelEntity>
typealias LiveVersion = ChannelGroup.Version<ChannelEntity>

/** A choice on a page of Direct. [count] is the number of channels behind it, null when it is not counted, or not yet. */
data class DirectChoice(val row: DirectRow, val count: Int?)

/** Everything one page of Direct shows. [loading] is true until it has been read. */
data class DirectState(
    val page: DirectPage = DirectPage.First,
    val loading: Boolean = true,
    val choices: List<DirectChoice> = emptyList(),
    val channels: List<LiveGroup> = emptyList(),
)

/** What the source has for Direct, and what can go on the first page. */
data class DirectFigures(val sent: Int, val shelves: List<Shelf>, val regions: List<DirectRow>, val tree: DirectTree)

@OptIn(ExperimentalCoroutinesApi::class)
class DirectViewModel(
    private val db: OwnTVDatabase,
    private val categoryDao: CategoryDao,
    private val channelDao: ChannelDao,
    private val sourceDao: SourceDao,
    private val profileDao: ProfileDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
    private val soso: SosoSettings,
) : ViewModel() {

    /** Channels are read when a page needs them: a source can have thirty thousand. */
    private class Library(val tree: DirectTree, val sizes: Map<Long, Int>, val favorites: List<ChannelEntity>, val sources: List<Long>, private val hidden: Set<String>, private val shelf: Shelves) {
        private val counts = java.util.concurrent.ConcurrentHashMap<Pair<Bouquet, Boolean>, Int>()

        val sent: Int get() = sizes.values.sum()

        fun shown(channel: ChannelEntity) = hidden.isEmpty() || CustomizeKeys.channel(channel) !in hidden

        fun isRead(categories: List<Long>) = categories.all { shelf.read.containsKey(it) }

        suspend fun channels(bouquet: Bouquet): List<ChannelEntity> =
            tree.categoriesOf(bouquet).flatMap { id -> shelf.of(id).filter { shown(it) && tree.shows(bouquet, id, it.name) } }

        fun counted(bouquet: Bouquet, merge: Boolean): Int? = counts[bouquet to merge]

        /** Reading thousands of names takes time on a television: done once for each list. */
        suspend fun count(bouquet: Bouquet, merge: Boolean): Int = counted(bouquet, merge)
            ?: ChannelSorter.group(channels(bouquet), merge) { it.name }.size.also { counts[bouquet to merge] = it }
    }

    /** The categories read so far, until the source changes. */
    private inner class Shelves(private val profile: Long) {
        val read = java.util.concurrent.ConcurrentHashMap<Long, List<ChannelEntity>>()

        suspend fun of(category: Long): List<ChannelEntity> =
            read[category] ?: channelDao.snapshotByCategoryManual(category, profile, "", false, MAX_CHANNELS).also { read[category] = it }
    }

    private val _stack = MutableStateFlow(listOf<DirectPage>(DirectPage.First))

    /** The pages opened so far, the current one last. */
    val stack: StateFlow<List<DirectPage>> = _stack.asStateFlow()

    /** The line each page was left on. */
    private val lines = mutableMapOf<DirectPage, Int>()

    val versions: StateFlow<Map<String, Long>> = soso.versions

    private val library: Flow<Library> = activeProfileSources(settings, sourceDao).flatMapLatest { active ->
        val ids = active.liveSourceIds
        if (ids.isEmpty()) return@flatMapLatest flowOf(Library(DirectTree(emptyList(), false), emptyMap(), emptyList(), emptyList(), emptySet(), Shelves(active.profileId)))
        val kids = profileDao.getById(active.profileId)?.isKids == true
        val hidden = customize.observeVisible(active.profileId, MediaType.LIVE)
        val categories = categoryDao.observe(ids, MediaType.LIVE)
        val tree = combine(categories, hidden) { list, custom -> treeOf(list, custom, kids) }
            .distinctUntilChanged { old, new -> old.categories == new.categories && old.categoryIds == new.categoryIds }
        // The counts say when channels change; while a playlist is being read they change all the time.
        val stored = combine(tree, channelDao.observeCountsByCategory(ids).distinctUntilChanged()) { t, counts -> t to counts.associate { it.categoryId to it.itemCount } }.paced()
            .map { (t, sizes) -> Triple(t, sizes, Shelves(active.profileId)) }
        // Hiding a channel or adding a favorite does not read the channels again.
        combine(stored, hidden, channelDao.favoritesListAlpha(active.profileId)) { (t, sizes, shelves), custom, favorites ->
            val lib = Library(t, sizes, emptyList(), ids, custom.hiddenItems.keys, shelves)
            Library(t, sizes, favorites.filter { lib.shown(it) && it.sourceId in ids }, ids, custom.hiddenItems.keys, shelves)
        }
    }.flowOn(Dispatchers.Default).shareIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), replay = 1)

    /** Null until the source has been read. */
    val figures: StateFlow<DirectFigures?> = library.map { lib -> DirectFigures(lib.sent, lib.tree.shelves(), lib.tree.rows(DirectPage.Everything), lib.tree) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private class Asked(val lib: Library, val page: DirectPage, val merge: Boolean, val first: First, val quality: TopQuality)

    /** What was chosen for the first page. */
    private data class First(val shelves: Set<Shelf>, val pins: List<Pin>)

    private val first = combine(soso.shelves, soso.pins, ::First)

    val state: StateFlow<DirectState> = combine(library, _stack.map { it.last() }.distinctUntilChanged(), soso.merge, first, soso.quality, ::Asked).transformLatest { asked ->
        val lib = asked.lib
        val page = asked.page
        if (page is DirectPage.Channels) {
            if (page.from != Bouquet.Favorites && !lib.isRead(lib.tree.categoriesOf(page.from)) && shownPage != page) emit(DirectState(page))
            emit(DirectState(page, loading = false, channels = groups(lib, page.from, asked.merge, asked.quality)))
        } else if (lib.tree.categoryIds.isEmpty() && page == DirectPage.First) {
            emit(DirectState(page, loading = false))
        } else {
            val rows = lib.tree.rows(page, asked.first.shelves, asked.first.pins)
                .filter { row -> row.opens == FAVORITES || row.categories.any { (lib.sizes[it] ?: 0) > 0 } }
            fun known(row: DirectRow): Int? = when {
                row.opens == FAVORITES -> ChannelSorter.group(lib.favorites, asked.merge) { it.name }.size
                else -> row.channels?.let { lib.counted(it, asked.merge) }
            }
            // The page comes at once, its numbers a moment later.
            val known = rows.map { DirectChoice(it, known(it)) }
            if (known.any { it.count == null && it.row.channels != null }) emit(DirectState(page, loading = false, choices = known.filter { it.count != 0 || it.row.opens == FAVORITES }))
            val choices = known.map { c -> c.row.channels?.takeIf { c.count == null }?.let { c.copy(count = lib.count(it, asked.merge)) } ?: c }
                // A list that holds only empty event slots today is no use to anyone.
                .filter { it.count != 0 || it.row.opens == FAVORITES }
            emit(DirectState(page, loading = false, choices = choices))
        }
        shownPage = page
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), DirectState())

    /** A page that is read again in place keeps what it shows meanwhile. */
    @Volatile private var shownPage: DirectPage? = null

    /** Only the lists of channels are counted, not the pages that lead to several of them. */
    private val DirectRow.channels: Bouquet? get() = (opens as? DirectPage.Channels)?.from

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

    /**
     * Opens the list that holds [channel], on its line: the one already open if it is there, or else the
     * favorites it was added to, or the bouquet it belongs to. Returns the channels of that list.
     * Without [move], Direct stays where it was left.
     */
    suspend fun reveal(channel: Long, move: Boolean = true): List<LiveGroup> {
        val lib = library.first()
        fun holds(list: List<LiveGroup>) = list.indexOfFirst { g -> g.versions.any { it.item.id == channel } }
        suspend fun listed(page: DirectPage) = (page as? DirectPage.Channels)?.let { groups(lib, it.from, soso.merge.value, soso.quality.value) }.orEmpty()
        return withContext(Dispatchers.Default) {
            val here = _stack.value
            val open = listed(here.last())
            val at = holds(open)
            if (at >= 0) {
                if (move) lines[here.last()] = at
                return@withContext open
            }
            val wanted = channelDao.getById(channel)
            val path = wanted?.categoryId?.let { lib.tree.pathTo(it, soso.shelves.value, soso.pins.value, wanted.name) } ?: listOf(DirectPage.First, FAVORITES)
            val list = listed(path.last())
            val line = holds(list)
            if (line < 0) return@withContext emptyList()
            if (move) {
                lines[path.last()] = line
                _stack.value = path
            }
            list
        }
    }

    /** The channels that answer [query], the closest first, and of equal ones those in French or Arabic first. */
    fun find(query: Flow<String>): Flow<List<LiveGroup>> = combine(library, query, soso.merge, soso.quality, ::Looked).mapLatest { asked ->
        val patterns = Finder.patterns(asked.text)
        if (patterns.isEmpty() || asked.lib.sources.isEmpty()) return@mapLatest emptyList()
        // The whole of them would not fit in memory: the database gives those that can answer, without their order.
        val some = named(patterns.joinToString(" AND ") { "nameKey GLOB ?" }, patterns, asked.lib.sources).ifEmpty {
            if (asked.text.trim().length > 3) named("REPLACE(REPLACE(nameKey, '-', ''), ' ', '') GLOB ?", listOf(Finder.joinedPattern(asked.text)), asked.lib.sources) else emptyList()
        }
        val inside = asked.lib.tree.categoryIds.toSet()
        // Only the channels that will be seen are read whole: this runs at every letter.
        val seen = closest(ChannelSorter.group(some.filter { it.category in inside }, asked.merge) { it.name }, asked.text)
            .take(MOST_SEEN).flatMapTo(HashSet()) { g -> g.versions.map { it.item.id } }
        val channels = some.filter { it.id in seen }.mapNotNull { channelDao.getById(it.id) }.filter(asked.lib::shown)
        closest(ChannelSorter.group(channels, asked.merge) { it.name }.map { it.upTo(asked.quality) }, asked.text)
    }.flowOn(Dispatchers.Default)

    private class Looked(val lib: Library, val text: String, val merge: Boolean, val quality: TopQuality)

    /** What is enough of a channel to tell if it answers. */
    private class Named(val id: Long, val category: Long?, val name: String)

    private fun <T> closest(groups: List<ChannelGroup<T>>, text: String): List<ChannelGroup<T>> =
        Finder(groups.sortedByDescending { g -> g.versions.any { v -> v.name.languages.any(HOME::contains) } }) { it.title }.find(text)

    private suspend fun named(where: String, bound: List<String>, sources: List<Long>): List<Named> {
        val near = HOME_CODES.joinToString(" OR ") { "name LIKE '$it%'" }
        val sql = "SELECT id, categoryId, name FROM channels WHERE sourceId IN (${sources.joinToString(",")}) AND $where ORDER BY ($near) DESC, sourceId, sortOrder LIMIT $MOST_FOUND"
        return db.useReaderConnection { connection ->
            connection.usePrepared(sql) { row ->
                bound.forEachIndexed { i, text -> row.bindText(i + 1, text) }
                buildList { while (row.step()) add(Named(row.getLong(0), if (row.isNull(1)) null else row.getLong(1), row.getText(2))) }
            }
        }
    }

    fun rememberLine(page: DirectPage, line: Int) { lines[page] = line }

    fun lineOf(page: DirectPage): Int = lines[page] ?: 0

    fun chooseVersion(group: LiveGroup, version: LiveVersion?) =
        soso.chooseVersion(group.id, version?.item?.id)

    private fun treeOf(categories: List<CategoryEntity>, custom: SectionCustomizations, kids: Boolean): DirectTree {
        val hidden = AdultCategoryClassifier.hiddenCategoryIds(categories, custom.hiddenCategories, kids)
        return DirectTree(categories.filter { it.id !in hidden }.map { LiveCategory(it.id, it.name) }, kids)
    }

    private suspend fun groups(lib: Library, bouquet: Bouquet, merge: Boolean, quality: TopQuality): List<LiveGroup> {
        val channels = if (bouquet == Bouquet.Favorites) lib.favorites else lib.channels(bouquet)
        val groups = ChannelSorter.group(channels, merge) { it.name }.map { it.upTo(quality) }
        return if (bouquet == Bouquet.Together(Pack.MBC_SHAHID)) groups.sortedBy { DirectTree.rank(it.title) } else groups
    }

    /** The first value at once, then at most one every two seconds. */
    private fun <T> Flow<T>.paced(): Flow<T> = flow { conflate().collect { emit(it); delay(2_000) } }

    private companion object {
        /** More than any provider puts in one category. */
        const val MAX_CHANNELS = 5_000
        const val MOST_FOUND = 300
        const val MOST_SEEN = 40
        val FAVORITES = DirectPage.Channels(Bouquet.Favorites)
        val HOME = setOf("fr", "ar")
        val HOME_CODES = listOf("FR", "AR")
    }
}

/** The version to play: the one chosen by hand while it still exists, or the best. */
fun LiveGroup.pick(versions: Map<String, Long>): LiveVersion =
    versions[id]?.let { chosen -> this.versions.firstOrNull { it.item.id == chosen } } ?: this.versions.first()
