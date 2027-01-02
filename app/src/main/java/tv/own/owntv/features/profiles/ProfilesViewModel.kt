package tv.own.owntv.features.profiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.ProfileSourceCrossRef
import tv.own.owntv.core.profile.ProfileManager
import tv.own.owntv.core.settings.SettingsRepository

/** The people who use the app, for the page that asks who is watching and for the settings. */
class ProfilesViewModel(
    private val profileDao: ProfileDao,
    private val settings: SettingsRepository,
    private val manager: ProfileManager,
    private val sourceDao: SourceDao,
) : ViewModel() {

    // Read at once rather than with the first page: the logo stays up until this is known.
    val profileState: StateFlow<ProfileLoadState> = profileDao.observeAll()
        .map<List<ProfileEntity>, ProfileLoadState> { ProfileLoadState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ProfileLoadState.Loading)

    val activeProfileId: StateFlow<Long> = settings.activeProfileId
        .stateIn(viewModelScope, SharingStarted.Eagerly, -1L)

    val profiles: StateFlow<List<ProfileEntity>> = profileState
        .map { (it as? ProfileLoadState.Loaded)?.profiles.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun switchTo(profile: ProfileEntity, onSwitched: () -> Unit = {}) {
        viewModelScope.launch {
            manager.switchTo(profile.id)
            onSwitched()
        }
    }

    /** A new profile watches the same sources as the one in use. */
    fun create(name: String, avatarId: Int, isKids: Boolean, pin: String?, defaultName: String, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = manager.create(name, avatarId, isKids, pin, defaultName)
            // The library leaves out the sources of a profile with a code.
            val linked = sourceDao.observeForProfile(id).first().map { it.id }
            sourceDao.observeForProfile(settings.activeProfileId.first()).first().filter { it.id !in linked }
                .forEach { sourceDao.link(ProfileSourceCrossRef(profileId = id, sourceId = it.id)) }
            onCreated(id)
        }
    }

    /** The profile of a new installation, made active at once. [onReady] runs before the app shows it. */
    fun createFirst(name: String, onReady: () -> Unit) {
        viewModelScope.launch {
            val id = manager.create("", 0, false, null, name)
            onReady()
            manager.switchTo(id)
        }
    }

    /** [pin]: null keeps the code, an empty one removes it. */
    fun edit(profile: ProfileEntity, name: String, avatarId: Int, isKids: Boolean, pin: String?) {
        viewModelScope.launch { manager.edit(profileDao.getById(profile.id) ?: profile, name, avatarId, isKids, pin) }
    }

    fun delete(profile: ProfileEntity) {
        viewModelScope.launch { manager.delete(profile) }
    }
}

/** Not read yet is not the same as no profile at all: only the second is a new installation. */
sealed interface ProfileLoadState {
    data object Loading : ProfileLoadState
    data class Loaded(val profiles: List<ProfileEntity>) : ProfileLoadState
}

/** Whether the app may open: the profiles have been read, and the active one gave its code if one was due. */
internal fun shellMayCompose(
    profileState: ProfileLoadState,
    activeProfileId: Long?,
    authenticatedProfileId: Long?,
    gateRequired: Boolean,
): Boolean = tv.own.owntv.core.profile.shellMayCompose(
    profiles = (profileState as? ProfileLoadState.Loaded)?.profiles,
    activeProfileId = activeProfileId,
    authenticatedProfileId = authenticatedProfileId,
    gateRequired = gateRequired,
)

/** One profile without a code opens at once. Otherwise the app asks who is watching. */
internal fun profileGateRequired(profiles: List<ProfileEntity>): Boolean =
    tv.own.owntv.core.profile.profileGateRequired(profiles)
