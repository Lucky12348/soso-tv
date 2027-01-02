package tv.own.owntv.soso.vod

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.useReaderConnection
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.HistoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.soso.Listing
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.Country
import tv.own.owntv.soso.sort.Finder
import tv.own.owntv.soso.sort.Genre
import tv.own.owntv.soso.sort.Origin
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.sort.VodCategory
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.VodItem
import tv.own.owntv.soso.sort.VodLibrary
import tv.own.owntv.soso.sort.VodPlan
import tv.own.owntv.soso.sort.VodSorter
import tv.own.owntv.soso.sort.VodVersion
import tv.own.owntv.soso.sort.titleKey
import tv.own.owntv.soso.ui.KeyboardPlace
import tv.own.owntv.soso.ui.searchBoard

/** What fills the page below the bar. */
sealed interface VodView {
    /** What was started, what is new, and a row for each genre. */
    data object Rows : VodView
    data object Mine : VodView
    /** A whole list. [genre] null is everything. */
    data class Whole(val genre: Genre?) : VodView
    data object Countries : VodView
    data object Genres : VodView
    data object Search : VodView
}

/** The lists of one side. [library] is null while titles are sorted: [done] of [total] are. */
data class VodState(
    val origin: Origin? = null,
    /** Where the source has titles from, with how many. */
    val origins: List<Pair<Origin, Int>> = emptyList(),
    val library: VodLibrary? = null,
    val done: Int = 0,
    val total: Int = 0,
)

/** Where the focus is, kept outside the screen: Back from a title lands on its poster. */
class VodPlace {
    var view by mutableStateOf<VodView>(VodView.Rows)

    /** Where Back leads from [view]. */
    var from by mutableStateOf<VodView>(VodView.Rows)

    /** The button of the bar. */
    var button by mutableIntStateOf(1)

    /** Below the bar. */
    var inside by mutableStateOf(false)
    var line by mutableIntStateOf(0)

    /** Where each row, and each page of posters, was left. */
    val columns = mutableStateMapOf<String, Int>()

    val search = TitleSearch()

    var inEpisodes by mutableStateOf(false)
}

/** What is looked for among the titles of one side. */
class TitleSearch {
    internal val keyboard = KeyboardPlace { searchBoard(it) }
    val query = MutableStateFlow("")
    internal var inResults by mutableStateOf(false)
    internal var item by mutableIntStateOf(0)

    fun type(text: String) {
        if (text == query.value) return
        query.value = text.take(40)
        item = 0
    }
}

/** How much of a film, or of the last episode of a series, was seen. */
data class Watched(val id: Long, val part: Float, val positionMs: Long)

/** The title whose page is open. */
data class Opened(val group: VodGroup)

@OptIn(ExperimentalCoroutinesApi::class)
class VodViewModel(
    private val db: OwnTVDatabase,
    private val categoryDao: CategoryDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val sourceDao: SourceDao,
    private val progressDao: ProgressDao,
    private val historyDao: HistoryDao,
    private val launcher: LauncherIntegrationRepository,
    private val profileDao: ProfileDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
    private val soso: SosoSettings,
    private val broadcasts: BroadcastDates,
) : ViewModel() {

    /** Films and series are listed the same way: one of these for each. */
    inner class Side internal constructor(private val type: MediaType) {
        val place = VodPlace()

        private val _opened = MutableStateFlow<Opened?>(null)
        val opened: StateFlow<Opened?> = _opened.asStateFlow()

        val choices = if (type == MediaType.MOVIE) soso.films else soso.series

        private val base: SharedFlow<Base> = baseOf(type).flowOn(Dispatchers.Default).shareIn(viewModelScope, SharingStarted.WhileSubscribed(KEPT), replay = 1)

        /** The countries read last, so that going from one to the other and back does not wait. */
        private var read: Pair<Base?, LinkedHashMap<Origin, VodLibrary>> = null to LinkedHashMap()

        /** Kept for a while: reading tens of thousands of titles takes seconds. */
        val state: StateFlow<VodState> = combine(base, choices.origin) { base, wanted -> base to wanted }.flatMapLatest { (base, wanted) ->
            channelFlow {
                val origin = base.origins.firstOrNull { it.first == wanted }?.first ?: base.origins.firstOrNull()?.first
                if (origin == null) {
                    trySend(VodState(library = VodLibrary.Empty))
                    return@channelFlow
                }
                // While the source is read again, the list from before stays.
                val before = read.second[origin]
                if (read.first !== base) read = base to LinkedHashMap()
                val kept = read.second
                if (kept[origin] == null) {
                    val categories = base.plan.categoriesOf(origin)
                    val total = categories.sumOf { base.counts[it] ?: 0 }
                    trySend(VodState(origin, base.origins, before, 0, total))
                    val sorter = base.plan.Sorter(origin)
                    var done = 0
                    read(base, "WHERE ${inside(base, categories)} ORDER BY sourceId, sortOrder") { item ->
                        sorter.add(item)
                        if (++done % STEP == 0) {
                            // Another country may have been chosen since.
                            ensureActive()
                            if (before == null) trySend(VodState(origin, base.origins, null, done.coerceAtMost(total), total))
                        }
                    }
                    while (kept.size >= MOST_KEPT) kept.remove(kept.keys.first())
                    kept[origin] = sorter.library()
                }
                trySend(VodState(origin, base.origins, kept[origin]))
            }.conflate()
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEPT), VodState())

        /** What was started and not finished, the last one first. */
        val resume: StateFlow<List<Watched>> = settings.activeProfileId.flatMapLatest { profile ->
            when {
                profile < 0 -> flowOf(emptyList())
                type == MediaType.MOVIE -> progressDao.observeMovieProgress(profile).map { rows ->
                    rows.sortedByDescending { it.updatedAt }.mapNotNull { watched(it.itemId, it.positionMs, it.durationMs) }
                }
                else -> progressDao.observeLatestEpisodeProgressPerSeries(profile).map { rows ->
                    rows.sortedByDescending { it.updatedAt }.mapNotNull { watched(it.seriesId, it.positionMs, it.durationMs) }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEPT), emptyList())

        private fun watched(id: Long, position: Long, duration: Long): Watched? =
            if (duration <= 0 || position >= duration * 0.95) null else Watched(id, position.toFloat() / duration, position)

        /** What was started, from any country. */
        val started: StateFlow<List<VodGroup>> = titlesOf(resume.map { list -> list.map { it.id } }.distinctUntilChanged())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEPT), emptyList())

        /** The titles of [ids], in their order, each once. Those of the country on screen come from its list, the others are read. */
        fun titlesOf(ids: Flow<Collection<Long>>): Flow<List<VodGroup>> = combine(base, state.map { it.library }.distinctUntilChanged(), ids) { base, library, wanted ->
            if (wanted.isEmpty()) return@combine emptyList()
            val others = wanted.filter { library?.groupOf(it) == null }
            val sorter = base.plan.Sorter(null)
            others.chunked(500).forEach { some -> read(base, "WHERE id IN (${some.joinToString(",")})") { sorter.add(it) } }
            val found = HashMap<Long, VodGroup>()
            sorter.groups().forEach { g -> g.all.forEach { found[it.id] = g } }
            wanted.mapNotNull { library?.groupOf(it) ?: found[it] }.distinct()
        }.flowOn(Dispatchers.Default)

        fun open(group: VodGroup) = show(Opened(state.value.library?.groupOf(group.versions.first().id) ?: group))

        /**
         * Every country answers, the one on screen first. A series that few titles answer to is also looked for
         * under its other names: "Bab Al Hara" is باب الحارة for a source.
         */
        fun search(query: Flow<String>): Flow<List<VodGroup>> = combine(base, query, choices.origin) { base, text, wanted -> Triple(base, text, wanted) }.transformLatest { (base, text, wanted) ->
            val found = named(base, text, wanted)
            emit(found)
            if (type != MediaType.SERIES || found.size >= FEW_TITLES || text.titleKey().length < LONG_ENOUGH || base.plan.places.isEmpty()) return@transformLatest
            // The name is only sent once it is typed.
            delay(NAME_TYPED_MS)
            val seen = found.flatMapTo(HashSet()) { g -> g.all.map { it.id } }
            val others = broadcasts.otherNames(text).filter { it.titleKey() != text.titleKey() }.take(MOST_NAMES)
                .flatMap { name -> named(base, name, wanted).filter { it.title.titleKey().startsWith(name.titleKey()) } }
                .filter { g -> g.all.none { it.id in seen } }.distinctBy { it.key }
            if (others.isNotEmpty()) emit(found + others)
        }.flowOn(Dispatchers.Default)

        private suspend fun named(base: Base, text: String, wanted: Origin?): List<VodGroup> {
            val patterns = Finder.patterns(text)
            if (patterns.isEmpty() || base.plan.places.isEmpty()) return emptyList()
            val here = base.origins.firstOrNull { it.first == wanted }?.first ?: base.origins.firstOrNull()?.first
            val near = here?.let { base.plan.categoriesOf(it) }.orEmpty()
            val order = "ORDER BY COALESCE(categoryId, $NO_CATEGORY) IN (${near.joinToString(",")}) DESC, addedAt DESC LIMIT $MOST_FOUND"
            val sorter = base.plan.Sorter(null)
            val seen = HashSet<Long>()
            val all = inside(base, base.plan.places.keys)
            read(base, "WHERE $all AND ${patterns.joinToString(" AND ") { "nameKey GLOB ?" }} $order", patterns) { if (seen.add(it.id)) sorter.add(it) }
            // "spiderman" is Spider-Man: slower to look for, and only when little else answers.
            if (seen.size < FEW && text.trim().length > 3) {
                read(base, "WHERE $all AND REPLACE(REPLACE(nameKey, '-', ''), ' ', '') GLOB ? $order", listOf(Finder.joinedPattern(text))) { if (seen.add(it.id)) sorter.add(it) }
            }
            return Finder(sorter.groups().sortedByDescending { it.origin == here }) { it.title }.find(text)
        }

        /**
         * The same title under other names, as a source lists a Turkish series again in Arabic: those with the
         * same picture, or that bear one of [names].
         */
        suspend fun relatives(group: VodGroup, names: List<String> = emptyList()): List<VodGroup> = withContext(Dispatchers.Default) {
            val base = base.first()
            val own = group.all.map { it.id }.toSet()
            val sorter = base.plan.Sorter(null)
            val seen = HashSet(own)
            val pictures = listOfNotNull(group.poster?.ifBlank { null }, show(group.versions.first().id)?.backdropUrl?.ifBlank { null }).distinct()
            if (pictures.isNotEmpty() && type == MediaType.SERIES) {
                val same = ArrayList<VodItem>()
                val marks = pictures.joinToString(",") { "?" }
                read(base, "WHERE ${inside(base, base.plan.places.keys)} AND (posterUrl IN ($marks) OR backdropUrl IN ($marks)) LIMIT ${MOST_ALIKE + own.size + 1}", pictures + pictures) { if (it.id !in own) same += it }
                // A picture that many titles share says nothing.
                if (same.size <= MOST_ALIKE) same.forEach { if (seen.add(it.id)) sorter.add(it) }
            }
            val keys = names.map { it.titleKey() }.filter { it.length > 2 }.toSet()
            names.distinctBy { it.titleKey() }.filter { it.titleKey() in keys }.take(MOST_NAMES).forEach { name ->
                val patterns = Finder.patterns(name)
                read(base, "WHERE ${inside(base, base.plan.places.keys)} AND ${patterns.joinToString(" AND ") { "nameKey GLOB ?" }} LIMIT $MOST_FOUND", patterns) { item ->
                    if (VodSorter.parse(item.name).title.titleKey() in keys && seen.add(item.id)) sorter.add(item)
                }
            }
            val byHand = joinedTo(base, group)
            byHand + sorter.groups().filter { it.named != group.named && byHand.none { o -> o.named == it.named } }.filter { other -> group.year.let { a -> other.year.let { b -> a == null || b == null || a - b in -2..2 } } }
        }

        /** The listings that hold the other seasons of [group], from any country: a list read for one country has only its own. */
        suspend fun partsOf(group: VodGroup): List<VodVersion> = withContext(Dispatchers.Default) {
            val base = base.first()
            val lead = group.versions.first().name
            val patterns = Finder.patterns(lead.title)
            if (patterns.isEmpty() || base.plan.places.isEmpty()) return@withContext group.parts
            val sorter = base.plan.Sorter(null)
            read(base, "WHERE ${inside(base, base.plan.places.keys)} AND ${patterns.joinToString(" AND ") { "nameKey GLOB ?" }} LIMIT $MOST_FOUND", patterns) { sorter.add(it) }
            val found = sorter.groups().filter { it.named == group.named }.flatMap { it.all }
            (group.parts + found).filter { it.name.part != null && it.name.part != lead.part }.distinctBy { it.name.part }.sortedBy { it.name.part }
        }

        /** The same title in the same language, whatever its year and its country. */
        private val VodGroup.named: Pair<String, Set<String>> get() = versions.first().name.let { it.title.titleKey() to it.languages }

        /** Takes [group] out of what was started. */
        fun forget(group: VodGroup) {
            viewModelScope.launch {
                val profile = settings.activeProfileId.first()
                group.all.forEach { version ->
                    if (type == MediaType.MOVIE) {
                        progressDao.clear(profile, MediaType.MOVIE, version.id)
                        historyDao.remove(profile, MediaType.MOVIE, version.id)
                    } else {
                        progressDao.clearSeriesEpisodes(profile, version.id)
                        historyDao.removeSeriesEpisodes(profile, version.id)
                    }
                }
                runCatching { launcher.refreshProfile(profile) }
            }
        }

        fun close() { _opened.value = null }

        private val _joining = MutableStateFlow<Opened?>(null)

        /** The title that another one is being looked for to go with. */
        val joining: StateFlow<Opened?> = _joining.asStateFlow()

        private var before: VodView = VodView.Rows

        /** Opens the search, to choose what [page] is to be gathered with. */
        fun startJoining(page: Opened) {
            before = place.view
            place.search.type("")
            place.search.inResults = false
            place.view = VodView.Search
            _joining.value = page
            _opened.value = null
        }

        /** Back to the page, with [other] gathered to it. Null when nothing was chosen. */
        fun endJoining(other: VodGroup?) {
            val page = _joining.value ?: return
            if (other != null) soso.setTogether(soso.together.value.joined(Listing.of(page.group), Listing.of(other)))
            _joining.value = null
            place.search.type("")
            place.search.inResults = false
            place.view = before
            show(page)
        }

        fun isJoined(group: VodGroup) = soso.together.value.with(Listing.of(group)).isNotEmpty()

        fun separate(group: VodGroup) = soso.setTogether(soso.together.value.without(Listing.of(group)))

        /** What was gathered by hand with [group]. */
        private suspend fun joinedTo(base: Base, group: VodGroup): List<VodGroup> =
            soso.together.value.with(Listing.of(group)).mapNotNull { one -> named(base, one.title, null).firstOrNull { Listing.of(it).same(one) } }

        internal fun openOutside(id: Long, name: String, poster: String?) = show(Opened(state.value.library?.groupOf(id) ?: single(id, name, poster)))

        private fun show(page: Opened) {
            place.inEpisodes = false
            _opened.value = page
        }
    }

    val movies = Side(MediaType.MOVIE)
    val series = Side(MediaType.SERIES)

    /** The version chosen by hand for a title. */
    val versions: StateFlow<Map<String, Long>> = soso.versions

    val quality: StateFlow<TopQuality> = soso.quality

    val subtitleKey get() = soso.subtitleKey

    /** The series opened by hand from another of their versions: the app leaves them open. */
    val askedFor = HashSet<String>()

    fun chooseVersion(key: String, id: Long?) = soso.chooseVersion(key, id)

    /** The episode of [series] that was on last. */
    suspend fun lastEpisode(series: Long): Long? = progressDao.lastWatchedEpisodeId(settings.activeProfileId.first(), series)

    suspend fun movie(id: Long): MovieEntity? = movieDao.getById(id)

    suspend fun show(id: Long): SeriesEntity? = seriesDao.getSeriesById(id)

    /** Puts the page of a title under the player, so that Back from it lands there. */
    suspend fun openMovie(id: Long) { movie(id)?.let(::openMovie) }

    suspend fun openSeries(id: Long) { show(id)?.let(::openSeries) }

    fun openMovie(movie: MovieEntity) = movies.openOutside(movie.id, movie.name, movie.posterUrl)

    fun openSeries(show: SeriesEntity) = series.openOutside(show.id, show.name, show.posterUrl)

    private fun single(id: Long, name: String, poster: String?): VodGroup {
        val read = VodSorter.parse(name, series = true)
        return VodGroup(read.key, read.full, poster, listOf(VodVersion(id, read)), emptySet(), 0, 0)
    }

    /** What the source has on one side, before any title is read. */
    private class Base(val table: String, val sources: List<Long>, val plan: VodPlan, val counts: Map<Long, Int>, val origins: List<Pair<Origin, Int>>, val hidden: Set<String>)

    private fun baseOf(type: MediaType): Flow<Base> = activeProfileSources(settings, sourceDao).flatMapLatest { active ->
        val table = if (type == MediaType.MOVIE) "movies" else "series"
        val ids = if (type == MediaType.MOVIE) active.movieSourceIds else active.seriesSourceIds
        val kids = profileDao.getById(active.profileId)?.isKids == true
        if (ids.isEmpty()) return@flatMapLatest flowOf(Base(table, emptyList(), VodPlan(emptyList(), kids, type == MediaType.SERIES), emptyMap(), emptyList(), emptySet()))
        val counts = if (type == MediaType.MOVIE) movieDao.observeCountsByCategory(ids) else seriesDao.observeCountsByCategory(ids)
        val chosen = combine(categoryDao.observe(ids, type), customize.observeVisible(active.profileId, type)) { list, custom ->
            val hidden = AdultCategoryClassifier.hiddenCategoryIds(list, custom.hiddenCategories, kids)
            list.filter { it.id !in hidden }.map { VodCategory(it.id, it.name) } + VodCategory(NO_CATEGORY, "") to custom.hiddenItems.keys
        }.distinctUntilChanged()
        // While a playlist is being read the counts change all the time.
        combine(chosen, counts.distinctUntilChanged()) { c, n -> c to n }.paced().map { (c, n) ->
            val plan = VodPlan(c.first, kids, type == MediaType.SERIES)
            val sizes = n.associateTo(HashMap()) { it.categoryId to it.itemCount }
            val told = HashMap<Origin, Int>()
            if (plan.untold.isNotEmpty()) {
                // The code of a title is in its first letters.
                val sql = "SELECT SUBSTR(name, 1, 7), COUNT(*), COALESCE(categoryId, $NO_CATEGORY) AS c FROM $table " +
                    "WHERE ${inside(ids, plan.untold)} GROUP BY 1, 3"
                db.useReaderConnection { connection ->
                    connection.usePrepared(sql) { row ->
                        while (row.step()) {
                            val count = row.getLong(1).toInt()
                            told.merge(Origin.of(VodSorter.parse(row.getText(0))), count, Int::plus)
                            if (row.getLong(2) == NO_CATEGORY) sizes.merge(NO_CATEGORY, count, Int::plus)
                        }
                    }
                }
            }
            Base(table, ids, plan, sizes, plan.origins(sizes, told, if (Locale.getDefault().language == "fr") Country.FRANCE else Country.UNITED_KINGDOM), c.second)
        }
    }

    private fun inside(base: Base, categories: Set<Long>) = inside(base.sources, categories)

    private fun inside(sources: List<Long>, categories: Set<Long>): String {
        val named = "categoryId IN (${categories.filter { it != NO_CATEGORY }.joinToString(",")})"
        return if (NO_CATEGORY in categories) "($named OR (categoryId IS NULL AND sourceId IN (${sources.joinToString(",")})))" else named
    }

    /** Only the columns the lists need: whole rows, with their summaries, would not fit in a television's memory. */
    private suspend fun read(base: Base, where: String, bound: List<String> = emptyList(), take: (VodItem) -> Unit) {
        val sql = "SELECT id, name, posterUrl, COALESCE(categoryId, $NO_CATEGORY), addedAt, sourceId, remoteId FROM ${base.table} $where"
        db.useReaderConnection { connection ->
            connection.usePrepared(sql) { row ->
                bound.forEachIndexed { i, text -> row.bindText(i + 1, text) }
                while (row.step()) {
                    val name = row.getText(1)
                    // The key of CustomizeKeys.movie and CustomizeKeys.series.
                    if (base.hidden.isNotEmpty() && "${row.getLong(5)}:${if (row.isNull(6)) name else row.getText(6)}" in base.hidden) continue
                    take(
                        VodItem(
                            id = row.getLong(0),
                            name = name,
                            poster = if (row.isNull(2)) null else row.getText(2),
                            categoryId = row.getLong(3),
                            addedAt = if (row.isNull(4)) 0 else row.getLong(4),
                        ),
                    )
                }
            }
        }
    }

    /** The first value at once, then at most one every ten seconds. */
    private fun <T> Flow<T>.paced(): Flow<T> = flow { conflate().collect { emit(it); delay(10_000) } }

    private companion object {
        const val KEPT = 30 * 60_000L
        const val MOST_KEPT = 3
        /** Titles between two steps of the counter. */
        const val STEP = 200
        /** For the titles that the source puts in no category. */
        const val NO_CATEGORY = -1L
        const val MOST_FOUND = 400
        const val FEW = 20
        /** Titles found under which the other names of a series are asked for. */
        const val FEW_TITLES = 4
        const val LONG_ENOUGH = 5
        const val NAME_TYPED_MS = 900L
        const val MOST_ALIKE = 12
        const val MOST_NAMES = 12
    }
}

/** The version to play: the one chosen by hand while it still exists, the one that was started, or the best. */
fun VodGroup.pick(versions: Map<String, Long>, resume: List<Watched>): VodVersion {
    val begun = resume.firstOrNull { w -> this.versions.any { it.id == w.id } }?.id
    val wanted = versions[key]?.takeIf { chosen -> this.versions.any { it.id == chosen } } ?: begun
    return this.versions.firstOrNull { it.id == wanted } ?: this.versions.first()
}
