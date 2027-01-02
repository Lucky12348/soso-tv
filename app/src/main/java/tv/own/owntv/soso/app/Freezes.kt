package tv.own.owntv.soso.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject

/** The screen did not answer for [seconds], from [at] on. [ended] is false when the app was closed before it answered again. [cause] is what it was doing. */
data class Freeze(val at: Long, val seconds: Long, val ended: Boolean, val cause: List<String>)

/**
 * Notices that the screen no longer answers, and keeps what it was doing: on a slow television a freeze is
 * seen by the one who holds the remote only. The last one is shown in the settings. Nothing leaves the television.
 */
object Freezes {
    private const val TAG = "SosoFreeze"
    private const val EVERY_MS = 1_000L
    private const val TOO_LONG_MS = 4_000L
    private const val LINES = 40

    private fun file(context: Context) = File(context.filesDir, "last_freeze.json")

    fun watch(context: Context) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val answered = AtomicLong(SystemClock.uptimeMillis())
        Thread({
            var since = 0L
            var cause = emptyList<String>()
            var before = SystemClock.uptimeMillis()
            while (true) {
                main.post { answered.set(SystemClock.uptimeMillis()) }
                Thread.sleep(EVERY_MS)
                val now = SystemClock.uptimeMillis()
                // The whole app was held by Android, this thread with it: that is not a freeze.
                val held = now - before > EVERY_MS * 3
                before = now
                if (held) { since = 0; main.removeCallbacksAndMessages(null); answered.set(now); continue }
                val silent = now - answered.get()
                if (since == 0L && silent > TOO_LONG_MS) {
                    since = System.currentTimeMillis() - silent
                    cause = causeOf(Looper.getMainLooper().thread.stackTrace.take(LINES).map { "${it.className}.${it.methodName}" })
                    Log.w(TAG, "the screen does not answer: $cause")
                    write(app, Freeze(since, silent / 1000, false, cause))
                } else if (since != 0L && silent < TOO_LONG_MS) {
                    write(app, Freeze(since, (System.currentTimeMillis() - since) / 1000, true, cause))
                    since = 0
                }
            }
        }, "soso-freezes").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun write(context: Context, f: Freeze) {
        runCatching { file(context).writeText(JSONObject().put("at", f.at).put("seconds", f.seconds).put("ended", f.ended).put("cause", f.cause.joinToString("\n")).toString()) }
    }

    fun last(context: Context): Freeze? = runCatching {
        JSONObject(file(context).readText()).let { Freeze(it.getLong("at"), it.getLong("seconds"), it.getBoolean("ended"), it.getString("cause").lines()) }
    }.getOrNull()
}

/** The last thing done, then the first things that tell which part of the app asked for it, without their long addresses. */
internal fun causeOf(stack: List<String>): List<String> {
    val short = { line: String -> line.split('.').takeLast(2).joinToString(".") }
    val told = stack.drop(1).filter { line -> TELLING.any { line.startsWith(it) } }
    return (stack.take(1) + told).map(short).distinct().take(6)
}

private val TELLING = listOf("tv.own.", "androidx.media3.", "android.media.", "android.view.Surface", "dev.jdtech.", "is.xyz.", "androidx.compose.ui.platform.")
