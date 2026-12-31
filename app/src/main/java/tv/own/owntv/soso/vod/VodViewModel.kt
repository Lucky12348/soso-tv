package tv.own.owntv.soso.vod

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.sort.VodCategory
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.VodItem
import tv.own.owntv.soso.sort.VodLibrary
import tv.own.owntv.soso.sort.VodPlan
import tv.own.owntv.soso.sort.VodSorter
import tv.own.owntv.soso.sort.VodVersion

/** Where the focus is, kept outside the screen: Back from a title lands on its poster. */
class VodPlace {
    var row by mutableIntStateOf(0)
    var item by mutableIntStateOf(0)
    var inGrid by mutableStateOf(false)
    var inEpisodes by mutableStateOf(false)
}

/** The title whose page is open. [outside] is true when it was opened from the search, where Back returns. */
data class Opened(val group: VodGroup, val outside: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
class VodViewModel(
    private val db: OwnTVDatabase,
    private val categoryDao: CategoryDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val sourceDao: SourceDao,
    private val profileDao: ProfileDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
    private val soso: SosoSettings,
) : ViewModel() {

    /** Films and series are listed the same way: one of these for each. */
    inner class Side internal constructor(private val type: MediaType) {
        val place = VodPlace()

        private val _opened = MutableStateFlow<Opened?>(null)
        val opened: StateFlow<Opened?> = _opened.asStateFlow()

        /** Null while the first read is going on. Kept for a while: reading tens of thousands of titles takes seconds. */
        val library: StateFlow<VodLibrary?> = libraryOf(type).flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(30 * 60_000L), null)

        fun open(group: VodGroup) = show(Opened(group))

        fun close() { _opened.value = null }

        internal fun openOutside(id: Long, name: String, poster: String?) = show(Opened(library.value?.groupOf(id) ?: single(id, name, poster), outside = true))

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

    fun chooseVersion(key: String, id: Long?) = soso.chooseVersion(key, id)

    suspend fun movie(id: Long): MovieEntity? = movieDao.getById(id)

    suspend fun show(id: Long): SeriesEntity? = seriesDao.getSeriesById(id)

    fun openMovie(movie: MovieEntity) = movies.openOutside(movie.id, movie.name, movie.posterUrl)

    fun openSeries(show: SeriesEntity) = series.openOutside(show.id, show.name, show.posterUrl)

    private fun single(id: Long, name: String, poster: String?): VodGroup {
        val read = VodSorter.parse(name)
        return VodGroup(read.key, read.title, poster, listOf(VodVersion(id, read)), emptySet(), 0, 0)
    }

    private fun libraryOf(type: MediaType): Flow<VodLibrary> = activeProfileSources(settings, sourceDao).flatMapLatest { active ->
        val ids = if (type == MediaType.MOVIE) active.movieSourceIds else active.seriesSourceIds
        if (ids.isEmpty()) return@flatMapLatest flowOf(VodLibrary.Empty)
        val kids = profileDao.getById(active.profileId)?.isKids == true
        val counts = if (type == MediaType.MOVIE) movieDao.observeCountsByCategory(ids) else seriesDao.observeCountsByCategory(ids)
        val chosen = combine(categoryDao.observe(ids, type), customize.observeVisible(active.profileId, type), soso.languages) { list, custom, languages ->
            val hidden = AdultCategoryClassifier.hiddenCategoryIds(list, custom.hiddenCategories, kids)
            Chosen(list.filter { it.id !in hidden }.map { VodCategory(it.id, it.name) }, languages, custom.hiddenItems.keys)
        }.distinctUntilChanged()
        // While a playlist is being read the counts change all the time.
        combine(chosen, counts.distinctUntilChanged()) { c, _ -> c }.paced().map { c ->
            val plan = VodPlan(c.categories, c.languages, kids)
            plan.sort(read(if (type == MediaType.MOVIE) "movies" else "series", plan.places.keys, c.hiddenItems))
        }
    }

    private data class Chosen(val categories: List<VodCategory>, val languages: Set<String>, val hiddenItems: Set<String>)

    /** Only the columns the lists need: whole rows, with their summaries, would not fit in a television's memory. */
    private suspend fun read(table: String, categories: Set<Long>, hidden: Set<String>): List<VodItem> {
        if (categories.isEmpty()) return emptyList()
        val sql = "SELECT id, name, posterUrl, categoryId, addedAt, sourceId, remoteId FROM $table " +
            "WHERE categoryId IN (${categories.joinToString(",")}) ORDER BY sourceId, sortOrder"
        return db.useReaderConnection { connection ->
            connection.usePrepared(sql) { row ->
                buildList {
                    while (row.step()) {
                        val name = row.getText(1)
                        // The key of CustomizeKeys.movie and CustomizeKeys.series.
                        if (hidden.isNotEmpty() && "${row.getLong(5)}:${if (row.isNull(6)) name else row.getText(6)}" in hidden) continue
                        add(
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
    }

    /** The first value at once, then at most one every ten seconds. */
    private fun <T> Flow<T>.paced(): Flow<T> = flow { conflate().collect { emit(it); delay(10_000) } }
}

/** The version to play: the one chosen by hand while it still exists, or the best. */
fun VodGroup.pick(versions: Map<String, Long>): VodVersion =
    versions[key]?.let { chosen -> this.versions.firstOrNull { it.id == chosen } } ?: this.versions.first()
