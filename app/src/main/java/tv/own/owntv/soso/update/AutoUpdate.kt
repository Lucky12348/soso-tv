package tv.own.owntv.soso.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import tv.own.owntv.BuildConfig
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.player.PlaybackSession
import tv.own.owntv.soso.SosoSettings

/**
 * Keeps the app up to date without a word. A newer version is fetched while the app is open, and put in
 * place once nobody looks at it: installing closes the app. Android lets an app do that to itself since
 * version 12. Where it refuses, or before that version, the home page asks as it always did.
 */
class AutoUpdate(
    private val context: Context,
    private val updates: UpdateManager,
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
    private val soso: SosoSettings,
    private val playback: PlaybackSession,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("soso_tv_update", Context.MODE_PRIVATE)
    private val folder get() = File(context.filesDir, "updates")

    /** The version Android did not take by itself. */
    private val refused = MutableStateFlow(prefs.getString(REFUSED, null))

    private var visible = false
    private var lookedAt: Long? = null
    private var looking: Job? = null
    private var fetching: Job? = null
    private var leftForAnotherApp = 0L

    /** The newer version to ask about on the home page, null while there is none or while it comes by itself. */
    val toAsk: Flow<String?> = combine(updates.state, soso.autoUpdate, refused) { state, auto, refused ->
        (state as? UpdateManager.State.Available)?.info?.version?.takeIf { !SUPPORTED || !auto || it == refused }
    }

    fun onShown() {
        visible = true
        if (looking?.isActive == true) return
        looking = scope.launch {
            // The app opens first.
            delay(5_000)
            val last = lookedAt
            if (last != null && SystemClock.elapsedRealtime() - last < EVERY_MS) return@launch
            withContext(Dispatchers.IO) { tidy() }
            if (!settings.updateCheckOnStart.first()) return@launch
            updates.check()
            val state = updates.state.first { it !is UpdateManager.State.Idle && it !is UpdateManager.State.Checking }
            if (state is UpdateManager.State.Failed) return@launch
            lookedAt = SystemClock.elapsedRealtime()
            val found = (state as? UpdateManager.State.Available)?.info ?: return@launch
            if (SUPPORTED && soso.autoUpdate.value && found.version != refused.value && fetching?.isActive != true) fetching = scope.launch { fetch(found) }
        }
    }

    /** Another app is opened from here: one comes back from it. */
    fun onHandOff() { leftForAnotherApp = SystemClock.elapsedRealtime() }

    fun onHidden() {
        visible = false
        if (!SUPPORTED || SystemClock.elapsedRealtime() - leftForAnotherApp < 10_000) return
        scope.launch {
            delay(2_000)
            if (visible || !soso.autoUpdate.value) return@launch
            val apk = withContext(Dispatchers.IO) { ready() } ?: return@launch
            Log.i(TAG, "installing ${apk.name}")
            try {
                withContext(Dispatchers.IO) { install(apk) }
            } catch (e: IOException) {
                refuse(apk, e.message)
            } catch (e: SecurityException) {
                refuse(apk, e.message)
            }
        }
    }

    private suspend fun fetch(info: UpdateManager.UpdateInfo) = withContext(Dispatchers.IO) {
        val out = File(folder, PREFIX + info.version + SUFFIX)
        if (out.exists()) return@withContext
        val part = File(folder, out.name + ".part")
        try {
            folder.mkdirs()
            client.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { answer ->
                if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
                val size = answer.body.contentLength()
                // Android copies the file once more to install it.
                if (size > 0 && folder.usableSpace < size * 2) throw IOException("no room")
                answer.body.byteStream().use { from ->
                    part.outputStream().use { to ->
                        val block = ByteArray(64 * 1024)
                        while (true) {
                            val n = from.read(block)
                            if (n < 0) break
                            to.write(block, 0, n)
                            // What is being watched needs the line more.
                            if (playback.active.first()) delay(120)
                        }
                    }
                }
                if (size > 0 && part.length() != size) throw IOException("cut short")
            }
            if (!isNewer(part)) throw IOException("not a newer soso tv")
            part.renameTo(out)
            Log.i(TAG, "${out.name} is ready")
        } catch (e: IOException) {
            Log.w(TAG, "not fetched: ${e.message}")
            part.delete()
            // The next opening tries again.
            lookedAt = null
        }
    }

    private fun isNewer(apk: File): Boolean {
        val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0) ?: return false
        return info.packageName == context.packageName && PackageInfoCompat.getLongVersionCode(info) > BuildConfig.VERSION_CODE
    }

    private fun files() = folder.listFiles { f -> f.name.startsWith(PREFIX) && f.name.endsWith(SUFFIX) }.orEmpty()

    private fun ready(): File? = files().filter { versionOf(it) != refused.value && isNewer(it) }.maxByOrNull { it.lastModified() }

    /** What was installed since, or was left half done. */
    private fun tidy() {
        folder.listFiles { f -> f.name.startsWith(PREFIX) }.orEmpty().forEach { if (fetching?.isActive != true && (!it.name.endsWith(SUFFIX) || !isNewer(it))) it.delete() }
    }

    private fun versionOf(apk: File) = apk.name.removePrefix(PREFIX).removeSuffix(SUFFIX)

    private fun refuse(apk: File, why: String?) {
        Log.w(TAG, "${apk.name} not installed: $why")
        val version = versionOf(apk)
        apk.delete()
        prefs.edit { putString(REFUSED, version) }
        refused.value = version
    }

    private fun install(apk: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val installer = context.packageManager.packageInstaller
        val id = installer.createSession(quiet())
        installer.openSession(id).use { session ->
            session.openWrite("soso", 0, apk.length()).use { to ->
                apk.inputStream().use { it.copyTo(to) }
                session.fsync(to)
            }
            listen(apk, id)
            val told = PendingIntent.getBroadcast(context, id, Intent(STATUS).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(told.intentSender)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun quiet() = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(context.packageName)
        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    }

    /** Only bad news comes: once the new version is there, this one is gone. */
    private fun listen(apk: File, session: Int) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                context.unregisterReceiver(this)
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_SUCCESS) return
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) runCatching { context.packageManager.packageInstaller.abandonSession(session) }
                refuse(apk, "status $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}")
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(STATUS), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    companion object {
        /** Whether Android can update an app without asking. */
        val SUPPORTED = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        private const val TAG = "SosoUpdate"
        private const val PREFIX = "soso-"
        private const val SUFFIX = ".apk"
        private const val REFUSED = "refused"
        private const val STATUS = "tv.soso.player.UPDATE_STATUS"
        private const val EVERY_MS = 6 * 3_600_000L
    }
}
