package tv.own.owntv.soso.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionLink
import tv.own.owntv.soso.live.DirectViewModel
import tv.own.owntv.soso.live.nameOf
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.requestFocusRetrying
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

/** The phone can reach the television only while this page is up. */
@Composable
fun PhoneScreen(profileName: String, onLeave: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier, vm: PhoneViewModel = koinViewModel(), directVm: DirectViewModel = koinViewModel()) {
    val link by vm.link.collectAsStateWithLifecycle()
    val sending by vm.sending.collectAsStateWithLifecycle()
    val figures by directVm.figures.collectAsStateWithLifecycle()
    // Before the first channels arrive, the usual categories can already be chosen.
    val names = (figures?.shelves?.ifEmpty { null } ?: Shelf.entries.filter { it.usual }).associateWith { nameOf(it) }
    SideEffect { vm.shelves = names }
    LifecycleStartEffect(vm) {
        vm.start()
        onStopOrDispose { vm.stop() }
    }
    PhoneContent(profileName, link, sending, onLeave, modifier.onFocusChanged { if (it.hasFocus) onFocused() })
}

@Composable
fun PhoneContent(profileName: String, link: PhoneLink, sending: Sending?, onLeave: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusRetrying(focus) }
    BackHandler { onLeave() }
    // The screen saver would close the page in the middle of typing.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val heading = stringResource(R.string.soso_phone_heading)
    SosoScreen(
        title = stringResource(R.string.soso_home_settings) + "  ›  " + stringResource(R.string.soso_phone_title),
        profile = profileName,
        hint = stringResource(R.string.soso_phone_hint),
        hintAtStart = true,
        modifier = modifier.focusRequester(focus).focusable().semantics { contentDescription = heading },
    ) {
        if (link !is PhoneLink.On) {
            if (link == PhoneLink.NoNetwork) {
                Text(stringResource(R.string.soso_phone_no_network), Modifier.offset(x = u(4), y = u(9)).width(u(60)), color = SosoColors.Soft, style = sosoText(1.7, line = 1.5))
            }
            return@SosoScreen
        }
        // The code goes after the #: a phone keeps that part to itself, and the page reads it.
        val picture = remember(link.url, link.code) { CompanionLink.renderQr(link.url + "#" + link.code, 720)?.asImageBitmap() }
        Box(Modifier.offset(x = u(8), y = u(12)).size(u(30)).background(Color.White, RoundedCornerShape(u(1.2))).padding(u(1.2))) {
            if (picture != null) Image(picture, stringResource(R.string.soso_phone_qr), Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
        }
        Column(Modifier.offset(x = u(44), y = u(11.4)).width(u(50))) {
            Text(heading, color = Color.White, style = sosoText(3.2, 700, 1.15))
            Text(stringResource(R.string.soso_phone_text), Modifier.padding(top = u(1.4)), color = SosoColors.Soft, style = sosoText(1.7, 300, 1.5))
            Line(stringResource(R.string.soso_phone_by_hand), 1.5, Modifier.padding(top = u(1.8)), color = SosoColors.Soft)
            Line(link.url.removePrefix("http://").removeSuffix("/"), 2.4, weight = 600)
            Line(stringResource(R.string.soso_phone_code), 1.5, Modifier.padding(top = u(1)), color = SosoColors.Soft)
            Line(link.code.chunked(3).joinToString(" "), 4.6, weight = 700, color = SosoColors.Gold)
            val status = sending?.text ?: if (link.linked) stringResource(R.string.soso_phone_linked) else null
            status?.let { Text(it, Modifier.padding(top = u(0.8)), color = Color.White, style = sosoText(1.6, 500, 1.4), maxLines = 3) }
        }
    }
}
