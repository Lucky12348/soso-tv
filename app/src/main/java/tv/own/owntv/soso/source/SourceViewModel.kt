package tv.own.owntv.soso.source

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.PlaylistAutoRefresh
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.core.sync.SyncContentTypes
import tv.own.owntv.core.sync.work.CatalogSyncScheduler

/** What the page tells of the source in place. The password is never read back. */
data class ExistingSource(val id: Long, val server: String, val user: String, val type: SourceType = SourceType.XTREAM, val mac: String = "", val guide: String = "")

sealed interface SourceStatus {
    data object Nothing : SourceStatus
    data class Running(val channels: Int, val films: Int, val series: Int) : SourceStatus
    data object Done : SourceStatus

    /** The lists come in the background. */
    data object Saved : SourceStatus
    data class Failed(val why: String?) : SourceStatus
}

class SourceViewModel(
    private val context: Context,
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val repository: SourceRepository,
    private val importer: SourceImporter,
    private val connect: SourceConnect,
    private val scheduler: CatalogSyncScheduler,
    private val upkeep: Upkeep,
) : ViewModel(), SourceFields {

    override var type by mutableStateOf(SourceType.XTREAM)
    override var server by mutableStateOf("")
    override var user by mutableStateOf("")
    override var password by mutableStateOf("")
    override var mac by mutableStateOf("")
    override var guide by mutableStateOf("")

    private val entity = activeProfileSources(settings, sourceDao).map { it.sources.firstOrNull() }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val source: StateFlow<ExistingSource?> = entity.map { s -> s?.let { ExistingSource(it.id, it.url, it.username.orEmpty().takeIf { _ -> it.type != SourceType.JELLYFIN }.orEmpty(), it.type, it.mac.orEmpty(), it.epgUrl.orEmpty()) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val own = MutableStateFlow<SourceStatus>(SourceStatus.Nothing)

    val status: StateFlow<SourceStatus> = combine(importer.state, importer.progress, own) { state, progress, own ->
        when (state) {
            SourceImporter.ImportState.Running -> SourceStatus.Running(progress?.liveProcessed ?: 0, progress?.moviesProcessed ?: 0, progress?.seriesProcessed ?: 0)
            is SourceImporter.ImportState.Success -> SourceStatus.Done
            is SourceImporter.ImportState.Failed -> SourceStatus.Failed(connect.textOf(state.failure))
            else -> own
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SourceStatus.Nothing)

    private var job: Job? = null

    /** The page opens: what was said the time before no longer matters. */
    fun open() {
        if (job?.isActive == true) return
        importer.reset()
        own.value = SourceStatus.Nothing
        password = ""
    }

    /** Fields left empty keep what the source in place has. */
    fun connect(existing: ExistingSource?) {
        if (job?.isActive == true) return
        importer.reset()
        val typed = SourceForm(existing?.type ?: type, server, user, password, mac, guide)
        if (existing != null && typed.empty) return
        val form = connect.check(typed, existing != null).getOrElse {
            own.value = SourceStatus.Failed(it.message)
            return
        }
        own.value = SourceStatus.Running(0, 0, 0)
        job = viewModelScope.launch {
            val before = existing?.let { sourceDao.getById(it.id) }
            val problem = if (before != null) connect.change(before, form) else connect.add(form, importer)
            own.value = if (problem != null) SourceStatus.Failed(problem) else if (before != null) SourceStatus.Saved else SourceStatus.Nothing
            if (status.first { it !is SourceStatus.Running } !is SourceStatus.Failed) clear()
        }
    }

    private fun clear() { server = ""; user = ""; password = ""; mac = ""; guide = "" }

    fun reload() {
        val source = entity.value ?: return
        viewModelScope.launch {
            scheduler.enqueueSync(source.id, reason = "manual_resync", contentTypes = SyncContentTypes.enabledOf(source), policy = ExistingWorkPolicy.KEEP)
            own.value = SourceStatus.Saved
        }
    }

    fun remove() {
        val source = entity.value ?: return
        viewModelScope.launch {
            upkeep.forget(source.id)
            repository.deleteSource(source)
        }
    }

    companion object {
        /** A source changes its lists most days. */
        val EVERY_DAY = PlaylistRefresh(PlaylistAutoRefresh.MANUAL, 1)
    }
}
