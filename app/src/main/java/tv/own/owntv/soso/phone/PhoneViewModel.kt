package tv.own.owntv.soso.phone

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.security.SecureRandom
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionLink
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.SourceEditor
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.core.setup.displayText
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.source.SourceViewModel

/** What the television shows while it waits for the phone. */
sealed interface PhoneLink {
    data object Off : PhoneLink
    data object NoNetwork : PhoneLink
    data class On(val url: String, val code: String, val linked: Boolean = false) : PhoneLink
}

/** How the sending of the source goes. */
data class Sending(val text: String, val running: Boolean = false, val failed: Boolean = false)

class PhoneViewModel(
    private val context: Context,
    private val soso: SosoSettings,
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val profileDao: ProfileDao,
    private val importer: SourceImporter,
    private val editor: SourceEditor,
) : ViewModel() {

    private val _link = MutableStateFlow<PhoneLink>(PhoneLink.Off)
    val link: StateFlow<PhoneLink> = _link.asStateFlow()

    private val source: StateFlow<SourceEntity?> = activeProfileSources(settings, sourceDao).map { it.sources.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Set when the details of an existing source were changed: the lists then come in the background. */
    private val saved = MutableStateFlow(false)
    private var job: Job? = null

    val sending: StateFlow<Sending?> = combine(importer.state, saved) { state, saved ->
        when (state) {
            SourceImporter.ImportState.Running -> Sending(context.getString(R.string.soso_phone_running), running = true)
            is SourceImporter.ImportState.Success -> Sending(context.getString(R.string.soso_phone_done))
            is SourceImporter.ImportState.Failed -> {
                val why = (state.failure as? SourceImporter.SetupFailure.Sync)?.failure?.displayText(context.resources)
                Sending(why ?: context.getString(R.string.soso_phone_failed), failed = true)
            }
            else -> if (saved) Sending(context.getString(R.string.soso_phone_saved)) else null
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The categories on offer, with their names. */
    @Volatile var shelves: Map<Shelf, String> = emptyMap()

    private var server: PhoneServer? = null

    fun start() {
        stop()
        if (job?.isActive != true) { importer.reset(); saved.value = false }
        if (CompanionLink.lanHosts().isEmpty()) {
            _link.value = PhoneLink.NoNetwork
            return
        }
        val code = SecureRandom().nextInt(1_000_000).toString().padStart(6, '0')
        val started = PhoneServer(
            code = code,
            page = { context.resources.openRawResource(R.raw.soso_phone).use { it.readBytes() } },
            state = ::state,
            act = ::act,
            onLinked = { (_link.value as? PhoneLink.On)?.let { if (!it.linked) _link.value = it.copy(linked = true) } },
            // Whoever was guessing starts again from nothing.
            onLocked = { viewModelScope.launch { if (server != null) start() } },
        )
        val port = runCatching { started.start(PhoneServer.PORT) }.getOrNull()
        if (port == null) {
            _link.value = PhoneLink.NoNetwork
            return
        }
        server = started
        _link.value = PhoneLink.On(CompanionLink.lanUrl(port), code)
    }

    fun stop() {
        server?.stop()
        server = null
        _link.value = PhoneLink.Off
    }

    override fun onCleared() = stop()

    /** Never holds the address, the name or the password of the source: the phone only sends them. */
    private fun state(): String {
        val languages = soso.languages.value
        val sending = sending.value
        fun choice(id: String, name: String, on: Boolean) = JSONObject().put("id", id).put("name", name).put("on", on)
        return JSONObject()
            .put("source", source.value?.name ?: JSONObject.NULL)
            .put("import", sending?.text.orEmpty())
            .put("running", sending?.running == true)
            .put("failed", sending?.failed == true)
            .put("merge", soso.merge.value)
            .put("languages", JSONArray(LANGUAGES.map { (code, name) -> choice(code, context.getString(name), code in languages) }))
            .put("shelves", JSONArray(shelves.map { (shelf, name) -> choice(shelf.name, name, shelf in soso.shelves.value) }))
            .put("qualities", JSONArray(QUALITIES.map { (top, name) -> choice(top.name, context.getString(name), top == soso.quality.value) }))
            .toString()
    }

    @Synchronized
    private fun act(what: String, fields: Map<String, String>): Boolean {
        val id = fields["id"].orEmpty()
        val on = fields["on"] == "1"
        when (what) {
            "language" -> {
                if (id !in LANGUAGES) return false
                if ((id in soso.languages.value) != on) soso.toggleLanguage(id)
            }
            "shelf" -> {
                val shelf = Shelf.entries.firstOrNull { it.name == id } ?: return false
                if ((shelf in soso.shelves.value) != on) soso.toggleShelf(shelf)
            }
            "merge" -> if (soso.merge.value != on) soso.toggleMerge()
            "quality" -> soso.setQuality(TopQuality.entries.firstOrNull { it.name == id } ?: return false)
            "source" -> return save(fields)
            else -> return false
        }
        return true
    }

    private fun save(fields: Map<String, String>): Boolean {
        if (job?.isActive == true) return false
        val typed = fields["server"].orEmpty()
        val server = if (typed.isBlank()) "" else PhoneServer.serverOf(typed) ?: return false
        val user = fields["user"].orEmpty().trim()
        val password = fields["password"].orEmpty()
        val name = fields["name"].orEmpty().trim().take(40)
        val existing = source.value?.takeIf { it.type == SourceType.XTREAM }
        if (existing == null && (server.isEmpty() || user.isEmpty() || password.isEmpty())) return false
        if (existing != null && server.isEmpty() && user.isEmpty() && password.isEmpty() && name.isEmpty()) return false
        importer.reset()
        saved.value = false
        job = viewModelScope.launch {
            if (existing != null) {
                editor.save(
                    existing,
                    existing.copy(
                        name = name.ifEmpty { existing.name }, url = server.ifEmpty { existing.url },
                        username = user.ifEmpty { existing.username }, password = password.ifEmpty { existing.password },
                    ),
                )
                saved.value = true
            } else {
                val profile = profileDao.resolveExistingProfileId(settings.activeProfileId.first()) ?: return@launch
                importer.useProfile(profile)
                importer.xtream(name = name.ifEmpty { context.getString(R.string.soso_phone_source_name) }, server = server, username = user, password = password, autoRefresh = SourceViewModel.EVERY_DAY)
            }
        }
        return true
    }

    private companion object {
        val LANGUAGES = linkedMapOf(
            "fr" to R.string.soso_settings_french, "ar" to R.string.soso_settings_arabic, "en" to R.string.soso_settings_english,
            "es" to R.string.soso_settings_spanish, "tr" to R.string.soso_settings_turkish,
        )
        val QUALITIES = linkedMapOf(TopQuality.AUTO to R.string.soso_direct_action_auto, TopQuality.FHD to R.string.soso_quality_fhd, TopQuality.HD to R.string.soso_quality_hd)
    }
}
