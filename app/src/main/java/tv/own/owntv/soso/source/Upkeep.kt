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
    private val keeper: GuideKeeper,
) {
    /** [source] has just been read, or was there when the app opened. */
    suspend fun settle(source: SourceEntity) {
        if (source.lastSyncAt == null) return
        val lists = settings.playlistAutoRefresh.first()[source.id]
        if (lists == null || lists.mode == PlaylistAutoRefresh.OFF) settings.setPlaylistAutoRefresh(source.id, SourceViewModel.EVERY_DAY)

        val url = guide.guideUrl(source) ?: return
        val known = guides.getAll()
        val mine = known.firstOrNull { it.name == nameOf(source.id) }
        val changed = mine?.let { it.url != url } ?: true
        val entry = when {
            mine == null -> known.firstOrNull { it.url == url } ?: guides.add(nameOf(source.id), url, source.userAgent)
            // The address holds the account: a new password makes a new address.
            mine.url != url -> mine.copy(url = url).also { guides.update(it) }
            else -> mine
        }
        // The core library would read it with a notification: this is for [GuideKeeper] to do.
        if ((settings.epgAutoRefresh.first()[entry.id]?.mode ?: EpgAutoRefresh.OFF) != EpgAutoRefresh.OFF) {
            settings.setEpgAutoRefresh(entry.id, EpgRefresh(EpgAutoRefresh.OFF))
            guideSync.cancelSync(entry.id)
        }
        if (!settings.epgRefillChecked.first()) settings.markEpgRefillChecked()
        if (changed) keeper.look(entry.id)
    }

    /** No guide is left to the jobs of the core library, whichever version of the app added it: each shows a notification while it runs. */
    suspend fun quiet() {
        val asked = settings.epgAutoRefresh.first().filterValues { it.mode != EpgAutoRefresh.OFF }.keys
        asked.forEach { settings.setEpgAutoRefresh(it, EpgRefresh(EpgAutoRefresh.OFF)) }
        (asked + guides.getAll().map { it.id }).forEach(guideSync::cancelSync)
    }

    suspend fun forget(source: Long) {
        val mine = guides.getAll().firstOrNull { it.name == nameOf(source) } ?: return
        guideSync.cancelSync(mine.id)
        keeper.forget(mine.id)
        guide.clear(mine.id)
        guides.remove(mine.id)
    }

    private fun nameOf(source: Long) = "soso-$source"
}
