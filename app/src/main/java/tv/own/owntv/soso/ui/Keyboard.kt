package tv.own.owntv.soso.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.map
import org.koin.android.ext.android.get
import tv.own.owntv.R

/** A key of the keyboard on screen. [wide] is its width, in letters. */
sealed interface Cap {
    val wide: Int get() = 1

    data class Letter(val char: Char) : Cap
    data class Space(override val wide: Int) : Cap
    data class Erase(override val wide: Int) : Cap
    data class Done(override val wide: Int) : Cap

    /** Shows other letters in the place of these. */
    data class Turn(val to: Letters, val name: String, override val wide: Int) : Cap
}

enum class Letters { LATIN, CAPITALS, SIGNS, ARABIC }

/** The narrow keyboard of the search, in the order of the alphabet. */
fun searchBoard(letters: Letters): List<List<Cap>> {
    val arabic = letters == Letters.ARABIC
    val all = if (arabic) "ابتثجحخدذرزسشصضطظعغفقكلمنهويةءأإآىؤئ" else "abcdefghijklmnopqrstuvwxyz0123456789"
    return all.map { Cap.Letter(it) }.chunked(6) +
        listOf(listOf(if (arabic) Cap.Turn(Letters.LATIN, "abc", 2) else Cap.Turn(Letters.ARABIC, "عربي", 2), Cap.Space(2), Cap.Erase(2)))
}

/** The wide keyboard for an address, a name or a password. */
fun typingBoard(letters: Letters): List<List<Cap>> {
    val rows = when (letters) {
        Letters.SIGNS -> listOf("1234567890", "@#€&_-+()/", "*\"':;!?,.=", "%~|<>{}[]\\")
        Letters.CAPITALS -> listOf("1234567890", "AZERTYUIOP", "QSDFGHJKLM", "WXCVBN.-_@")
        else -> listOf("1234567890", "azertyuiop", "qsdfghjklm", "wxcvbn.-_:")
    }
    val turns = when (letters) {
        Letters.SIGNS -> Cap.Turn(Letters.LATIN, "abc", 2)
        Letters.CAPITALS -> Cap.Turn(Letters.LATIN, "abc", 1)
        else -> Cap.Turn(Letters.CAPITALS, "ABC", 1)
    }
    return rows.map { row -> row.map { Cap.Letter(it) } } +
        listOf(listOfNotNull(turns, Cap.Turn(Letters.SIGNS, "#+=", 1).takeIf { letters != Letters.SIGNS }, Cap.Letter('/'), Cap.Space(3), Cap.Erase(2), Cap.Done(2)))
}

/** Where the remote is on a keyboard, and the letters it shows. */
@Stable
class KeyboardPlace(private val board: (Letters) -> List<List<Cap>>) {
    var letters by mutableStateOf(Letters.LATIN)
        private set
    var row by mutableIntStateOf(0)
        private set
    private var middle = 0.5f

    val rows: List<List<Cap>> get() = board(letters)

    val column: Int get() {
        var left = 0
        return rows[row].indexOfFirst { left += it.wide; middle < left }.let { if (it < 0) rows[row].lastIndex else it }
    }

    val cap: Cap get() = rows[row][column]

    /** False when the keyboard ends there. */
    fun move(key: Key): Boolean {
        val to = when (key) {
            Key.DirectionUp -> return (row > 0).also { if (it) row-- }
            Key.DirectionDown -> return (row < rows.lastIndex).also { if (it) row++ }
            Key.DirectionLeft -> column - 1
            Key.DirectionRight -> column + 1
            else -> return true
        }
        if (to !in rows[row].indices) return false
        land(row, to)
        return true
    }

    fun land(row: Int, column: Int) {
        this.row = row
        middle = rows[row].take(column).sumOf { it.wide } + rows[row][column].wide / 2f
    }

    /** What [text] becomes once [cap] is pressed. */
    fun press(cap: Cap, text: String): String = when (cap) {
        is Cap.Letter -> text + cap.char
        is Cap.Space -> "$text "
        is Cap.Erase -> text.dropLast(1)
        is Cap.Done -> text
        is Cap.Turn -> text.also { letters = cap.to }
    }
}

/** What [text] becomes after a key of a real keyboard, or null when it is not one. */
fun typed(e: KeyEvent, text: String): String? {
    if (e.type != KeyEventType.KeyDown) return null
    if (e.key == Key.Backspace) return text.dropLast(1)
    val code = e.utf16CodePoint
    return if (code < 32 || code == 127 || !Character.isDefined(code)) null else text + String(Character.toChars(code))
}

@Composable
fun capName(cap: Cap): String = when (cap) {
    is Cap.Letter -> cap.char.toString()
    is Cap.Space -> stringResource(R.string.soso_key_space)
    is Cap.Erase -> stringResource(R.string.soso_key_erase)
    is Cap.Done -> stringResource(R.string.soso_key_done)
    is Cap.Turn -> cap.name
}

@Composable
fun Keyboard(place: KeyboardPlace, active: Boolean, modifier: Modifier = Modifier, height: Double = 4.2, onPress: (Cap) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(u(0.6))) {
        place.rows.forEachIndexed { r, caps ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u(0.6))) {
                caps.forEachIndexed { c, cap ->
                    val chosen = active && r == place.row && c == place.column
                    Box(
                        Modifier.weight(cap.wide.toFloat()).height(u(height)).clip(RoundedCornerShape(u(0.7)))
                            .background(if (chosen) SosoColors.Gold else SosoColors.Chip)
                            .tap { place.land(r, c); onPress(cap) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Line(capName(cap), if (cap is Cap.Letter) 1.9 else 1.3, weight = 600, color = if (chosen) SosoColors.Ground else Color.White)
                    }
                }
            }
        }
    }
}
