package tv.own.owntv.soso.account

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.util.Pin
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.FormLine
import tv.own.owntv.soso.ui.FormPlace
import tv.own.owntv.soso.ui.FormScreen
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.Question
import tv.own.owntv.soso.ui.Scene
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.tap
import tv.own.owntv.soso.ui.u

/** The pictures a profile can have. Their order never changes: a profile keeps only its place in it. */
private val PICTURES = listOf(
    R.drawable.soso_scene_medina, R.drawable.soso_scene_mer, R.drawable.soso_scene_montagne, R.drawable.soso_scene_lanternes,
    R.drawable.soso_scene_desert, R.drawable.soso_scene_espace, R.drawable.soso_scene_foret, R.drawable.soso_scene_ballons,
    R.drawable.soso_scene_stade, R.drawable.soso_scene_concert, R.drawable.soso_scene_ville, R.drawable.soso_scene_studio,
)

@DrawableRes
fun pictureOf(avatar: Int): Int = PICTURES[avatar.mod(PICTURES.size)]

@Composable
fun ProfilePicture(profile: ProfileEntity?, avatar: Int, size: Double, chosen: Boolean, modifier: Modifier = Modifier) {
    Box(modifier) {
        Box(Modifier.size(u(size)).border(u(size * 0.035), if (chosen) SosoColors.Gold else Color.Transparent, CircleShape).padding(u(size * 0.06))) {
            Image(painterResource(pictureOf(avatar)), null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        }
        if (profile?.pinHash != null) {
            Box(Modifier.align(Alignment.BottomEnd).size(u(size * 0.28)).background(SosoColors.Ground, CircleShape).padding(u(size * 0.05))) {
                SosoIconView(SosoIcon.LOCK, u(size * 0.18), color = SosoColors.Gold)
            }
        }
    }
}

/** "Who is watching?", before anything else is shown. [onBack] leaves the app, or goes back to it. */
@Composable
fun WhoScreen(profiles: List<ProfileEntity>, active: Long, onEnter: (ProfileEntity) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var asked by remember { mutableStateOf<ProfileEntity?>(null) }
    var at by remember { mutableIntStateOf(profiles.indexOfFirst { it.id == active }.coerceAtLeast(0)) }
    fun choose(profile: ProfileEntity) { if (profile.pinHash != null) asked = profile else onEnter(profile) }

    asked?.let { profile ->
        PinScreen(
            stringResource(R.string.soso_pin_of, profile.name), stringResource(R.string.soso_pin_text),
            onEntered = { pin -> Pin.verify(pin, profile.pinHash).also { if (it) { asked = null; onEnter(profile) } } },
            onBack = { asked = null }, modifier,
        )
        return
    }
    val chosen = at.coerceIn(0, profiles.lastIndex.coerceAtLeast(0))
    val keys = rememberPageKeys()
    BackHandler { onBack() }
    SosoScreen(
        title = "", profile = "", hint = stringResource(R.string.soso_who_hint), behind = { Scene(profiles.getOrNull(chosen)?.let { pictureOf(it.avatarId) } ?: R.drawable.soso_scene_medina) },
        modifier = modifier.pageKeys(
            keys, said = profiles.getOrNull(chosen)?.name.orEmpty(),
            move = { key ->
                if (key == Key.DirectionLeft) at = (chosen - 1).coerceAtLeast(0)
                if (key == Key.DirectionRight) at = (chosen + 1).coerceAtMost(profiles.lastIndex)
            },
            press = { profiles.getOrNull(chosen)?.let(::choose) },
        ),
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Line(stringResource(R.string.soso_who_title), 3.8, weight = 700)
            // Six fit across the screen; the others come as the remote goes on.
            val first = (chosen - 3).coerceIn(0, (profiles.size - 6).coerceAtLeast(0))
            Row(Modifier.padding(top = u(4)), horizontalArrangement = Arrangement.spacedBy(u(2))) {
                profiles.drop(first).take(6).forEachIndexed { i, profile ->
                    Column(Modifier.width(u(12.5)).tap { choose(profile) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        ProfilePicture(profile, profile.avatarId, 12.0, first + i == chosen)
                        Line(profile.name, 1.9, Modifier.padding(top = u(1)), 600, if (first + i == chosen) Color.White else SosoColors.Soft)
                    }
                }
            }
        }
    }
}

/** The profiles, to change one or add another. */
@Composable
fun ProfilesScreen(profileName: String, onSwitch: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier, vm: ProfilesViewModel = koinViewModel()) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val active by vm.activeProfileId.collectAsStateWithLifecycle()
    var edited by remember { mutableStateOf<ProfileEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf<ProfileEntity?>(null) }
    val place = remember { FormPlace() }
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.soso_home_settings) + "  ›  " + stringResource(R.string.soso_profiles)

    val locked = asked
    if (locked != null) {
        // Anyone could otherwise take the code off a profile that is not theirs.
        PinScreen(
            stringResource(R.string.soso_pin_of, locked.name), stringResource(R.string.soso_pin_text),
            onEntered = { pin -> Pin.verify(pin, locked.pinHash).also { if (it) { asked = null; edited = locked } } },
            onBack = { asked = null }, modifier,
        )
        return
    }
    if (adding || edited != null) {
        ProfileForm(profileName, title, edited, canDelete = profiles.size > 1, vm, onDone = { adding = false; edited = null }, modifier)
        return
    }
    FormScreen(
        title, profileName,
        lines = listOf(FormLine.Action(stringResource(R.string.soso_profiles_switch), SosoIcon.PEOPLE, press = onSwitch)) +
            profiles.map { p ->
                val kind = listOfNotNull(
                    stringResource(R.string.soso_profiles_current).takeIf { p.id == active },
                    stringResource(R.string.soso_profiles_child).takeIf { p.isKids },
                    stringResource(R.string.soso_profiles_locked).takeIf { p.pinHash != null },
                )
                FormLine.Action(p.name, SosoIcon.SETTINGS, kind.joinToString(" · ").ifEmpty { null }) {
                    scope.launch { if (vm.changeNeedsPin(p, active) && p.pinHash != null) asked = p else edited = p }
                }
            } +
            FormLine.Action(stringResource(R.string.soso_profiles_add), SosoIcon.PLUS) { adding = true },
        place, onBack, modifier,
    ) {
        Text(stringResource(R.string.soso_profiles_title), color = Color.White, style = sosoText(2.5, 600, 1.2))
        Text(stringResource(R.string.soso_profiles_text), Modifier.padding(top = u(1)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5))
        profiles.getOrNull(place.line - 1)?.let { ProfilePicture(it, it.avatarId, 14.0, false, Modifier.padding(top = u(2.4))) }
    }
}

private enum class Asking { NOTHING, PIN, DELETE }

@Composable
private fun ProfileForm(profileName: String, title: String, profile: ProfileEntity?, canDelete: Boolean, vm: ProfilesViewModel, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var name by remember { mutableStateOf(profile?.name.orEmpty()) }
    var avatar by remember { mutableIntStateOf(profile?.avatarId ?: (vm.profiles.value.size)) }
    var child by remember { mutableStateOf(profile?.isKids == true) }
    // Null keeps the code as it is, "" takes it away.
    var pin by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(Asking.NOTHING) }
    val place = remember { FormPlace() }
    val fallback = stringResource(R.string.soso_profiles_default)
    val hasPin = pin?.isNotEmpty() ?: (profile?.pinHash != null)

    when (asking) {
        Asking.PIN -> {
            PinScreen(stringResource(R.string.soso_pin_new), stringResource(R.string.soso_pin_new_text), { pin = it; asking = Asking.NOTHING; true }, { asking = Asking.NOTHING }, modifier)
            return
        }
        Asking.DELETE -> {
            Question(
                stringResource(R.string.soso_profiles_delete_ask, profile?.name.orEmpty()), stringResource(R.string.soso_profiles_delete_text),
                listOf(
                    BarPill(stringResource(R.string.soso_cancel)) { asking = Asking.NOTHING },
                    BarPill(stringResource(R.string.soso_delete)) { profile?.let(vm::delete); onDone() },
                ),
                onBack = { asking = Asking.NOTHING }, modifier,
            )
            return
        }
        Asking.NOTHING -> Unit
    }
    FormScreen(
        title + "  ›  " + (profile?.name ?: stringResource(R.string.soso_profiles_add)), profileName,
        lines = buildList {
            add(FormLine.Field(stringResource(R.string.soso_profiles_name), name, empty = fallback) { name = it.take(20) })
            add(FormLine.Action(stringResource(R.string.soso_profiles_picture), SosoIcon.PEOPLE, stringResource(R.string.soso_profiles_change)) { avatar = (avatar + 1).mod(PICTURES.size) })
            add(FormLine.Switch(stringResource(R.string.soso_profiles_child), child) { child = !child })
            add(FormLine.Switch(stringResource(R.string.soso_profiles_pin), hasPin) { if (hasPin) pin = if (profile?.pinHash != null) "" else null else asking = Asking.PIN })
            add(FormLine.Action(stringResource(R.string.soso_save), SosoIcon.STAR) {
                if (profile == null) vm.create(name.trim(), avatar, child, pin?.ifEmpty { null }, fallback) else vm.edit(profile, name.trim(), avatar, child, pin)
                onDone()
            })
            if (profile != null && canDelete) add(FormLine.Action(stringResource(R.string.soso_profiles_delete), SosoIcon.HIDDEN) { asking = Asking.DELETE })
        },
        place, onDone, modifier,
    ) {
        ProfilePicture(null, avatar, 16.0, true)
        Line(name.ifBlank { fallback }, 2.6, Modifier.padding(top = u(1)), 600)
        val about = when (place.line) { 2 -> R.string.soso_profiles_child_text; 3 -> R.string.soso_profiles_pin_text; else -> null }
        about?.let { Text(stringResource(it), Modifier.padding(top = u(1)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5)) }
    }
}
