package tv.own.owntv

import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.useWriterConnection
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import tv.own.owntv.core.database.DatabaseUpgrade
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.util.Perf
import tv.own.owntv.soso.app.AppViewModel
import tv.own.owntv.soso.app.DataMoving
import tv.own.owntv.soso.app.DataTrouble
import tv.own.owntv.soso.app.SosoApp

class MainActivity : ComponentActivity() {
    companion object {
        private const val TAG = "SosoTV"

        /** Bounded wait for the startup database probe (see [probeDatabase]). */
        private const val DB_PROBE_TIMEOUT_MS = 5_000L

        /**
         * Hard ceiling on the splash. A stuck DataStore/profile read must never leave the user
         * staring at a static logo — past this the splash dismisses whatever the state is.
         *
         * Kept short deliberately: the old build drew its (blank) first frame at ~1.1s, so anything
         * beyond ~2s of splash is a perceived-responsiveness regression even though the app is doing
         * strictly less work than before.
         */
        private const val SPLASH_TIMEOUT_MS = 2_000L

    }

    /**
     * False while the app has no destination to draw yet (active profile id unknown, or the
     * profile query has not returned on a cold start) — exactly the two `when` branches that used to
     * render a blank window. Latched true and never cleared, so a mid-session empty-profile window
     * during backup restore cannot bring the splash back; the foreground gate still refuses to
     * compose the shell until the loaded list and active-id check are valid.
     */
    @Volatile
    private var contentReady = false

    private val player: tv.own.owntv.player.OwnTVPlayer by inject()
    private val engines: tv.own.owntv.player.PlaybackEngines by inject()
    private val visibility: tv.own.owntv.core.player.PlaybackVisibilityWatch by inject()
    private val handOff: tv.own.owntv.features.pip.AppHandOff by inject()
    private val autoUpdate: tv.own.owntv.soso.update.AutoUpdate by inject()
    private val guideKeeper: tv.own.owntv.soso.source.GuideKeeper by inject()
    private val subscriptions: tv.own.owntv.soso.source.Subscriptions by inject()
    private val app: AppViewModel by viewModel()
    // The sole locale authority (SharedPreferences-backed; see docs/internationalization.md 0b).
    private val localeStore: tv.own.owntv.core.i18n.LocaleStore by inject()
    private var pendingDeepLink by mutableStateOf<LauncherDeepLink?>(null)

    /**
     * Wrap the Activity base with the selected locale so its own `Resources` resolve correctly —
     * Application wrapping alone leaves the Activity wrong, because
     * `ActivityThread.createBaseContextForActivity` never derives from the Application object
     * (see docs/internationalization.md 0b, "Both Application and Activity must wrap").
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        val tag = AppLanguage.tag(newBase)
        super.attachBaseContext(tv.own.owntv.core.i18n.AppLocale.wrap(newBase, tag))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDeepLink = LauncherDeepLink.parse(intent.data)
        Log.d(TAG, "onNewIntent deepLinkHost=${intent.data?.host} deepLinkType=${pendingDeepLink?.javaClass?.simpleName ?: "none"}")
    }

    /**
     * Left the app — Home, another app, exited, logged out, the picture-in-picture window closed, or the
     * television switched off while this activity kept running: stop playback and free the demuxer cache +
     * decoder buffers — holding them while invisible got the process LMK-killed on real TVs. Every engine:
     * mpv and the Live engine (its audio must stop too).
     *
     * Back: bring back what was freed — a VOD restored paused at its position, a live channel re-tuned to
     * the live edge — so Play resumes instead of sitting on a dead stream. No-op on a fresh launch.
     */
    private val onVisibility: (Boolean) -> Unit = { visible ->
        if (visible) {
            engines.onAppForegrounded()
            autoUpdate.onShown()
            guideKeeper.onShown()
            subscriptions.onShown()
        } else {
            engines.onAppBackgrounded()
            autoUpdate.onHidden()
            guideKeeper.onHidden()
        }
    }

    override fun onStop() {
        super.onStop()
        // A picture-in-picture window only pauses the activity, so playback there never reaches this.
        if (!isChangingConfigurations) visibility.activityStopped()
        handOff.onActivityStopped()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        visibility.removeListener(onVisibility)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        handOff.onActivityResumed()
    }

    /** Every screen this activity opens (a trailer in YouTube, a system settings page) is a hand-off. */
    override fun startActivity(intent: Intent, options: Bundle?) {
        autoUpdate.onHandOff()
        tv.own.owntv.features.pip.startAsHandOff(intent) { super.startActivity(it, options) }
    }

    override fun onStart() {
        super.onStart()
        // Paired with onStop (see [onVisibility]); notably the TV screensaver, which kicks in during a long pause.
        visibility.activityStarted()
        // Staleness-based auto refresh on resume (interval modes only — STARTUP is cold-start only). The
        // ViewModel throttles this internally so a quick toggle doesn't re-run the check.
        app.refreshLists(atStart = false)
    }

    /**
     * Probe the database before anything touches it. Room opens lazily, so a failed migration would
     * otherwise surface as a random crash inside whichever coroutine queried first — and with the
     * destructive fallback gone that crash would repeat on every launch. Opening it here, on a
     * worker thread with a bounded wait, turns that into a deterministic recovery screen.
     *
     * On a healthy install this is a version check on an already-migrated file: milliseconds, and it
     * is work the first query would have done anyway. A timeout is treated as "healthy" so a slow
     * device never sits on a blank window.
     */
    private fun probeDatabase(): String? {
        var error: String? = null
        val worker = Thread {
            // Core configures a SQLiteDriver, and `openHelper` throws outright
            // once one is set. Opening a connection is what this probe was always really doing —
            // forcing Room to run the migration chain now rather than inside the first query.
            runCatching {
                kotlinx.coroutines.runBlocking {
                    get<tv.own.owntv.core.database.OwnTVDatabase>().useWriterConnection { }
                }
            }.onFailure { error = it.message ?: it.javaClass.simpleName }
        }
        worker.start()
        worker.join(DB_PROBE_TIMEOUT_MS)
        if (error != null) Log.e(TAG, "database probe failed: $error")
        return error
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must be installed BEFORE super.onCreate() per the library's contract. It also applies
        // postSplashScreenTheme (Theme.Soso).
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        tv.own.owntv.features.pip.PictureInPictureWindow.attach(this, get())
        visibility.addListener(onVisibility)
        // A television has no bars. What is not one shows them over the page.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val splashDeadline = SystemClock.uptimeMillis() + SPLASH_TIMEOUT_MS
        splash.setKeepOnScreenCondition {
            val now = SystemClock.uptimeMillis()
            // A database migration can run for a minute or more; its own screen explains the wait.
            if (DatabaseUpgrade.running.value) return@setKeepOnScreenCondition false
            !contentReady && now < splashDeadline
        }
        pendingDeepLink = LauncherDeepLink.parse(intent.data)
        Log.d(TAG, "onCreate deepLinkHost=${intent.data?.host} deepLinkType=${pendingDeepLink?.javaClass?.simpleName ?: "none"}")
        val dbError = probeDatabase()
        if (dbError != null) {
            contentReady = true // the recovery screen IS the destination — don't hold the splash over it
            setContent {
                DataTrouble(
                    onRetry = { recreate() },
                    onErase = {
                        // Explicit, twice-confirmed user choice — the only thing that clears a
                        // database SQLite refuses to open. Never automatic.
                        runCatching { deleteDatabase(tv.own.owntv.core.database.OwnTVDatabase.NAME) }
                        finishAffinity()
                    },
                    onExit = ::finish,
                )
            }
            return
        }
        Perf.stamp("db-probed") // main thread was blocked here: everything above is pre-composition
        setContent {
            // First composition pass — splits "process start → Compose is running" from
            // "Compose is running → the destination's data arrived".
            // Deliberately a Unit-returning remember: the point is the side effect happening DURING
            // the first composition pass. LaunchedEffect/SideEffect would run after it and measure
            // something else.
            @Suppress("RememberReturnType")
            remember { Perf.stamp("first-composition"); Unit }

            // Only a migration still running after a second gets the screen, so a quick one does not flash it.
            val migrating by DatabaseUpgrade.running.collectAsState()
            val showMigration by produceState(false, migrating) { value = false; if (migrating) { kotlinx.coroutines.delay(1_000); value = true } }
            if (migrating && showMigration) {
                DataMoving()
                return@setContent
            }

            // Hold the screen on while video is actually playing, so the TV screensaver doesn't
            // start mid-channel/episode; released when paused/stopped (then the screensaver is fine).
            // Buffering counts as playing: the screensaver timer runs from the last remote press, so
            // releasing for a one-second rebuffer deep into a film started the screensaver at once.
            val playing by player.isPlaying.collectAsStateWithLifecycle()
            val buffering by player.buffering.collectAsStateWithLifecycle()
            val failed by player.error.collectAsStateWithLifecycle()
            val keepAwake = (playing || buffering) && failed == null
            LaunchedEffect(keepAwake) {
                if (keepAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            tv.own.owntv.core.i18n.LocalizedContent(localeStore) {
                SosoApp(
                    app, engines, pendingDeepLink,
                    onLinkOpened = { pendingDeepLink = null },
                    onReady = {
                        if (!contentReady) Perf.stamp("destination-ready")
                        contentReady = true
                    },
                    onExit = ::finish,
                )
            }
        }
    }
}
