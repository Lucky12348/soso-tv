package tv.own.owntv.soso.ui

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * A page that takes all the keys itself and only remembers what is chosen on it. The system's focus
 * stays on the page, so a list that is read again can never lose it.
 */
@Stable
class PageKeys {
    internal val focus = FocusRequester()
    var focused by mutableStateOf(false)
        internal set
    private var pressed = false
    private var held = false

    suspend fun take() = requestFocusRetrying(focus)

    internal fun take(e: KeyEvent, move: (Key) -> Unit, press: () -> Unit, hold: (() -> Unit)?, other: (KeyEvent) -> Boolean): Boolean {
        val down = e.type == KeyEventType.KeyDown
        when (e.key) {
            Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> if (down) move(e.key)
            // OK acts when it is let go: held, it would press the first button of the page it opens.
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (down && hold != null && pressed && e.nativeKeyEvent.repeatCount > 0) {
                    held = true
                    pressed = false
                    hold()
                    return true
                }
                // The rest of a long press does nothing more.
                if (held) {
                    if (!down) held = false
                    return true
                }
                val whole = !down && pressed
                pressed = down
                if (whole) press()
            }
            else -> return other(e)
        }
        return true
    }
}

@Composable
fun rememberPageKeys(takeFocus: Boolean = true): PageKeys {
    val keys = remember { PageKeys() }
    if (takeFocus) LaunchedEffect(keys) { keys.take() }
    return keys
}

/** [said] is what a screen reader says: the thing chosen on the page. [hold] is what a long press on OK does. */
fun Modifier.pageKeys(keys: PageKeys, said: String, move: (Key) -> Unit, press: () -> Unit, hold: (() -> Unit)? = null, other: (KeyEvent) -> Boolean = { false }): Modifier = this
    .focusRequester(keys.focus)
    .onFocusChanged { keys.focused = it.isFocused }
    .onPreviewKeyEvent { keys.take(it, move, press, hold, other) }
    .focusable()
    .semantics { contentDescription = said }
