package tv.own.owntv.soso.source

import kotlinx.coroutines.flow.first
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.settings.EpgAutoRefresh
import tv.own.owntv.core.settings.EpgRefresh
import tv.own.owntv.core.settings.PlaylistAutoRefresh
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/**
 * Keeps what a source needs going, without anyone having to ask: its lists are read again every day,
 * and so is its programme guide.
 */
class Upkeep(
    private val settings: SettingsRepository,
    private val guides: EpgSourceStore,
    private val guide: EpgRepository,
    private val guideSync: EpgSyncScheduler,
) {
    /** [source] has just been read, or was there when the app opened. */
    suspend fun settle(source: SourceEntity) {
        if (source.lastSyncAt == null) return
        val lists = settings.playlistAutoRefresh.first()[source.id]
        if (lists == null || lists.mode == PlaylistAutoRefresh.OFF) settings.setPlaylistAutoRefresh(source.id, SourceViewModel.EVERY_DAY)

        val url = guide.guideUrl(source) ?: return
        val known = guides.getAll()
        val mine = known.firstOrNull { it.name == nameOf(source.id) }
        val entry = when {
            mine == null -> known.firstOrNull { it.url == url } ?: guides.add(nameOf(source.id), url, source.userAgent)
            // The address holds the account: a new password makes a new address.
            mine.url != url -> mine.copy(url = url).also { guides.update(it) }
            else -> mine
        }
        val mode = settings.epgAutoRefresh.first()[entry.id]
        if (mode == null || mode.mode == EpgAutoRefresh.OFF) settings.setEpgAutoRefresh(entry.id, EpgRefresh(EpgAutoRefresh.HOURS_24))
        if (entry.lastSyncAt == null) guideSync.enqueueSync(entry.id, reason = "first_guide")
    }

    suspend fun forget(source: Long) {
        val mine = guides.getAll().firstOrNull { it.name == nameOf(source) } ?: return
        guide.clear(mine.id)
        guides.remove(mine.id)
    }

    private fun nameOf(source: Long) = "soso-$source"
}
