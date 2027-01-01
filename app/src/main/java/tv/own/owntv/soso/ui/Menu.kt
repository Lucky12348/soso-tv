package tv.own.owntv.soso.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key

class MenuLine(val name: String, val press: () -> Unit)

/** What a long press on OK offers. The page that opens it keeps the keys, and hands them over while it is [open]. */
@Stable
class MenuPlace {
    private var lines by mutableStateOf<List<MenuLine>>(emptyList())
    private var title by mutableStateOf("")
    private var at by mutableIntStateOf(0)

    val open: Boolean get() = lines.isNotEmpty()
    val said: String get() = lines.getOrNull(at)?.name.orEmpty()

    fun show(title: String, lines: List<MenuLine>) {
        this.title = title
        this.lines = lines
        at = 0
    }

    fun close() { lines = emptyList() }

    fun move(key: Key) {
        if (key == Key.DirectionUp) at = (at - 1).coerceAtLeast(0)
        if (key == Key.DirectionDown) at = (at + 1).coerceAtMost(lines.lastIndex)
    }

    fun press(line: Int = at) {
        val chosen = lines.getOrNull(line)
        close()
        chosen?.press?.invoke()
    }

    @Composable
    internal fun Draw(scope: BoxScope) = with(scope) {
        Box(Modifier.fillMaxSize().background(SosoColors.Ground.copy(alpha = 0.72f)).tap(::close))
        Column(
            Modifier.align(Alignment.Center).width(u(36)).background(SosoColors.Panel, RoundedCornerShape(u(1.4)))
                .border(u(0.12), SosoColors.Track, RoundedCornerShape(u(1.4))).padding(u(1.6)),
            verticalArrangement = Arrangement.spacedBy(u(0.4)),
        ) {
            Line(title, 1.9, Modifier.padding(start = u(0.8), bottom = u(0.8)), 600)
            lines.forEachIndexed { i, line -> SheetLine(i == at, height = 4.6, onTap = { press(i) }) { Line(line.name, 1.7, weight = 500) } }
        }
    }
}

/** Draws [menu] over the page, once its own content is drawn. */
@Composable
fun BoxScope.MenuOver(menu: MenuPlace) {
    if (!menu.open) return
    BackHandler { menu.close() }
    menu.Draw(this)
}
