package tv.own.owntv.soso.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.soso.live.DirectState
import tv.own.owntv.soso.live.LiveGroup
import tv.own.owntv.soso.live.amountOf
import tv.own.owntv.soso.live.artOf
import tv.own.owntv.soso.live.titleOf
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.LogoPanel
import tv.own.owntv.soso.ui.RowArtView
import tv.own.owntv.soso.ui.SheetLine
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.follow
import tv.own.owntv.soso.ui.u

/**
 * The channels over the picture, or one step to the left the bouquets, the same as in Direct: this is
 * the page Direct would show.
 */
@Composable
fun ChannelSheet(state: DirectState, line: Int, playing: Long?, programmes: Map<Long, String>, onLine: (Int) -> Unit, modifier: Modifier = Modifier) {
    val page = state.page
    val list = rememberLazyListState()
    LaunchedEffect(page, line) { list.follow(line) }
    PlayerSheet(atEnd = false, width = 46.0, modifier) {
        Line(titleOf(page), 2.1, Modifier.padding(start = u(0.8), bottom = u(1)), 600)
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(u(0.3))) {
            if (page is DirectPage.Channels) {
                itemsIndexed(state.channels, key = { _, g -> g.id }) { i, group ->
                    SheetLine(i == line, onTap = { onLine(i) }) {
                        LogoPanel(group.title, group.versions.first().item.displayLogoUrl, Modifier.width(u(6)).height(u(3.9)).clip(RoundedCornerShape(u(0.5))), 3.0, textSize = 1.0)
                        Column(Modifier.weight(1f)) {
                            Line("${i + 1}. ${group.title}", 1.7, weight = 500)
                            group.versions.firstNotNullOfOrNull { programmes[it.item.id] }?.let { Line(it, 1.25, color = SosoColors.Soft) }
                        }
                        if (group.holds(playing)) SosoIconView(SosoIcon.PLAY, u(1.7), color = SosoColors.Gold, filled = true)
                    }
                }
            } else {
                itemsIndexed(state.choices, key = { _, c -> c.row.opens.toString() }) { i, choice ->
                    SheetLine(i == line, onTap = { onLine(i) }) {
                        RowArtView(artOf(choice.row))
                        Line(titleOf(choice.row, page), 1.7, Modifier.weight(1f), 500)
                        Line(amountOf(choice), 1.3, color = SosoColors.Soft)
                    }
                }
            }
        }
        val hint = if (page is DirectPage.Channels) R.string.soso_player_hint_channels else R.string.soso_player_hint_bouquets
        Line(stringResource(hint), 1.25, Modifier.padding(start = u(0.8), top = u(0.8)), color = SosoColors.Soft)
    }
}

fun LiveGroup.holds(channel: Long?): Boolean = versions.any { it.item.id == channel }
