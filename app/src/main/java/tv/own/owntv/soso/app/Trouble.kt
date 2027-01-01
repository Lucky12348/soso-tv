package tv.own.owntv.soso.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.Question

/** The stored lists cannot be opened: nothing is erased unless it is asked for twice. */
@Composable
fun DataTrouble(onRetry: () -> Unit, onErase: () -> Unit, onExit: () -> Unit) {
    var erasing by remember { mutableStateOf(false) }
    if (erasing) {
        Question(
            stringResource(R.string.soso_trouble_erase_ask), stringResource(R.string.soso_trouble_erase_text),
            listOf(
                BarPill(stringResource(R.string.soso_cancel)) { erasing = false },
                BarPill(stringResource(R.string.soso_trouble_erase), run = onErase),
            ),
            onBack = { erasing = false },
        )
    } else {
        Question(
            stringResource(R.string.soso_trouble), stringResource(R.string.soso_trouble_text),
            listOf(
                BarPill(stringResource(R.string.soso_player_retry), run = onRetry),
                BarPill(stringResource(R.string.soso_trouble_erase)) { erasing = true },
            ),
            onBack = onExit,
        )
    }
}

/** An update is rearranging the stored lists, which can take a minute. */
@Composable
fun DataMoving() = Question(
    stringResource(R.string.soso_moving), stringResource(R.string.soso_moving_text), emptyList(), onBack = {},
)
