package tv.own.owntv.player

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/** How much of the picture is cut off to lose the black bars. */
private const val ZOOM_CROP_FACTOR = 1.2f

/**
 * The size of the surface for [zoom], inside [maxWidth] by [maxHeight]. Both players fill their surface to the edges,
 * so this is all there is to the zoom, and it is the same for the two. What goes past the edges is cut by the parent,
 * hence the `required` sizes: the others stop at the edges. [aspect] is null until the picture is known.
 */
@Composable
fun Modifier.videoZoom(zoom: ZoomMode, aspect: Float?, videoSize: Pair<Int, Int>?, maxWidth: Dp, maxHeight: Dp): Modifier {
    if (aspect == null || aspect <= 0f) return fillMaxSize()
    val container = maxWidth / maxHeight
    return when (zoom) {
        ZoomMode.STRETCH -> fillMaxSize()
        ZoomMode.ORIGINAL ->
            if (videoSize != null && videoSize.first > 0 && videoSize.second > 0) {
                with(LocalDensity.current) { requiredSize(videoSize.first.toDp(), videoSize.second.toDp()) }
            } else {
                aspectRatio(aspect)
            }
        ZoomMode.FILL -> {
            val wide = aspect >= container
            requiredWidth((if (wide) maxWidth else maxHeight * aspect) * ZOOM_CROP_FACTOR)
                .requiredHeight((if (wide) maxWidth / aspect else maxHeight) * ZOOM_CROP_FACTOR)
        }
        else -> {
            val target = zoom.forcedAspect ?: aspect
            if (target >= container) width(maxWidth).height(maxWidth / target) else height(maxHeight).width(maxHeight * target)
        }
    }
}
