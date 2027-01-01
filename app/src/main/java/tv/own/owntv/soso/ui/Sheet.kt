package tv.own.owntv.soso.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color

/** A line of a list in which the chosen line is only drawn: the focus is elsewhere. */
@Composable
fun SheetLine(chosen: Boolean, modifier: Modifier = Modifier, height: Double = 5.1, onTap: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(u(0.7))
    Row(
        modifier.fillMaxWidth().height(u(height)).clip(shape)
            .background(if (chosen) SosoColors.Wine else Color.Transparent)
            .chosenFrame(chosen, shape, 0.25)
            .tap(onTap).padding(start = u(0.8), end = u(1.2)),
        horizontalArrangement = Arrangement.spacedBy(u(1.2)),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Keeps the chosen line in sight, with a few lines around it. */
suspend fun LazyListState.follow(line: Int) {
    val shown = layoutInfo.visibleItemsInfo
    val first = shown.firstOrNull()?.index ?: 0
    val last = shown.lastOrNull()?.index ?: 0
    when {
        shown.isEmpty() || line < first + 2 -> scrollToItem((line - 2).coerceAtLeast(0))
        line > last - 3 -> scrollToItem((line - (last - first) + 3).coerceAtLeast(0))
    }
}
