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
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.repository.SourceEditor
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.PlaylistAutoRefresh
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.core.setup.displayText
import tv.own.owntv.core.sync.SyncContentTypes
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import tv.own.owntv.soso.phone.PhoneServer

/** What the page tells of the source in place. The password is never read back. */
data class ExistingSource(val id: Long, val server: String, val user: String)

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
    private val profileDao: ProfileDao,
    private val repository: SourceRepository,
    private val importer: SourceImporter,
    private val editor: SourceEditor,
    private val scheduler: CatalogSyncScheduler,
    private val upkeep: Upkeep,
) : ViewModel(), SourceFields {

    override var server by mutableStateOf("")
    override var user by mutableStateOf("")
    override var password by mutableStateOf("")

    private val entity = activeProfileSources(settings, sourceDao).map { it.sources.firstOrNull() }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val source: StateFlow<ExistingSource?> = entity.map { s -> s?.let { ExistingSource(it.id, it.url, it.username.orEmpty()) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val own = MutableStateFlow<SourceStatus>(SourceStatus.Nothing)

    val status: StateFlow<SourceStatus> = combine(importer.state, importer.progress, own) { state, progress, own ->
        when (state) {
            SourceImporter.ImportState.Running -> SourceStatus.Running(progress?.liveProcessed ?: 0, progress?.moviesProcessed ?: 0, progress?.seriesProcessed ?: 0)
            is SourceImporter.ImportState.Success -> SourceStatus.Done
            is SourceImporter.ImportState.Failed -> SourceStatus.Failed((state.failure as? SourceImporter.SetupFailure.Sync)?.failure?.displayText(context.resources))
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
        val address = if (server.isBlank()) "" else PhoneServer.serverOf(server)
        if (address == null || (existing == null && (address.isEmpty() || user.isBlank() || password.isEmpty()))) {
            own.value = SourceStatus.Failed(context.getString(if (address == null) R.string.soso_source_bad_address else R.string.soso_source_incomplete))
            return
        }
        if (existing != null && address.isEmpty() && user.isBlank() && password.isEmpty()) return
        job = viewModelScope.launch {
            val before = existing?.let { sourceDao.getById(it.id) }
            if (before != null) {
                editor.save(
                    before,
                    before.copy(url = address.ifEmpty { before.url }, username = user.trim().ifEmpty { before.username }, password = password.ifEmpty { before.password }),
                )
                own.value = SourceStatus.Saved
            } else {
                val profile = profileDao.resolveExistingProfileId(settings.activeProfileId.first()) ?: return@launch
                importer.useProfile(profile)
                importer.xtream(
                    name = context.getString(R.string.soso_phone_source_name), server = address, username = user.trim(), password = password,
                    autoRefresh = EVERY_DAY,
                )
            }
            if (status.value !is SourceStatus.Failed) { server = ""; user = ""; password = "" }
        }
    }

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
