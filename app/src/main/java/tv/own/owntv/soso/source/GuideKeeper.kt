package tv.own.owntv.soso.source

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.live.WatchSession
import tv.own.owntv.core.repository.EpgRepository

/**
 * Reads the programme guide while the app is open, without a word. The core library does it as a job of
 * the system, and Android shows such a job as a notification for as long as it runs: on a television it
 * stayed in a corner, and came back at each opening when the guide could not be read to its end.
 */
class GuideKeeper(
    context: Context,
    private val guides: EpgSourceStore,
    private val guide: EpgRepository,
    private val watch: WatchSession,
    private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("soso_tv_guide", Context.MODE_PRIVATE)
    private val _read = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** A guide has just been read. */
    val read: SharedFlow<Unit> = _read.asSharedFlow()

    private var visible = false
    private var keeping: Job? = null

    @Synchronized
    fun onShown() {
        visible = true
        if (keeping?.isActive == true) return
        keeping = scope.launch {
            // The app opens first.
            delay(5_000)
            while (visible) {
                guides.getAll().filter(::isDue).forEach { read(it) }
                delay(LOOK_MS)
            }
        }
    }

    /** What is being read goes on for as long as Android lets it. */
    fun onHidden() { visible = false }

    /** There is a guide to read, or its address has changed. */
    @Synchronized
    fun look(id: Long) {
        prefs.edit { remove("tried.$id").remove("failed.$id") }
        if (visible) scope.launch { guides.getAll().firstOrNull { it.id == id }?.let { read(it) } }
    }

    fun forget(id: Long) = prefs.edit { remove("tried.$id").remove("failed.$id") }

    private fun isDue(entry: EpgSource) =
        isGuideDue(System.currentTimeMillis(), entry.lastSyncAt, prefs.getLong("tried.${entry.id}", 0), prefs.getInt("failed.${entry.id}", 0))

    private val busy = HashSet<Long>()

    private suspend fun read(entry: EpgSource) {
        if (!synchronized(busy) { busy.add(entry.id) }) return
        try {
            // A guide that is only a day old waits for the film to end.
            if (entry.lastSyncAt != null) watch.awaitIdle()
            val failed = prefs.getInt("failed.${entry.id}", 0)
            // Counted before it is known: a process that Android stops halfway does not try again at once.
            prefs.edit { putLong("tried.${entry.id}", System.currentTimeMillis()).putInt("failed.${entry.id}", failed + 1) }
            val programmes = guide.refreshUrl(entry.id, entry.url, entry.userAgent)
            guides.setSynced(entry.id, System.currentTimeMillis(), null)
            forget(entry.id)
            _read.tryEmit(Unit)
            Log.i(TAG, "guide read, $programmes programmes")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The address holds the account: only the kind of failure is written down.
            Log.w(TAG, "guide not read: ${e.javaClass.simpleName}")
            guides.markError(entry.id, e.message)
        } finally {
            synchronized(busy) { busy.remove(entry.id) }
        }
    }

    private companion object {
        const val TAG = "SosoGuide"
        const val LOOK_MS = 10 * 60_000L
    }
}

private const val MINUTE = 60_000L
private const val DAY = 24 * 60 * MINUTE

/** Waits longer after each failure, a day at most. */
private val WAITS = listOf(0L, 15 * MINUTE, 60 * MINUTE, 6 * 60 * MINUTE)

/** Whether a guide last read at [readAt] is to be read again, after [failed] failures in a row, the last at [triedAt]. */
internal fun isGuideDue(now: Long, readAt: Long?, triedAt: Long, failed: Int): Boolean {
    // A clock that was moved back does not stop everything.
    val old = readAt == null || now - readAt !in 0 until DAY
    return old && now - triedAt !in 0 until (WAITS.getOrNull(failed) ?: DAY)
}
