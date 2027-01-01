package tv.own.owntv.soso.source

import android.content.Context
import androidx.core.content.edit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.soso.SosoSettings

/** What the source says of the account: when it ends, and how many screens may play at once (0 when it does not say). */
data class Subscription(val source: Long, val endMs: Long, val screens: Int) {
    fun end(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(endMs).atZone(zone).toLocalDate()

    /** Below 0 once it is over. */
    fun daysLeft(now: Long, zone: ZoneId = ZoneId.systemDefault()): Int =
        if (endMs <= now) -1 else ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), end(zone)).toInt()
}

/** The warning last answered, so that it is not given twice. */
internal data class Told(val endMs: Long, val step: Int)

/** The warning a number of days calls for: 30, 7 or 1 day before, then 0 once it is over. Null when it is too early. */
internal fun stepOf(daysLeft: Int): Int? = when {
    daysLeft < 0 -> 0
    daysLeft <= 1 -> 1
    daysLeft <= 7 -> 7
    daysLeft <= 30 -> 30
    else -> null
}

/** Another end, and not the same one told a little differently: some servers count it again each time they are asked. */
private fun differs(a: Long, b: Long) = abs(a - b) > 24 * 3_600_000L

/** Whether [subscription] calls for a warning that was not given yet. */
internal fun toTell(subscription: Subscription, told: Told?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Int? =
    stepOf(subscription.daysLeft(now, zone))?.takeIf { told == null || differs(told.endMs, subscription.endMs) || it < told.step }

/** Asks the source when its account ends. Only Xtream sources tell it in a way that can be relied on. */
@OptIn(ExperimentalCoroutinesApi::class)
class Subscriptions(
    context: Context,
    settings: SettingsRepository,
    sourceDao: SourceDao,
    private val client: XtreamClient,
    private val soso: SosoSettings,
    scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("soso_tv_account", Context.MODE_PRIVATE)
    private val asked = MutableStateFlow(0L)
    private val told = MutableStateFlow(prefs.getString(TOLD, null)?.let(::numbers)?.let { Told(it[0], it[1].toInt()) })

    private val source = activeProfileSources(settings, sourceDao).map { active -> active.sources.firstOrNull { it.type == SourceType.XTREAM && it.lastSyncAt != null } }
        .distinctUntilChangedBy { s -> s?.let { listOf(it.id, it.url, it.username, it.password) } }

    /** Null when the source does not say. What it said last is given at once, before it is asked again. */
    val current: StateFlow<Subscription?> = combine(source, asked) { source, _ -> source }.transformLatest { source ->
        if (source == null) return@transformLatest emit(null)
        val before = known(source.id)
        emit(before)
        read(source, before)?.let { emit(it) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** What to warn about on the home page: the account, and the number of days of the warning. */
    val warning: StateFlow<Pair<Subscription, Int>?> = combine(current, told, soso.warnsEnd, asked) { subscription, told, on, _ ->
        subscription?.takeIf { on }?.let { s -> toTell(s, told, System.currentTimeMillis())?.let { s to it } }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The app is in front again. */
    fun onShown() = asked.update { last -> System.currentTimeMillis().takeIf { it - last > EVERY_MS || it < last } ?: last }

    fun told(subscription: Subscription, step: Int) {
        prefs.edit { putString(TOLD, "${subscription.endMs} $step") }
        told.value = Told(subscription.endMs, step)
    }

    private suspend fun read(source: SourceEntity, before: Subscription?): Subscription? {
        val details = client.fetchAccountDetails(source)?.takeIf { it.authOk } ?: return null
        val end = details.expiryMs ?: return null
        val now = Subscription(source.id, end, details.maxConnections)
        // Just paid for another month: no need to say at once that it ends in 30 days.
        if (before != null && end > before.endMs && differs(end, before.endMs) && stepOf(now.daysLeft(System.currentTimeMillis())) == 30) told(now, 30)
        prefs.edit { putString("source.${source.id}", "$end ${details.maxConnections}") }
        return now
    }

    private fun known(source: Long): Subscription? = prefs.getString("source.$source", null)?.let(::numbers)?.let { Subscription(source, it[0], it[1].toInt()) }

    private fun numbers(text: String): List<Long>? = text.split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 }

    private companion object {
        const val TOLD = "told"
        const val EVERY_MS = 6 * 3_600_000L
    }
}
