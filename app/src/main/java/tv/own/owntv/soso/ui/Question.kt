package tv.own.owntv.soso.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.R

/** A round button and what it does. */
class BarPill(val name: String, val icon: SosoIcon? = null, val on: Boolean = false, val run: () -> Unit)

/** One thing to answer, on a page of its own. [status] is drawn between the text and the buttons. */
@Composable
fun Question(
    title: String,
    text: String?,
    pills: List<BarPill>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes scene: Int = R.drawable.soso_scene_ville,
    status: (@Composable () -> Unit)? = null,
) {
    var at by remember { mutableIntStateOf(0) }
    val chosen = at.coerceIn(0, pills.lastIndex.coerceAtLeast(0))
    val keys = rememberPageKeys()
    BackHandler { onBack() }
    SosoScreen(
        title = "", profile = "", hint = stringResource(R.string.soso_question_hint), behind = { Scene(scene) },
        modifier = modifier.pageKeys(
            keys, said = listOfNotNull(title, pills.getOrNull(chosen)?.name).joinToString(", "),
            move = { key ->
                if (key == Key.DirectionLeft) at = (chosen - 1).coerceAtLeast(0)
                if (key == Key.DirectionRight) at = (chosen + 1).coerceAtMost(pills.lastIndex.coerceAtLeast(0))
            },
            press = { pills.getOrNull(chosen)?.run?.invoke() },
        ),
    ) {
        Column(Modifier.align(Alignment.Center).widthIn(max = u(70)), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Color.White, style = sosoText(3.6, 700, 1.15), textAlign = TextAlign.Center)
            text?.let { Text(it, Modifier.padding(top = u(1.4)), SosoColors.Soft, style = sosoText(1.7, 300, 1.5), textAlign = TextAlign.Center, maxLines = 8, overflow = TextOverflow.Ellipsis) }
            status?.let { Box(Modifier.padding(top = u(2))) { it() } }
            Row(Modifier.padding(top = u(3)), horizontalArrangement = Arrangement.spacedBy(u(1))) {
                pills.forEachIndexed { i, p -> PillButton(p.name, i == chosen, size = 1.7, icon = p.icon, onTap = p.run) }
            }
        }
    }
}
