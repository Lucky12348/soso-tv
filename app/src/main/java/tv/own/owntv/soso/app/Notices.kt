package tv.own.owntv.soso.app

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/** A notification that Android showed for the app. [channel] says which part of the app it comes from. */
data class Notice(val at: Long, val channel: String, val title: String, val text: String)

/**
 * Keeps the last notification of the app, which has no use for any: a television can show one without its
 * text, and nobody could then tell where it comes from. When none is kept, the television made it by itself.
 */
object Notices {
    private const val EVERY_MS = 2_000L
    private var watching: Job? = null

    private fun file(context: Context) = File(context.filesDir, "last_notice.json")

    fun onShown(context: Context, scope: CoroutineScope) {
        val app = context.applicationContext
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        watching?.cancel()
        watching = scope.launch(Dispatchers.IO) {
            var last = last(app)?.at ?: 0
            while (isActive) {
                val newest = runCatching { manager.activeNotifications }.getOrNull()?.maxByOrNull { it.postTime }
                if (newest != null && newest.postTime > last) {
                    last = newest.postTime
                    val said = newest.notification.extras
                    val notice = Notice(last, newest.notification.channelId.orEmpty(), said.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(), said.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty())
                    Log.w("SosoNotice", "$notice")
                    runCatching { file(app).writeText(JSONObject().put("at", notice.at).put("channel", notice.channel).put("title", notice.title).put("text", notice.text).toString()) }
                }
                delay(EVERY_MS)
            }
        }
    }

    fun onHidden() { watching?.cancel() }

    fun last(context: Context): Notice? = runCatching {
        JSONObject(file(context).readText()).let { Notice(it.getLong("at"), it.getString("channel"), it.getString("title"), it.getString("text")) }
    }.getOrNull()
}
