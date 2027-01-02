package tv.own.owntv.player

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import tv.own.owntv.core.ui.findActivity
import kotlin.math.abs

/**
 * Puts the television at the rate of the images: 24 a second look jerky on a screen that shows 60.
 *
 * It asks for one of the modes of the screen, which works on every version of Android, when `Surface.setFrameRate`
 * only starts with Android 11. A change may blank the screen for a second: it is made only when it helps, and two
 * never follow each other closely. The size of the picture never changes, and a television that refuses stays as it is.
 */
object FrameRateController {

    private const val TAG = "FrameRate"

    /** Screens say 59.94 or 60 for nearly the same thing. */
    private const val TOLERANCE_HZ = 0.35f
    private const val MAX_MULTIPLE = 3

    /** What films and channels are really made at. */
    private val STANDARD_FPS = floatArrayOf(23.976f, 24f, 25f, 29.97f, 30f, 47.952f, 48f, 50f, 59.94f, 60f, 100f, 119.88f, 120f)
    private const val SNAP_MAX_DELTA_HZ = 1.0f

    /** The shortest time between two changes. */
    private const val COOLDOWN_MS = 5_000L

    /** The picture often leaves for a moment only, when another player takes over. */
    private const val RESET_DELAY_MS = 1_500L

    private val handler = Handler(Looper.getMainLooper())
    private var pendingReset: Runnable? = null
    private var pendingApply: Runnable? = null
    private var lastChangeAtMs = 0L

    private fun cancelPendingReset() {
        pendingReset?.let(handler::removeCallbacks)
        pendingReset = null
    }

    private fun cancelPendingApply() {
        pendingApply?.let(handler::removeCallbacks)
        pendingApply = null
    }

    /** Asks for the mode that suits [fps]. Too soon after the last change, it waits, and a newer demand replaces it. */
    fun apply(activity: Activity, fps: Float) {
        if (fps <= 0f) return
        cancelPendingApply()
        runCatching {
            val mode = pickMode(activity, fps)
            if (mode != null) cancelPendingReset()
            val target = nextModeId(mode?.modeId, activity.window.attributes.preferredDisplayModeId) ?: return
            cancelPendingReset()
            val waitMs = COOLDOWN_MS - (SystemClock.uptimeMillis() - lastChangeAtMs)
            if (lastChangeAtMs != 0L && waitMs > 0) {
                val task = Runnable { pendingApply = null; apply(activity, fps) }
                pendingApply = task
                handler.postDelayed(task, waitMs)
                return
            }
            request(activity, target)
            lastChangeAtMs = SystemClock.uptimeMillis()
            Log.i(TAG, "$fps images a second: ${mode?.let { "${it.refreshRate} Hz" } ?: "no mode suits"}")
        }.onFailure { Log.w(TAG, "the rate of the screen does not change", it) }
    }

    /** Gives the screen back its own rate, in a moment. */
    fun reset(activity: Activity) {
        cancelPendingReset()
        cancelPendingApply()
        val task = Runnable {
            pendingReset = null
            runCatching { if (activity.window.attributes.preferredDisplayModeId != 0) request(activity, 0) }
            lastChangeAtMs = 0L
        }
        pendingReset = task
        handler.postDelayed(task, RESET_DELAY_MS)
    }

    private fun request(activity: Activity, mode: Int) {
        activity.window.attributes = activity.window.attributes.apply { preferredDisplayModeId = mode }
    }

    /** What to ask the window for, or null when it asks for it already. Without a [chosen] mode, that of the system: 0. */
    internal fun nextModeId(chosen: Int?, requested: Int): Int? = (chosen ?: 0).takeIf { it != requested }

    private fun pickMode(activity: Activity, fps: Float): Display.Mode? {
        val display = displayOf(activity) ?: return null
        val current = display.mode ?: return null
        // The television has a setting of its own for this, which wins over ours.
        val wish = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) null else activity.getSystemService(DisplayManager::class.java)?.matchContentFrameRateUserPreference
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wish == DisplayManager.MATCH_CONTENT_FRAMERATE_NEVER) return null
        val modes = display.supportedModes.orEmpty()
        val chosen = chooseMode(
            modes = modes.map { it.reduced() },
            current = current.reduced(),
            seamlessRates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) current.alternativeRefreshRates.toList() else emptyList(),
            seamlessOnly = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wish == DisplayManager.MATCH_CONTENT_FRAMERATE_SEAMLESSS_ONLY,
            fps = snap(fps),
        ) ?: return null
        return modes.first { it.modeId == chosen.id }
    }

    /** What the choice needs to know of a mode. */
    internal data class ModeSpec(val id: Int, val width: Int, val height: Int, val hz: Float)

    private fun Display.Mode.reduced() = ModeSpec(modeId, physicalWidth, physicalHeight, refreshRate)

    /**
     * The best of [modes] for [fps], at the size the screen has now. First come those the screen can go to without
     * going blank ([seamlessRates]), which are the only ones left when [seamlessOnly]. Then the best multiple, then the
     * closest rate.
     */
    internal fun chooseMode(modes: List<ModeSpec>, current: ModeSpec, seamlessRates: List<Float>, seamlessOnly: Boolean, fps: Float): ModeSpec? {
        fun smooth(mode: ModeSpec) = seamlessRates.any { abs(it - mode.hz) <= TOLERANCE_HZ } || (seamlessOnly && mode.id == current.id)
        return modes
            .filter { it.width == current.width && it.height == current.height && (!seamlessOnly || smooth(it)) }
            .mapNotNull { mode -> multipleOf(mode.hz, fps)?.let { mode to it } }
            .minWithOrNull(compareBy({ (mode, _) -> !smooth(mode) }, { (_, times) -> multipleRank(times, fps) }, { (mode, times) -> abs(mode.hz - times * fps) }))
            ?.first
    }

    /** The rate of a channel is measured, and the measure wanders: 24.6 then 25.1 both mean 25. */
    private fun snap(fps: Float): Float = STANDARD_FPS.minBy { abs(it - fps) }.takeIf { abs(it - fps) <= SNAP_MAX_DELTA_HZ } ?: fps

    /** 25 and 30 are best shown twice each, at the 50 and 60 Hz every screen is used to. The others, once. */
    private fun multipleRank(multiple: Int, fps: Float): Int = if (multiple == (if (fps > 24.5f && fps < 30.5f) 2 else 1)) 0 else multiple

    private fun multipleOf(hz: Float, fps: Float): Int? = (1..MAX_MULTIPLE).firstOrNull { abs(hz - it * fps) <= TOLERANCE_HZ }

    private fun displayOf(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display
        else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay
}

/** Keeps the television at the rate of [fps] as long as the picture is there. Only for the full screen: a small picture changes nothing. */
@Composable
fun AutoFrameRateEffect(fps: Float?, enabled: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    LaunchedEffect(activity, enabled, fps) {
        if (enabled) FrameRateController.apply(activity, fps ?: 0f) else FrameRateController.reset(activity)
    }
    DisposableEffect(activity) { onDispose { FrameRateController.reset(activity) } }
}
