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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionLink
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.Country
import tv.own.owntv.soso.sort.Pin
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.source.SourceConnect
import tv.own.owntv.soso.source.SourceForm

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
    private val importer: SourceImporter,
    private val connect: SourceConnect,
) : ViewModel() {

    private val _link = MutableStateFlow<PhoneLink>(PhoneLink.Off)
    val link: StateFlow<PhoneLink> = _link.asStateFlow()

    private val source: StateFlow<SourceEntity?> = activeProfileSources(settings, sourceDao).map { it.sources.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Set when the details of an existing source were changed: the lists then come in the background. */
    private val saved = MutableStateFlow(false)

    /** What kept the source from being added. */
    private val problem = MutableStateFlow<String?>(null)
    private var job: Job? = null

    val sending: StateFlow<Sending?> = combine(importer.state, saved, problem) { state, saved, problem ->
        when (state) {
            SourceImporter.ImportState.Running -> Sending(context.getString(R.string.soso_phone_running), running = true)
            is SourceImporter.ImportState.Success -> Sending(context.getString(R.string.soso_phone_done))
            is SourceImporter.ImportState.Failed -> {
                Sending(connect.textOf(state.failure), failed = true)
            }
            else -> problem?.let { Sending(it, failed = true) } ?: if (saved) Sending(context.getString(R.string.soso_phone_saved)) else null
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The categories on offer, with their names. */
    @Volatile var shelves: Map<Shelf, String> = emptyMap()
    @Volatile var countries: Map<Country, String> = emptyMap()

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
        val pinned = soso.pins.value.mapNotNull { pin -> (pin as? Pin.Land)?.takeIf { it.on }?.country }
        val sending = sending.value
        fun choice(id: String, name: String, on: Boolean) = JSONObject().put("id", id).put("name", name).put("on", on)
        return JSONObject()
            .put("source", source.value?.name ?: JSONObject.NULL)
            .put("type", source.value?.type?.name ?: JSONObject.NULL)
            .put("import", sending?.text.orEmpty())
            .put("running", sending?.running == true)
            .put("failed", sending?.failed == true)
            .put("merge", soso.merge.value)
            .put("subtitles", soso.subtitleKey.value.isNotEmpty())
            .put("shelves", JSONArray(shelves.map { (shelf, name) -> choice(shelf.name, name, shelf in soso.shelves.value) }))
            .put("countries", JSONArray(countries.map { (country, name) -> choice(country.name, name, country in pinned) }))
            .put("qualities", JSONArray(QUALITIES.map { (top, name) -> choice(top.name, context.getString(name), top == soso.quality.value) }))
            .toString()
    }

    @Synchronized
    private fun act(what: String, fields: Map<String, String>): Boolean {
        val id = fields["id"].orEmpty()
        val on = fields["on"] == "1"
        when (what) {
            "country" -> {
                val land = Pin.Land(Country.entries.firstOrNull { it.name == id } ?: return false)
                if (soso.pins.value.any { it.same(land) && it.on } != on) soso.togglePin(land)
            }
            "shelf" -> {
                val shelf = Shelf.entries.firstOrNull { it.name == id } ?: return false
                if ((shelf in soso.shelves.value) != on) soso.toggleShelf(shelf)
            }
            "merge" -> if (soso.merge.value != on) soso.toggleMerge()
            "quality" -> soso.setQuality(TopQuality.entries.firstOrNull { it.name == id } ?: return false)
            "source" -> return save(fields)
            "subtitles" -> soso.setSubtitleKey(fields["key"].orEmpty().trim().takeIf { KEY.matches(it) } ?: return false)
            else -> return false
        }
        return true
    }

    private fun save(fields: Map<String, String>): Boolean {
        if (job?.isActive == true) return false
        fun field(name: String) = fields[name].orEmpty()
        val existing = source.value
        val type = existing?.type ?: SourceConnect.TYPES.firstOrNull { it.name == field("type") } ?: SourceType.XTREAM
        val typed = SourceForm(type, field("server"), field("user"), field("password"), field("mac"), field("guide"), field("name"))
        if (typed.empty) return false
        val form = connect.check(typed, existing != null).getOrElse { return false }
        importer.reset()
        saved.value = false
        problem.value = null
        job = viewModelScope.launch {
            problem.value = if (existing != null) connect.change(existing, form).also { saved.value = it == null } else connect.add(form, importer)
        }
        return true
    }

    private companion object {
        val KEY = Regex("""[\w.-]{8,200}""")
        val QUALITIES = linkedMapOf(TopQuality.AUTO to R.string.soso_direct_action_auto, TopQuality.FHD to R.string.soso_quality_fhd, TopQuality.HD to R.string.soso_quality_hd)
    }
}
