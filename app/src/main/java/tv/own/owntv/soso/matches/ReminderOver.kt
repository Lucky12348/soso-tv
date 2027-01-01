package tv.own.owntv.soso.matches

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.ReminderEntity
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.PillButton
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoUnits
import tv.own.owntv.soso.ui.clockText
import tv.own.owntv.soso.ui.rememberNow
import tv.own.owntv.soso.ui.u

/**
 * Draws [content], and over it the match that is about to start when a reminder was set for it. The keys
 * are taken on their way to what is below, whose focus is left alone: it goes on as if nothing had been.
 */
@Composable
fun ReminderOver(onWatch: (ChannelEntity) -> Unit, onMatches: () -> Unit, vm: ReminderViewModel = koinViewModel(), content: @Composable BoxScope.() -> Unit) {
    val due by vm.due.collectAsStateWithLifecycle()
    val keys = remember(due?.id) { ReminderKeys() }
    val reminder = due
    var channel by remember(reminder?.id) { mutableStateOf<MatchChannel?>(null) }
    LaunchedEffect(reminder?.id) { if (reminder != null) channel = vm.channel(reminder) }
    fun answer(i: Int) {
        if (reminder == null) return
        vm.dismiss(reminder)
        if (i == 0) channel?.let { onWatch(it.channel) } ?: onMatches()
    }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e -> reminder != null && keys.take(e) { answer(it) } }) {
        content()
        if (reminder != null) Card(reminder, channel, keys.at) { answer(it) }
    }
}

private class ReminderKeys {
    private val from = System.currentTimeMillis()
    private var pressed: Key? = null
    var at by mutableIntStateOf(0)
        private set

    fun take(e: KeyEvent, answer: (Int) -> Unit): Boolean {
        // Volume and the like go on to the television.
        if (e.key !in KEYS) return false
        if (e.type == KeyEventType.KeyDown) {
            // A key pressed for the page below, just as this came up, is not an answer.
            if (System.currentTimeMillis() - from < 700) return true
            pressed = e.key
            if (e.key == Key.DirectionLeft) at = 0
            if (e.key == Key.DirectionRight) at = 1
        } else if (pressed == e.key) {
            pressed = null
            if (e.key == Key.Back) answer(1) else if (e.key !in ARROWS) answer(at)
        }
        return true
    }

    private companion object {
        val ARROWS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
        val KEYS = ARROWS + setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back)
    }
}

@Composable
private fun BoxScope.Card(reminder: ReminderEntity, channel: MatchChannel?, at: Int, onAnswer: (Int) -> Unit) {
    SosoUnits {
        val shape = RoundedCornerShape(u(1.6))
        Row(
            Modifier.align(Alignment.BottomCenter).offset(y = u(-4)).background(SosoColors.Panel, shape).border(u(0.25), SosoColors.Gold, shape).padding(horizontal = u(2.4), vertical = u(1.8)),
            horizontalArrangement = Arrangement.spacedBy(u(2)), verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(R.drawable.soso_face_matches), null, Modifier.size(u(7)))
            Column(Modifier.widthIn(max = u(60)), verticalArrangement = Arrangement.spacedBy(u(0.5))) {
                Line(reminder.title, 2.3, weight = 600)
                val time = clockText(reminder.startMs)
                Line(stringResource(if (reminder.startMs > rememberNow()) R.string.soso_reminder_soon else R.string.soso_reminder_started, time), 1.5, color = SosoColors.Soft)
                Row(Modifier.padding(top = u(0.8)), horizontalArrangement = Arrangement.spacedBy(u(1))) {
                    PillButton(channel?.let { stringResource(R.string.soso_reminder_watch, it.name) } ?: stringResource(R.string.soso_reminder_matches), at == 0) { onAnswer(0) }
                    PillButton(stringResource(R.string.soso_reminder_close), at == 1) { onAnswer(1) }
                }
            }
        }
    }
}
