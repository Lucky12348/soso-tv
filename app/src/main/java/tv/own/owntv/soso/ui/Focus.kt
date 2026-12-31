package tv.own.owntv.soso.ui

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay

/** Asks again for a short while: a line that was just added takes a frame or two to exist. */
suspend fun requestFocusRetrying(focus: FocusRequester) {
    repeat(10) {
        withFrameNanos { }
        if (runCatching { focus.requestFocus() }.getOrDefault(false)) return
        delay(50)
    }
}
