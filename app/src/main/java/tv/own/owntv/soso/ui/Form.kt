package tv.own.owntv.soso.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R

/** One line of a [FormScreen]. [id] stays the same when the rest changes. */
sealed interface FormLine {
    val name: String

    /** Something to type. [read] gives it as it is now: keys can come faster than the screen is drawn. [secret] is hidden once typed. [empty] is shown in place of nothing. */
    class Field(override val name: String, private val read: () -> String, val secret: Boolean = false, val empty: String = "", val onChange: (String) -> Unit) : FormLine {
        val value: String get() = read()
    }

    /** A switch. */
    class Switch(override val name: String, val on: Boolean, val press: () -> Unit) : FormLine

    /** Something to do, or a page to open. */
    class Action(override val name: String, val icon: SosoIcon, val tag: String? = null, val press: () -> Unit) : FormLine
}

/** Where the form is, kept outside it. */
class FormPlace {
    var line by mutableIntStateOf(0)
    var typing by mutableStateOf(false)
    internal val keyboard = KeyboardPlace { typingBoard(it) }
}

/** Lines to fill on the left. On the right, the keyboard while one of them is typed, or else [aside]. */
@Composable
fun FormScreen(
    title: String,
    profileName: String,
    lines: List<FormLine>,
    place: FormPlace,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    aside: @Composable ColumnScope.() -> Unit,
) {
    val at = place.line.coerceIn(0, lines.lastIndex)
    val field = (lines[at] as? FormLine.Field)?.takeIf { place.typing }

    fun press(line: Int) {
        place.line = line
        when (val l = lines[line]) {
            is FormLine.Field -> place.typing = true
            is FormLine.Switch -> l.press()
            is FormLine.Action -> l.press()
        }
    }
    fun press(cap: Cap) {
        val typing = field ?: return
        if (cap is Cap.Done) {
            place.typing = false
            place.line = (at + 1).coerceAtMost(lines.lastIndex)
        } else {
            val now = place.keyboard.press(cap, typing.value)
            if (now != typing.value) typing.onChange(now)
        }
    }

    val keys = rememberPageKeys()
    BackHandler { if (field != null) place.typing = false else onBack() }
    SosoScreen(
        title = title, profile = profileName, hintAtStart = true,
        hint = stringResource(if (field != null) R.string.soso_form_hint_typing else R.string.soso_form_hint),
        modifier = modifier.pageKeys(
            keys, said = if (field != null) capName(place.keyboard.cap) else lines[at].name,
            move = { key ->
                when {
                    field != null -> if (!place.keyboard.move(key) && key == Key.DirectionLeft) place.typing = false
                    key == Key.DirectionUp -> place.line = (at - 1).coerceAtLeast(0)
                    key == Key.DirectionDown -> place.line = (at + 1).coerceAtMost(lines.lastIndex)
                    key == Key.DirectionRight && lines[at] is FormLine.Field -> place.typing = true
                }
            },
            press = { if (field != null) press(place.keyboard.cap) else press(at) },
            other = { e -> field != null && typed(e, field.value)?.also(field.onChange) != null },
        ),
    ) {
        Column(Modifier.offset(x = u(4), y = u(8.4)).width(u(42)), verticalArrangement = Arrangement.spacedBy(u(0.7))) {
            lines.forEachIndexed { i, line -> FormRow(line, i == at, i == at && field != null) { press(i) } }
        }
        Column(Modifier.offset(x = u(50), y = u(8.4)).width(u(46))) {
            if (field != null) {
                Line(field.name, 2.2, weight = 600)
                Box(Modifier.padding(top = u(1), bottom = u(1.4)).fillMaxWidth().height(u(5.2)).background(SosoColors.Panel, RoundedCornerShape(u(0.9))).padding(horizontal = u(1.4)), contentAlignment = Alignment.CenterStart) {
                    // The end of a long address is what is being typed. A password is readable here, as it is typed letter by letter.
                    Line((if (field.value.length > 42) "…" + field.value.takeLast(41) else field.value) + "|", 1.8, weight = 500)
                }
                Keyboard(place.keyboard, true, height = 4.4, onPress = ::press)
            } else {
                aside()
            }
        }
    }
}

@Composable
private fun FormRow(line: FormLine, chosen: Boolean, typing: Boolean, onTap: () -> Unit) {
    val shape = RoundedCornerShape(u(0.8))
    Row(
        Modifier.fillMaxWidth().height(u(if (line is FormLine.Field) 6.6 else 5.1)).clip(shape)
            .background(if (typing) Color.White.copy(alpha = 0.12f) else if (chosen) SosoColors.Wine else SosoColors.Panel)
            .chosenFrame(chosen && !typing, shape, 0.25).tap(onTap).padding(horizontal = u(1.4)),
        horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.CenterVertically,
    ) {
        when (line) {
            is FormLine.Field -> Column(Modifier.weight(1f)) {
                Line(line.name, 1.25, color = SosoColors.Soft)
                val shown = if (line.secret) "•".repeat(line.value.length.coerceAtMost(24)) else line.value
                Line(shown.ifEmpty { line.empty }, 1.8, weight = 500, color = if (shown.isEmpty()) SosoColors.Faint else Color.White)
            }
            is FormLine.Switch -> {
                Line(line.name, 1.7, Modifier.weight(1f), 500)
                SwitchView(line.on)
            }
            is FormLine.Action -> {
                SosoIconView(line.icon, u(2.1))
                Line(line.name, 1.7, Modifier.weight(1f), 500)
                line.tag?.let { Line(it, 1.4, color = SosoColors.Soft) }
            }
        }
    }
}

@Composable
fun SwitchView(on: Boolean) {
    Box(
        Modifier.width(u(4.2)).height(u(2.4)).background(if (on) SosoColors.Gold else SosoColors.Track, CircleShape).padding(u(0.3)),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(u(1.8)).background(Color.White, CircleShape)) }
}
