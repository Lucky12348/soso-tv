package tv.own.owntv.soso.account

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.Scene
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.tap
import tv.own.owntv.soso.ui.u

const val PIN_LENGTH = 4

/** The wrong codes in a row. Kept outside the page: leaving it and coming back must not give new tries. */
private object PinTries {
    private const val ALLOWED = 5
    private const val WAIT_MS = 30_000L
    private var wrong = 0
    private var closedAt = 0L

    val waitMs: Long get() = if (wrong < ALLOWED) 0 else (closedAt + WAIT_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0)

    fun failed() {
        if (wrong >= ALLOWED) wrong = 0
        if (++wrong == ALLOWED) closedAt = SystemClock.elapsedRealtime()
    }

    fun succeeded() { wrong = 0 }
}

/**
 * A code of four digits, with the arrows or the digits of the remote. [onEntered] tells whether it was right:
 * a wrong one empties the page.
 */
@Composable
fun PinScreen(title: String, text: String, onEntered: (String) -> Boolean, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val rows = listOf("123", "456", "789", " 0<")
    var typed by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var row by remember { mutableIntStateOf(1) }
    var column by remember { mutableIntStateOf(1) }
    var locked by remember { mutableStateOf(PinTries.waitMs > 0) }
    LaunchedEffect(locked) {
        if (!locked) return@LaunchedEffect
        delay(PinTries.waitMs)
        locked = false
    }

    fun press(key: Char) {
        if (locked) return
        wrong = false
        when {
            key == '<' -> typed = typed.dropLast(1)
            key.isDigit() -> {
                typed += key
                if (typed.length == PIN_LENGTH) {
                    wrong = !onEntered(typed)
                    if (wrong) PinTries.failed() else PinTries.succeeded()
                    locked = PinTries.waitMs > 0
                    typed = ""
                }
            }
        }
    }

    val keys = rememberPageKeys()
    BackHandler { onBack() }
    SosoScreen(
        title = "", profile = "", hint = stringResource(R.string.soso_pin_hint), behind = { Scene(R.drawable.soso_scene_espace) },
        modifier = modifier.pageKeys(
            keys, said = listOf(title, if (rows[row][column] == '<') stringResource(R.string.soso_key_erase) else rows[row][column].toString()).joinToString(", "),
            move = { key ->
                val r = (row + when (key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }).coerceIn(0, 3)
                val c = (column + when (key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }).coerceIn(0, 2)
                if (rows[r][c] != ' ') { row = r; column = c } else if (r != row) { row = r; column = 1 }
            },
            press = { press(rows[row][column]) },
            other = { e ->
                val digit = e.utf16CodePoint.takeIf { it > 0 }?.toChar()?.takeIf { it in '0'..'9' }
                if (digit != null && e.type == KeyEventType.KeyDown) press(digit)
                digit != null
            },
        ),
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Line(title, 3.0, weight = 700)
            val below = when { locked -> stringResource(R.string.soso_pin_wait); wrong -> stringResource(R.string.soso_pin_wrong); else -> text }
            Line(below, 1.6, Modifier.padding(top = u(0.6)), color = if (wrong || locked) SosoColors.Gold else SosoColors.Soft)
            Row(Modifier.padding(vertical = u(1.8)), horizontalArrangement = Arrangement.spacedBy(u(1.6))) {
                repeat(PIN_LENGTH) { i -> Box(Modifier.size(u(1.9)).clip(CircleShape).background(if (i < typed.length) SosoColors.Gold else SosoColors.Track)) }
            }
            rows.forEachIndexed { r, caps ->
                Row(Modifier.padding(top = u(0.8)), horizontalArrangement = Arrangement.spacedBy(u(0.8))) {
                    caps.forEachIndexed { c, cap ->
                        val chosen = r == row && c == column
                        Box(
                            Modifier.size(u(7), u(5)).clip(RoundedCornerShape(u(0.9)))
                                .background(if (cap == ' ') Color.Transparent else if (chosen) SosoColors.Gold else SosoColors.Chip)
                                .then(if (cap == ' ') Modifier else Modifier.tap { row = r; column = c; press(cap) }),
                            contentAlignment = Alignment.Center,
                        ) {
                            val ink = if (chosen) SosoColors.Ground else Color.White
                            if (cap == '<') SosoIconView(SosoIcon.BACK, u(2.2), color = ink) else if (cap != ' ') Line(cap.toString(), 2.2, weight = 600, color = ink)
                        }
                    }
                }
            }
        }
    }
}
