package tv.own.owntv.player

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.soso.player.SharpSurface


private const val SURFACE_LAYOUT_NUDGES = 30
private const val SURFACE_LAYOUT_NUDGE_MS = 100L

private class MpvSurfaceView(context: Context, private val player: OwnTVPlayer, private val sharp: (() -> Unit)?) :
    SurfaceView(context), SurfaceHolder.Callback {

    private var pendingFps = 0f
    private var between: SharpSurface? = null

    fun setVideo(size: Pair<Int, Int>?) { size?.let { between?.setVideo(it.first, it.second) } }

    init {
        holder.addCallback(this)
    }

    /** Tells the television how many images a second there are. It may change its own rate for them, from Android 11. */
    fun applyVideoFrameRate(fps: Float) {
        pendingFps = fps
        val surface = holder.surface ?: return
        SurfaceFrameRate.apply(surface, fps, seamlessOnly = false)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        between = sharp?.let { SharpSurface(holder.surface, width, height, it) }
        player.attachSurface(between?.input ?: holder.surface)
        if (pendingFps > 0f) applyVideoFrameRate(pendingFps)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        between?.setSize(width, height)
        player.setSurfaceSize(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        player.detachSurface()
        between?.release()
        between = null
    }
}

/**
 * The picture of mpv, which plays the films. It fills its surface to the edges: the zoom is the size of the surface
 * ([videoZoom]), the same way as for [ExoPreviewSurface].
 */
@OptIn(UnstableApi::class)
@Composable
fun MpvVideoSurface(
    player: OwnTVPlayer,
    modifier: Modifier = Modifier,
    autoFrameRateFilms: Boolean,
    autoFrameRateLive: Boolean,
    /** Makes the picture clearer on its way to the screen, and is called when that cannot go on. */
    sharp: (() -> Unit)? = null,
) {
    val aspect by player.videoAspect.collectAsStateWithLifecycle()
    val videoSize by player.videoSize.collectAsStateWithLifecycle()
    val zoom by player.zoomMode.collectAsStateWithLifecycle()
    val fps by player.videoFps.collectAsStateWithLifecycle()

    val autoFrameRate = if (player.isLiveContent) autoFrameRateLive else autoFrameRateFilms
    AutoFrameRateEffect(fps, autoFrameRate)

    BoxWithConstraints(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val viewModifier = Modifier.videoZoom(zoom, aspect, videoSize, maxWidth, maxHeight)
        // Some decoders want a new surface for every 4K film: the player asks for one by changing this number.
        val surfaceResetToken by player.surfaceResetToken.collectAsStateWithLifecycle()
        // Nothing else may be moving on the page, and the surface only comes with the next image: ask for one.
        val hostView = LocalView.current
        LaunchedEffect(surfaceResetToken) {
            if (surfaceResetToken == 0) return@LaunchedEffect
            repeat(SURFACE_LAYOUT_NUDGES) {
                hostView.requestLayout()
                hostView.invalidate()
                delay(SURFACE_LAYOUT_NUDGE_MS)
                if (player.hasAttachedSurface) return@LaunchedEffect
            }
        }
        key(surfaceResetToken, sharp != null) {
            AndroidView(
                modifier = viewModifier,
                factory = { ctx -> MpvSurfaceView(ctx, player, sharp) },
                update = {
                    it.setVideo(videoSize)
                    it.applyVideoFrameRate(if (autoFrameRate) fps ?: 0f else 0f)
                },
            )
        }
        // Subtitles that are pictures are drawn by ExoPlayer. Only when there are some: a view over the surface, even
        // an empty one, slows a 4K picture down.
        val exoActive by player.exoActiveState.collectAsStateWithLifecycle()
        val exoSubOn by player.exoSubtitleOn.collectAsStateWithLifecycle()
        if (exoActive && exoSubOn) {
            val cues by player.exoCues.collectAsStateWithLifecycle()
            StyledSubtitleView(cues = cues, modifier = viewModifier)
        }
        // The last image, while the film goes from one player to the other.
        val freeze by player.freezeFrame.collectAsStateWithLifecycle()
        freeze?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                modifier = viewModifier,
                contentScale = ContentScale.FillBounds,
            )
        }
    }
}

/** The picture of ExoPlayer, which plays the channels, beside the list or full screen. [keepAwake] keeps the screensaver away. */
@Composable
fun ExoPreviewSurface(
    engine: LivePreviewEngine,
    modifier: Modifier = Modifier,
    keepAwake: Boolean = false,
    autoFrameRate: Boolean = false,
    /** As for [MpvVideoSurface]. */
    sharp: (() -> Unit)? = null,
) {
    val fps by engine.videoFps.collectAsStateWithLifecycle()
    // ExoPlayer has its own way of changing the rate of the television.
    LaunchedEffect(engine, autoFrameRate) { engine.setAutoFrameRateEnabled(autoFrameRate) }
    AutoFrameRateEffect(fps, autoFrameRate)
    BoxWithConstraints(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val aspect by engine.videoAspect.collectAsStateWithLifecycle()
        val videoSize by engine.videoSize.collectAsStateWithLifecycle()
        val zoom by engine.zoomMode.collectAsStateWithLifecycle()
        // As for mpv: a new surface after a 4K channel.
        val surfaceGeneration by engine.surfaceGeneration.collectAsStateWithLifecycle()
        val viewModifier = Modifier.videoZoom(zoom, aspect, videoSize, maxWidth, maxHeight)
        key(surfaceGeneration, sharp != null) {
            val between = remember { arrayOfNulls<SharpSurface>(1) }
            LaunchedEffect(videoSize) { videoSize?.let { between[0]?.setVideo(it.first, it.second) } }
            AndroidView(
                modifier = viewModifier,
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                between[0] = sharp?.let { stop -> SharpSurface(holder.surface, width, height, stop).also { s -> videoSize?.let { s.setVideo(it.first, it.second) } } }
                                engine.setSurface(between[0]?.input ?: holder.surface)
                            }

                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) { between[0]?.setSize(width, height) }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                engine.detachSurface(between[0]?.input ?: holder.surface)
                                between[0]?.release()
                                between[0] = null
                            }
                        })
                    }
                },
                update = { it.keepScreenOn = keepAwake },
            )
        }
        // Only when there are some, and the size of the picture rather than of the screen.
        val subOn by engine.subtitleOn.collectAsStateWithLifecycle()
        val cues by engine.cues.collectAsStateWithLifecycle()
        if (subOn) {
            StyledSubtitleView(cues = cues, modifier = viewModifier)
        }
    }
}

/** Subtitles drawn by ExoPlayer, in the size chosen in the settings. Their colours and their place are those of the source. */
@OptIn(UnstableApi::class)
@Composable
private fun StyledSubtitleView(cues: List<Cue>, modifier: Modifier = Modifier) {
    val settings = koinInject<SettingsRepository>()
    val size by settings.subtitleScaleExo.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)
    AndroidView(
        modifier = modifier,
        factory = { SubtitleView(it) },
        update = {
            it.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * size)
            it.setCues(cues)
        },
    )
}
