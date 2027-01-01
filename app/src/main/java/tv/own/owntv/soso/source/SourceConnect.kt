package tv.own.owntv.soso.source

import android.content.Context
import java.io.IOException
import kotlinx.coroutines.flow.first
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.jellyfin.JellyfinClient
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.SourceEditor
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.core.setup.displayText
import tv.own.owntv.core.stalker.StalkerClient
import tv.own.owntv.soso.phone.PhoneServer

/** What was typed for a source, on the television or on the phone. What a [type] has no use for stays empty. */
data class SourceForm(
    val type: SourceType, val server: String = "", val user: String = "", val password: String = "", val mac: String = "", val guide: String = "", val name: String = "",
) {
    val empty: Boolean get() = listOf(server, user, password, mac, guide, name).all { it.isBlank() }
}

/** Adds and changes the source of a profile, whatever its type. The caller owns the job. */
class SourceConnect(
    private val context: Context,
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val editor: SourceEditor,
    private val jellyfin: JellyfinClient,
) {
    /** [form] with its addresses in order, or what is wrong with it. An [existing] source keeps what is left empty. */
    fun check(form: SourceForm, existing: Boolean): Result<SourceForm> {
        fun wrong(text: Int) = Result.failure<SourceForm>(IllegalArgumentException(context.getString(text)))
        val server = if (form.server.isBlank()) "" else (if (form.type == SourceType.M3U) fileOf(form.server) else PhoneServer.serverOf(form.server)) ?: return wrong(R.string.soso_source_bad_address)
        val guide = if (form.guide.isBlank()) "" else fileOf(form.guide) ?: return wrong(R.string.soso_source_bad_address)
        if (form.mac.isNotBlank() && StalkerClient.canonicalizeMac(form.mac) == null) return wrong(R.string.soso_source_bad_mac)
        val missing = server.isEmpty() || when (form.type) {
            SourceType.XTREAM -> form.user.isBlank() || form.password.isEmpty()
            SourceType.STALKER -> form.mac.isBlank()
            // A Jellyfin account may have no password.
            SourceType.JELLYFIN -> form.user.isBlank()
            else -> false
        }
        if (missing && !existing) return wrong(if (form.type == SourceType.XTREAM) R.string.soso_source_incomplete else R.string.soso_source_missing)
        return Result.success(form.copy(server = server, guide = guide, user = form.user.trim(), name = form.name.trim().take(40)))
    }

    /** The [importer] is the caller's: each has its own, and what it says goes on [SourceImporter.state]. What keeps it from starting is returned. */
    suspend fun add(form: SourceForm, importer: SourceImporter): String? {
        val profile = profileDao.resolveExistingProfileId(settings.activeProfileId.first()) ?: return null
        val name = form.name.ifEmpty { context.getString(R.string.soso_phone_source_name) }
        importer.useProfile(profile)
        when (form.type) {
            SourceType.M3U -> importer.m3u(name, form.server, epgUrl = form.guide, autoRefresh = SourceViewModel.EVERY_DAY)
            SourceType.STALKER -> importer.stalker(name, form.server, form.mac, autoRefresh = SourceViewModel.EVERY_DAY)
            SourceType.JELLYFIN -> {
                val connection = signIn(form.server, form.user, form.password).getOrElse { return it.message }
                importer.jellyfin(connection, form.name)
            }
            else -> importer.xtream(name, form.server, form.user, form.password, autoRefresh = SourceViewModel.EVERY_DAY)
        }
        return null
    }

    /** The lists are then read again in the background. Returns what went wrong. */
    suspend fun change(before: SourceEntity, form: SourceForm): String? {
        val name = form.name.ifEmpty { before.name }
        val server = form.server.ifEmpty { before.url }
        if (before.type != SourceType.JELLYFIN) {
            editor.save(
                before,
                before.copy(
                    name = name, url = server, username = form.user.ifEmpty { before.username }, password = form.password.ifEmpty { before.password },
                    mac = form.mac.ifBlank { null }?.let(StalkerClient::canonicalizeMac) ?: before.mac, epgUrl = form.guide.ifEmpty { before.epgUrl },
                ),
            )
            return null
        }
        if (form.server.isEmpty() && form.user.isEmpty() && form.password.isEmpty()) {
            editor.editJellyfin(before.id, name)
            return null
        }
        // The name of the account is not kept, only its number: it has to be typed again.
        if (form.user.isEmpty()) return context.getString(R.string.soso_source_missing)
        val connection = signIn(server, form.user, form.password).getOrElse { return it.message }
        return try {
            editor.editJellyfin(before.id, name, connection)
            null
        } catch (_: IllegalArgumentException) {
            context.getString(R.string.soso_source_other_account)
        }
    }

    private suspend fun signIn(server: String, user: String, password: String): Result<JellyfinClient.Connection> = try {
        Result.success(jellyfin.connect(server, user, password))
    } catch (e: IOException) {
        Result.failure(
            IOException(
                context.getString(
                    when {
                        e is JellyfinClient.UnsupportedVersion -> R.string.soso_source_jellyfin_old
                        e is JellyfinClient.Failure && e.status == 401 -> R.string.soso_source_refused
                        else -> R.string.soso_source_unreachable
                    },
                ),
            ),
        )
    } catch (_: org.json.JSONException) {
        // Something else answers at this address.
        Result.failure(IOException(context.getString(R.string.soso_source_unreachable)))
    }

    /** What to say of an import that failed. */
    fun textOf(failure: SourceImporter.SetupFailure): String = when (failure) {
        is SourceImporter.SetupFailure.Sync -> failure.failure.displayText(context.resources)
        SourceImporter.SetupFailure.InvalidMac -> context.getString(R.string.soso_source_bad_mac)
        else -> context.getString(R.string.soso_phone_failed)
    }

    internal companion object {
        /** The types one can add, in the order they are offered. */
        val TYPES = listOf(SourceType.XTREAM, SourceType.M3U, SourceType.STALKER, SourceType.JELLYFIN)

        /** The address of a file, kept whole. Null when it is no address. */
        fun fileOf(typed: String): String? {
            val text = typed.trim().let { if ("://" in it) it else "http://$it" }
            val uri = runCatching { java.net.URI(text) }.getOrNull() ?: return null
            return text.takeIf { !uri.host.isNullOrEmpty() && uri.scheme.lowercase() in setOf("http", "https") }
        }
    }
}
