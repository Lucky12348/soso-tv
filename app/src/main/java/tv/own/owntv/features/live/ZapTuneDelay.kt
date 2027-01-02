package tv.own.owntv.features.live

/** Longer than the rhythm of a key held down, so that a run of channels opens only the one it ends on. */
internal const val ZAP_TUNE_DELAY_MS = 500L

/** A press this long after the last one stands alone. */
internal const val ZAP_ISOLATED_PRESS_MS = 1_500L

/** How long a change of channel waits before it opens the stream: not at all when the press stands alone. */
internal fun zapTuneDelayMs(lastPressMs: Long?, nowMs: Long): Long {
    val isolated = lastPressMs == null || nowMs - lastPressMs !in 0 until ZAP_ISOLATED_PRESS_MS
    return if (isolated) 0L else ZAP_TUNE_DELAY_MS
}
