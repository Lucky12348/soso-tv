package tv.own.owntv.soso.source

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.soso.matches.longDay
import tv.own.owntv.soso.matches.shortDay
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.Question

/** "Abonnement jusqu'au 31 janvier 2027". */
@Composable
internal fun endText(subscription: Subscription): String =
    stringResource(if (subscription.daysLeft(System.currentTimeMillis()) < 0) R.string.soso_end_was else R.string.soso_end_on, shortDay(subscription.end(), year = true))

/** "Encore 30 jours.", or null once it is over. */
@Composable
internal fun leftText(subscription: Subscription): String? = subscription.daysLeft(System.currentTimeMillis()).let { days ->
    when {
        days < 0 -> null
        days == 0 -> stringResource(R.string.soso_end_today)
        else -> pluralStringResource(R.plurals.soso_end_left, days, days)
    }
}

/** "Ton compte permet un seul écran à la fois.", or null when the source does not say. */
@Composable
internal fun screensText(subscription: Subscription): String? =
    subscription.screens.takeIf { it > 0 }?.let { if (it == 1) stringResource(R.string.soso_end_one_screen) else pluralStringResource(R.plurals.soso_end_screens, it, it) }

/** Said on the home page, a few times before the end. */
@Composable
fun EndQuestion(subscription: Subscription, onDone: () -> Unit, onNever: () -> Unit, modifier: Modifier = Modifier) {
    val days = subscription.daysLeft(System.currentTimeMillis())
    Question(
        when {
            days < 0 -> stringResource(R.string.soso_end_ask_over)
            days == 0 -> stringResource(R.string.soso_end_ask_today)
            days == 1 -> stringResource(R.string.soso_end_ask_tomorrow)
            else -> pluralStringResource(R.plurals.soso_end_ask, days, days)
        },
        stringResource(if (days < 0) R.string.soso_end_ask_over_text else R.string.soso_end_ask_text, longDay(subscription.end())),
        listOf(BarPill(stringResource(R.string.soso_end_ok), run = onDone), BarPill(stringResource(R.string.soso_end_never), run = onNever)),
        onBack = onDone, modifier,
    )
}
