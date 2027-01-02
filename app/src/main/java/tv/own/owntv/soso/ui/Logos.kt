package tv.own.owntv.soso.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.graphics.get
import androidx.tv.material3.Text
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.soso.sort.plain

/**
 * Clean logos for the best known channels, from github.com/tv-logo/tv-logos. Those that sources send are
 * often tiny or cut; they stay in use for every other channel.
 */
internal object KnownLogos {
    private const val ROOT = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/"
    private val NOT_KEY = Regex("[^A-Z0-9]")
    @Volatile private var paths: Map<String, String>? = null

    fun of(context: Context, title: String): String? = load(context)[keyOf(title)]?.let { ROOT + it }

    /** Read once, before the first page needs it. */
    fun load(context: Context): Map<String, String> = paths ?: context.resources.openRawResource(R.raw.soso_logos).bufferedReader().useLines { lines ->
        lines.filter { ' ' in it }.associate { it.substringBefore(' ').uppercase(Locale.ROOT) to it.substringAfter(' ') }
    }.also { paths = it }

    fun keyOf(title: String): String = title.plain().replace("+", "PLUS").replace(NOT_KEY, "")
}

/**
 * The logo of a channel on a ground of its own color, or its name while there is none. [ground] false
 * leaves out the ground, for a place that has one. [below] is kept free under the logo.
 */
@Composable
fun LogoPanel(title: String, sourceLogo: String?, modifier: Modifier = Modifier, height: Double, ground: Boolean = true, textSize: Double = height * 0.36, below: Double = 0.0) {
    val context = LocalContext.current
    val candidates = remember(title, sourceLogo) { listOfNotNull(KnownLogos.of(context, title), sourceLogo?.ifBlank { null }).distinct() }
    var at by remember(candidates) { mutableIntStateOf(0) }
    val url = candidates.getOrNull(at)
    var tint by remember(url) { mutableStateOf(url?.let(tints::get)) }
    var drawn by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(drawn) {
        val bitmap = drawn ?: return@LaunchedEffect
        val found = withContext(Dispatchers.Default) { runCatching { groundFor(bitmap) }.getOrDefault(PLAIN) }
        if (tints.size > 2_000) tints.clear()
        url?.let { tints[it] = found }
        tint = found
        drawn = null
    }
    val color = tint ?: PLAIN
    // Without a ground, a dark logo still needs a light one.
    Box(modifier.background(if (ground || color == LIGHT) color else Color.Transparent).padding(bottom = u(below)), contentAlignment = Alignment.Center) {
        if (url == null) {
            Text(title, Modifier.padding(horizontal = u(0.8)), Color.White, style = sosoText(textSize, 700, 1.1), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            return@Box
        }
        val request = remember(url) { ImageRequest.Builder(context).data(url).allowHardware(false).build() }
        AsyncImage(
            request, null, Modifier.fillMaxWidth().padding(horizontal = u(height * 0.22)).height(u(height)), contentScale = ContentScale.Fit,
            onState = { state ->
                when (state) {
                    is AsyncImagePainter.State.Success -> if (tint == null) drawn = (state.result.image as? BitmapImage)?.bitmap
                    is AsyncImagePainter.State.Error -> at++
                    else -> Unit
                }
            },
        )
    }
}

private val tints = ConcurrentHashMap<String, Color>()
private val PLAIN = Color(0xFF26324A)
private val LIGHT = Color(0xFFEFE6DA)

/** Dark, in the color of the logo, unless the logo itself is too dark to be read on it. */
internal fun groundFor(bitmap: Bitmap): Color {
    var red = 0L; var green = 0L; var blue = 0L; var weight = 0L
    val step = (maxOf(bitmap.width, bitmap.height) / 48).coerceAtLeast(1)
    for (y in 0 until bitmap.height step step) for (x in 0 until bitmap.width step step) {
        val c = bitmap[x, y]
        val a = (c ushr 24).toLong()
        red += a * (c shr 16 and 255); green += a * (c shr 8 and 255); blue += a * (c and 255); weight += a
    }
    if (weight == 0L) return PLAIN
    val mean = floatArrayOf(0f, 0f, 0f)
    val color = android.graphics.Color.rgb((red / weight).toInt(), (green / weight).toInt(), (blue / weight).toInt())
    android.graphics.Color.colorToHSV(color, mean)
    return when {
        Color(color).luminance() < 0.13f -> LIGHT
        mean[1] < 0.2f -> PLAIN
        else -> Color(android.graphics.Color.HSVToColor(floatArrayOf(mean[0], mean[1].coerceIn(0.45f, 0.75f), 0.26f)))
    }
}
