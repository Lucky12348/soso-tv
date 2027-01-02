package tv.own.owntv.features.profiles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/**
 * Who gave their code. Kept as long as the activity, on purpose not in its saved state: once Android has ended
 * the process, the code is asked again.
 */
class ProfileGateSessionViewModel : ViewModel() {

    var authenticatedProfileId by mutableStateOf<Long?>(null)
        private set

    /** Somebody asked to change profile: the choice is shown even when there is only one. */
    var switchProfileRequested by mutableStateOf(false)
        private set

    fun authenticateProfile(profileId: Long?) {
        authenticatedProfileId = profileId?.takeIf { it >= 0L }
        switchProfileRequested = false
    }

    fun invalidateAuthentication() {
        authenticatedProfileId = null
    }

    /** One profile's code never opens another. Null is an active profile not read yet, which proves nothing. */
    fun invalidateIfNotProfile(activeProfileId: Long?) {
        if (activeProfileId != null && authenticatedProfileId != activeProfileId) authenticatedProfileId = null
    }

    fun requestSwitchProfile() {
        authenticatedProfileId = null
        switchProfileRequested = true
    }

    /** Back from the choice, with the profile that was already there. */
    fun cancelSwitchProfileRequest(activeProfileId: Long?) = authenticateProfile(activeProfileId)
}
